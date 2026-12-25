package com.runecraft.combattoggle.api.events;

import net.minecraft.server.MinecraftServer;
import net.minecraftforge.eventbus.api.Event;
import org.jetbrains.annotations.Nullable;

/**
 * Posted on the server thread after Combat Toggle reloads and applies a validated server policy snapshot.
 */
public class CombatPolicyReloadedEvent extends Event {

    private final @Nullable MinecraftServer server;

    public CombatPolicyReloadedEvent(@Nullable MinecraftServer server) {
        this.server = server;
    }

    public @Nullable MinecraftServer getServer() {
        return server;
    }
}
