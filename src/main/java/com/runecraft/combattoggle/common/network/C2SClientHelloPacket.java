package com.runecraft.combattoggle.common.network;

import com.runecraft.combattoggle.server.ClientModPresence;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Announces "this client has Combat Toggle installed", sent once when the client player joins.
 *
 * <p>The server uses it to decide who to tell about the optional client mod: a player who never
 * sends this is either on vanilla or on a Forge client without the mod, and gets a one-time notice
 * that installing it adds the HUD, live timers, and a keybind. Positively confirming presence beats
 * inferring absence from channel-registration internals — this works identically for vanilla clients,
 * Forge clients without the mod, and proxied connections.
 *
 * <p>The version string is carried for the audit log and {@code /combattoggle list}; protocol
 * compatibility itself is already guaranteed by the channel handshake.
 */
public final class C2SClientHelloPacket {

    /** Long enough for any sane version string; bounded so a hostile client can't push a huge one. */
    private static final int MAX_VERSION_LENGTH = 32;

    public final String modVersion;

    public C2SClientHelloPacket(String modVersion) {
        this.modVersion = modVersion;
    }

    public static void encode(C2SClientHelloPacket msg, FriendlyByteBuf buf) {
        buf.writeUtf(msg.modVersion, MAX_VERSION_LENGTH);
    }

    public static C2SClientHelloPacket decode(FriendlyByteBuf buf) {
        return new C2SClientHelloPacket(buf.readUtf(MAX_VERSION_LENGTH));
    }

    public static void handle(C2SClientHelloPacket msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context c = ctx.get();
        c.enqueueWork(() -> {
            ServerPlayer p = c.getSender();
            if (p == null) return;
            ClientModPresence.markPresent(p, msg.modVersion);
        });
        c.setPacketHandled(true);
    }
}
