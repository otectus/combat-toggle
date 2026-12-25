package com.runecraft.combattoggle.client;

import com.runecraft.combattoggle.CombatToggle;
import com.runecraft.combattoggle.common.network.C2SClientHelloPacket;
import com.runecraft.combattoggle.common.network.PacketHandler;
import net.minecraft.client.Minecraft;
import net.minecraftforge.fml.ModList;

/**
 * Announces this client's presence to the server on join.
 *
 * <p>The server uses the absence of this packet to decide who should be told that the optional
 * client-side mod exists — a vanilla player gets a mode HUD, live tag and cooldown timers, a toggle
 * keybind, and an in-game config screen by installing it, and through 1.2.0 had no way to find that
 * out.
 *
 * <p>Sent from {@code ClientPlayerNetworkEvent.LoggingIn}, by which point the connection is in the
 * PLAY phase and the channel is live. If the server does not have the mod, the SimpleChannel silently
 * drops the packet.
 */
public final class ClientHello {

    private ClientHello() {}

    public static void sendHello() {
        if (Minecraft.getInstance().getConnection() == null) return;
        PacketHandler.sendToServer(new C2SClientHelloPacket(modVersion()));
    }

    private static String modVersion() {
        return ModList.get().getModContainerById(CombatToggle.MODID)
                .map(container -> container.getModInfo().getVersion().toString())
                .orElse("unknown");
    }
}
