package com.runecraft.combattoggle.network;

import com.runecraft.combattoggle.CombatToggle;
import com.runecraft.combattoggle.server.ClientModPresence;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Sent once on login by modded clients so the server suppresses the optional client-mod notice and
 * reports client presence accurately in {@code /combattoggle get} and {@code /combattoggle list}.
 */
public record C2SClientHelloPacket(String version) implements CustomPacketPayload {

    public static final int MAX_VERSION_LEN = 32;

    public static final Type<C2SClientHelloPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CombatToggle.MODID, "client_hello"));

    public static final StreamCodec<ByteBuf, C2SClientHelloPacket> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(MAX_VERSION_LEN),
            C2SClientHelloPacket::version,
            C2SClientHelloPacket::new
    );

    public C2SClientHelloPacket {
        if (version == null) version = "";
        if (version.length() > MAX_VERSION_LEN) version = version.substring(0, MAX_VERSION_LEN);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(C2SClientHelloPacket msg, IPayloadContext ctx) {
        if (!(ctx.player() instanceof ServerPlayer player)) return;
        ClientModPresence.markPresent(player.getUUID(), msg.version());
    }
}
