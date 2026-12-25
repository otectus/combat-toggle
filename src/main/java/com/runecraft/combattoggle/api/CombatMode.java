package com.runecraft.combattoggle.api;

/**
 * A player's Combat Toggle mode.
 *
 * <p>Internally the mode is stored as a single boolean ({@code enabled == COMBAT}); this enum is the
 * public-facing spelling of that boolean so API consumers don't have to remember which way it points.
 */
public enum CombatMode {
    /** PvP participant. */
    COMBAT,
    /** PvP is blocked for this player, subject to the server's {@code requireBothCombatEnabled} rule. */
    PEACE;

    public boolean isCombat() {
        return this == COMBAT;
    }

    public CombatMode opposite() {
        return this == COMBAT ? PEACE : COMBAT;
    }

    public static CombatMode of(boolean combatEnabled) {
        return combatEnabled ? COMBAT : PEACE;
    }
}
