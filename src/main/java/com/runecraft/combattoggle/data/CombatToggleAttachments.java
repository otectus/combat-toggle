package com.runecraft.combattoggle.data;

import com.runecraft.combattoggle.config.CTConfig;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.function.Supplier;

import static com.runecraft.combattoggle.CombatToggle.MODID;

/**
 * NeoForge 1.21.1 data attachment storing per-player {@link CombatToggleData}.
 *
 * <p>Replaces Forge 1.20.1's {@code Capability} + {@code AttachCapabilitiesEvent}. Uses a custom
 * {@code copyHandler} plus {@link PlayerEvent.Clone} so death honors {@code clearTagOnDeath}
 * cleanly while preserving preferred mode, cooldowns, and welcome/notice flags.
 */
@EventBusSubscriber(modid = MODID)
public final class CombatToggleAttachments {

    public static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, MODID);

    public static final Supplier<AttachmentType<CombatToggleData>> PLAYER_STATE = ATTACHMENTS.register(
            "combat_toggle_data",
            () -> AttachmentType.serializable(CombatToggleData::new)
                    .copyHandler((oldData, newHolder, registries) -> {
                        CombatToggleData copy = new CombatToggleData();
                        copy.copyFrom(oldData, false, false);
                        return copy;
                    })
                    .build());

    private CombatToggleAttachments() {}

    @SubscribeEvent
    public static void onClone(PlayerEvent.Clone event) {
        Player original = event.getOriginal();
        Player respawned = event.getEntity();
        boolean wasDeath = event.isWasDeath();
        boolean clearTagOnDeath = CTConfig.server().clearTagOnDeath();

        CombatToggleData oldData = original.getExistingDataOrNull(PLAYER_STATE.get());
        if (oldData != null) {
            respawned.getData(PLAYER_STATE.get()).copyFrom(oldData, wasDeath, clearTagOnDeath);
        }
    }
}
