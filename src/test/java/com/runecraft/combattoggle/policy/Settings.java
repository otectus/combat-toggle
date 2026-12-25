package com.runecraft.combattoggle.policy;

import com.runecraft.combattoggle.api.CooldownScope;

/**
 * Mutable builder for {@link PolicySettings} in tests.
 *
 * <p>{@code PolicySettings} is a record with eleven components, so constructing one inline makes a
 * test unreadable and makes it far too easy to transpose two booleans. Naming only the fields a
 * given test cares about keeps the intent of each case visible.
 */
public final class Settings {

    private int cooldownSeconds = 600;
    private int combatTagSeconds = 30;
    private boolean requireBoth = true;
    private boolean forceCombatWhileTagged = true;
    private boolean allowToggleWhileTagged = false;
    private boolean allowAdminBypassCooldown = true;
    private boolean cooldownOnToggle = false;
    private boolean cooldownOnPvp = true;
    private CooldownScope scope = CooldownScope.PEACE_ONLY;
    private boolean restoreModeAfterTag = true;
    private boolean defaultCombatMode = false;

    public static Settings defaults() {
        return new Settings();
    }

    public Settings cooldownSeconds(int v) { this.cooldownSeconds = v; return this; }
    public Settings combatTagSeconds(int v) { this.combatTagSeconds = v; return this; }
    public Settings requireBoth(boolean v) { this.requireBoth = v; return this; }
    public Settings forceCombatWhileTagged(boolean v) { this.forceCombatWhileTagged = v; return this; }
    public Settings allowToggleWhileTagged(boolean v) { this.allowToggleWhileTagged = v; return this; }
    public Settings allowAdminBypassCooldown(boolean v) { this.allowAdminBypassCooldown = v; return this; }
    public Settings cooldownOnToggle(boolean v) { this.cooldownOnToggle = v; return this; }
    public Settings cooldownOnPvp(boolean v) { this.cooldownOnPvp = v; return this; }
    public Settings scope(CooldownScope v) { this.scope = v; return this; }
    public Settings restoreModeAfterTag(boolean v) { this.restoreModeAfterTag = v; return this; }
    public Settings defaultCombatMode(boolean v) { this.defaultCombatMode = v; return this; }

    public PolicySettings build() {
        return new PolicySettings(
                cooldownSeconds, combatTagSeconds,
                requireBoth, forceCombatWhileTagged, allowToggleWhileTagged, allowAdminBypassCooldown,
                cooldownOnToggle, cooldownOnPvp, scope,
                restoreModeAfterTag, defaultCombatMode);
    }
}
