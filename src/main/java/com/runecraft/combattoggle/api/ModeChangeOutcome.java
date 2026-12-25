package com.runecraft.combattoggle.api;

/**
 * What happened when a mode change was requested.
 *
 * <p>Every path that can change a player's mode — the keybind packet, {@code /combattoggle set},
 * the force-combat flip, the post-expiry restore, and the API — returns one of these from the same
 * evaluation, so a player and an admin are never told different stories about the same rules.
 */
public enum ModeChangeOutcome {
    /** The mode changed. Events were posted, the nameplate updated, and the client synchronised. */
    CHANGED,

    /**
     * The requested mode was already the current mode. Nothing happened: no event, no cooldown
     * started, no team churn. Setting a player to the mode they are already in is not a change.
     */
    UNCHANGED,

    /** Refused: the player is combat-tagged and the server holds tagged players in Combat mode. */
    DENIED_TAGGED,

    /** Refused: a cooldown blocks a transition in this direction. */
    DENIED_COOLDOWN,

    /** Refused: another mod cancelled {@code CombatToggleStateChangeEvent}. */
    CANCELLED_BY_EVENT,

    /** Refused: server toggle access policy (ADMIN_ONLY or missing permission) denies self-toggling. */
    DENIED_POLICY,

    /** Refused: Combat Toggle is disabled in this dimension. */
    DENIED_DIMENSION,

    /** Refused: player exceeded the toggle request rate limit. */
    DENIED_RATE_LIMITED,

    /** Accepted, but delayed until {@code toggleWarmupSeconds} elapses without taking or dealing damage. */
    PENDING_WARMUP,

    /** A pending warm-up mode change was cancelled by the player. */
    WARMUP_CANCELLED;

    /** True only for {@link #CHANGED}. */
    public boolean changed() {
        return this == CHANGED;
    }

    /** True if the request was actively refused, as opposed to being a no-op or pending warmup. */
    public boolean denied() {
        return this == DENIED_TAGGED
                || this == DENIED_COOLDOWN
                || this == CANCELLED_BY_EVENT
                || this == DENIED_POLICY
                || this == DENIED_DIMENSION
                || this == DENIED_RATE_LIMITED;
    }
}
