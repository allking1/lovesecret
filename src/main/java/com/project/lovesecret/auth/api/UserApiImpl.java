package com.project.lovesecret.auth.api;

import com.project.lovesecret.auth.service.UserPairingService;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** Forwards to {@link UserPairingService}, where the transaction rules are declared. */
@Component
class UserApiImpl implements UserApi {

    private final UserPairingService service;

    UserApiImpl(UserPairingService service) {
        this.service = service;
    }

    @Override
    public Optional<Long> currentCoupleId(long userId) {
        return service.currentCoupleId(userId);
    }

    @Override
    public Optional<PairingProfile> findByPairCode(String pairCode) {
        return service.findByPairCode(pairCode);
    }

    @Override
    public List<PairingProfile> lockForPairing(long... userIds) {
        return service.lockForPairing(userIds);
    }

    @Override
    public void lockUser(long userId) {
        service.lockUser(userId);
    }

    @Override
    public int assignCouple(long coupleId, long userA, long userB) {
        return service.assignCouple(coupleId, userA, userB);
    }

    @Override
    public int releaseCouple(long coupleId) {
        return service.releaseCouple(coupleId);
    }

    @Override
    public Map<Long, String> displayNames(Collection<Long> userIds) {
        return service.displayNames(userIds);
    }

    @Override
    public Optional<EmailRecipient> emailRecipient(long userId) {
        return service.emailRecipient(userId);
    }
}
