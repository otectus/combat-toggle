package com.runecraft.combattoggle.policy;

import com.runecraft.combattoggle.api.CooldownScope;
import com.runecraft.combattoggle.api.CooldownSource;
import com.runecraft.combattoggle.api.ToggleDirection;

/**
 * Resolved per-source cooldown remainders, in game ticks. Both fields are clamped to {@code >= 0}
 * and can never exceed the configured duration.
 *
 * <p>Produced once per decision by {@link CooldownPolicy#resolve} and then reused: the toggle path
 * needs the remainder to decide, again to explain, and a third time to build the sync packet, and
 * all three must agree.
 */
public record CooldownState(long toggleRemainingTicks, long pvpRemainingTicks) {

    public static final CooldownState NONE = new CooldownState(0L, 0L);

    private static final long MS_PER_TICK = 50L;

    public CooldownState {
        if (toggleRemainingTicks < 0L) throw new IllegalArgumentException("toggleRemainingTicks < 0");
        if (pvpRemainingTicks < 0L) throw new IllegalArgumentException("pvpRemainingTicks < 0");
    }

    /** True if either source is still counting down. */
    public boolean active() {
        return toggleRemainingTicks > 0L || pvpRemainingTicks > 0L;
    }

    /** The longer of the two remainders, which is the one worth showing a player. */
    public long dominantRemainingTicks() {
        return Math.max(toggleRemainingTicks, pvpRemainingTicks);
    }

    public long dominantRemainingMs() {
        return dominantRemainingTicks() * MS_PER_TICK;
    }

    /** Which source the dominant remainder came from; PvP wins ties because it is the stricter story. */
    public CooldownSource dominantSource() {
        if (!active()) return CooldownSource.NONE;
        return pvpRemainingTicks >= toggleRemainingTicks ? CooldownSource.PVP : CooldownSource.TOGGLE;
    }

    /**
     * True if this cooldown actually prevents a transition in {@code direction} under {@code scope}.
     *
     * <p>This — not {@link #active()} — is the question the HUD, {@code /status}, and the toggle
     * gate all ask. Under {@link CooldownScope#NONE} a cooldown is computed but blocks nothing, and
     * under the directional scopes it blocks only one way, so reporting a raw remainder as if it
     * were a restriction tells players something untrue.
     */
    public boolean blocks(CooldownScope scope, ToggleDirection direction) {
        return active() && scope.blocks(direction);
    }
}
