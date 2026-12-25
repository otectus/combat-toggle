package com.runecraft.combattoggle.api;

/**
 * Top-level outcome of a server-side Combat Toggle PvP evaluation.
 */
public enum CombatVerdict {
    /** Combat Toggle authorizes this player-to-player interaction. */
    ALLOW,
    /** Combat Toggle denies this interaction for the reported {@link DenialReason}. */
    DENY,
    /**
     * Not governed by Combat Toggle (e.g. PvE, unattributed environmental damage, FakePlayer,
     * self-damage, or a disabled dimension). Vanilla and upstream mods decide normally.
     */
    DEFER_TO_VANILLA;

    public boolean isAllowed() {
        return this == ALLOW;
    }

    public boolean isDenied() {
        return this == DENY;
    }
}
