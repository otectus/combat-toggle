package com.runecraft.combattoggle.api.event;

import com.runecraft.combattoggle.api.GroupInfo;
import net.minecraftforge.eventbus.api.Event;

/**
 * Informational event fired on the Forge bus when a Combat Toggle managed group or its policy
 * changes.
 */
public final class CombatGroupPolicyChangedEvent extends Event {

    public enum Action { CREATED, UPDATED, DELETED, MEMBERSHIP_CHANGED, MODE_CHANGED }

    private final Action action;
    private final GroupInfo group;
    private final String actor;

    public CombatGroupPolicyChangedEvent(Action action, GroupInfo group, String actor) {
        this.action = action;
        this.group = group;
        this.actor = actor == null ? "SERVER" : actor;
    }

    public Action getAction() { return action; }
    public GroupInfo getGroup() { return group; }
    public String getActor() { return actor; }
}
