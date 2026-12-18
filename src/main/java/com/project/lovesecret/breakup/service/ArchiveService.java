package com.project.lovesecret.breakup.service;

import com.project.lovesecret.auth.api.UserApi;
import com.project.lovesecret.breakup.api.ArchiveItemType;
import com.project.lovesecret.breakup.api.ArchiveOrigin;
import com.project.lovesecret.breakup.dto.ArchiveItemResponse;
import com.project.lovesecret.breakup.dto.ArchiveResponse;
import com.project.lovesecret.breakup.dto.ArchiveSummaryResponse;
import com.project.lovesecret.breakup.dto.PartnerResponse;
import com.project.lovesecret.breakup.entity.Archive;
import com.project.lovesecret.breakup.entity.ArchiveItem;
import com.project.lovesecret.breakup.repository.ArchiveItemRepository;
import com.project.lovesecret.breakup.repository.ArchiveRepository;
import com.project.lovesecret.common.config.LimitsProperties;
import com.project.lovesecret.common.error.BusinessException;
import com.project.lovesecret.common.error.ErrorCode;
import com.project.lovesecret.common.web.Cursor;
import com.project.lovesecret.common.web.PageResponse;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Reading archives (SPEC 5.7 BR-BR-4, BR-BR-7): read-only, with or without a couple, only one's own (someone else's
 * archive is a 404, §7.1).
 */
@Service
public class ArchiveService {

    private static final Logger log = LoggerFactory.getLogger(ArchiveService.class);

    private final ArchiveRepository archives;
    private final ArchiveItemRepository items;
    private final CoupleEndingService ending;
    private final UserApi users;
    private final LimitsProperties limits;
    private final TransactionTemplate readOnly;
    private final Clock clock;

    public ArchiveService(
            ArchiveRepository archives,
            ArchiveItemRepository items,
            CoupleEndingService ending,
            UserApi users,
            LimitsProperties limits,
            PlatformTransactionManager transactionManager,
            Clock clock) {
        this.archives = archives;
        this.items = items;
        this.ending = ending;
        this.users = users;
        this.limits = limits;
        this.readOnly = new TransactionTemplate(transactionManager);
        this.readOnly.setReadOnly(true);
        this.clock = clock;
    }

    /**
     * The caller's archives, most recently ended first. A couple whose PAUSED time ran out is recorded as ENDED
     * first (outside any transaction, DATA-MODEL §3.1), so its archive is already in the list.
     */
    public PageResponse<ArchiveSummaryResponse> list(long me, String cursor) {
        try {
            ending.endIfOverdue(me);
        } catch (TransientDataAccessException lockProblem) {
            // Only delays the recording (the job retries); the list shows the archives that exist.
            log.warn("Could not record ENDED for the couple of user {} now: {}", me, lockProblem.toString());
        }
        return readOnly.execute(status -> listPage(me, cursor));
    }

    private PageResponse<ArchiveSummaryResponse> listPage(long me, String cursor) {
        Cursor.Position after = Cursor.decode(cursor);
        Instant afterEndedAt = after == null ? null : after.createdAt();
        long afterId = after == null ? 0 : after.id();
        List<Archive> rows = archives.findPage(me, afterEndedAt, afterId, Limit.of(limits.pageSize() + 1));
        List<Archive> page = rows.subList(0, Math.min(rows.size(), limits.pageSize()));
        Map<Long, String> names = names(page.stream().map(Archive::getPartnerId).toList());
        List<ArchiveSummaryResponse> views = page.stream()
                .map(a -> new ArchiveSummaryResponse(
                        a.getId(),
                        new PartnerResponse(names.get(a.getPartnerId())),
                        day(a.getStartedAt()),
                        day(a.getEndedAt())))
                .toList();
        if (rows.size() <= limits.pageSize()) {
            return PageResponse.last(views);
        }
        Archive last = page.getLast();
        return PageResponse.withNext(views, Cursor.encode(last.getEndedAt(), last.getId()));
    }

    @Transactional(readOnly = true)
    public ArchiveResponse get(long me, long archiveId) {
        Archive archive = owned(me, archiveId);
        String partnerName = names(List.of(archive.getPartnerId())).get(archive.getPartnerId());
        return new ArchiveResponse(
                archive.getId(),
                new PartnerResponse(partnerName),
                day(archive.getStartedAt()),
                day(archive.getEndedAt()),
                items.countByArchiveIdAndItemType(archiveId, ArchiveItemType.DIARY_ENTRY),
                items.countByArchiveIdAndItemType(archiveId, ArchiveItemType.SECRET));
    }

    /** One tab ("Nhật ký" or "Bí mật"), oldest written first (decision of 18/12/2026). */
    @Transactional(readOnly = true)
    public PageResponse<ArchiveItemResponse> items(long me, long archiveId, ArchiveItemType type, String cursor) {
        owned(me, archiveId);
        Cursor.Position after = Cursor.decode(cursor);
        Instant afterWrittenAt = after == null ? null : after.createdAt();
        long afterId = after == null ? 0 : after.id();
        List<ArchiveItem> rows =
                items.findPage(archiveId, type, afterWrittenAt, afterId, Limit.of(limits.pageSize() + 1));
        List<ArchiveItem> page = rows.subList(0, Math.min(rows.size(), limits.pageSize()));
        Map<Long, String> names =
                names(page.stream().map(ArchiveItem::getAuthorId).distinct().toList());
        List<ArchiveItemResponse> views = page.stream()
                .map(i -> new ArchiveItemResponse(
                        i.getId(),
                        i.getOrigin(),
                        i.getOrigin() == ArchiveOrigin.OWN,
                        names.get(i.getAuthorId()),
                        i.getTitle(),
                        i.getContent(),
                        i.getState(),
                        i.getWrittenAt()))
                .toList();
        if (rows.size() <= limits.pageSize()) {
            return PageResponse.last(views);
        }
        ArchiveItem last = page.getLast();
        return PageResponse.withNext(views, Cursor.encode(last.getWrittenAt(), last.getId()));
    }

    /** §7.1: another person's archive is answered exactly like a missing one. */
    private Archive owned(long me, long archiveId) {
        return archives.findByIdAndOwnerId(archiveId, me).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    }

    private Map<Long, String> names(List<Long> userIds) {
        return userIds.isEmpty() ? Map.of() : users.displayNames(userIds);
    }

    private LocalDate day(Instant instant) {
        return LocalDate.ofInstant(instant, clock.getZone());
    }
}
