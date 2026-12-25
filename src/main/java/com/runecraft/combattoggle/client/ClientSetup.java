package com.runecraft.combattoggle.client;

import com.runecraft.combattoggle.client.gui.CombatToggleConfigScreen;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.ConfigScreenHandler;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

import static com.runecraft.combattoggle.CombatToggle.MODID;

/**
 * Client-only wiring. Kept in its own {@code Dist.CLIENT} subscriber so the dedicated server never
 * classloads the screen or its vanilla GUI dependencies.
 */
@Mod.EventBusSubscriber(modid = MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ClientSetup {

    private ClientSetup() {}

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        // Puts a working Config button on the mod's entry in the Mods list.
        ModLoadingContext.get().registerExtensionPoint(
                ConfigScreenHandler.ConfigScreenFactory.class,
                () -> new ConfigScreenHandler.ConfigScreenFactory(
                        (minecraft, parent) -> new CombatToggleConfigScreen(parent)));
    }
}
