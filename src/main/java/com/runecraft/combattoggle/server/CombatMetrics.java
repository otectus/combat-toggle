package com.runecraft.combattoggle.server;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Lightweight counters for the decisions Combat Toggle makes, surfaced through
 * {@code /combattoggle debug} and the public API.
 *
 * <p>Exists so operators can answer "is the mod doing anything?" and "is something hammering it?"
 * without turning on per-hit logging, which on a busy server costs more than the enforcement does.
 *
 * <p>Counters are plain longs: every increment happens on the server thread. They are reset when
 * the server starts, so they describe the current uptime rather than all history.
 */
public final class CombatMetrics {

    private static long pvpAllowed;
    private static long pvpBlockedByMode;
    private static long pvpBlockedByDamageType;
    private static long unattributedDelayedDamage;
    private static long offlineOwnerDamage;
    private static long tagsApplied;
    private static long tagsExtended;
    private static long tagsExpired;
    private static long modeChanges;
    private static long modeChangesCancelled;
    private static long toggleRequestsDropped;
    private static long petTargetsBlocked;

    private CombatMetrics() {}

    public static void pvpAllowed() { pvpAllowed++; }
    public static void pvpBlockedByMode() { pvpBlockedByMode++; }
    public static void pvpBlockedByDamageType() { pvpBlockedByDamageType++; }

    /** Player-shaped damage that could not be attributed to any player at all. */
    public static void unattributedDelayedDamage() { unattributedDelayedDamage++; }

    /** Damage attributed to a player who had already disconnected, resolved from a snapshot. */
    public static void offlineOwnerDamage() { offlineOwnerDamage++; }

    public static void tagApplied() { tagsApplied++; }
    public static void tagExtended() { tagsExtended++; }
    public static void tagExpired() { tagsExpired++; }
    public static void modeChanged() { modeChanges++; }
    public static void modeChangeCancelled() { modeChangesCancelled++; }
    public static void toggleRequestDropped() { toggleRequestsDropped++; }
    public static void petTargetBlocked() { petTargetsBlocked++; }

    /** Ordered snapshot of every counter, for display. */
    public static Map<String, Long> snapshot() {
        Map<String, Long> out = new LinkedHashMap<>();
        out.put("pvp_allowed", pvpAllowed);
        out.put("pvp_blocked_by_mode", pvpBlockedByMode);
        out.put("pvp_blocked_by_damage_type", pvpBlockedByDamageType);
        out.put("unattributed_delayed_damage", unattributedDelayedDamage);
        out.put("offline_owner_damage", offlineOwnerDamage);
        out.put("tags_applied", tagsApplied);
        out.put("tags_extended", tagsExtended);
        out.put("tags_expired", tagsExpired);
        out.put("mode_changes", modeChanges);
        out.put("mode_changes_cancelled", modeChangesCancelled);
        out.put("toggle_requests_dropped", toggleRequestsDropped);
        out.put("pet_targets_blocked", petTargetsBlocked);
        return out;
    }

    /** Zeroes every counter. Called on server start. */
    public static void reset() {
        pvpAllowed = 0;
        pvpBlockedByMode = 0;
        pvpBlockedByDamageType = 0;
        unattributedDelayedDamage = 0;
        offlineOwnerDamage = 0;
        tagsApplied = 0;
        tagsExtended = 0;
        tagsExpired = 0;
        modeChanges = 0;
        modeChangesCancelled = 0;
        toggleRequestsDropped = 0;
        petTargetsBlocked = 0;
    }
}
