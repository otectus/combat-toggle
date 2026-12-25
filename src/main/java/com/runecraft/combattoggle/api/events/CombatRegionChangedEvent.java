package com.runecraft.combattoggle.api.events;

import com.runecraft.combattoggle.api.RegionInfo;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import org.jetbrains.annotations.Nullable;

/**
 * Posted on the server thread when an online player's effective PvP region changes
 * (entered a region, left a region, moved between overlapping regions, or an admin edited regions).
 * Not cancelable.
 */
public class CombatRegionChangedEvent extends PlayerEvent {

    private final ServerPlayer serverPlayer;
    private final @Nullable RegionInfo previousRegion;
    private final @Nullable RegionInfo currentRegion;
    private final boolean effectiveCombat;

    public CombatRegionChangedEvent(ServerPlayer player,
                                    @Nullable RegionInfo previousRegion,
                                    @Nullable RegionInfo currentRegion,
                                    boolean effectiveCombat) {
        super(player);
        this.serverPlayer = player;
        this.previousRegion = previousRegion;
        this.currentRegion = currentRegion;
        this.effectiveCombat = effectiveCombat;
    }

    public ServerPlayer getServerPlayer() { return serverPlayer; }
    public @Nullable RegionInfo getPreviousRegion() { return previousRegion; }
    public @Nullable RegionInfo getCurrentRegion() { return currentRegion; }
    public boolean isEffectiveCombat() { return effectiveCombat; }
}
