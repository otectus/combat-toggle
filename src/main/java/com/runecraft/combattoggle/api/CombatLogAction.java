package com.runecraft.combattoggle.api;

/**
 * What happens when a combat-tagged player disconnects.
 */
public enum CombatLogAction {
    /** Tag keeps elapsing against world game time while the player is offline. */
    NONE,
    /** Remaining tag duration is frozen on logout and restored exactly on login. */
    FREEZE_TAG,
    /** Player is killed on logout if alive and not spectator (respects keepInventory). */
    KILL,
    /**
     * Spawns a persistent lootable stand-in holding the player's inventory for the remaining tag
     * duration (respects keepInventory; falls back to {@link #FREEZE_TAG} when keepInventory is on).
     */
    KEEP_BODY
}
