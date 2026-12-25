package com.runecraft.combattoggle.network;

import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import static com.runecraft.combattoggle.CombatToggle.MODID;

/**
 * Optional NeoForge 1.21.1 payload registration and channel-safe sending.
 *
 * <p>Uses {@link PayloadRegistrar#optional()} so vanilla clients and modded clients without Combat
 * Toggle can connect freely without handshake rejection. Before sending any server-to-client
 * payload, {@link #sendToPlayer} verifies {@code player.connection.hasChannel(payload.type())} so
 * custom payloads are never transmitted on an absent channel.
 */
@EventBusSubscriber(modid = MODID)
public final class PacketHandler {

    public static final String PROTOCOL = "5";

    private PacketHandler() {}

    @SubscribeEvent
    public static void registerPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(PROTOCOL).optional();

        registrar.playToServer(
                C2SRequestTogglePacket.TYPE,
                C2SRequestTogglePacket.STREAM_CODEC,
                C2SRequestTogglePacket::handle);

        registrar.playToServer(
                C2SClientHelloPacket.TYPE,
                C2SClientHelloPacket.STREAM_CODEC,
                C2SClientHelloPacket::handle);

        registrar.playToClient(
                S2CSyncStatePacket.TYPE,
                S2CSyncStatePacket.STREAM_CODEC,
                S2CSyncStatePacket::handle);
    }

    /** Sends {@code payload} only if the player has an active connection supporting this channel. */
    public static void sendToPlayer(ServerPlayer player, CustomPacketPayload payload) {
        if (player == null || player.connection == null) return;
        if (!player.connection.hasChannel(payload.type())) return;
        PacketDistributor.sendToPlayer(player, payload);
    }
}
