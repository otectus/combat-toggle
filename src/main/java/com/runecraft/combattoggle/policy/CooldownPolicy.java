package com.runecraft.combattoggle.policy;

/**
 * Pure cooldown arithmetic. No Minecraft types, no static config reads, no clock access — every
 * input arrives as a parameter so the whole table of cases is unit-testable.
 */
public final class CooldownPolicy {

    /**
     * Sentinel meaning "this activity has never happened for this player".
     *
     * <p>Before 2.0.0 the activity ticks defaulted to {@code 0}, which is indistinguishable from
     * "the activity happened at world tick 0". On a fresh world that gave every new player a full
     * phantom cooldown for the first {@code cooldownSeconds}, and {@code /resetcooldown} wrote the
     * same zero back, so it could not clear it either. An explicit sentinel makes "no activity" a
     * representable state instead of a coincidence.
     */
    public static final long NO_ACTIVITY_TICK = -1L;

    private CooldownPolicy() {}

    /** True if {@code tick} carries no recorded activity. */
    public static boolean isUnset(long tick) {
        return tick == NO_ACTIVITY_TICK;
    }

    /**
     * Resolves both cooldown remainders at {@code nowTick}.
     *
     * <p>A source contributes only when its trigger is enabled <em>and</em> it holds a real
     * timestamp. Timestamps in the future — possible after a world rollback restores playerdata
     * that is newer than the level's game time — are treated as zero elapsed rather than as an
     * arbitrarily long lockout, so the remainder is always bounded by the configured duration.
     */
    public static CooldownState resolve(long nowTick, long lastToggleTick, long lastPvpTick, PolicySettings settings) {
        long durationTicks = settings.cooldownTicks();
        if (durationTicks <= 0L) return CooldownState.NONE;

        long toggleRemaining = settings.cooldownTriggersOnToggle()
                ? remaining(nowTick, lastToggleTick, durationTicks) : 0L;
        long pvpRemaining = settings.cooldownTriggersOnPvp()
                ? remaining(nowTick, lastPvpTick, durationTicks) : 0L;

        return new CooldownState(toggleRemaining, pvpRemaining);
    }

    /** Remaining ticks for one source, or 0 if it has no recorded activity or has fully elapsed. */
    public static long remaining(long nowTick, long activityTick, long durationTicks) {
        if (isUnset(activityTick)) return 0L;
        long elapsed = Math.max(0L, nowTick - activityTick);
        return Math.max(0L, durationTicks - elapsed);
    }

    /**
     * True if {@code activityTick} is ahead of the current game time, which can only happen when
     * playerdata and level data disagree (rollback, restored backup, edited NBT). Callers log this
     * once so an operator can tell the difference between a config effect and corrupt data.
     */
    public static boolean isFutureTick(long activityTick, long nowTick) {
        return !isUnset(activityTick) && activityTick > nowTick;
    }
}
