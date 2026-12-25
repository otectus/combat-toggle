package com.runecraft.combattoggle.client;

import com.runecraft.combattoggle.network.C2SRequestTogglePacket;
import com.runecraft.combattoggle.network.PacketHandler;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

import static com.runecraft.combattoggle.CombatToggle.MODID;

@Mod.EventBusSubscriber(modid = MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ClientKeybinds {

    public static KeyMapping TOGGLE;

    private ClientKeybinds() {}

    @SubscribeEvent
    public static void onRegisterKeys(RegisterKeyMappingsEvent event) {
        TOGGLE = new KeyMapping("key.combattoggle.toggle", GLFW.GLFW_KEY_V, "key.categories.gameplay");
        event.register(TOGGLE);
    }
}

/** Forge-bus tick subscriber that turns key presses into toggle requests. */
@Mod.EventBusSubscriber(modid = MODID, value = Dist.CLIENT)
final class ClientKeybindTick {

    private ClientKeybindTick() {}

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (ClientKeybinds.TOGGLE == null) return;

        Minecraft mc = Minecraft.getInstance();

        // Presses recorded while a screen is open, or before the world is ready, must be discarded
        // rather than left queued. Returning early without draining meant a V typed into chat or an
        // inventory stayed in the buffer and fired the moment the screen closed, toggling the
        // player's mode from an input they never aimed at the world.
        boolean acceptInput = mc.screen == null
                && mc.player != null
                && mc.level != null
                && mc.getConnection() != null;

        boolean requested = false;
        while (ClientKeybinds.TOGGLE.consumeClick()) {
            if (acceptInput) requested = true;
        }

        // At most one request per tick regardless of how many presses were buffered. The server
        // rate-limits anyway; sending the burst would only get it dropped and waste the allowance.
        if (requested) {
            PacketHandler.sendToServer(new C2SRequestTogglePacket());
        }
    }
}
