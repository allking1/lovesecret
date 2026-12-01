package com.project.lovesecret.pairing.api;

import com.project.lovesecret.pairing.service.CoupleAccessService;
import java.time.Instant;
import org.springframework.stereotype.Component;

/** Forwards to {@link CoupleAccessService}, where the transaction rules are declared. */
@Component
class CoupleApiImpl implements CoupleApi {

    private final CoupleAccessService access;

    CoupleApiImpl(CoupleAccessService access) {
        this.access = access;
    }

    @Override
    public CoupleView read(long userId, Instant now) {
        return access.read(userId, now);
    }

    @Override
    public CoupleView lockForWrite(long userId, Instant now) {
        return access.lockForWrite(userId, now);
    }

    @Override
    public CoupleView lockForSaving(long userId, Instant now) {
        return access.lockForSaving(userId, now);
    }
}
