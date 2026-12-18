package com.project.lovesecret.saved.service;

import com.project.lovesecret.breakup.api.ArchiveCopy;
import com.project.lovesecret.breakup.api.ArchiveItemState;
import com.project.lovesecret.breakup.api.ArchiveItemType;
import com.project.lovesecret.breakup.api.ArchiveOrigin;
import com.project.lovesecret.saved.api.SourceType;
import com.project.lovesecret.saved.repository.SavedItemRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * What saved items give to the ENDED scenario (BR-BR-4/5): the copies each person saved, then deletion.
 * Runs inside the ENDED transaction ({@code MANDATORY}), which holds the couple row's exclusive lock: nothing of the
 * couple changes meanwhile (DATA-MODEL §6).
 */
@Service
public class SavedEndedCoupleService {

    private final SavedItemRepository saved;

    public SavedEndedCoupleService(SavedItemRepository saved) {
        this.saved = saved;
    }

    /**
     * BR-BR-4: the partner's writing {@code ownerId} saved, as saved (a copy already, BR-SV-1), even when the
     * original was deleted since. Only PUBLISHED pages and OPENED Secrets can be saved.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<ArchiveCopy> archiveCopies(long coupleId, long ownerId) {
        return saved.findArchiveRows(coupleId, ownerId).stream()
                .map(row -> {
                    boolean secret = row.getSourceType() == SourceType.SECRET;
                    return new ArchiveCopy(
                            secret ? ArchiveItemType.SECRET : ArchiveItemType.DIARY_ENTRY,
                            ArchiveOrigin.SAVED,
                            row.getAuthorId(),
                            row.getTitle(),
                            row.getContent(),
                            secret ? ArchiveItemState.OPENED : ArchiveItemState.PUBLISHED,
                            row.getWrittenAt());
                })
                .toList();
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void deleteCoupleData(long coupleId) {
        saved.deleteByCoupleId(coupleId);
    }
}
