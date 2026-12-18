package com.project.lovesecret.saved.service;

import com.project.lovesecret.auth.api.UserApi;
import com.project.lovesecret.common.config.LimitsProperties;
import com.project.lovesecret.common.error.BusinessException;
import com.project.lovesecret.common.error.ErrorCode;
import com.project.lovesecret.common.time.DatabaseTime;
import com.project.lovesecret.common.web.Cursor;
import com.project.lovesecret.common.web.PageResponse;
import com.project.lovesecret.pairing.api.CoupleApi;
import com.project.lovesecret.pairing.api.CoupleView;
import com.project.lovesecret.saved.api.SavableCopy;
import com.project.lovesecret.saved.api.SavableSource;
import com.project.lovesecret.saved.api.SourceType;
import com.project.lovesecret.saved.dto.SavedItemResponse;
import com.project.lovesecret.saved.entity.SavedItem;
import com.project.lovesecret.saved.repository.SavedItemRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Saving and unsaving (SPEC 5.9). Saving locks in a fixed order, the couple row (shared), then the original
 * (shared, by its module), then inserts the copy. A save therefore queues with the author's edit,
 * withdrawal or deletion of the original, so the copy always matches it (SPEC §7.2), and with the
 * {@code PAUSED → ENDED} (SPEC §7.2).
 */
@Service
public class SavedItemService {

    private final CoupleApi couples;
    private final UserApi users;
    private final SavedItemRepository items;
    private final Map<SourceType, SavableSource> sources;
    private final LimitsProperties limits;
    private final Clock clock;

    public SavedItemService(
            CoupleApi couples,
            UserApi users,
            SavedItemRepository items,
            List<SavableSource> sources,
            LimitsProperties limits,
            Clock clock) {
        this.couples = couples;
        this.users = users;
        this.items = items;
        this.sources = bySourceType(sources);
        this.limits = limits;
        this.clock = clock;
    }

    /**
     * BR-SV-1, BR-SV-2, BR-DI-4: copies the partner's original. A second save of the same original fails on
     * {@code uk_saved_item_owner_source}, which the saved module maps to {@code 409 ALREADY_SAVED}; this also
     * covers two saves at the same moment.
     */
    @Transactional
    public SavedItemResponse save(long me, SourceType type, long sourceId) {
        Instant now = DatabaseTime.now(clock);
        CoupleView couple = couples.lockForSaving(me, now); // BR-BR-2: allowed while PAUSED
        SavableCopy copy = source(type).lockForCopy(couple.coupleId(), me, sourceId, now);
        SavedItem item = items.save(SavedItem.copyOf(me, couple.coupleId(), type, sourceId, copy, now));
        return view(item, authorNames(List.of(item)), true);
    }

    /** BR-SV-2, BR-SV-3: removes the caller's copy for good, whether or not the original still exists. */
    @Transactional
    public void unsave(long me, long savedItemId) {
        Instant now = DatabaseTime.now(clock);
        CoupleView couple = couples.lockForSaving(me, now); // BR-BR-2: allowed while PAUSED
        if (items.deleteOwn(savedItemId, me, couple.coupleId()) == 0) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
    }

    /** The caller's saved items, most recently saved first, cursor-paged. */
    @Transactional(readOnly = true)
    public PageResponse<SavedItemResponse> list(long me, String cursor) {
        Instant now = DatabaseTime.now(clock);
        CoupleView couple = couples.read(me, now);
        Cursor.Position after = Cursor.decode(cursor);
        Instant afterSavedAt = after == null ? null : after.createdAt();
        long afterId = after == null ? 0 : after.id();
        List<SavedItem> rows = items.findPage(
                me, couple.coupleId(), afterSavedAt, afterId, Limit.of(limits.pageSize() + 1)); // +1: more pages?
        List<SavedItem> page = rows.subList(0, Math.min(rows.size(), limits.pageSize()));
        Map<Long, String> names = authorNames(page);
        Map<SourceType, Set<Long>> existing = existingSources(couple.coupleId(), page);
        List<SavedItemResponse> views = page.stream()
                .map(item ->
                        view(item, names, existing.get(item.getSourceType()).contains(item.getSourceId())))
                .toList();
        if (rows.size() <= limits.pageSize()) {
            return PageResponse.last(views);
        }
        SavedItem last = page.getLast();
        return PageResponse.withNext(views, Cursor.encode(last.getSavedAt(), last.getId()));
    }

    /** One of the caller's saved items (the {@code Location} of a save). */
    @Transactional(readOnly = true)
    public SavedItemResponse get(long me, long savedItemId) {
        Instant now = DatabaseTime.now(clock);
        CoupleView couple = couples.read(me, now);
        SavedItem item = items.findByIdAndOwnerIdAndCoupleId(savedItemId, me, couple.coupleId())
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        Map<SourceType, Set<Long>> existing = existingSources(couple.coupleId(), List.of(item));
        return view(
                item,
                authorNames(List.of(item)),
                existing.get(item.getSourceType()).contains(item.getSourceId()));
    }

    /** A type without a source bean has nothing that can be saved: 404 (every type has one since slice 8). */
    private SavableSource source(SourceType type) {
        SavableSource source = sources.get(type);
        if (source == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
        return source;
    }

    /** BR-SV-3: per source type, which originals of these items still exist. */
    private Map<SourceType, Set<Long>> existingSources(long coupleId, List<SavedItem> page) {
        Map<SourceType, Set<Long>> existing = new EnumMap<>(SourceType.class);
        for (SourceType type : SourceType.values()) {
            List<Long> ids = page.stream()
                    .filter(item -> item.getSourceType() == type)
                    .map(SavedItem::getSourceId)
                    .toList();
            SavableSource source = sources.get(type);
            existing.put(type, ids.isEmpty() || source == null ? Set.of() : source.existing(coupleId, ids));
        }
        return existing;
    }

    /** BR-SV-1: the author is shown with their current display name. */
    private Map<Long, String> authorNames(List<SavedItem> page) {
        return users.displayNames(
                page.stream().map(SavedItem::getAuthorId).distinct().toList());
    }

    private static SavedItemResponse view(SavedItem item, Map<Long, String> names, boolean sourceExists) {
        return new SavedItemResponse(
                item.getId(),
                item.getSourceType(),
                item.getSourceId(),
                names.get(item.getAuthorId()),
                item.getTitle(),
                item.getContent(),
                item.getWrittenAt(),
                item.getSavedAt(),
                sourceExists);
    }

    private static Map<SourceType, SavableSource> bySourceType(List<SavableSource> sources) {
        Map<SourceType, SavableSource> byType = new HashMap<>();
        for (SavableSource source : sources) {
            if (byType.putIfAbsent(source.type(), source) != null) {
                throw new IllegalStateException("Two SavableSource beans for " + source.type());
            }
        }
        return Map.copyOf(byType);
    }
}
