package com.project.lovesecret.diary.service;

import com.project.lovesecret.auth.api.UserApi;
import com.project.lovesecret.common.config.LimitsProperties;
import com.project.lovesecret.common.error.BusinessException;
import com.project.lovesecret.common.error.ErrorCode;
import com.project.lovesecret.common.time.DatabaseTime;
import com.project.lovesecret.common.validation.Texts;
import com.project.lovesecret.common.web.Cursor;
import com.project.lovesecret.common.web.PageResponse;
import com.project.lovesecret.diary.DiaryProperties;
import com.project.lovesecret.diary.dto.DiaryEntryResponse;
import com.project.lovesecret.diary.entity.DiaryEntry;
import com.project.lovesecret.diary.entity.DiaryEntryState;
import com.project.lovesecret.diary.repository.DiaryEntryRepository;
import com.project.lovesecret.pairing.api.CoupleApi;
import com.project.lovesecret.pairing.api.CoupleView;
import com.project.lovesecret.saved.api.SavableCopy;
import com.project.lovesecret.saved.api.SavedApi;
import com.project.lovesecret.saved.api.SourceType;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The shared diary (SPEC 5.3). Lock order of the slice: the couple row (shared, {@link CoupleApi}), then the
 * diary row, then {@code saved_item}. Every change of a page (edit, withdraw, publish now, rewrite, post again)
 * holds the diary row exclusively, a save holds it shared, so the two queue on one row and a saved copy always
 * matches the original (SPEC §7.2, DATA-MODEL §3.6). Every operation reads its "now" once, when the request
 * arrives: the 5-minute window is judged at that moment, even if the request then waits for a lock (SPEC §7.2
 * "Sửa đúng lúc hết 5 phút"), but never before the page's last change ({@link DiaryEntry#changeMoment}).
 *
 * <p>Changes run at READ_COMMITTED: {@link CoupleApi} reads {@code users} before any lock, which under
 * REPEATABLE READ would fix the snapshot, and the "already saved?" check after the row lock would then miss a
 * save committed while the change waited.
 */
@Service
public class DiaryService {

    private final CoupleApi couples;
    private final UserApi users;
    private final SavedApi saved;
    private final DiaryEntryRepository entries;
    private final DiaryProperties properties;
    private final LimitsProperties limits;
    private final Clock clock;

    public DiaryService(
            CoupleApi couples,
            UserApi users,
            SavedApi saved,
            DiaryEntryRepository entries,
            DiaryProperties properties,
            LimitsProperties limits,
            Clock clock) {
        this.couples = couples;
        this.users = users;
        this.saved = saved;
        this.entries = entries;
        this.properties = properties;
        this.limits = limits;
        this.clock = clock;
    }

    /** BR-DI-1/2: a new page, EDITABLE and seen only by its author for the next 5 minutes. */
    @Transactional
    public DiaryEntryResponse write(long me, String content) {
        Instant now = DatabaseTime.now(clock);
        CoupleView couple = couples.lockForWrite(me, now); // BR-BR-2; lands before a breakup or is refused
        DiaryEntry entry =
                entries.save(DiaryEntry.write(couple.coupleId(), me, Texts.normalize(content), now, window()));
        return view(entry, couple, now, names(couple), Map.of());
    }

    /**
     * BR-DI-8 "Lưu nháp" from the composer: a new page saved as DRAFT in one step, never EDITABLE, so nothing
     * can become public unless the author posts it. Same couple lock as {@link #write} (BR-BR-2).
     */
    @Transactional
    public DiaryEntryResponse saveDraft(long me, String content) {
        Instant now = DatabaseTime.now(clock);
        CoupleView couple = couples.lockForWrite(me, now); // BR-BR-2; lands before a breakup or is refused
        DiaryEntry entry = entries.save(DiaryEntry.draft(couple.coupleId(), me, Texts.normalize(content), now));
        return view(entry, couple, now, names(couple), Map.of());
    }

    /** BR-DI-6: newest first, cursor-paged; the partner's pages only once PUBLISHED, no DRAFT pages. */
    @Transactional(readOnly = true)
    public PageResponse<DiaryEntryResponse> timeline(long me, String cursor) {
        Instant now = DatabaseTime.now(clock);
        CoupleView couple = couples.read(me, now);
        Cursor.Position after = Cursor.decode(cursor);
        List<DiaryEntry> rows = entries.findTimeline(
                couple.coupleId(), me, now, writtenAt(after), id(after), Limit.of(limits.pageSize() + 1));
        return page(rows, couple, now);
    }

    /** BR-DI-8: the caller's own DRAFT pages ("Đang viết"), newest first, cursor-paged. */
    @Transactional(readOnly = true)
    public PageResponse<DiaryEntryResponse> drafts(long me, String cursor) {
        Instant now = DatabaseTime.now(clock);
        CoupleView couple = couples.read(me, now);
        Cursor.Position after = Cursor.decode(cursor);
        List<DiaryEntry> rows =
                entries.findDrafts(couple.coupleId(), me, writtenAt(after), id(after), Limit.of(limits.pageSize() + 1));
        return page(rows, couple, now);
    }

    /** One page; the partner's EDITABLE or DRAFT page reads as missing (BR-DI-2, BR-DI-8, SPEC §7.1). */
    @Transactional(readOnly = true)
    public DiaryEntryResponse get(long me, long entryId) {
        Instant now = DatabaseTime.now(clock);
        CoupleView couple = couples.read(me, now);
        DiaryEntry entry = entries.findByIdAndCoupleId(entryId, couple.coupleId())
                .filter(e -> e.isWrittenBy(me) || e.isPublished(now))
                .orElseThrow(DiaryService::notFound);
        return view(entry, couple, now, names(couple), savedItemIds(couple, List.of(entry)));
    }

    /** BR-DI-2, BR-DI-8: the author changes the text while the page is EDITABLE (same deadline) or DRAFT. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public DiaryEntryResponse edit(long me, long entryId, String content) {
        Instant now = DatabaseTime.now(clock);
        CoupleView couple = couples.lockForWrite(me, now); // BR-BR-2: refused while PAUSED, even if EDITABLE
        DiaryEntry entry = lockOwn(couple, entryId, now);
        Instant at = entry.changeMoment(now);
        requireChangeable(entry, at, couple, Change.EDIT);
        entry.edit(Texts.normalize(content), at); // written by dirty checking at commit
        return view(entry, couple, at, names(couple), Map.of());
    }

    /** BR-DI-2, BR-DI-8: the author deletes the page for good while it is EDITABLE or DRAFT. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void withdraw(long me, long entryId) {
        Instant now = DatabaseTime.now(clock);
        CoupleView couple = couples.lockForWrite(me, now); // BR-BR-2: refused while PAUSED, even if EDITABLE
        DiaryEntry entry = lockOwn(couple, entryId, now);
        Instant at = entry.changeMoment(now);
        requireChangeable(entry, at, couple, Change.WITHDRAW);
        entries.delete(entry);
    }

    /**
     * BR-DI-7 "Đăng ngay": PUBLISHED now, skipping what is left of the 5 minutes. A page already PUBLISHED (its
     * 5 minutes ran out as the button was pressed, or another tab published it) is the outcome asked for, so
     * it answers 200 with the page as it is. No "saved by the partner?" check: publishing changes no text, and
     * a copy can only exist once the page is PUBLISHED.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public DiaryEntryResponse publish(long me, long entryId) {
        Instant now = DatabaseTime.now(clock);
        CoupleView couple = couples.lockForWrite(me, now); // BR-BR-2
        DiaryEntry entry = lockOwn(couple, entryId, now);
        Instant at = entry.changeMoment(now);
        if (!entry.isPublished(at)) {
            entry.publish(at);
        }
        return view(entry, couple, at, names(couple), Map.of());
    }

    /**
     * BR-DI-8 "Viết lại": the EDITABLE page goes back to DRAFT and its countdown stops. Already DRAFT (another
     * tab) is the outcome asked for: 200 with the page as it is.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public DiaryEntryResponse redraft(long me, long entryId) {
        Instant now = DatabaseTime.now(clock);
        CoupleView couple = couples.lockForWrite(me, now); // BR-BR-2
        DiaryEntry entry = lockOwn(couple, entryId, now);
        Instant at = entry.changeMoment(now);
        if (entry.state(at) != DiaryEntryState.DRAFT) {
            requireChangeable(entry, at, couple, Change.REDRAFT);
            entry.redraft(at);
        }
        return view(entry, couple, at, names(couple), Map.of());
    }

    /**
     * BR-DI-8 "Đăng": the final text, posted now, EDITABLE for a fresh 5 minutes and first on the timeline.
     * Also taken while the page is still EDITABLE (the 5 minutes start again).
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public DiaryEntryResponse submit(long me, long entryId, String content) {
        Instant now = DatabaseTime.now(clock);
        CoupleView couple = couples.lockForWrite(me, now); // BR-BR-2
        DiaryEntry entry = lockOwn(couple, entryId, now);
        Instant at = entry.changeMoment(now);
        requireChangeable(entry, at, couple, Change.SUBMIT);
        entry.submit(Texts.normalize(content), at, window());
        return view(entry, couple, at, names(couple), Map.of());
    }

    /**
     * For {@code saved}: share-locks the page and returns what to copy (BR-SV-1, BR-DI-4). The partner's
     * EDITABLE or DRAFT page reads as missing; the reader's own page, in any state, cannot be saved.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public SavableCopy lockForCopy(long coupleId, long readerId, long entryId, Instant now) {
        DiaryEntry entry =
                entries.findByIdAndCoupleIdForShare(entryId, coupleId).orElseThrow(DiaryService::notFound);
        if (entry.isWrittenBy(readerId)) {
            throw new BusinessException(ErrorCode.CANNOT_SAVE_OWN);
        }
        if (!entry.isPublished(now)) {
            throw notFound(); // BR-DI-2, BR-DI-8: not visible to the reader
        }
        return new SavableCopy(entry.getAuthorId(), null, entry.getContent(), entry.getWrittenAt());
    }

    /** BR-SV-3: which pages still exist (a withdrawn page is gone; a PUBLISHED one is never deleted). */
    @Transactional(readOnly = true)
    public Set<Long> existing(long coupleId, Collection<Long> entryIds) {
        if (entryIds.isEmpty()) {
            return Set.of();
        }
        return Set.copyOf(entries.findExistingIds(coupleId, entryIds));
    }

    /**
     * Steps 2–3 of every change (DATA-MODEL §3.6), after the caller locked the couple: lock the page and check
     * the author. The caller then judges the state at {@link DiaryEntry#changeMoment}.
     */
    private DiaryEntry lockOwn(CoupleView couple, long entryId, Instant now) {
        DiaryEntry entry =
                entries.findByIdAndCoupleIdForUpdate(entryId, couple.coupleId()).orElseThrow(DiaryService::notFound);
        if (!entry.isWrittenBy(couple.me())) {
            // SPEC §7.1: the partner's EDITABLE or DRAFT page must look missing; a PUBLISHED one is visible.
            throw entry.isPublished(now) ? new BusinessException(ErrorCode.NOT_AUTHOR) : notFound();
        }
        return entry;
    }

    /** BR-DI-3: the text may still change only while the page is not PUBLISHED and the partner has no copy. */
    private void requireChangeable(DiaryEntry entry, Instant at, CoupleView couple, Change change) {
        if (entry.isPublished(at)) {
            throw published(entry, change);
        }
        // A save by the partner can only exist at the very end of the window (it needs PUBLISHED by its own
        // clock); changing the page then would make the copy differ from the original (SPEC §7.2).
        if (saved.isSaved(couple.partnerId(), SourceType.DIARY_ENTRY, entry.getId())) {
            throw savedByPartner(change);
        }
    }

    /** BR-DI-3: says which action was refused and why the page is public: the button, or the 5 minutes. */
    private BusinessException published(DiaryEntry entry, Change change) {
        String action = change.action;
        if (entry.wasPublishedEarly()) {
            return new BusinessException(
                    ErrorCode.DIARY_EDIT_WINDOW_CLOSED,
                    "Bạn đã bấm Đăng ngay cho trang này nên nó đã hiện cho người kia đọc và không thể " + action
                            + " nữa.");
        }
        return new BusinessException(
                ErrorCode.DIARY_EDIT_WINDOW_CLOSED,
                "Trang nhật ký chỉ " + action + " được trong " + describe(window())
                        + " đầu sau khi viết. Trang này đã qua thời gian đó nên không thể " + action + " nữa.");
    }

    /**
     * BR-DI-3: the request came inside the window, but the partner saved the page first. Said as it is: the
     * diary is shared between the two, so that the page was saved is nothing to hide (SPEC §10).
     */
    private static BusinessException savedByPartner(Change change) {
        return new BusinessException(
                ErrorCode.DIARY_EDIT_WINDOW_CLOSED,
                "Người kia vừa lưu trang nhật ký này nên bạn không thể " + change.action
                        + " nó nữa. Trang được giữ đúng như lúc người kia lưu.");
    }

    /** "5 phút", or seconds when the window is not a whole number of minutes. */
    private static String describe(Duration window) {
        if (window.toSecondsPart() == 0 && window.toMinutes() > 0) {
            return window.toMinutes() + " phút";
        }
        return window.toSeconds() + " giây";
    }

    /** One page of a list fetched with one extra row, which tells whether another page exists. */
    private PageResponse<DiaryEntryResponse> page(List<DiaryEntry> rows, CoupleView couple, Instant now) {
        List<DiaryEntry> page = rows.subList(0, Math.min(rows.size(), limits.pageSize()));
        Map<Long, Long> savedIds = savedItemIds(couple, page);
        Map<Long, String> names = names(couple);
        List<DiaryEntryResponse> items =
                page.stream().map(e -> view(e, couple, now, names, savedIds)).toList();
        if (rows.size() <= limits.pageSize()) {
            return PageResponse.last(items);
        }
        DiaryEntry last = page.getLast();
        return PageResponse.withNext(items, Cursor.encode(last.getWrittenAt(), last.getId()));
    }

    private Map<Long, Long> savedItemIds(CoupleView couple, List<DiaryEntry> page) {
        List<Long> partnerEntries = page.stream()
                .filter(e -> !e.isWrittenBy(couple.me()))
                .map(DiaryEntry::getId)
                .toList();
        return saved.savedItemIds(couple.me(), SourceType.DIARY_ENTRY, partnerEntries);
    }

    /** Current display names of both people (BR-SV-1 style: names are never copied). */
    private Map<Long, String> names(CoupleView couple) {
        return users.displayNames(List.of(couple.me(), couple.partnerId()));
    }

    /**
     * The caller's view of a page at {@code now}: the edit deadline only on their own EDITABLE page, the saved
     * item only on the partner's page (which is always PUBLISHED here).
     */
    private DiaryEntryResponse view(
            DiaryEntry entry, CoupleView couple, Instant now, Map<Long, String> names, Map<Long, Long> savedIds) {
        boolean mine = entry.isWrittenBy(couple.me());
        DiaryEntryState state = entry.state(now);
        boolean editable = mine && state == DiaryEntryState.EDITABLE;
        Instant editableUntil = editable ? entry.getPublishAt() : null;
        Long remainingMs = editable ? Duration.between(now, editableUntil).toMillis() : null;
        return new DiaryEntryResponse(
                entry.getId(),
                mine,
                names.get(entry.getAuthorId()),
                entry.getContent(),
                entry.getWrittenAt(),
                state,
                editableUntil,
                remainingMs,
                mine ? null : savedIds.get(entry.getId()));
    }

    private Duration window() {
        return properties.editWindow();
    }

    private static Instant writtenAt(Cursor.Position after) {
        return after == null ? null : after.createdAt();
    }

    private static long id(Cursor.Position after) {
        return after == null ? 0 : after.id();
    }

    private static BusinessException notFound() {
        return new BusinessException(ErrorCode.NOT_FOUND);
    }

    /** A change of the page, named by the verb its error messages use. */
    private enum Change {
        EDIT("sửa"),
        WITHDRAW("thu hồi"),
        REDRAFT("viết lại"),
        SUBMIT("đăng lại");

        private final String action;

        Change(String action) {
            this.action = action;
        }
    }
}
