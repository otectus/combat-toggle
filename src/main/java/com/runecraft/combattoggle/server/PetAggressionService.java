package com.runecraft.combattoggle.server;

import com.runecraft.combattoggle.api.CombatDecision;
import com.runecraft.combattoggle.config.CTConfig;
import com.runecraft.combattoggle.config.ServerSettings;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

import static com.runecraft.combattoggle.CombatToggle.MODID;

/**
 * Prevents player-owned pets, mounts, and supported modded summons from acquiring or retaining
 * hostile AI targets against protected players or their owned entities.
 *
 * <p>Uses the exact same {@link CombatPolicyService} decision as damage enforcement so target
 * acquisition, retaliation, and attack authorization always agree. Never interferes with PvE
 * (pets defending against zombies, skeletons, pillagers, etc.).
 */
@Mod.EventBusSubscriber(modid = MODID)
public final class PetAggressionService {

    private static final double CLEAR_RADIUS = 32.0D;

    private PetAggressionService() {}

    @SubscribeEvent
    public static void onLivingChangeTarget(LivingChangeTargetEvent event) {
        ServerSettings settings = CTConfig.server();
        if (!settings.suppressPetPvpTargeting()) return;

        LivingEntity newTarget = event.getNewTarget();
        if (newTarget == null) return;
        if (!(event.getEntity() instanceof Mob mob)) return;
        if (!(mob.level() instanceof ServerLevel level)) return;

        MinecraftServer server = level.getServer();

        // Fast exit for non-owned wild mobs (zombies, skeletons, wild wolves, NPCs without player owner).
        DamageAttribution.Attribution mobOwner = DamageAttribution.resolveEntityOwner(server, mob);
        if (!mobOwner.isPlayer()) return;

        // Only evaluate player-related targets (players or protected player-owned pets/mounts).
        // Normal PvE targets (hostile mobs, wild animals) exit here untouched.
        DamageAttribution.Attribution victimOwner = DamageAttribution.resolveProtectedVictim(
                server, newTarget, settings.protectPeacePlayersPets(), settings.protectOfflineOwnersPets());
        if (!victimOwner.isPlayer()) return;

        // Never allow a pet to target its own owner (or another pet of the same owner via PvP check).
        if (mobOwner.playerId().equals(victimOwner.playerId())) {
            event.setNewTarget(null);
            clearAngerIfMatching(mob, victimOwner.playerId());
            return;
        }

        boolean indirect = !(newTarget instanceof ServerPlayer);
        CombatDecision decision = CombatPolicyService.evaluateAttributed(
                server, level, mobOwner, victimOwner, newTarget, indirect, null);

        if (decision.isDenied()) {
            event.setNewTarget(null);
            clearAngerIfMatching(mob, victimOwner.playerId());
            CombatMetrics.petTargetBlocked();
        }
    }

    /**
     * Defence-in-depth when an owned mob's attack was denied at {@code LivingAttackEvent}: clears
     * stale target and neutral-mob anger so a wolf does not keep chasing a protected player forever.
     */
    public static void clearMobTargetOnBlockedAttack(@Nullable Entity attackerEntity, @Nullable UUID protectedOwnerId) {
        if (!(attackerEntity instanceof Mob mob)) return;
        if (mob.getTarget() != null) {
            mob.setTarget(null);
        }
        clearAngerIfMatching(mob, protectedOwnerId);
    }

    /**
     * Selectively clears disallowed PvP targets on nearby owned mobs when a player switches to
     * Peace mode or enters a safe zone. Leaves valid PvE targets untouched.
     */
    public static void clearDisallowedTargetsNear(ServerPlayer player) {
        if (player == null || !CTConfig.server().suppressPetPvpTargeting()) return;
        ServerLevel level = player.serverLevel();
        MinecraftServer server = level.getServer();
        ServerSettings settings = CTConfig.server();
        UUID playerId = player.getUUID();

        AABB area = player.getBoundingBox().inflate(CLEAR_RADIUS);
        List<Mob> nearby = level.getEntitiesOfClass(Mob.class, area, m -> m.getTarget() != null);
        for (Mob mob : nearby) {
            DamageAttribution.Attribution mobOwner = DamageAttribution.resolveEntityOwner(server, mob);
            if (!mobOwner.isPlayer()) continue;

            LivingEntity target = mob.getTarget();
            if (target == null) continue;
            DamageAttribution.Attribution targetOwner = DamageAttribution.resolveProtectedVictim(
                    server, target, settings.protectPeacePlayersPets(), settings.protectOfflineOwnersPets());
            if (!targetOwner.isPlayer()) continue;

            // Only touch mobs owned by this player OR targeting this player/their pets.
            if (!playerId.equals(mobOwner.playerId()) && !playerId.equals(targetOwner.playerId())) continue;

            CombatDecision decision = CombatPolicyService.evaluateAttributed(
                    server, level, mobOwner, targetOwner, target, !(target instanceof ServerPlayer), null);
            if (decision.isDenied()) {
                mob.setTarget(null);
                clearAngerIfMatching(mob, targetOwner.playerId());
            }
        }
    }

    private static void clearAngerIfMatching(Mob mob, @Nullable UUID targetId) {
        if (!(mob instanceof NeutralMob neutral)) return;
        UUID angryAt = neutral.getPersistentAngerTarget();
        if (angryAt != null && (targetId == null || angryAt.equals(targetId))) {
            neutral.stopBeingAngry();
        }
    }
}
