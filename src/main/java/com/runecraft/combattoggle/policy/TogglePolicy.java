package com.runecraft.combattoggle.policy;

import com.runecraft.combattoggle.api.ToggleAccessPolicy;
import com.runecraft.combattoggle.api.ToggleDirection;

/**
 * The transition guard: given a player's current state, policy/permission status, and a target
 * mode, may the change proceed? Pure and unit-testable.
 */
public final class TogglePolicy {

    /** What the guard decided. */
    public enum Gate {
        /** The transition may proceed. */
        ALLOWED,
        /** Target mode equals current mode; there is nothing to change. */
        UNCHANGED,
        /** Refused: server toggle access policy or permission denies self-toggling. */
        DENIED_POLICY,
        /** Refused: Combat Toggle is disabled in this dimension. */
        DENIED_DIMENSION,
        /** Refused: the player is combat-tagged and the server holds tagged players in Combat. */
        DENIED_TAGGED,
        /** Refused: a cooldown blocks this direction. */
        DENIED_COOLDOWN
    }

    /**
     * Which gates a caller is permitted to skip.
     *
     * @param skipTagGuard  admin {@code bypass=true}, subject to {@code allowAdminBypassTag} and bypass permission
     * @param skipCooldown  admin {@code bypass=true}, subject to {@code allowAdminBypassCooldown} and bypass permission
     */
    public record Bypass(boolean skipTagGuard, boolean skipCooldown) {
        public static final Bypass NONE = new Bypass(false, false);

        /** The bypass an admin command gets, subject to server config. */
        public static Bypass forAdmin(boolean requested, PolicySettings settings) {
            if (!requested) return NONE;
            return new Bypass(settings.allowAdminBypassTag(), settings.allowAdminBypassCooldown());
        }
    }

    private TogglePolicy() {}

    /** Backward-compatible 2.0.0 overload (assumes self-toggle authorized and dimension active). */
    public static Gate evaluate(boolean currentCombat,
                                boolean targetCombat,
                                boolean tagged,
                                CooldownState cooldown,
                                PolicySettings settings,
                                Bypass bypass) {
        return evaluate(currentCombat, targetCombat, tagged, cooldown, settings, bypass, true, true);
    }

    /**
     * Full transition evaluation unifying access policy, dimension activation, tag guard, and cooldown guard.
     *
     * @param selfAuthorized  true for admin/system changes, or when the player satisfies self-toggle policy + permission
     * @param dimensionActive true for admin/system changes, or when Combat Toggle is active in the player's dimension
     */
    public static Gate evaluate(boolean currentCombat,
                                boolean targetCombat,
                                boolean tagged,
                                CooldownState cooldown,
                                PolicySettings settings,
                                Bypass bypass,
                                boolean selfAuthorized,
                                boolean dimensionActive) {
        if (!selfAuthorized) return Gate.DENIED_POLICY;
        if (!dimensionActive) return Gate.DENIED_DIMENSION;
        if (currentCombat == targetCombat) return Gate.UNCHANGED;

        ToggleDirection direction = ToggleDirection.toward(targetCombat);

        if (direction == ToggleDirection.TO_PEACE
                && tagged
                && !settings.peaceToggleAllowedWhileTagged()
                && !bypass.skipTagGuard()) {
            return Gate.DENIED_TAGGED;
        }

        if (!bypass.skipCooldown() && cooldown.blocks(settings.cooldownScope(), direction)) {
            return Gate.DENIED_COOLDOWN;
        }

        return Gate.ALLOWED;
    }

    /**
     * Evaluates whether a player may self-toggle under {@code policy} given their permission node result.
     *
     * @param policy            configured server access policy
     * @param hasPermissionNode resolved boolean from the permission provider / vanilla fallback
     */
    public static boolean isSelfToggleAllowed(ToggleAccessPolicy policy, boolean hasPermissionNode) {
        return switch (policy) {
            case ADMIN_ONLY -> false;
            case SELF_SERVICE, PERMISSION_GATED -> hasPermissionNode;
        };
    }
}
