package com.runecraft.combattoggle.data;

import com.runecraft.combattoggle.policy.CooldownPolicy;
import com.runecraft.combattoggle.policy.TagPolicy;

/**
 * Pure normalisation and repair for persisted {@link CombatToggleData} fields.
 *
 * <h2>Schema history</h2>
 * <ul>
 *   <li><b>1 (absent)</b> — 1.2.x. Zero represented both "never" and tick 0.</li>
 *   <li><b>2</b> — 2.0.0. Explicit {@code -1} sentinels, plus {@code initialized},
 *       {@code forced_by_tag}, {@code pre_force_combat}, {@code seen_welcome}.</li>
 *   <li><b>3</b> — 2.1.0. Adds offline freeze remainders ({@code tag_remaining_ticks},
 *       {@code toggle_cd_remaining_ticks}, {@code pvp_cd_remaining_ticks}),
 *       {@code respawn_protection_until}, {@code client_notice_sent},
 *       {@code arena_grace_until}, {@code arena_grace_debounce_until}, and
 *       {@code tagged_in_arena_only}. All v2 saves migrate losslessly.</li>
 * </ul>
 */
public final class StateMigration {

    /** Schema version written by this build. */
    public static final int CURRENT_SCHEMA = 3;

    /** Previous 2.0.0 schema version (already uses explicit -1 sentinels). */
    public static final int SCHEMA_2_0_0 = 2;

    /** Schema assumed when the stored compound predates the version field. */
    public static final int LEGACY_SCHEMA = 1;

    /** Longest tag deadline treated as plausible, measured from now (3600s). */
    public static final long MAX_PLAUSIBLE_TAG_TICKS = 3600L * 20L;

    /** Longest respawn/entry grace window treated as plausible (600s). */
    public static final long MAX_PLAUSIBLE_GRACE_TICKS = 600L * 20L;

    private StateMigration() {}

    /** Normalises a stored {@code lastToggleTick} / {@code lastPvpTick} to the current schema. */
    public static long migrateActivityTick(long raw, int fromSchema) {
        if (fromSchema < SCHEMA_2_0_0) {
            if (raw <= 0L) return CooldownPolicy.NO_ACTIVITY_TICK;
            return raw;
        }
        return raw < 0L ? CooldownPolicy.NO_ACTIVITY_TICK : raw;
    }

    /** Normalises a stored combat-tag deadline to the current schema. */
    public static long migrateTagDeadline(long raw, int fromSchema) {
        if (fromSchema < SCHEMA_2_0_0) {
            if (raw <= 0L) return TagPolicy.NO_TAG_TICK;
            return raw;
        }
        return raw < 0L ? TagPolicy.NO_TAG_TICK : raw;
    }

    /** Repairs an activity tick that sits ahead of the current game time. */
    public static long sanitizeActivityTick(long stored, long nowTick) {
        if (CooldownPolicy.isUnset(stored)) return stored;
        if (stored < 0L) return CooldownPolicy.NO_ACTIVITY_TICK;
        return stored > nowTick ? nowTick : stored;
    }

    /** Repairs a tag deadline that is negative or implausibly far in the future. */
    public static long sanitizeTagDeadline(long stored, long nowTick) {
        if (stored == TagPolicy.NO_TAG_TICK) return stored;
        if (stored < 0L) return TagPolicy.NO_TAG_TICK;
        long ceiling = nowTick + MAX_PLAUSIBLE_TAG_TICKS;
        return stored > ceiling ? ceiling : stored;
    }

    /** Repairs a non-negative duration remainder (e.g. frozen offline tag/cooldown). */
    public static long sanitizeFrozenDuration(long stored, long maxTicks) {
        if (stored <= 0L) return 0L;
        return Math.min(stored, maxTicks);
    }

    /** Repairs a short grace/protection deadline against current game time. */
    public static long sanitizeGraceDeadline(long stored, long nowTick) {
        if (stored == TagPolicy.NO_TAG_TICK) return stored;
        if (stored < 0L) return TagPolicy.NO_TAG_TICK;
        long ceiling = nowTick + MAX_PLAUSIBLE_GRACE_TICKS;
        return stored > ceiling ? ceiling : stored;
    }

    public static boolean activityTickNeedsRepair(long stored, long nowTick) {
        return sanitizeActivityTick(stored, nowTick) != stored;
    }

    public static boolean tagDeadlineNeedsRepair(long stored, long nowTick) {
        return sanitizeTagDeadline(stored, nowTick) != stored;
    }
}
