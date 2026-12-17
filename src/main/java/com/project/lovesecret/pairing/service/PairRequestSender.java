package com.project.lovesecret.pairing.service;

import com.project.lovesecret.auth.api.PairingProfile;
import com.project.lovesecret.auth.api.UserApi;
import com.project.lovesecret.common.error.BusinessException;
import com.project.lovesecret.common.error.ErrorCode;
import com.project.lovesecret.pairing.PairProperties;
import com.project.lovesecret.pairing.dto.PairRequestResponse;
import com.project.lovesecret.pairing.entity.PairRequest;
import com.project.lovesecret.pairing.entity.PairRequestStatus;
import com.project.lovesecret.pairing.repository.PairRequestRepository;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The two transactions of "send a pair request" that check rules; {@link PairRequestService#send}
 * runs them around the daily-count transaction (BR-PR-6).
 */
@Service
public class PairRequestSender {

    private final PairRequestRepository requests;
    private final UserApi users;
    private final PairProperties properties;
    private final PairingNotifications notifications;

    public PairRequestSender(
            PairRequestRepository requests,
            UserApi users,
            PairProperties properties,
            PairingNotifications notifications) {
        this.requests = requests;
        this.users = users;
        this.properties = properties;
        this.notifications = notifications;
    }

    /**
     * Step 1, before counting: BR-PR-1/2/3 depend only on the sender, reveal nothing about the code,
     * and are not counted toward the daily limit (SPEC BR-PR-6).
     */
    @Transactional(readOnly = true)
    public void checkSenderMayPair(long senderId, Instant now) {
        boolean paired = users.currentCoupleId(senderId).isPresent();
        requireSenderMayPair(senderId, paired, now);
    }

    /**
     * Step 3, after counting. {@code READ_COMMITTED}: the first statement (finding the code's owner) is a
     * plain read; under REPEATABLE READ it would fix the snapshot <i>before</i> the locks, and the checks
     * after them would miss a request committed meanwhile (A→B and B→A at once could both succeed).
     * Each statement here reads the latest committed data instead.
     *
     * <p>Both users rows are locked (ascending id) before checking. Anyone pairing, sending to, or
     * accepting a request of these two people locks the same rows, so they queue. The owner's code is
     * re-read under the lock: if it changed since the lookup, the old code no longer works (SPEC §7.2).
     * The receiver is notified in the same transaction (BR-NT-3).
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public PairRequestResponse send(long senderId, String pairCode, Instant now) {
        PairingProfile owner = users.findByPairCode(pairCode)
                .filter(found -> found.id() != senderId) // BR-PR-4: not your own code
                .orElse(null);
        if (owner == null) {
            // BR-PR-5: re-check the sender under its lock here too. Otherwise a BR-PR-1/2/3 change between
            // step 1 and now would answer 409 for existing codes but 422 for unknown ones, telling them apart.
            requireSenderMayPair(
                    senderId, users.lockForPairing(senderId).getFirst().isPaired(), now);
            throw rejected();
        }
        List<PairingProfile> locked = users.lockForPairing(senderId, owner.id());
        PairingProfile sender = byId(locked, senderId);
        PairingProfile receiver = byId(locked, owner.id());

        requireSenderMayPair(senderId, sender.isPaired(), now); // may have changed since step 1
        if (!pairCode.equals(receiver.pairCode()) // code changed after the lookup
                || receiver.isPaired() // BR-PR-4
                || !receiver.acceptsPairRequests() // BR-PR-13
                || isInCooldown(senderId, receiver.id(), now)) { // BR-PR-12
            throw rejected(); // BR-PR-5: one answer for every reason
        }
        PairRequest request = requests.save(PairRequest.send(senderId, receiver.id(), now));
        notifications.received(receiver.id(), sender.displayName(), now);
        // BR-PR-14: the sender already holds the receiver's code, and sees only the display name.
        return new PairRequestViews(properties.request().ttl())
                .of(request, senderId, receiver.displayName(), PairRequestStatus.PENDING);
    }

    /** BR-PR-1, BR-PR-2, BR-PR-3, in that order. Overdue requests no longer count (BR-PR-8). */
    private void requireSenderMayPair(long senderId, boolean paired, Instant now) {
        Instant cutoff = now.minus(properties.request().ttl());
        if (paired) {
            throw new BusinessException(ErrorCode.ALREADY_PAIRED);
        }
        if (requests.existsLiveSentBy(senderId, cutoff)) {
            throw new BusinessException(ErrorCode.OUTGOING_PAIR_REQUEST_PENDING);
        }
        if (requests.existsLiveReceivedBy(senderId, cutoff)) {
            throw new BusinessException(ErrorCode.INCOMING_PAIR_REQUESTS_PENDING);
        }
    }

    /**
     * BR-PR-12: declined less than {@code resend-cooldown} ago. Checked after BR-PR-2: a decline committing
     * between the two reads is seen by one of them (still PENDING, or DECLINED), never by neither.
     */
    private boolean isInCooldown(long senderId, long receiverId, Instant now) {
        return requests.existsDeclinedSince(
                senderId, receiverId, now.minus(properties.request().resendCooldown()));
    }

    private static PairingProfile byId(List<PairingProfile> profiles, long id) {
        return profiles.stream()
                .filter(p -> p.id() == id)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("user " + id + " was not locked"));
    }

    private static BusinessException rejected() {
        return BusinessException.onField(ErrorCode.PAIR_REQUEST_REJECTED, "pairCode");
    }
}
