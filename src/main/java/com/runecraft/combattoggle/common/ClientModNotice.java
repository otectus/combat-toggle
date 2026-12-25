package com.runecraft.combattoggle.common;

/**
 * How often a player without the client-side mod is told it exists.
 *
 * <p>The notice is only ever sent to the individual player it concerns — never broadcast — and only
 * when the server has positively established that the player's client does <em>not</em> have Combat
 * Toggle installed (see {@code ClientModPresence}).
 */
public enum ClientModNotice {
    /** Never mention it. */
    OFF,
    /** Once per player, ever. The flag is persisted in the player's capability. */
    ONCE,
    /** Every time they log in. */
    EVERY_JOIN
}
