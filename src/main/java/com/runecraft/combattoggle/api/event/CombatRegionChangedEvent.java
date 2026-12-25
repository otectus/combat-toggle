package com.runecraft.combattoggle.api.event;

import com.runecraft.combattoggle.api.RegionInfo;
import net.minecraftforge.eventbus.api.Event;

/**
 * Informational event fired on the Forge bus when a Combat Toggle PvP region is created,
 * edited, renamed, or removed.
 */
public final class CombatRegionChangedEvent extends Event {

    public enum Action { CREATED, UPDATED, REMOVED }

    private final Action action;
    private final RegionInfo region;
    private final String actor;

    public CombatRegionChangedEvent(Action action, RegionInfo region, String actor) {
        this.action = action;
        this.region = region;
        this.actor = actor == null ? "SERVER" : actor;
    }

    public Action getAction() { return action; }
    public RegionInfo getRegion() { return region; }
    public String getActor() { return actor; }
}
