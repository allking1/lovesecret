package com.project.lovesecret.secret.service;

import com.project.lovesecret.breakup.api.ArchiveCopy;
import com.project.lovesecret.breakup.api.ArchiveItemState;
import com.project.lovesecret.breakup.api.ArchiveItemType;
import com.project.lovesecret.breakup.api.ArchiveOrigin;
import com.project.lovesecret.secret.repository.SecretRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * What Secrets give to the ENDED scenario (BR-BR-4/5): the author's Secrets in every state, then deletion.
 * Runs inside the ENDED transaction ({@code MANDATORY}), which holds the couple row's exclusive lock: nothing of the
 * couple changes meanwhile (DATA-MODEL §6).
 */
@Service
public class SecretEndedCoupleService {

    private final SecretRepository secrets;

    public SecretEndedCoupleService(SecretRepository secrets) {
        this.secrets = secrets;
    }

    /** BR-BR-4: every Secret {@code authorId} wrote and did not delete (BR-SC-12), with its status. */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<ArchiveCopy> archiveCopies(long coupleId, long authorId) {
        return secrets.findArchiveRows(coupleId, authorId).stream()
                .map(row -> new ArchiveCopy(
                        ArchiveItemType.SECRET,
                        ArchiveOrigin.OWN,
                        authorId,
                        row.getTitle(),
                        row.getContent(),
                        ArchiveItemState.valueOf(row.getStatus().name()),
                        row.getCreatedAt()))
                .toList();
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void deleteCoupleData(long coupleId) {
        secrets.deleteByCoupleId(coupleId);
    }
}
