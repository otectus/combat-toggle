package com.runecraft.combattoggle.client;

import com.runecraft.combattoggle.common.ClientRules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;

/**
 * Optional audio cues for mode changes and tag expiry, both off by default.
 *
 * <p>Client-local only — these never reach other players, and never affect gameplay.
 */
final class ClientSounds {

    private ClientSounds() {}

    static void onStateUpdate(boolean modeChanged, boolean tagJustEnded) {
        ClientRules.Rules rules = ClientRules.get();
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;

        if (modeChanged && rules.soundOnModeChange) {
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F, 0.6F));
        }
        if (tagJustEnded && rules.soundOnTagExpiry) {
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_CHIME, 1.2F, 0.7F));
        }
    }
}
