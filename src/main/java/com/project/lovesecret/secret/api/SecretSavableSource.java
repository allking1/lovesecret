package com.project.lovesecret.secret.api;

import com.project.lovesecret.saved.api.SavableCopy;
import com.project.lovesecret.saved.api.SavableSource;
import com.project.lovesecret.saved.api.SourceType;
import com.project.lovesecret.secret.service.SecretService;
import java.time.Instant;
import java.util.Collection;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Lets {@code saved} copy opened Secrets without knowing them (BR-SC-11, BR-SV-1). Forwards to
 * {@link SecretService}, where the rules and transactions are declared.
 */
@Component
class SecretSavableSource implements SavableSource {

    private final SecretService service;

    SecretSavableSource(SecretService service) {
        this.service = service;
    }

    @Override
    public SourceType type() {
        return SourceType.SECRET;
    }

    /** {@code now} is not needed: a Secret's state does not depend on time. */
    @Override
    public SavableCopy lockForCopy(long coupleId, long readerId, long sourceId, Instant now) {
        return service.lockForCopy(coupleId, readerId, sourceId);
    }

    @Override
    public Set<Long> existing(long coupleId, Collection<Long> sourceIds) {
        return service.existing(coupleId, sourceIds);
    }
}
