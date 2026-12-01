package com.project.lovesecret.saved.service;

import com.project.lovesecret.saved.api.SourceType;
import com.project.lovesecret.saved.repository.SavedItemRepository;
import com.project.lovesecret.saved.repository.SavedItemRepository.SavedSourceRow;
import java.util.Collection;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * "Did this person save these originals?", asked by the modules that own the originals through
 * {@code saved.api.SavedApi}. Kept apart from {@link SavedItemService}: that one needs every
 * {@code SavableSource}, and the diary source itself asks this question, so one bean for both would be a
 * cycle of beans.
 */
@Service
public class SavedStateService {

    private final SavedItemRepository items;

    public SavedStateService(SavedItemRepository items) {
        this.items = items;
    }

    /** BR-DI-4: saved item id by source id; originals not saved are missing. */
    @Transactional(readOnly = true)
    public Map<Long, Long> savedItemIds(long ownerId, SourceType type, Collection<Long> sourceIds) {
        if (sourceIds.isEmpty()) {
            return Map.of();
        }
        return items.findSaved(ownerId, type, sourceIds).stream()
                .collect(Collectors.toUnmodifiableMap(SavedSourceRow::getSourceId, SavedSourceRow::getId));
    }

    /** Joins the caller's transaction, so its isolation decides which saves are seen (DATA-MODEL §3.6). */
    @Transactional(readOnly = true)
    public boolean isSaved(long ownerId, SourceType type, long sourceId) {
        return items.existsByOwnerIdAndSourceTypeAndSourceId(ownerId, type, sourceId);
    }
}
