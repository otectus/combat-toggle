package com.runecraft.combattoggle;

import com.mojang.logging.LogUtils;
import com.runecraft.combattoggle.config.CTConfig;
import com.runecraft.combattoggle.network.PacketHandler;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

/**
 * Mod entry point.
 *
 * <p>Everything else registers itself through {@code @Mod.EventBusSubscriber}, so construction only
 * has to do the two things that cannot be done declaratively: register the config specs and build
 * the network channel.
 */
@Mod(CombatToggle.MODID)
public class CombatToggle {

    public static final String MODID = "combattoggle";
    public static final Logger LOGGER = LogUtils.getLogger();

    public CombatToggle() {
        CTConfig.register();
        PacketHandler.register();
    }
}
