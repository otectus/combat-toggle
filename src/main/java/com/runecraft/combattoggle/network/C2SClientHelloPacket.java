package com.runecraft.combattoggle.network;

import com.runecraft.combattoggle.server.ClientModPresence;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Positive handshake sent by the optional client mod on join so the server suppresses the
 * "optional client mod available" notice and shows client presence in {@code /combattoggle list}.
 */
public final class C2SClientHelloPacket {

    private static final int MAX_VERSION_LENGTH = 32;

    public final String version;

    public C2SClientHelloPacket(String version) {
        String clean = version == null ? "" : version.trim();
        this.version = clean.length() > MAX_VERSION_LENGTH ? clean.substring(0, MAX_VERSION_LENGTH) : clean;
    }

    public static void encode(C2SClientHelloPacket msg, FriendlyByteBuf buf) {
        buf.writeUtf(msg.version, MAX_VERSION_LENGTH);
    }

    public static C2SClientHelloPacket decode(FriendlyByteBuf buf) {
        return new C2SClientHelloPacket(buf.readUtf(MAX_VERSION_LENGTH));
    }

    public static void handle(C2SClientHelloPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer sender = ctx.get().getSender();
        if (sender == null) return;
        ClientModPresence.markPresent(sender.getUUID(), msg.version);
    }
}
