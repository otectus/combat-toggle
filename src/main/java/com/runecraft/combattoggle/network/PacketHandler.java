package com.runecraft.combattoggle.network;

import com.runecraft.combattoggle.CombatToggle;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/**
 * Server-installable, vanilla-client-tolerant network channel.
 *
 * <p>Protocol history:
 * <ul>
 *   <li>v4 (2.0.0) — sync packet gained {@code cooldownBlocksNextToggle} and {@code cooldownSource}.</li>
 *   <li>v5 (2.1.0) — channel accepts missing peer (vanilla clients connect freely); sync packet
 *       gained effective vs preferred mode, region/group policy overlay label, self-toggle permission
 *       flag, warm-up countdown, and grace/protection countdown; added {@link C2SClientHelloPacket}.</li>
 * </ul>
 *
 * <p>Vanilla clients and Forge clients without Combat Toggle pass the handshake cleanly via
 * {@link NetworkRegistry#acceptMissingOr}; outdated Combat Toggle clients get a clean handshake rejection.
 */
public final class PacketHandler {

    public static final String PROTOCOL = "5";
    private static int id = 0;

    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(CombatToggle.MODID, "main"),
            () -> PROTOCOL,
            NetworkRegistry.acceptMissingOr(PROTOCOL::equals),
            NetworkRegistry.acceptMissingOr(PROTOCOL::equals)
    );

    private PacketHandler() {}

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

    /** Sends a packet safely; no-ops for FakePlayers or disconnected entities, and drops silently for vanilla clients. */
    public static void sendToPlayer(ServerPlayer player, Object msg) {
        if (player == null || player.connection == null) return;
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), msg);
    }

    public static void sendToServer(Object msg) {
        CHANNEL.sendToServer(msg);
    }
}
