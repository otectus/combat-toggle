package com.runecraft.combattoggle.api;

import java.util.Locale;

/**
 * Effective PvP overlay for an admin-managed group when {@link GroupModePolicy#GROUP_CONTROLLED} is enabled.
 */
public enum GroupPolicyMode {
    /** Defer to each member's personal preference (default). */
    INDIVIDUAL,
    /** Group policy sets members' effective mode to Peace (personal preference preserved). */
    PEACE,
    /** Group policy sets members' effective mode to Combat (personal preference preserved). */
    COMBAT;

    public static GroupPolicyMode parse(String raw) {
        if (raw == null || raw.isBlank()) return null;
        return switch (raw.trim().toUpperCase(Locale.ROOT)) {
            case "INDIVIDUAL", "DEFAULT", "NONE" -> INDIVIDUAL;
            case "PEACE" -> PEACE;
            case "COMBAT" -> COMBAT;
            default -> null;
        };
    }
}
