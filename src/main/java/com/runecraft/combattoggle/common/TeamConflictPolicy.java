package com.runecraft.combattoggle.common;

/**
 * Policy when a player is already on a scoreboard team owned by another mod or by vanilla {@code /team}.
 */
public enum TeamConflictPolicy {
    /** Never evict or overwrite a player's foreign scoreboard team membership. Default. */
    PRESERVE_EXISTING,
    /** Move the player onto Combat Toggle's visual team with a server log warning. */
    OVERRIDE_WITH_WARNING
}
