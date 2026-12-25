package com.runecraft.combattoggle;

import com.mojang.logging.LogUtils;
import com.runecraft.combattoggle.config.CTConfig;
import com.runecraft.combattoggle.data.CombatToggleAttachments;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import org.slf4j.Logger;

@Mod(CombatToggle.MODID)
public final class CombatToggle {

    public static final String MODID = "combattoggle";
    public static final Logger LOGGER = LogUtils.getLogger();

    public CombatToggle(IEventBus modBus, ModContainer container) {
        CombatToggleAttachments.ATTACHMENTS.register(modBus);
        CTConfig.register(container);
        LOGGER.info("Combat Toggle (NeoForge 1.21.1) initialized.");
    }
}
