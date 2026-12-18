package com.project.lovesecret.pairing.service;

import com.project.lovesecret.auth.api.PairingProfile;
import com.project.lovesecret.auth.api.UserApi;
import com.project.lovesecret.common.config.LimitsProperties;
import com.project.lovesecret.common.error.BusinessException;
import com.project.lovesecret.common.error.ErrorCode;
import com.project.lovesecret.common.quota.DailyQuota;
import com.project.lovesecret.common.quota.QuotaKey;
import com.project.lovesecret.common.quota.QuotaType;
import com.project.lovesecret.common.time.DatabaseTime;
import com.project.lovesecret.common.validation.PairCodeFormat;
import com.project.lovesecret.common.web.Cursor;
import com.project.lovesecret.common.web.PageResponse;
import com.project.lovesecret.pairing.PairProperties;
import com.project.lovesecret.pairing.api.CoupleEnding;
import com.project.lovesecret.pairing.dto.CoupleResponse;
import com.project.lovesecret.pairing.dto.DeclineAllResponse;
import com.project.lovesecret.pairing.dto.PairRequestDirection;
import com.project.lovesecret.pairing.dto.PairRequestResponse;
import com.project.lovesecret.pairing.entity.Couple;
import com.project.lovesecret.pairing.entity.PairRequest;
import com.project.lovesecret.pairing.entity.PairRequestStatus;
import com.project.lovesecret.pairing.repository.CoupleRepository;
import com.project.lovesecret.pairing.repository.PairRequestParties;
import com.project.lovesecret.pairing.repository.PairRequestRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Pair requests (SPEC 5.1 BR-PR-1…14). Lock order of the whole slice: {@code users} rows first
 * (ascending id), then {@code pair_request} rows, then the {@code couple} insert (its foreign keys only
 * touch the users rows already held). Every operation that locks several {@code pair_request} rows
 * (accept, decline all) holds a {@code users} row of the people involved first, so two of them on the
 * same requests queue on that row; accepting cancels the other requests one by one in ascending id
 * so two acceptances sharing third-party requests also lock them in the same order. Decline, cancel and
 * the expiry job lock a single {@code pair_request} row and wait for nothing else. Hence no cycle of
 * waits. (Single-column indexes back the foreign keys of {@code pair_request}, so a status change never
 * takes hidden locks on {@code users}: see V5.)
 */
@Service
public class PairRequestService {

    private static final int COUPLE_SIZE = 2;

    private final PairRequestRepository requests;
    private final CoupleRepository couples;
    private final PairRequestSender sender;
    private final CoupleService coupleService;
    private final UserApi users;
    private final DailyQuota quota;
    private final PairProperties properties;
    private final LimitsProperties limits;
    /** {@code REQUIRES_NEW}: the count must commit even if a caller ever runs {@link #send} in a transaction. */
    private final TransactionTemplate countingTransaction;

    /** {@code READ_COMMITTED}, for the acceptance itself (see {@link #accept}). */
    private final TransactionTemplate acceptingTransaction;

    private final PairRequestViews views;
    private final PairingNotifications notifications;
    private final CoupleEnding ending;
    private final Clock clock;

    public PairRequestService(
            PairRequestRepository requests,
            CoupleRepository couples,
            PairRequestSender sender,
            CoupleService coupleService,
            UserApi users,
            DailyQuota quota,
            PairProperties properties,
            LimitsProperties limits,
            PlatformTransactionManager transactionManager,
            PairingNotifications notifications,
            CoupleEnding ending,
            Clock clock) {
        this.requests = requests;
        this.couples = couples;
        this.sender = sender;
        this.coupleService = coupleService;
        this.users = users;
        this.quota = quota;
        this.properties = properties;
        this.limits = limits;
        this.countingTransaction = new TransactionTemplate(transactionManager);
        this.countingTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.acceptingTransaction = new TransactionTemplate(transactionManager);
        this.acceptingTransaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        this.views = new PairRequestViews(properties.request().ttl());
        this.notifications = notifications;
        this.ending = ending;
        this.clock = clock;
    }

    /**
     * Three transactions on purpose, <b>not</b> one {@code @Transactional}:
     *
     * <ol>
     *   <li>sender checks BR-PR-1/2/3 (not counted);
     *   <li>count one send (BR-PR-6), committed at once;
     *   <li>code checks and insert, under locks ({@link PairRequestSender#send}).
     * </ol>
     *
     * A failure in step 3 throws and rolls back; if the count shared that transaction, a failed guess
     * would not be counted and codes could be probed forever (DATA-MODEL §3.10). Step 3 re-checks step 1
     * under the locks instead of trusting it; when the sender's own state changed in between (a request
     * arrived meanwhile), the send is refused with that rule's error but stays counted (SPEC BR-PR-6).
     *
     * <p>Before any of them, a couple of the sender or of the code's owner whose PAUSED time ran out is recorded as
     * ENDED (DATA-MODEL §3.1): its {@code current_couple_id} would otherwise still count as "paired" (BR-BR-6). This
     * runs outside the transactions above, before they lock the users rows (lock order {@code couple} →
     * {@code users}).
     *
     * @param rawCode already validated by {@code @PairCode}; any dashes, spaces and case accepted
     */
    public PairRequestResponse send(long senderId, String rawCode) {
        String code = PairCodeFormat.normalize(rawCode);
        ending.endIfOverdue(senderId);
        users.findByPairCode(code) // before counting: a failure here must not cost a send (BR-PR-6)
                .filter(owner -> owner.id() != senderId && owner.isPaired())
                .ifPresent(owner -> ending.endIfOverdue(owner.id()));
        Instant now = DatabaseTime.now(clock);
        sender.checkSenderMayPair(senderId, now);
        QuotaKey key = new QuotaKey(senderId, QuotaType.PAIR_REQUEST, LocalDate.ofInstant(now, clock.getZone()));
        Boolean counted = countingTransaction.execute(
                status -> quota.tryConsume(key, 1, properties.request().dailyLimit()));
        if (!Boolean.TRUE.equals(counted)) {
            throw new BusinessException(ErrorCode.PAIR_REQUEST_DAILY_LIMIT);
        }
        return sender.send(senderId, code, now);
    }

    /**
     * BR-PR-10/11. {@code READ_COMMITTED} and both users locked before re-checking, like sending. Then,
     * in order: the conditional update decides against a concurrent cancel/decline/expiry (one winner);
     * {@code assignCouple} must change exactly both rows (last guard against two couples per person);
     * the other live requests of both people are cancelled one by one in id order. The accepted sender and the
     * third-party senders whose requests were cancelled are notified in this transaction (BR-NT-3).
     *
     * <p>Not one {@code @Transactional}: first, outside any transaction, a couple of either person whose PAUSED time
     * ran out is recorded as ENDED (DATA-MODEL §3.1, BR-BR-6), before the acceptance locks the users rows (lock
     * order {@code couple} → {@code users}). Then the acceptance runs in its own transaction.
     */
    public CoupleResponse accept(long me, long requestId) {
        requests.findById(requestId)
                .filter(r -> r.isSentBy(me) || r.isReceivedBy(me))
                .ifPresent(r -> {
                    ending.endIfOverdue(r.getSenderId());
                    ending.endIfOverdue(r.getReceiverId());
                });
        return acceptingTransaction.execute(status -> acceptInTransaction(me, requestId));
    }

    private CoupleResponse acceptInTransaction(long me, long requestId) {
        Instant now = DatabaseTime.now(clock);
        PairRequest request = visibleTo(me, requestId);
        if (!request.isReceivedBy(me)) {
            throw new BusinessException(ErrorCode.FORBIDDEN); // the sender sees it but cannot accept it
        }
        long senderId = request.getSenderId();
        List<PairingProfile> locked = users.lockForPairing(senderId, me);
        if (locked.stream().anyMatch(p -> p.id() == me && p.isPaired())) {
            throw new BusinessException(ErrorCode.ALREADY_PAIRED);
        }
        if (locked.stream().anyMatch(p -> p.id() == senderId && p.isPaired())) {
            throw notPending(request, now); // the sender's pairing cancelled this request (BR-PR-10)
        }
        Instant cutoff = cutoff(now);
        if (requests.resolve(requestId, PairRequestStatus.ACCEPTED, now, cutoff) == 0) {
            throw notPending(request, now); // cancelled, declined or overdue
        }
        Couple couple = couples.saveAndFlush(Couple.create(senderId, me, now));
        if (users.assignCouple(couple.getId(), senderId, me) != COUPLE_SIZE) {
            throw new BusinessException(ErrorCode.CONFLICT); // unreachable while the locks above are taken
        }
        List<PairRequestParties> cancelled = new ArrayList<>();
        for (PairRequestParties other : requests.findOtherLiveOf(senderId, me, requestId, cutoff)) {
            // BR-PR-10. 0 = its sender cancelled it meanwhile (cancelling locks only that row): nobody to tell.
            if (requests.resolve(other.id(), PairRequestStatus.CANCELLED, now, cutoff) == 1) {
                cancelled.add(other);
            }
        }
        notifications.accepted(senderId, me, now);
        notifications.cancelledByPairing(cancelled, senderId, me, now);
        return coupleService.toResponse(couple, me, now);
    }

    /**
     * BR-PR-9: the receiver declines one request. Starts the BR-PR-12 cooldown. {@code READ_COMMITTED}
     * like {@link #accept}: when the conditional update finds the request no longer pending, the
     * BR-PR-15 message must name what happened <i>meanwhile</i>, which a REPEATABLE READ snapshot taken
     * at the first read would hide. The sender is notified (BR-NT-3).
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public PairRequestResponse decline(long me, long requestId) {
        Instant now = DatabaseTime.now(clock);
        PairRequest request = resolveAs(me, requestId, PairRequestStatus.DECLINED, false, now);
        notifications.declined(List.of(parties(request)), now);
        return view(request, me, PairRequestStatus.DECLINED);
    }

    /**
     * BR-PR-7: the sender cancels their request. No cooldown, and no notification (BR-NT-3 has no row for it: the
     * request just leaves the receiver's list). {@code READ_COMMITTED}: see {@link #decline}.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public PairRequestResponse cancel(long me, long requestId) {
        Instant now = DatabaseTime.now(clock);
        PairRequest request = resolveAs(me, requestId, PairRequestStatus.CANCELLED, true, now);
        return view(request, me, PairRequestStatus.CANCELLED);
    }

    /**
     * BR-PR-3 "decline all": each live request is declined (and each sender gets the BR-PR-12 cooldown).
     * Locks the caller's users row first, like accepting does: otherwise this multi-row update and an
     * acceptance of one of these requests could lock the request rows in opposite orders and deadlock.
     *
     * <p>One conditional update per request, in ascending id (the order accepting uses), not one bulk update: each
     * sender is notified only when the update of their request won (BR-NT-3). With a list read first and a bulk
     * update after, a request its sender cancelled in between would still be told "declined". The list is complete:
     * no new request to the caller can be sent while their users row is locked.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public DeclineAllResponse declineAll(long me) {
        Instant now = DatabaseTime.now(clock);
        Instant cutoff = cutoff(now);
        users.lockForPairing(me);
        List<PairRequestParties> declined = new ArrayList<>();
        for (PairRequestParties request : requests.findLiveReceivedBy(me, cutoff)) {
            if (requests.resolve(request.id(), PairRequestStatus.DECLINED, now, cutoff) == 1) {
                declined.add(request);
            }
        }
        notifications.declined(declined, now);
        return new DeclineAllResponse(declined.size());
    }

    /** One request seen by its sender or receiver, status as derived now (BR-PR-8). */
    @Transactional(readOnly = true)
    public PairRequestResponse get(long me, long requestId) {
        Instant now = DatabaseTime.now(clock);
        PairRequest request = visibleTo(me, requestId);
        return view(request, me, request.effectiveStatus(now, ttl()));
    }

    /** BR-PR-9: live requests only (PENDING and not overdue), newest first, cursor-paged. */
    @Transactional(readOnly = true)
    public PageResponse<PairRequestResponse> list(long me, PairRequestDirection direction, String cursor) {
        Instant now = DatabaseTime.now(clock);
        Cursor.Position after = Cursor.decode(cursor);
        Instant afterCreatedAt = after == null ? null : after.createdAt();
        long afterId = after == null ? 0 : after.id();
        Limit limit = Limit.of(limits.pageSize() + 1); // one extra row tells whether another page exists
        List<PairRequest> rows = direction == PairRequestDirection.INCOMING
                ? requests.findLiveReceived(me, cutoff(now), afterCreatedAt, afterId, limit)
                : requests.findLiveSent(me, cutoff(now), afterCreatedAt, afterId, limit);
        List<PairRequest> page = rows.subList(0, Math.min(rows.size(), limits.pageSize()));
        Map<Long, String> names = users.displayNames(
                page.stream().map(r -> r.counterpartOf(me)).distinct().toList());
        List<PairRequestResponse> items = page.stream()
                .map(r -> views.of(r, me, names.get(r.counterpartOf(me)), PairRequestStatus.PENDING))
                .toList();
        if (rows.size() <= limits.pageSize()) {
            return PageResponse.last(items);
        }
        PairRequest last = page.getLast();
        return PageResponse.withNext(items, Cursor.encode(last.getCreatedAt(), last.getId()));
    }

    /** Decline or cancel: the request as loaded before the change (its parties never change). */
    private PairRequest resolveAs(long me, long requestId, PairRequestStatus target, boolean bySender, Instant now) {
        PairRequest request = visibleTo(me, requestId);
        if (request.isSentBy(me) != bySender) {
            throw new BusinessException(ErrorCode.FORBIDDEN); // visible, but the other side's action
        }
        if (requests.resolve(requestId, target, now, cutoff(now)) == 0) {
            throw notPending(request, now);
        }
        return request;
    }

    private static PairRequestParties parties(PairRequest request) {
        return new PairRequestParties(request.getId(), request.getSenderId(), request.getReceiverId());
    }

    /**
     * BR-PR-15: the error naming the request's status now. Read again rather than taken from
     * {@code request}, which was loaded before the change that made it fail.
     */
    private BusinessException notPending(PairRequest request, Instant now) {
        PairRequestStatus latest = requests.findStatusById(request.getId());
        return PairRequestErrors.notPending(request.effectiveStatusOf(latest, now, ttl()));
    }

    /** §7.1: someone else's request is answered exactly like a missing one. */
    private PairRequest visibleTo(long me, long requestId) {
        return requests.findById(requestId)
                .filter(r -> r.isSentBy(me) || r.isReceivedBy(me))
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    }

    private PairRequestResponse view(PairRequest request, long me, PairRequestStatus status) {
        long counterpart = request.counterpartOf(me);
        String name = users.displayNames(List.of(counterpart)).get(counterpart);
        return views.of(request, me, name, status);
    }

    private Instant cutoff(Instant now) {
        return now.minus(ttl());
    }

    private Duration ttl() {
        return properties.request().ttl();
    }
}
