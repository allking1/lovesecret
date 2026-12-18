package com.project.lovesecret.pairing.api;

import com.project.lovesecret.pairing.service.CoupleLifecycleService;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** Forwards to {@link CoupleLifecycleService}, where the transaction rules are declared. */
@Component
class CoupleLifecycleApiImpl implements CoupleLifecycleApi {

    private final CoupleLifecycleService service;

    CoupleLifecycleApiImpl(CoupleLifecycleService service) {
        this.service = service;
    }

    @Override
    public CoupleSnapshot pause(long userId, Instant now) {
        return service.pause(userId, now);
    }

    @Override
    public RestoreOutcome restore(long userId, Instant now) {
        return service.restore(userId, now);
    }

    @Override
    public Optional<EndedCouple> markEnded(long coupleId, Instant now) {
        return service.markEnded(coupleId, now);
    }

    @Override
    public Optional<Long> overdueCoupleOf(long userId, Instant now) {
        return service.overdueCoupleOf(userId, now);
    }

    @Override
    public List<Long> overdueCoupleIds(Instant now, long afterId, int limit) {
        return service.overdueCoupleIds(now, afterId, limit);
    }
}
