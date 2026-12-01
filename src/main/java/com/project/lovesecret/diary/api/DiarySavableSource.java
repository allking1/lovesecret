package com.project.lovesecret.diary.api;

import com.project.lovesecret.diary.service.DiaryService;
import com.project.lovesecret.saved.api.SavableCopy;
import com.project.lovesecret.saved.api.SavableSource;
import com.project.lovesecret.saved.api.SourceType;
import java.time.Instant;
import java.util.Collection;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Lets {@code saved} copy diary entries without knowing the diary (BR-DI-4, BR-SV-1). Forwards to
 * {@link DiaryService}, where the rules and transactions are declared.
 */
@Component
class DiarySavableSource implements SavableSource {

    private final DiaryService service;

    DiarySavableSource(DiaryService service) {
        this.service = service;
    }

    @Override
    public SourceType type() {
        return SourceType.DIARY_ENTRY;
    }

    @Override
    public SavableCopy lockForCopy(long coupleId, long readerId, long sourceId, Instant now) {
        return service.lockForCopy(coupleId, readerId, sourceId, now);
    }

    @Override
    public Set<Long> existing(long coupleId, Collection<Long> sourceIds) {
        return service.existing(coupleId, sourceIds);
    }
}
