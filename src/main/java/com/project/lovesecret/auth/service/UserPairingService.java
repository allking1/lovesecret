package com.project.lovesecret.auth.service;

import com.project.lovesecret.auth.api.EmailRecipient;
import com.project.lovesecret.auth.api.PairingProfile;
import com.project.lovesecret.auth.repository.DisplayNameRow;
import com.project.lovesecret.auth.repository.PairingRow;
import com.project.lovesecret.auth.repository.UserRepository;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * What other modules may do with {@code users} (pairing, the per-person lock of events, the address of reminder
 * e-mails), published through {@code auth.api.UserApi}.
 *
 * <p>Locks and the couple assignment are {@link Propagation#MANDATORY}: a lock taken outside the
 * pairing transaction would be released right after the statement, so the checks that follow would
 * protect nothing. MANDATORY turns that misuse into an immediate exception.
 */
@Service
public class UserPairingService {

    private static final int MAX_LOCKED_ROWS = 2;
    private static final int COUPLE_SIZE = 2;

    private final UserRepository users;

    public UserPairingService(UserRepository users) {
        this.users = users;
    }

    @Transactional(readOnly = true)
    public Optional<Long> currentCoupleId(long userId) {
        return users.findPairingRowById(userId).map(PairingRow::getCurrentCoupleId);
    }

    @Transactional(readOnly = true)
    public Optional<PairingProfile> findByPairCode(String pairCode) {
        return users.findPairingRowByPairCode(pairCode).map(UserPairingService::toProfile);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public List<PairingProfile> lockForPairing(long... userIds) {
        if (userIds.length == 0 || userIds.length > MAX_LOCKED_ROWS) {
            throw new IllegalArgumentException("lock one or two users");
        }
        List<Long> ids = Arrays.stream(userIds).boxed().distinct().toList();
        return users.findPairingRowsForUpdate(ids).stream()
                .map(UserPairingService::toProfile)
                .toList();
    }

    /** See {@code UserApi.lockUser}: serializes per-person counted inserts (BR-EV-8). */
    @Transactional(propagation = Propagation.MANDATORY)
    public void lockUser(long userId) {
        users.findPairingRowsForUpdate(List.of(userId));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public int assignCouple(long coupleId, long userA, long userB) {
        if (userA == userB) {
            throw new IllegalArgumentException("a couple has two different users");
        }
        int changed = users.assignCouple(coupleId, List.of(userA, userB));
        if (changed > COUPLE_SIZE) {
            throw new IllegalStateException("assigned more than two users");
        }
        return changed;
    }

    /** See {@code UserApi.releaseCouple} (BR-BR-6). */
    @Transactional(propagation = Propagation.MANDATORY)
    public int releaseCouple(long coupleId) {
        return users.releaseCouple(coupleId);
    }

    @Transactional(readOnly = true)
    public Map<Long, String> displayNames(Collection<Long> userIds) {
        if (userIds.isEmpty()) {
            return Map.of();
        }
        return users.findDisplayNames(userIds).stream()
                .collect(Collectors.toMap(DisplayNameRow::getId, DisplayNameRow::getDisplayName));
    }

    /** See {@code UserApi.emailRecipient} (SPEC §7.4). */
    @Transactional(readOnly = true)
    public Optional<EmailRecipient> emailRecipient(long userId) {
        return users.findEmailRecipientById(userId)
                .map(row -> new EmailRecipient(row.getEmail(), row.getDisplayName()));
    }

    private static PairingProfile toProfile(PairingRow row) {
        return new PairingProfile(
                row.getId(),
                row.getDisplayName(),
                row.getPairCode(),
                Boolean.TRUE.equals(row.getAcceptPairRequests()),
                row.getCurrentCoupleId());
    }
}
