package com.runecraft.combattoggle.api;

/**
 * The outcome of a combat-tag request.
 *
 * <p>Tag duration is absolute, not cumulative: a request sets the deadline to
 * {@code now + duration} only when that is later than the deadline already running. A 5-second
 * request against a 30-second tag therefore leaves the tag alone, and {@link Outcome#UNCHANGED}
 * says so — which is what lets {@code /combattoggle tag} report what actually happened instead of
 * announcing a duration it did not apply.
 *
 * @param outcome        what happened
 * @param deadlineTick   the tag deadline after the request
 * @param remainingTicks ticks remaining on the tag at the request tick
 */
public record TagChangeResult(Outcome outcome, long deadlineTick, long remainingTicks) {

    public enum Outcome {
        /** The player was untagged and is now tagged. */
        APPLIED,
        /** The player was already tagged and the deadline moved later. */
        EXTENDED,
        /** The player was already tagged for at least as long; the deadline did not move. */
        UNCHANGED,
        /** Refused: {@code combatTagSeconds} is 0, so tagging is switched off server-wide. */
        DISABLED
    }

    /** True if the deadline moved. */
    public boolean deadlineMoved() {
        return outcome == Outcome.APPLIED || outcome == Outcome.EXTENDED;
    }

    public long remainingMs() {
        return remainingTicks * 50L;
    }
}
