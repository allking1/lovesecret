package com.project.lovesecret.saved.api;

import java.util.Collection;
import java.util.Map;

/** What other modules may ask about saved items: whether someone saved their originals. */
public interface SavedApi {

    /**
     * The saved item ids of {@code ownerId} for the given originals, keyed by source id; originals not saved
     * are missing from the map. Lets the timeline show "Lưu" or "Đã lưu" (BR-DI-4).
     */
    Map<Long, Long> savedItemIds(long ownerId, SourceType type, Collection<Long> sourceIds);

    /**
     * Whether {@code ownerId} saved this original. A plain read: a caller that must see a save committed
     * while it waited for a lock runs at READ_COMMITTED (DATA-MODEL §3.6).
     */
    boolean isSaved(long ownerId, SourceType type, long sourceId);
}
