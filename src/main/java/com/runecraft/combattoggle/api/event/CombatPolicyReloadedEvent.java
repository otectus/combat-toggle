package com.runecraft.combattoggle.api.event;

import net.minecraftforge.eventbus.api.Event;

/**
 * Informational event fired on the Forge bus whenever Combat Toggle atomically reloads its server
 * policy configuration.
 */
public final class CombatPolicyReloadedEvent extends Event {

    private final boolean accepted;
    private final String actor;

    public CombatPolicyReloadedEvent(boolean accepted, String actor) {
        this.accepted = accepted;
        this.actor = actor == null ? "CONFIG" : actor;
    }

    public boolean isAccepted() { return accepted; }
    public String getActor() { return actor; }
}
