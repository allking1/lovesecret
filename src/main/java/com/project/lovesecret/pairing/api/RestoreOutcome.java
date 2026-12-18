package com.project.lovesecret.pairing.api;

/**
 * What a restore found (BR-BR-3). Pairing only reports the facts of the couple row; {@code breakup} turns the
 * refusals into errors, since it owns their wording (the message names {@code breakup.pause-duration}).
 */
public sealed interface RestoreOutcome {

    /** PAUSED → ACTIVE: the partner is told. */
    record Restored(CoupleSnapshot couple) implements RestoreOutcome {}

    /** ACTIVE already (restored in another tab): nothing changed, nobody to tell. */
    record AlreadyActive(CoupleSnapshot couple) implements RestoreOutcome {}

    /** PAUSED by the partner: only they may restore. */
    record NotInitiator() implements RestoreOutcome {}

    /** PAUSED by the caller, but the window is over (the job may not have recorded ENDED yet). */
    record WindowClosed() implements RestoreOutcome {}
}
