package com.runecraft.combattoggle.api.events;

import com.runecraft.combattoggle.api.CombatDecision;
import com.runecraft.combattoggle.api.DenialReason;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.eventbus.api.Event;
import org.jetbrains.annotations.Nullable;

/**
 * Informational: Combat Toggle just denied a PvP interaction. Not cancelable.
 *
 * <p>Carries the full authoritative {@link CombatDecision}, resolved online players when available,
 * and the direct victim entity (which differs from {@code victim} for protected pets/mounts).
 */
public class PvpBlockedEvent extends Event {

    private final @Nullable ServerPlayer attacker;
    private final @Nullable ServerPlayer victim;
    private final Entity directVictim;
    private final CombatDecision decision;

    public PvpBlockedEvent(@Nullable ServerPlayer attacker,
                           @Nullable ServerPlayer victim,
                           Entity directVictim,
                           CombatDecision decision) {
        this.attacker = attacker;
        this.victim = victim;
        this.directVictim = directVictim;
        this.decision = decision;
    }

    public @Nullable ServerPlayer getAttacker() { return attacker; }
    public @Nullable ServerPlayer getVictim() { return victim; }
    public Entity getDirectVictim() { return directVictim; }
    public CombatDecision getDecision() { return decision; }
    public DenialReason getReason() { return decision.reason(); }
    public boolean isIndirect() { return decision.indirect(); }
}
