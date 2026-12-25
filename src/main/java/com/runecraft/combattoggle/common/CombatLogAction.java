package com.runecraft.combattoggle.common;

/**
 * What happens when a combat-tagged player disconnects.
 *
 * <p>Prior to 2.0.0 the answer was always {@link #NONE}, and because tick deadlines keep advancing
 * while a player is offline, disconnecting was a complete escape from the combat tag — the mod even
 * congratulated the player on their way back in. {@link #FREEZE_TAG} is the 2.0.0 default.
 */
public enum CombatLogAction {
    /** 1.2.0 behaviour: the tag keeps expiring while offline. Not recommended. */
    NONE,
    /**
     * Store the <em>remaining</em> tag ticks on logout and re-apply them from the current tick on
     * login. Offline time stops counting, so logging out buys nothing. Cheap and non-punitive.
     */
    FREEZE_TAG,
    /** Kill the player on logout while tagged; their inventory drops where they stood. */
    KILL,
    /**
     * Leave a lootable stand-in behind holding the player's inventory for the remaining tag duration.
     * The most punishing option and the most stateful to implement — see {@code CombatLogBody}.
     */
    KEEP_BODY
}
