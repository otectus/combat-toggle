package com.runecraft.combattoggle.policy;

import com.runecraft.combattoggle.api.CooldownScope;
import com.runecraft.combattoggle.api.GroupModePolicy;
import com.runecraft.combattoggle.api.ToggleAccessPolicy;

/**
 * Immutable snapshot of every server-config value the pure behavioural policy depends on.
 *
 * <p>Preserves the 11-argument 2.0.0 constructor as a delegating overload so existing tests and
 * callers continue to compile unchanged while 2.1.0 fields default safely.
 */
public record PolicySettings(
        int cooldownSeconds,
        int combatTagSeconds,
        boolean requireBothCombatEnabled,
        boolean forceCombatWhileTagged,
        boolean allowToggleWhileTagged,
        boolean allowAdminBypassCooldown,
        boolean cooldownTriggersOnToggle,
        boolean cooldownTriggersOnPvp,
        CooldownScope cooldownScope,
        boolean restoreModeAfterTag,
        boolean defaultCombatMode,
        // --- 2.1.0 additions
        boolean allowAdminBypassTag,
        boolean tagVictimOnlyIfInCombat,
        boolean cooldownAppliesToVictim,
        int combatTagSecondsAttacker,
        int combatTagSecondsVictim,
        ToggleAccessPolicy toggleAccessPolicy,
        boolean arenaOnlyWorld,
        boolean allowCrossBorderArenaPvp,
        boolean groupFriendlyFireEnabled,
        GroupModePolicy groupModePolicy
) {
    /** 1 second = 20 ticks. */
    public static final long TICKS_PER_SECOND = 20L;

    public PolicySettings {
        if (cooldownScope == null) throw new IllegalArgumentException("cooldownScope must not be null");
        if (toggleAccessPolicy == null) toggleAccessPolicy = ToggleAccessPolicy.SELF_SERVICE;
        if (groupModePolicy == null) groupModePolicy = GroupModePolicy.INDIVIDUAL_OPT_IN;
    }

    /** Backward-compatible 2.0.0 11-argument constructor. */
    public PolicySettings(
            int cooldownSeconds,
            int combatTagSeconds,
            boolean requireBothCombatEnabled,
            boolean forceCombatWhileTagged,
            boolean allowToggleWhileTagged,
            boolean allowAdminBypassCooldown,
            boolean cooldownTriggersOnToggle,
            boolean cooldownTriggersOnPvp,
            CooldownScope cooldownScope,
            boolean restoreModeAfterTag,
            boolean defaultCombatMode) {
        this(
                cooldownSeconds, combatTagSeconds,
                requireBothCombatEnabled, forceCombatWhileTagged, allowToggleWhileTagged,
                allowAdminBypassCooldown, cooldownTriggersOnToggle, cooldownTriggersOnPvp,
                cooldownScope, restoreModeAfterTag, defaultCombatMode,
                true, true, true, -1, -1,
                ToggleAccessPolicy.SELF_SERVICE,
                false, false, true, GroupModePolicy.INDIVIDUAL_OPT_IN);
    }

    public long cooldownTicks() {
        return Math.max(0L, cooldownSeconds) * TICKS_PER_SECOND;
    }

    public long combatTagTicks() {
        return Math.max(0L, combatTagSeconds) * TICKS_PER_SECOND;
    }

    public int tagSecondsFor(boolean isAttacker) {
        int override = isAttacker ? combatTagSecondsAttacker : combatTagSecondsVictim;
        return override < 0 ? Math.max(0, combatTagSeconds) : Math.max(0, override);
    }

    public long tagTicksFor(boolean isAttacker) {
        return tagSecondsFor(isAttacker) * TICKS_PER_SECOND;
    }

    /** True if the server has combat tagging switched on for either side. */
    public boolean taggingEnabled() {
        return combatTagSeconds > 0 || combatTagSecondsAttacker > 0 || combatTagSecondsVictim > 0;
    }

    /** True if the server has cooldowns switched on at all. */
    public boolean cooldownEnabled() {
        return cooldownSeconds > 0 && (cooldownTriggersOnToggle || cooldownTriggersOnPvp);
    }

    /**
     * Effective rule for a tagged player trying to reach Peace mode: force wins over allow-toggle.
     */
    public boolean peaceToggleAllowedWhileTagged() {
        return !forceCombatWhileTagged && allowToggleWhileTagged;
    }

    /** Default snapshot mirroring the declared server config defaults. */
    public static PolicySettings defaults() {
        return new PolicySettings(
                600, 30,
                true, true, false, true,
                false, true,
                CooldownScope.PEACE_ONLY,
                true, false);
    }
}
