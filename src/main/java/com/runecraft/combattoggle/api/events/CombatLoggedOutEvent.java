package com.runecraft.combattoggle.api.events;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/**
 * Posted when a player disconnects, carrying the combat-tag time they still had. Not cancelable.
 *
 * <p>Lets combat-log penalty mods (kill-on-disconnect, item drop, webhook notification) act on a
 * consistent signal without re-implementing the tag bookkeeping. Posted before Combat Toggle clears
 * its own per-player tracking, so the remainder is the real one.
 *
 * <p>{@link #isCombatLog()} is the canonical "combat log" condition.
 */
public class CombatLoggedOutEvent extends PlayerEvent {

    private final ServerPlayer serverPlayer;
    private final long tagRemainingTicks;

    public CombatLoggedOutEvent(ServerPlayer player, long tagRemainingTicks) {
        super(player);
        this.serverPlayer = player;
        this.tagRemainingTicks = Math.max(0L, tagRemainingTicks);
    }

    public ServerPlayer getServerPlayer() {
        return serverPlayer;
    }

    /** Ticks left on the player's combat tag at the moment of disconnect; 0 if not tagged. */
    public long getTagRemainingTicks() {
        return tagRemainingTicks;
    }

    /** Convenience: true if the player disconnected mid-tag. */
    public boolean isCombatLog() {
        return tagRemainingTicks > 0;
    }
}
