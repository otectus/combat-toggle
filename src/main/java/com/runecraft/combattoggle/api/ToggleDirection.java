package com.runecraft.combattoggle.api;

/**
 * Direction of an in-flight or hypothetical mode change.
 *
 * <p>Part of the public API surface: {@link CombatToggleAPI#isCooldownActive} takes one of these.
 * Moved here from {@code com.runecraft.combattoggle.data} in 2.0.0 — the API contract must not
 * expose types from a package documented as internal and free to change.
 */
public enum ToggleDirection {
    /** Peace &rarr; Combat. */
    TO_COMBAT,
    /** Combat &rarr; Peace. */
    TO_PEACE;

    /** {@link #TO_COMBAT} if {@code wantCombat} is true, otherwise {@link #TO_PEACE}. */
    public static ToggleDirection toward(boolean wantCombat) {
        return wantCombat ? TO_COMBAT : TO_PEACE;
    }

    /** The direction the player would move in next: {@link #TO_PEACE} if they are in Combat now. */
    public static ToggleDirection nextFor(boolean currentlyInCombat) {
        return currentlyInCombat ? TO_PEACE : TO_COMBAT;
    }

    /** True if this direction ends in Combat mode. */
    public boolean targetsCombat() {
        return this == TO_COMBAT;
    }
}
