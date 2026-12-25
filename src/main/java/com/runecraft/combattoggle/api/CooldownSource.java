package com.runecraft.combattoggle.api;

/**
 * Which activity started the cooldown that is currently dominant for a player.
 *
 * <p>Used for player-facing explanations ("recent PvP activity" vs "recent toggle") and exposed
 * through {@link CombatToggleAPI#getDominantCooldownSource(net.minecraft.server.level.ServerPlayer)}.
 */
public enum CooldownSource {
    /** No cooldown is running. */
    NONE,
    /** The player's own most recent mode toggle started the cooldown. */
    TOGGLE,
    /** The player's most recent PvP interaction started the cooldown. */
    PVP
}
