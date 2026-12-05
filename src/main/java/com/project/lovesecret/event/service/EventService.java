package com.project.lovesecret.event.service;

import com.project.lovesecret.auth.api.UserApi;
import com.project.lovesecret.common.config.LimitsProperties;
import com.project.lovesecret.common.error.BusinessException;
import com.project.lovesecret.common.error.ErrorCode;
import com.project.lovesecret.common.time.DatabaseTime;
import com.project.lovesecret.common.validation.Texts;
import com.project.lovesecret.common.web.Cursor;
import com.project.lovesecret.common.web.PageResponse;
import com.project.lovesecret.event.EventProperties;
import com.project.lovesecret.event.dto.CreateEventRequest;
import com.project.lovesecret.event.dto.EventResponse;
import com.project.lovesecret.event.dto.UpdateEventRequest;
import com.project.lovesecret.event.entity.Event;
import com.project.lovesecret.event.entity.EventCountType;
import com.project.lovesecret.event.repository.EventRepository;
import com.project.lovesecret.pairing.api.CoupleApi;
import com.project.lovesecret.pairing.api.CoupleView;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Events (SPEC 5.2). Each person sees only their own events (BR-EV-1): every query filters on the caller as owner,
 * so the partner's event reads as missing (404) everywhere. Reading is allowed while ACTIVE or PAUSED, writing
 * only while ACTIVE (BR-BR-2, through {@link CoupleApi}).
 *
 * <p>Each operation reads "now" once and derives "today" from it in Asia/Ho_Chi_Minh (BR-EV-6), so one request
 * never straddles midnight. Writes run at READ_COMMITTED: {@link CoupleApi} reads {@code users} before any lock,
 * which under REPEATABLE READ would fix the snapshot, and the count after the owner's row lock would then miss
 * an event committed while this request waited (BR-EV-8, SPEC §7.2).
 */
@Service
public class EventService {

    /**
     * BR-EV-8: the earliest origin. A product decision (old enough for a real birthday), not configuration; the
     * database repeats it as {@code ck_event_origin_date}.
     */
    public static final LocalDate EARLIEST_ORIGIN_DATE = LocalDate.of(1900, 1, 1);

    static final String ORIGIN_DATE_FIELD = "originDate";

    /** BR-EV-10 list order: nearest milestone first, ties by id (the cursor key). */
    private static final Comparator<EventResponse> NEAREST_FIRST =
            Comparator.comparing((EventResponse e) -> e.nextMilestone().date()).thenComparingLong(EventResponse::id);

    private final CoupleApi couples;
    private final UserApi users;
    private final EventRepository events;
    private final EventProperties properties;
    private final LimitsProperties limits;
    private final Clock clock;

    public EventService(
            CoupleApi couples,
            UserApi users,
            EventRepository events,
            EventProperties properties,
            LimitsProperties limits,
            Clock clock) {
        this.couples = couples;
        this.users = users;
        this.events = events;
        this.properties = properties;
        this.limits = limits;
        this.clock = clock;
    }

    /**
     * The caller's events, nearest milestone first (ties by id), cursor-paged. A person has at most
     * {@code limits.events-per-user} events, so all are read and sorted in Java: the order depends on today and
     * cannot come from an index.
     */
    @Transactional(readOnly = true)
    public PageResponse<EventResponse> list(long me, String cursor) {
        Instant now = DatabaseTime.now(clock);
        LocalDate today = today(now);
        CoupleView couple = couples.read(me, now);
        Cursor.DatePosition after = Cursor.decodeDate(cursor);
        List<EventResponse> sorted = events.findAllByOwnerIdAndCoupleId(me, couple.coupleId()).stream()
                .map(e -> view(e, today))
                .sorted(NEAREST_FIRST)
                .filter(e -> after == null || isAfter(e, after))
                .toList();
        return page(sorted);
    }

    /** One of the caller's events; anyone else's reads as missing (BR-EV-1, SPEC §7.1). */
    @Transactional(readOnly = true)
    public EventResponse get(long me, long eventId) {
        Instant now = DatabaseTime.now(clock);
        CoupleView couple = couples.read(me, now);
        Event event = events.findByIdAndOwnerIdAndCoupleId(eventId, me, couple.coupleId())
                .orElseThrow(EventService::notFound);
        return view(event, today(now));
    }

    /**
     * BR-EV-2, BR-EV-8. Lock order: couple row (shared), then the owner's {@code users} row, so two creations by
     * the same person (two tabs) count one after the other and never pass the limit together (SPEC §7.2).
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public EventResponse create(long me, CreateEventRequest request) {
        Instant now = DatabaseTime.now(clock);
        LocalDate today = today(now);
        requireOriginInRange(request.originDate(), today);
        CoupleView couple = couples.lockForWrite(me, now); // BR-BR-2
        users.lockUser(me);
        if (events.countByOwnerIdAndCoupleId(me, couple.coupleId()) >= limits.eventsPerUser()) {
            throw limitReached();
        }
        Event event = events.save(Event.create(
                couple.coupleId(),
                me,
                Texts.normalize(request.name()),
                request.originDate(),
                request.countType(),
                now));
        return view(event, today);
    }

    /**
     * BR-EV-2: changes only the fields sent. The event row is locked, so the reminder job reads either the old or
     * the new origin, never a mix (BR-EV-9).
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public EventResponse update(long me, long eventId, UpdateEventRequest request) {
        Instant now = DatabaseTime.now(clock);
        LocalDate today = today(now);
        if (request.originDate() != null) {
            requireOriginInRange(request.originDate(), today);
        }
        Event event = lockOwn(me, eventId, now);
        if (request.name() != null) {
            event.rename(Texts.normalize(request.name()), now);
        }
        if (request.originDate() != null || request.countType() != null) {
            LocalDate origin = request.originDate() != null ? request.originDate() : event.getOriginDate();
            EventCountType type = request.countType() != null ? request.countType() : event.getCountType();
            event.reschedule(origin, type, now);
        }
        return view(event, today); // written by dirty checking at commit
    }

    /** BR-EV-2: deleted for good; its reminders go with it (ON DELETE CASCADE). */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void delete(long me, long eventId) {
        Instant now = DatabaseTime.now(clock);
        events.delete(lockOwn(me, eventId, now));
    }

    /** Couple lock (BR-BR-2), then the caller's own event, locked; anyone else's reads as missing. */
    private Event lockOwn(long me, long eventId, Instant now) {
        CoupleView couple = couples.lockForWrite(me, now);
        return events.findByIdAndOwnerIdAndCoupleIdForUpdate(eventId, me, couple.coupleId())
                .orElseThrow(EventService::notFound);
    }

    /** BR-EV-8: from 01/01/1900 to today; each bound has its own message (api-design.md). */
    private static void requireOriginInRange(LocalDate origin, LocalDate today) {
        if (origin.isAfter(today)) {
            throw BusinessException.onField(
                    ErrorCode.VALIDATION_ERROR,
                    ORIGIN_DATE_FIELD,
                    "Ngày này chưa tới. Sự kiện đếm từ một ngày đã qua, chọn hôm nay hoặc một ngày trước đó.");
        }
        if (origin.isBefore(EARLIEST_ORIGIN_DATE)) {
            throw BusinessException.onField(
                    ErrorCode.VALIDATION_ERROR, ORIGIN_DATE_FIELD, "Chọn ngày từ 01/01/1900 trở đi.");
        }
    }

    private BusinessException limitReached() {
        return new BusinessException(
                ErrorCode.EVENT_LIMIT_REACHED,
                "Bạn đã có " + limits.eventsPerUser()
                        + " sự kiện, mức tối đa. Xóa bớt một sự kiện để thêm sự kiện mới.");
    }

    private PageResponse<EventResponse> page(List<EventResponse> sorted) {
        int size = limits.pageSize();
        if (sorted.size() <= size) {
            return PageResponse.last(sorted);
        }
        List<EventResponse> items = sorted.subList(0, size);
        EventResponse last = items.getLast();
        return PageResponse.withNext(items, Cursor.encode(last.nextMilestone().date(), last.id()));
    }

    private static boolean isAfter(EventResponse event, Cursor.DatePosition after) {
        int byDate = event.nextMilestone().date().compareTo(after.date());
        return byDate > 0 || (byDate == 0 && event.id() > after.id());
    }

    /** BR-EV-10: everything the page shows, computed for today. */
    private EventResponse view(Event event, LocalDate today) {
        Milestones.Milestone next =
                Milestones.next(event.getOriginDate(), event.getCountType(), today, properties.dayMilestoneStep());
        Milestones.Elapsed elapsed = Milestones.elapsed(event.getOriginDate(), event.getCountType(), today);
        return new EventResponse(
                event.getId(),
                event.getName(),
                event.getOriginDate(),
                event.getCountType(),
                new EventResponse.Elapsed(elapsed.value(), elapsed.unit()),
                new EventResponse.NextMilestone(next.date(), next.ordinal(), next.daysUntil()));
    }

    /** BR-EV-6: the calendar day of {@code now} in the business timezone (the clock's zone). */
    private LocalDate today(Instant now) {
        return LocalDate.ofInstant(now, clock.getZone());
    }

    private static BusinessException notFound() {
        return new BusinessException(ErrorCode.NOT_FOUND);
    }
}
