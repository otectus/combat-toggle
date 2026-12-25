package com.runecraft.combattoggle.common.network;

import com.runecraft.combattoggle.CombatToggle;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/**
 * Server-side-installable optional network channel.
 *
 * <p>{@link NetworkRegistry#acceptMissingOr(java.util.function.Predicate)} on both sides allows
 * vanilla and modded-without-Combat-Toggle clients to join freely while rejecting mismatched older
 * modded clients cleanly at handshake time.
 */
public final class PacketHandler {
    /**
     * Bumped to "3" for 2.1.0 (carries effective mode, override context, self-toggle lock, and
     * arena entry grace). Vanilla clients remain completely unaffected.
     */
    private static final String PROTOCOL = "3";
    private static int id = 0;

    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(CombatToggle.MODID, "main"),
            () -> PROTOCOL,
            NetworkRegistry.acceptMissingOr(PROTOCOL::equals),
            NetworkRegistry.acceptMissingOr(PROTOCOL::equals)
    );

    public static void register() {
        CHANNEL.messageBuilder(C2SRequestTogglePacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(C2SRequestTogglePacket::encode)
                .decoder(C2SRequestTogglePacket::decode)
                .consumerMainThread(C2SRequestTogglePacket::handle)
                .add();

        CHANNEL.messageBuilder(S2CSyncStatePacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(S2CSyncStatePacket::encode)
                .decoder(S2CSyncStatePacket::decode)
                .consumerMainThread(S2CSyncStatePacket::handle)
                .add();

        CHANNEL.messageBuilder(C2SClientHelloPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(C2SClientHelloPacket::encode)
                .decoder(C2SClientHelloPacket::decode)
                .consumerMainThread(C2SClientHelloPacket::handle)
                .add();
    }

    public static void sendToPlayer(ServerPlayer player, Object msg) {
        if (player == null || player.connection == null) return;
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), msg);
    }

    public static void sendToServer(Object msg) {
        CHANNEL.sendToServer(msg);
    }

    private PacketHandler() {}
}
