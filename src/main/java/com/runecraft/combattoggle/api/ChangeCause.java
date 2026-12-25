package com.runecraft.combattoggle.api;

/**
 * Why a Combat Toggle state mutation happened. Carried by the API events and written verbatim into
 * the audit log, so "I never toggled combat" disputes can be settled from the server log.
 */
public enum ChangeCause {
    /** {@code /ct}, {@code /combat}, {@code /peace}, {@code /combattoggle toggle}. */
    COMMAND,
    /** The client-side keybind, via {@code C2SRequestTogglePacket}. */
    KEYBIND,
    /** {@code /combattoggle set} or {@code /combattoggle offline ... set}. */
    ADMIN,
    /** {@code forceCombatWhileTagged} flipped the player into Combat. */
    TAG_FORCE,
    /** A pending {@code toggleWarmupSeconds} change committed. */
    WARMUP,
    /** {@code revertModeOnTagExpiry} restored the pre-tag mode. */
    TAG_EXPIRY,
    /** {@code defaultMode} / {@code resetModeOnJoin} applied at login. */
    JOIN,
    /** Another mod called {@link CombatToggleAPI}. */
    API,
    /** One-shot data migration (legacy NBT or schema upgrade). */
    MIGRATION
}
