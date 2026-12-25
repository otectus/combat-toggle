package com.runecraft.combattoggle.api;

/**
 * Authoritative reason why a PvP interaction was denied.
 */
public enum DenialReason {
    /** Not denied (either {@link CombatVerdict#ALLOW} or {@link CombatVerdict#DEFER_TO_VANILLA}). */
    NONE,
    /** The server has vanilla PvP disabled ({@code pvp=false} in {@code server.properties}). */
    VANILLA_PVP_DISABLED,
    /** The damage type is listed in {@code blockedDamageTypes}. */
    BLOCKED_DAMAGE_TYPE,
    /** At least one endpoint (or attack origin) is inside {@code spawnSafeRadius}. */
    SPAWN_SAFE_ZONE,
    /** At least one endpoint (or attack origin) is inside a {@code FORCE_PEACE} region. */
    SAFE_REGION,
    /** One endpoint is inside a {@code FORCE_COMBAT} arena while the other is outside or in a different arena. */
    ARENA_CROSS_BORDER,
    /** A group-restricted arena does not admit one or both participants. */
    ARENA_GROUP_DENIED,
    /** The victim is inside their brief arena entry grace window. */
    ARENA_ENTRY_GRACE,
    /** {@code arenaOnlyWorld} is enabled and the interaction is outside an eligible arena. */
    ARENA_ONLY_WORLD,
    /** Friendly fire is disabled for a shared group or team. */
    FRIENDLY_FIRE_DISABLED,
    /** The victim is inside their post-respawn protection window. */
    RESPAWN_PROTECTION,
    /** The attacker's effective mode is Peace. */
    ATTACKER_PEACE,
    /** The victim's effective mode is Peace and mutual consent is required. */
    VICTIM_PEACE,
    /** Both endpoints have effective mode Peace and mutual consent is required. */
    BOTH_PEACE
}
