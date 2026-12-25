package com.runecraft.combattoggle.api;

/**
 * Which mode-transition directions an active cooldown blocks.
 *
 * <p>Replaces the pre-1.2.0 {@code cooldownAppliesToPeaceOnly} boolean, which conflated
 * {@link #PEACE_ONLY} and {@link #BOTH} into one flag and gave operators no way to express the
 * symmetric {@link #COMBAT_ONLY} or the reporting-only {@link #NONE} case.
 *
 * <p>Moved here from {@code com.runecraft.combattoggle.data} in 2.0.0 so the configuration
 * vocabulary lives with the rest of the public contract.
 */
public enum CooldownScope {
    /** Cooldown blocks both directions. */
    BOTH,
    /** Cooldown blocks only Combat&rarr;Peace; Peace&rarr;Combat is always allowed. */
    PEACE_ONLY,
    /** Cooldown blocks only Peace&rarr;Combat; Combat&rarr;Peace is always allowed. */
    COMBAT_ONLY,
    /** Cooldown is computed but never blocks a transition. */
    NONE;

    /** True if a cooldown under this scope blocks a transition in {@code direction}. */
    public boolean blocks(ToggleDirection direction) {
        return switch (this) {
            case BOTH -> true;
            case NONE -> false;
            case PEACE_ONLY -> direction == ToggleDirection.TO_PEACE;
            case COMBAT_ONLY -> direction == ToggleDirection.TO_COMBAT;
        };
    }
}
