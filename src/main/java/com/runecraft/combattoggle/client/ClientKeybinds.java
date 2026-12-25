package com.runecraft.combattoggle.client;

import com.runecraft.combattoggle.network.C2SRequestTogglePacket;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import static com.runecraft.combattoggle.CombatToggle.MODID;

@EventBusSubscriber(modid = MODID, value = Dist.CLIENT)
public final class ClientKeybinds {

    public static KeyMapping TOGGLE;

    private ClientKeybinds() {}

    @SubscribeEvent
    public static void onRegisterKeys(RegisterKeyMappingsEvent event) {
        TOGGLE = new KeyMapping("key.combattoggle.toggle", GLFW.GLFW_KEY_V, "key.categories.gameplay");
        event.register(TOGGLE);
    }
}

@EventBusSubscriber(modid = MODID, value = Dist.CLIENT)
final class ClientKeybindTick {

    private ClientKeybindTick() {}

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (ClientKeybinds.TOGGLE == null) return;

        Minecraft mc = Minecraft.getInstance();
        boolean acceptInput = mc.screen == null
                && mc.player != null
                && mc.level != null
                && mc.getConnection() != null
                && mc.getConnection().hasChannel(C2SRequestTogglePacket.TYPE);

        boolean requested = false;
        while (ClientKeybinds.TOGGLE.consumeClick()) {
            if (acceptInput) requested = true;
        }

        if (requested) {
            PacketDistributor.sendToServer(new C2SRequestTogglePacket());
        }
    }
}
