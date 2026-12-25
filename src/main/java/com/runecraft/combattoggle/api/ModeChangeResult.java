package com.runecraft.combattoggle.api;

/**
 * The outcome of a mode-change request together with the state that decided it.
 *
 * <p>The accompanying state is returned rather than left for the caller to re-query for a reason:
 * the caller usually needs it to explain the outcome ("cooldown active, 4:12 remaining"), and
 * re-reading it afterwards can produce a different answer than the one the decision actually used.
 *
 * @param outcome                   what happened
 * @param currentCombat             the player's mode after the request
 * @param tagRemainingTicks         combat-tag ticks remaining at the decision tick; 0 if untagged
 * @param cooldownRemainingTicks    dominant cooldown ticks remaining at the decision tick
 * @param cooldownSource            which activity that dominant cooldown came from
 * @param cooldownBlocksNextToggle  whether that cooldown actually blocks the player's next toggle
 */
public record ModeChangeResult(
        ModeChangeOutcome outcome,
        boolean currentCombat,
        long tagRemainingTicks,
        long cooldownRemainingTicks,
        CooldownSource cooldownSource,
        boolean cooldownBlocksNextToggle
) {
    public boolean changed() {
        return outcome.changed();
    }

    public boolean denied() {
        return outcome.denied();
    }

    public long tagRemainingMs() {
        return tagRemainingTicks * 50L;
    }

    public long cooldownRemainingMs() {
        return cooldownRemainingTicks * 50L;
    }
}
