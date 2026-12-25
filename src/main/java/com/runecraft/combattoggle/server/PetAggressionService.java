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
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

import static com.runecraft.combattoggle.CombatToggle.MODID;

/**
 * Prevents player-owned pets, mounts, and supported modded summons from acquiring or retaining
 * hostile AI targets against protected players or their owned entities on NeoForge 1.21.1.
 */
@EventBusSubscriber(modid = MODID)
public final class PetAggressionService {

    private static final double CLEAR_RADIUS = 32.0D;

    private PetAggressionService() {}

    @SubscribeEvent
    public static void onLivingChangeTarget(LivingChangeTargetEvent event) {
        ServerSettings settings = CTConfig.server();
        if (!settings.suppressPetPvpTargeting()) return;

        LivingEntity newTarget = event.getNewAboutToBeSetTarget();
        if (newTarget == null) return;
        if (!(event.getEntity() instanceof Mob mob)) return;
        if (!(mob.level() instanceof ServerLevel level)) return;

        MinecraftServer server = level.getServer();

        DamageAttribution.Attribution mobOwner = DamageAttribution.resolveEntityOwner(server, mob);
        if (!mobOwner.isPlayer()) return;

        DamageAttribution.Attribution victimOwner = DamageAttribution.resolveProtectedVictim(
                server, newTarget, settings.protectPeacePlayersPets(), settings.protectOfflineOwnersPets());
        if (!victimOwner.isPlayer()) return;

        if (mobOwner.playerId().equals(victimOwner.playerId())) {
            event.setNewAboutToBeSetTarget(null);
            clearAngerIfMatching(mob, victimOwner.playerId());
            return;
        }

        boolean indirect = !(newTarget instanceof ServerPlayer);
        CombatDecision decision = CombatPolicyService.evaluateAttributed(
                server, level, mobOwner, victimOwner, newTarget, indirect, null);

        if (decision.isDenied()) {
            event.setNewAboutToBeSetTarget(null);
            clearAngerIfMatching(mob, victimOwner.playerId());
            CombatMetrics.petTargetBlocked();
        }
    }

    public static void clearMobTargetOnBlockedAttack(@Nullable Entity attackerEntity, @Nullable UUID protectedOwnerId) {
        if (!(attackerEntity instanceof Mob mob)) return;
        if (mob.getTarget() != null) {
            mob.setTarget(null);
        }
        clearAngerIfMatching(mob, protectedOwnerId);
    }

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
