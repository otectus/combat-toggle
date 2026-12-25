package com.runecraft.combattoggle.events;

import com.runecraft.combattoggle.api.CombatDecision;
import com.runecraft.combattoggle.config.CTConfig;
import com.runecraft.combattoggle.config.ServerSettings;
import com.runecraft.combattoggle.data.CombatToggleData;
import com.runecraft.combattoggle.server.CombatPolicyService;
import com.runecraft.combattoggle.server.DamageAttribution;
import com.runecraft.combattoggle.util.GameClock;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.entity.vehicle.MinecartTNT;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.event.entity.living.MobEffectEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

import static com.runecraft.combattoggle.CombatToggle.MODID;

/**
 * Indirect PvP vector gates: harmful splash/lingering potions, area-effect clouds, fishing hooks,
 * end crystals, TNT minecarts, primed TNT, respawn anchors, and Nether/End beds.
 *
 * <p>Every gate delegates to the single authoritative {@link CombatPolicyService} rather than
 * maintaining separate PvP rules.
 */
@Mod.EventBusSubscriber(modid = MODID)
public final class IndirectCombatGateEvents {

    private static final double SPLASH_X = 4.0D;
    private static final double SPLASH_Y = 2.0D;
    private static final double CLOUD_SEARCH_RADIUS = 8.0D;

    private static final long EXPLOSION_TTL_TICKS = 40L;
    private static final double EXPLOSION_RADIUS_SQ = 12.0D * 12.0D;
    private static final int MAX_RECENT_INTERACTIONS = 128;

    private record ExplosionAttribution(
            UUID playerId,
            boolean snapshotCombat,
            ResourceKey<Level> dimension,
            double x, double y, double z,
            long tick
    ) {}

    private static final List<ExplosionAttribution> RECENT_EXPLOSIONS = new ArrayList<>();

    private IndirectCombatGateEvents() {}

    public static void pruneExplosions(long nowTick) {
        if (RECENT_EXPLOSIONS.isEmpty()) return;
        RECENT_EXPLOSIONS.removeIf(a -> (nowTick - a.tick()) > EXPLOSION_TTL_TICKS);
    }

    public static void clearAll() {
        RECENT_EXPLOSIONS.clear();
    }

    // ------------------------------------------------ potions & fishing hooks

    @SubscribeEvent
    public static void onProjectileImpact(ProjectileImpactEvent event) {
        Entity projectile = event.getProjectile();
        if (!(projectile.level() instanceof ServerLevel level)) return;

        // Record crystal / TNT minecart projectile hits for explosion attribution
        if (event.getRayTraceResult() instanceof EntityHitResult hit && isExplosive(hit.getEntity())) {
            DamageAttribution.Attribution shooter = DamageAttribution.resolveEntityOwner(level.getServer(), projectile);
            if (shooter.isPlayer()) {
                recordExplosionInteraction(level, shooter.playerId(),
                        shooter.isOnline()
                                ? CombatToggleData.find(shooter.online()).map(CombatToggleData::isEnabled).orElse(false)
                                : shooter.snapshotCombat(),
                        hit.getEntity().getX(), hit.getEntity().getY(), hit.getEntity().getZ());
            }
        }

        if (!CTConfig.server().gatePotionsAndHooks()) return;

        if (projectile instanceof ThrownPotion potion) {
            handlePotionImpact(event, level, potion);
        } else if (projectile instanceof FishingHook hook) {
            handleFishingHook(event, level, hook);
        }
    }

    private static void handlePotionImpact(ProjectileImpactEvent event, ServerLevel level, ThrownPotion potion) {
        if (!isHarmfulPotion(potion.getItem())) return;
        MinecraftServer server = level.getServer();
        DamageAttribution.Attribution thrower = DamageAttribution.resolveEntityOwner(server, potion);
        if (!thrower.isPlayer()) return;

        AABB splash = potion.getBoundingBox().inflate(SPLASH_X, SPLASH_Y, SPLASH_X);
        List<ServerPlayer> nearby = level.getEntitiesOfClass(ServerPlayer.class, splash);
        for (ServerPlayer victim : nearby) {
            if (victim.getUUID().equals(thrower.playerId())) continue;
            DamageAttribution.Attribution victimAttr = new DamageAttribution.Attribution(
                    DamageAttribution.Kind.ONLINE_PLAYER, victim.getUUID(), victim, false, null);
            CombatDecision decision = CombatPolicyService.evaluateAttributed(
                    server, level, thrower, victimAttr, victim, false, null);
            if (decision.isDenied()) {
                event.setImpactResult(ProjectileImpactEvent.ImpactResult.STOP_AT_CURRENT_NO_DAMAGE);
                potion.discard();
                CombatEnforcementEvents.reportDenied(thrower.online(), victim, victim, decision, null);
                return;
            }
        }
    }

    private static void handleFishingHook(ProjectileImpactEvent event, ServerLevel level, FishingHook hook) {
        if (!(event.getRayTraceResult() instanceof EntityHitResult hit)) return;
        MinecraftServer server = level.getServer();
        DamageAttribution.Attribution angler = DamageAttribution.resolveEntityOwner(server, hook);
        if (!angler.isPlayer()) return;

        ServerSettings settings = CTConfig.server();
        Entity target = hit.getEntity();
        DamageAttribution.Attribution victimAttr = DamageAttribution.resolveProtectedVictim(
                server, target, settings.protectPeacePlayersPets(), settings.protectOfflineOwnersPets());
        if (!victimAttr.isPlayer()) return;

        boolean indirect = !(target instanceof ServerPlayer);
        CombatDecision decision = CombatPolicyService.evaluateAttributed(
                server, level, angler, victimAttr, target, indirect, null);
        if (decision.isDenied()) {
            event.setImpactResult(ProjectileImpactEvent.ImpactResult.STOP_AT_CURRENT_NO_DAMAGE);
            hook.discard();
            CombatEnforcementEvents.reportDenied(angler.online(), victimAttr.online(), target, decision, null);
        }
    }

    @SubscribeEvent
    public static void onEffectApplicable(MobEffectEvent.Applicable event) {
        ServerSettings settings = CTConfig.server();
        if (!settings.gatePotionsAndHooks()) return;

        LivingEntity target = event.getEntity();
        if (!(target.level() instanceof ServerLevel level)) return;
        MobEffectInstance instance = event.getEffectInstance();
        if (instance == null || instance.getEffect().getCategory() != MobEffectCategory.HARMFUL) return;

        MinecraftServer server = level.getServer();
        DamageAttribution.Attribution victimAttr = DamageAttribution.resolveProtectedVictim(
                server, target, settings.protectPeacePlayersPets(), settings.protectOfflineOwnersPets());
        if (!victimAttr.isPlayer()) return;

        AABB search = target.getBoundingBox().inflate(CLOUD_SEARCH_RADIUS);
        for (AreaEffectCloud cloud : level.getEntitiesOfClass(AreaEffectCloud.class, search)) {
            DamageAttribution.Attribution owner = DamageAttribution.resolveEntityOwner(server, cloud);
            if (!owner.isPlayer() || owner.playerId().equals(victimAttr.playerId())) continue;
            CombatDecision decision = CombatPolicyService.evaluateAttributed(
                    server, level, owner, victimAttr, target, !(target instanceof ServerPlayer), null);
            if (decision.isDenied()) {
                event.setResult(Event.Result.DENY);
                return;
            }
        }
    }

    private static boolean isHarmfulPotion(ItemStack stack) {
        for (MobEffectInstance effect : PotionUtils.getMobEffects(stack)) {
            if (effect.getEffect().getCategory() == MobEffectCategory.HARMFUL) return true;
        }
        return false;
    }

    // --------------------------------------------------- explosion attribution

    @SubscribeEvent
    public static void onAttackExplosive(AttackEntityEvent event) {
        Entity target = event.getTarget();
        if (target.level() instanceof ServerLevel level && isExplosive(target)) {
            recordPlayerExplosion(level, event.getEntity(), target.getX(), target.getY(), target.getZ());
        }
    }

    @SubscribeEvent
    public static void onInteractExplosive(PlayerInteractEvent.EntityInteract event) {
        Entity target = event.getTarget();
        if (target.level() instanceof ServerLevel level && isExplosive(target)) {
            recordPlayerExplosion(level, event.getEntity(), target.getX(), target.getY(), target.getZ());
        }
    }

    @SubscribeEvent
    public static void onRightClickExplosiveBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        BlockPos pos = event.getPos();
        BlockState state = level.getBlockState(pos);
        boolean anchor = state.getBlock() instanceof RespawnAnchorBlock && !level.dimensionType().respawnAnchorWorks();
        boolean bed = state.getBlock() instanceof BedBlock && !level.dimensionType().bedWorks();
        if (anchor || bed) {
            recordPlayerExplosion(level, event.getEntity(), pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D);
        }
    }

    private static void recordPlayerExplosion(ServerLevel level, Player player, double x, double y, double z) {
        if (player instanceof FakePlayer) return;
        boolean combat = CombatToggleData.find(player).map(CombatToggleData::isEnabled).orElse(false);
        recordExplosionInteraction(level, player.getUUID(), combat, x, y, z);
    }

    private static void recordExplosionInteraction(ServerLevel level, UUID playerId, boolean combat,
                                                   double x, double y, double z) {
        long nowTick = GameClock.now(level.getServer());
        if (RECENT_EXPLOSIONS.size() >= MAX_RECENT_INTERACTIONS) {
            pruneExplosions(nowTick);
            if (RECENT_EXPLOSIONS.size() >= MAX_RECENT_INTERACTIONS) {
                RECENT_EXPLOSIONS.remove(0);
            }
        }
        RECENT_EXPLOSIONS.add(new ExplosionAttribution(playerId, combat, level.dimension(), x, y, z, nowTick));
    }

    private static boolean isExplosive(Entity entity) {
        return entity instanceof EndCrystal || entity instanceof MinecartTNT;
    }

    @SubscribeEvent
    public static void onExplosionDetonate(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        List<Entity> affected = event.getAffectedEntities();
        if (affected.isEmpty()) return;

        MinecraftServer server = level.getServer();
        ServerSettings settings = CTConfig.server();
        if (!settings.isDimensionActive(level.dimension().location().toString())) return;

        long nowTick = GameClock.now(server);
        DamageAttribution.Attribution sourceAttr = resolveExplosionSource(server, level, event);

        Iterator<Entity> it = affected.iterator();
        while (it.hasNext()) {
            Entity entity = it.next();
            DamageAttribution.Attribution victimAttr = DamageAttribution.resolveProtectedVictim(
                    server, entity, settings.protectPeacePlayersPets(), settings.protectOfflineOwnersPets());
            if (!victimAttr.isPlayer()) continue;

            DamageAttribution.Attribution attackerAttr = sourceAttr.isPlayer()
                    ? sourceAttr
                    : lookupRecentAttribution(server, level, entity, nowTick);

            if (!attackerAttr.isPlayer()) {
                if (settings.blockUnattributedExplosionsNearPeace() && entity instanceof ServerPlayer sp) {
                    if (!CombatPolicyService.effectiveModeFor(sp).effectiveCombat()) {
                        it.remove();
                    }
                }
                continue;
            }

            boolean indirect = !(entity instanceof ServerPlayer);
            CombatDecision decision = CombatPolicyService.evaluateAttributed(
                    server, level, attackerAttr, victimAttr, entity, indirect, null);
            if (decision.isDenied()) {
                it.remove();
                CombatEnforcementEvents.reportDenied(attackerAttr.online(), victimAttr.online(), entity, decision, null);
            }
        }
    }

    private static DamageAttribution.Attribution resolveExplosionSource(MinecraftServer server,
                                                                        ServerLevel level,
                                                                        ExplosionEvent.Detonate event) {
        Entity direct = event.getExplosion().getDirectSourceEntity();
        if (direct != null) {
            DamageAttribution.Attribution fromDirect = DamageAttribution.resolveEntityOwner(server, direct);
            if (fromDirect.isPlayer()) return fromDirect;
        }
        LivingEntity indirectMob = event.getExplosion().getIndirectSourceEntity();
        if (indirectMob != null) {
            return DamageAttribution.resolveEntityOwner(server, indirectMob);
        }
        return DamageAttribution.Attribution.UNATTRIBUTED;
    }

    private static DamageAttribution.Attribution lookupRecentAttribution(MinecraftServer server,
                                                                         ServerLevel level,
                                                                         Entity near,
                                                                         long nowTick) {
        if (RECENT_EXPLOSIONS.isEmpty()) return DamageAttribution.Attribution.UNATTRIBUTED;
        ResourceKey<Level> dim = level.dimension();
        ExplosionAttribution best = null;
        for (int i = RECENT_EXPLOSIONS.size() - 1; i >= 0; i--) {
            ExplosionAttribution a = RECENT_EXPLOSIONS.get(i);
            if (!a.dimension().equals(dim)) continue;
            if ((nowTick - a.tick()) > EXPLOSION_TTL_TICKS) continue;
            double dx = a.x() - near.getX();
            double dy = a.y() - near.getY();
            double dz = a.z() - near.getZ();
            if ((dx * dx + dy * dy + dz * dz) > EXPLOSION_RADIUS_SQ) continue;
            if (best == null || a.tick() > best.tick()) best = a;
        }
        if (best == null) return DamageAttribution.Attribution.UNATTRIBUTED;
        DamageAttribution.LaunchOrigin origin = new DamageAttribution.LaunchOrigin(
                dim.location().toString(), best.x(), best.y(), best.z());
        ServerPlayer online = server.getPlayerList().getPlayer(best.playerId());
        if (online != null) {
            return new DamageAttribution.Attribution(
                    DamageAttribution.Kind.ONLINE_PLAYER, best.playerId(), online, false, origin);
        }
        return new DamageAttribution.Attribution(
                DamageAttribution.Kind.OFFLINE_PLAYER, best.playerId(), null, best.snapshotCombat(), origin);
    }
}
