package com.project.lovesecret.pairing.api;

import java.time.Instant;

/**
 * The only way other modules learn "which couple is the caller in, and may they do this" (SPEC 5,
 * CLAUDE.md "Nguyên tắc mở rộng").
 */
public interface CoupleApi {

    /**
     * For reading couple data: ACTIVE and PAUSED couples may read.
     *
     * @throws com.project.lovesecret.common.error.BusinessException {@code NOT_IN_COUPLE}
     */
    CoupleView read(long userId, Instant now);

    /**
     * For writing couple data: share-locks the couple row until the caller's transaction ends, then
     * requires ACTIVE (BR-BR-2). A breakup waits for writes holding the lock, and a write waiting on a
     * breakup sees PAUSED (SPEC §7.2). Must run inside the caller's transaction, before its writes.
     *
     * @throws com.project.lovesecret.common.error.BusinessException {@code NOT_IN_COUPLE};
     *     {@code COUPLE_PAUSED}
     * @throws org.springframework.transaction.IllegalTransactionStateException outside a transaction
     */
    CoupleView lockForWrite(long userId, Instant now);

    /**
     * For saving or unsaving a {@code SavedItem}, the one write allowed while PAUSED (BR-BR-2, BR-SV-2):
     * the same share lock as {@link #lockForWrite}, but ACTIVE and PAUSED are both accepted. Must run
     * inside the caller's transaction, before its writes.
     *
     * @throws com.project.lovesecret.common.error.BusinessException {@code NOT_IN_COUPLE}
     * @throws org.springframework.transaction.IllegalTransactionStateException outside a transaction
     */
    CoupleView lockForSaving(long userId, Instant now);
}
