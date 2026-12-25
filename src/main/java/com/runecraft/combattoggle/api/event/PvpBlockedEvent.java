package com.runecraft.combattoggle.api.event;

import com.runecraft.combattoggle.api.CombatDecision;
import com.runecraft.combattoggle.api.DenialReason;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.eventbus.api.Event;
import org.jetbrains.annotations.Nullable;

/**
 * Informational: Combat Toggle just refused a PvP interaction. Not cancellable — by the time this
 * fires the interaction is already stopped.
 */
public class PvpBlockedEvent extends Event {

    /** Why the interaction was refused. Preserves all 2.0.0 constants verbatim. */
    public enum Reason {
        /** The attacker is in Peace mode. */
        ATTACKER_PEACE,
        /** The victim is in Peace mode and {@code requireBothCombatEnabled} is on. */
        VICTIM_PEACE,
        /** The victim is inside their post-respawn protection window. */
        RESPAWN_PROTECTION,
        /** A {@code FORCE_PEACE} region covers one of the parties. */
        REGION,
        /** One of the parties is inside {@code spawnSafeRadius}. */
        SPAWN_SAFE_ZONE,
        // --- 2.1.0 additions
        BOTH_PEACE,
        ARENA_CROSS_BORDER,
        ARENA_ONLY_WORLD,
        ARENA_GROUP_DENIED,
        ARENA_ENTRY_GRACE,
        FRIENDLY_FIRE_DISABLED,
        OFFLINE_OWNER_PROTECTED,
        BLOCKED_DAMAGE_TYPE,
        VANILLA_PVP_DISABLED;

        public static Reason fromDenial(DenialReason denial) {
            if (denial == null) return VICTIM_PEACE;
            return switch (denial) {
                case ATTACKER_PEACE -> ATTACKER_PEACE;
                case VICTIM_PEACE -> VICTIM_PEACE;
                case BOTH_PEACE -> BOTH_PEACE;
                case RESPAWN_PROTECTION -> RESPAWN_PROTECTION;
                case SAFE_REGION -> REGION;
                case SPAWN_SAFE_ZONE -> SPAWN_SAFE_ZONE;
                case ARENA_CROSS_BORDER -> ARENA_CROSS_BORDER;
                case ARENA_ONLY_WORLD -> ARENA_ONLY_WORLD;
                case ARENA_GROUP_DENIED -> ARENA_GROUP_DENIED;
                case ARENA_ENTRY_GRACE -> ARENA_ENTRY_GRACE;
                case FRIENDLY_FIRE_DISABLED -> FRIENDLY_FIRE_DISABLED;
                case BLOCKED_DAMAGE_TYPE -> BLOCKED_DAMAGE_TYPE;
                case VANILLA_PVP_DISABLED -> VANILLA_PVP_DISABLED;
                case NONE -> VICTIM_PEACE;
            };
        }
    }

    private final ServerPlayer attacker;
    private final @Nullable ServerPlayer victim;
    private final Entity directVictim;
    private final Reason reason;
    private final @Nullable DenialReason denialReason;
    private final @Nullable CombatDecision decision;

    /** 2.0.0 binary-compatible constructor. */
    public PvpBlockedEvent(ServerPlayer attacker, ServerPlayer victim, Entity directVictim, Reason reason) {
        this(attacker, victim, directVictim, reason, null, null);
    }

    public PvpBlockedEvent(ServerPlayer attacker, @Nullable ServerPlayer victim, Entity directVictim,
                           Reason reason, @Nullable DenialReason denialReason, @Nullable CombatDecision decision) {
        this.attacker = attacker;
        this.victim = victim;
        this.directVictim = directVictim;
        this.reason = reason;
        this.denialReason = denialReason;
        this.decision = decision;
    }

    public ServerPlayer getAttacker() { return attacker; }

    public @Nullable ServerPlayer getVictim() { return victim; }

    public Entity getDirectVictim() { return directVictim; }

    public Reason getReason() { return reason; }

    public @Nullable DenialReason getDenialReason() { return denialReason; }

    public @Nullable CombatDecision getDecision() { return decision; }

    /** True when the blocked hit landed on a pet or mount rather than the player themselves. */
    public boolean isIndirect() { return directVictim != victim; }
}
