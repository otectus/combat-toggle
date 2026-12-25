package com.runecraft.combattoggle.server.region;

import com.runecraft.combattoggle.api.RegionPolicy;

/**
 * What a {@link CombatRegion} does to the PvP rules inside it.
 *
 * <p>Preserves all 2.0.0 enum constants ({@link #FORCE_PEACE}, {@link #FORCE_COMBAT}, {@link #NORMAL})
 * and adds {@link #OPTIONAL_CONSENT} for 2.1.0, bridging seamlessly to {@link RegionPolicy}.
 */
public enum RegionRule {
    /** Everyone inside is treated as Peace, in both directions, and nobody gets combat-tagged here. */
    FORCE_PEACE,
    /** Everyone inside is treated as Combat for eligible same-arena participants. */
    FORCE_COMBAT,
    /** Normal consent rules; can carve out lower-priority regions. */
    NORMAL,
    /** Marked arena zone where fighting still requires explicit opt-in consent. */
    OPTIONAL_CONSENT;

    public RegionPolicy toPolicy() {
        return switch (this) {
            case FORCE_PEACE -> RegionPolicy.FORCE_PEACE;
            case FORCE_COMBAT -> RegionPolicy.FORCE_COMBAT;
            case OPTIONAL_CONSENT -> RegionPolicy.OPTIONAL_CONSENT;
            case NORMAL -> RegionPolicy.NORMAL;
        };
    }

    public static RegionRule fromPolicy(RegionPolicy policy) {
        if (policy == null) return NORMAL;
        return switch (policy) {
            case FORCE_PEACE -> FORCE_PEACE;
            case FORCE_COMBAT -> FORCE_COMBAT;
            case OPTIONAL_CONSENT -> OPTIONAL_CONSENT;
            case NORMAL -> NORMAL;
        };
    }

    public static RegionRule byName(String name) {
        if (name == null) return NORMAL;
        String clean = name.trim();
        for (RegionRule r : values()) {
            if (r.name().equalsIgnoreCase(clean)) return r;
        }
        RegionPolicy parsed = RegionPolicy.parse(clean);
        return parsed != null ? fromPolicy(parsed) : NORMAL;
    }
}
