package com.project.lovesecret.breakup.api;

import java.util.List;

/**
 * Implemented by every module that keeps data of a couple (diary, Secrets, saved items, stars, Status, events), so
 * the ENDED scenario (DATA-MODEL §6) copies and deletes it without knowing its tables. The dependency points from
 * that module to {@code breakup.api}, never back: {@code breakup} finds the implementations as beans (dependency
 * inversion, like {@code saved.api.SavableSource}). A test checks that no table with a {@code couple_id} keeps rows
 * of an ended couple, so a module that forgets this interface is caught.
 *
 * <p>Both methods run inside the ENDED transaction ({@code MANDATORY}, {@code READ_COMMITTED}), which already holds
 * the couple row's exclusive lock: no write or save of the couple can run meanwhile, and each read sees every
 * change committed before (SPEC §7.2 "Lưu đúng lúc PAUSED → ENDED"). They must not clear the persistence context
 * (persistence.md), and read with projections, not entities.
 */
public interface EndedCoupleData {

    /**
     * What goes into {@code ownerId}'s archive from this module (BR-BR-4); data that is only deleted contributes
     * nothing. Called for both members before any {@link #deleteCoupleData}.
     */
    default List<ArchiveCopy> archiveCopies(long coupleId, long ownerId) {
        return List.of();
    }

    /** Deletes every row of the couple in this module (BR-BR-5). */
    void deleteCoupleData(long coupleId);
}
