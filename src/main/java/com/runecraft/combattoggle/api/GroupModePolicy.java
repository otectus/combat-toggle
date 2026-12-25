package com.runecraft.combattoggle.api;

/**
 * Server-wide rule governing whether group policies may supersede a member's individual PvP mode.
 */
public enum GroupModePolicy {
    /** Default: members opt into PvP individually; leaders cannot turn Peace members into Combat. */
    INDIVIDUAL_OPT_IN,
    /**
     * Opt-in operator mode: a group's policy mode ({@link GroupPolicyMode#COMBAT} or
     * {@link GroupPolicyMode#PEACE}) overlays its members' effective mode without overwriting their
     * personal saved preference. Disclosed to players in chat, status, and HUD.
     */
    GROUP_CONTROLLED
}
