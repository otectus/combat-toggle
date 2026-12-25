package com.runecraft.combattoggle.api;

/**
 * Server policy controlling who may toggle their own PvP mode.
 */
public enum ToggleAccessPolicy {
    /** Default: players may toggle freely unless explicitly denied via {@code combattoggle.toggle}. */
    SELF_SERVICE,
    /**
     * Players may toggle only if explicitly granted {@code combattoggle.toggle} (or {@code combattoggle.self_set}
     * for explicit set commands), with configurable vanilla OP-level fallback when no permissions mod is present.
     */
    PERMISSION_GATED,
    /**
     * Self-service toggling is disabled server-wide across commands, keybind, and non-admin API.
     * Only administrators with {@code combattoggle.admin.set} may change player modes.
     */
    ADMIN_ONLY
}
