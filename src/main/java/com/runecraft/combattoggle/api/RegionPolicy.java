package com.runecraft.combattoggle.api;

import java.util.Locale;

/**
 * Policy applied inside a named PvP region or arena.
 */
public enum RegionPolicy {
    /**
     * Normal world rules, with no forced preference. Can carve out a lower-priority safe zone
     * when given a higher priority.
     */
    NORMAL,
    /**
     * Hard safe zone: no attributable PvP inside or across the boundary in either direction,
     * and nobody is combat-tagged here.
     */
    FORCE_PEACE,
    /**
     * Configured PvP arena: temporarily supersedes personal Peace preference for eligible
     * participants inside the same arena, without modifying saved preference or enabling PvP outside.
     */
    FORCE_COMBAT,
    /**
     * Named optional-consent arena/training zone: entering marks the zone and applies optional
     * group admission, but fighting still requires normal mutual consent.
     */
    OPTIONAL_CONSENT;

    public boolean isHardSafe() {
        return this == FORCE_PEACE;
    }

    public boolean isArena() {
        return this == FORCE_COMBAT || this == OPTIONAL_CONSENT;
    }

    /**
     * Deterministic tie-breaker rank when two overlapping regions share identical numeric priority.
     * Higher rank wins: safety strictly beats permissiveness.
     */
    public int safetyTieRank() {
        return switch (this) {
            case FORCE_PEACE -> 4;
            case OPTIONAL_CONSENT -> 3;
            case NORMAL -> 2;
            case FORCE_COMBAT -> 1;
        };
    }

    /** Parses a policy token (accepts aliases like {@code peace}, {@code combat}, {@code optional}). */
    public static RegionPolicy parse(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String norm = raw.trim().toUpperCase(Locale.ROOT);
        return switch (norm) {
            case "PEACE", "SAFE", "FORCE_PEACE" -> FORCE_PEACE;
            case "COMBAT", "ARENA", "FORCE_COMBAT" -> FORCE_COMBAT;
            case "OPTIONAL", "CONSENT", "OPTIONAL_CONSENT" -> OPTIONAL_CONSENT;
            case "NORMAL" -> NORMAL;
            default -> null;
        };
    }
}
