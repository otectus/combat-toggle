package com.runecraft.combattoggle.api.events;

import com.runecraft.combattoggle.api.GroupInfo;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.eventbus.api.Event;

/**
 * Posted on the server thread whenever an admin-managed group is created, modified, or deleted,
 * or its policy/membership changes. Not cancelable.
 */
public class CombatGroupPolicyChangedEvent extends Event {

    public enum Action { CREATED, UPDATED, MEMBERSHIP_CHANGED, DELETED }

    private final MinecraftServer server;
    private final GroupInfo group;
    private final Action action;

    public CombatGroupPolicyChangedEvent(MinecraftServer server, GroupInfo group, Action action) {
        this.server = server;
        this.group = group;
        this.action = action;
    }

    public MinecraftServer getServer() { return server; }
    public GroupInfo getGroup() { return group; }
    public Action getAction() { return action; }
}
