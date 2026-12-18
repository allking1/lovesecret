package com.project.lovesecret.diary.service;

import com.project.lovesecret.breakup.api.ArchiveCopy;
import com.project.lovesecret.breakup.api.ArchiveItemState;
import com.project.lovesecret.breakup.api.ArchiveItemType;
import com.project.lovesecret.breakup.api.ArchiveOrigin;
import com.project.lovesecret.diary.repository.DiaryEntryRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * What the diary gives to the ENDED scenario (BR-BR-4/5): the author's pages in every state, then deletion.
 * Runs inside the ENDED transaction ({@code MANDATORY}), which holds the couple row's exclusive lock: nothing of the
 * couple changes meanwhile (DATA-MODEL §6).
 */
@Service
public class DiaryEndedCoupleService {

    private final DiaryEntryRepository entries;

    public DiaryEndedCoupleService(DiaryEntryRepository entries) {
        this.entries = entries;
    }

    /**
     * BR-BR-4: every page {@code authorId} wrote and did not withdraw, DRAFT included. A page with a publish time is
     * kept as PUBLISHED: after the PAUSED days its 5 minutes are long over.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<ArchiveCopy> archiveCopies(long coupleId, long authorId) {
        return entries.findArchiveRows(coupleId, authorId).stream()
                .map(row -> new ArchiveCopy(
                        ArchiveItemType.DIARY_ENTRY,
                        ArchiveOrigin.OWN,
                        authorId,
                        null,
                        row.getContent(),
                        row.getPublishAt() == null ? ArchiveItemState.DRAFT : ArchiveItemState.PUBLISHED,
                        row.getWrittenAt()))
                .toList();
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void deleteCoupleData(long coupleId) {
        entries.deleteByCoupleId(coupleId);
    }
}
