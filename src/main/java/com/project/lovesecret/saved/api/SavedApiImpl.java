package com.project.lovesecret.saved.api;

import com.project.lovesecret.saved.service.SavedStateService;
import java.util.Collection;
import java.util.Map;
import org.springframework.stereotype.Component;

/** Forwards to {@link SavedStateService}, where the transaction rules are declared. */
@Component
class SavedApiImpl implements SavedApi {

    private final SavedStateService service;

    SavedApiImpl(SavedStateService service) {
        this.service = service;
    }

    @Override
    public Map<Long, Long> savedItemIds(long ownerId, SourceType type, Collection<Long> sourceIds) {
        return service.savedItemIds(ownerId, type, sourceIds);
    }

    @Override
    public boolean isSaved(long ownerId, SourceType type, long sourceId) {
        return service.isSaved(ownerId, type, sourceId);
    }
}
