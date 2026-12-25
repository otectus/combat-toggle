package com.runecraft.combattoggle.policy;

/**
 * Combat-tag arithmetic: when a deadline moves, by how much, and whether the player was already
 * tagged. Pure and unit-testable.
 */
public final class TagPolicy {

    /**
     * Sentinel meaning "no combat tag has ever been applied to this player".
     *
     * <p>Distinct from a deadline of {@code 0}, which under the pre-2.0.0 schema was both the
     * default and a legitimate (if unreachable) past deadline. Login code needs to tell "never
     * tagged" apart from "tagged, and it elapsed while offline" to decide whether an expiry
     * notification is owed.
     */
    public static final long NO_TAG_TICK = -1L;

    /**
     * Outcome of a tag request.
     *
     * @param deadlineTick the deadline after the request, whether or not it moved
     * @param extended     true if the deadline moved forward
     * @param freshTag     true if the player was not tagged at {@code nowTick} before this request
     */
    public record Result(long deadlineTick, boolean extended, boolean freshTag) {}

    private TagPolicy() {}

    /** True if {@code deadlineTick} is still in force at {@code nowTick}. */
    public static boolean isTagged(long deadlineTick, long nowTick) {
        return deadlineTick != NO_TAG_TICK && deadlineTick > nowTick;
    }

    /**
     * Applies a tag of {@code durationTicks} at {@code nowTick}.
     *
     * <p>Tag duration is <em>absolute, not cumulative</em>: a request extends the deadline to
     * {@code nowTick + durationTicks} only when that is later than the current deadline. A short
     * request against a longer running tag is therefore a no-op, and {@link Result#extended()} says
     * so, which is what lets {@code /tag} report the truth instead of announcing a duration it did
     * not apply.
     */
    public static Result apply(long nowTick, long currentDeadline, long durationTicks) {
        boolean wasTagged = isTagged(currentDeadline, nowTick);
        if (durationTicks <= 0L) {
            return new Result(currentDeadline, false, false);
        }
        long candidate = nowTick + durationTicks;
        boolean extends_ = currentDeadline == NO_TAG_TICK || candidate > currentDeadline;
        return extends_
                ? new Result(candidate, true, !wasTagged)
                : new Result(currentDeadline, false, false);
    }

    /** Remaining tag ticks at {@code nowTick}, or 0 if not tagged. */
    public static long remainingTicks(long deadlineTick, long nowTick) {
        if (!isTagged(deadlineTick, nowTick)) return 0L;
        return deadlineTick - nowTick;
    }
}
