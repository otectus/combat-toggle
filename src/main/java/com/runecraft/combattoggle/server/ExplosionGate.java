package com.runecraft.combattoggle.server;

import com.runecraft.combattoggle.api.CombatDecision;
import com.runecraft.combattoggle.api.CombatVerdict;
import com.runecraft.combattoggle.api.DenialReason;
import com.runecraft.combattoggle.common.ServerRules;
import com.runecraft.combattoggle.util.GameClock;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.MinecartTNT;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

import static com.runecraft.combattoggle.CombatToggle.MODID;

/**
 * Gates explosion PvP (end crystals, TNT minecarts, primed TNT, respawn anchors, Nether/End beds)
 * through {@link CombatPolicyService} and {@link DamageAttribution}.
 */
@Mod.EventBusSubscriber(modid = MODID)
public final class ExplosionGate {

    private ExplosionGate() {}

    private static final long ATTRIBUTION_TTL_TICKS = 40L;
    private static final double ATTRIBUTION_RADIUS = 12.0D;
    private static final double ATTRIBUTION_RADIUS_SQ = ATTRIBUTION_RADIUS * ATTRIBUTION_RADIUS;

    private record Attribution(UUID player, ResourceKey<Level> dimension, double x, double y, double z, long tick) {}

    private static final List<Attribution> RECENT = new ArrayList<>();

    private static void record(Player player, Level level, double x, double y, double z) {
        if (level.isClientSide || player instanceof FakePlayer) return;
        RECENT.add(new Attribution(player.getUUID(), level.dimension(), x, y, z, GameClock.now(level)));
    }

    @SubscribeEvent
    public static void onAttackEntity(AttackEntityEvent event) {
        Entity target = event.getTarget();
        if (isExplosive(target)) {
            record(event.getEntity(), target.level, target.getX(), target.getY(), target.getZ());
        }
    }

    @SubscribeEvent
    public static void onProjectileImpact(ProjectileImpactEvent event) {
        if (!(event.getRayTraceResult() instanceof net.minecraft.world.phys.EntityHitResult hit)) return;
        Entity target = hit.getEntity();
        if (!isExplosive(target)) return;
        ServerPlayer shooter = DamageAttribution.resolvePlayerOwner(event.getProjectile());
        if (shooter != null) {
            record(shooter, target.level, target.getX(), target.getY(), target.getZ());
        }
    }

    @SubscribeEvent
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        Entity target = event.getTarget();
        if (isExplosive(target)) {
            record(event.getEntity(), target.level, target.getX(), target.getY(), target.getZ());
        }
    }

    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        Level level = event.getLevel();
        if (level.isClientSide) return;
        BlockPos pos = event.getPos();
        BlockState state = level.getBlockState(pos);
        boolean anchor = state.getBlock() instanceof RespawnAnchorBlock && !level.dimensionType().respawnAnchorWorks();
        boolean bed = state.getBlock() instanceof BedBlock && !level.dimensionType().bedWorks();
        if (anchor || bed) {
            record(event.getEntity(), level, pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D);
        }
    }

    private static boolean isExplosive(Entity entity) {
        return entity instanceof EndCrystal || entity instanceof MinecartTNT;
    }

    static void prune(long nowTick) {
        if (RECENT.isEmpty()) return;
        RECENT.removeIf(a -> (nowTick - a.tick()) > ATTRIBUTION_TTL_TICKS);
    }

    static void clearAll() {
        RECENT.clear();
    }

    @SubscribeEvent
    public static void onDetonate(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel sl)) return;
        if (!CombatPolicyService.isDimensionActive(sl)) return;

        List<Entity> affected = event.getAffectedEntities();
        if (affected.isEmpty()) return;

        ServerRules.Rules rules = ServerRules.get();
        LivingEntity sourceMob = event.getExplosion().getSourceMob();
        Entity exploder = event.getExplosion().getExploder();
        ServerPlayer sourcePlayer = DamageAttribution.resolvePlayerOwner(sourceMob != null ? sourceMob : exploder);
        DamageAttribution.LaunchOrigin launchOrigin = DamageAttribution.readLaunchOrigin(exploder);
        long nowTick = GameClock.now(sl);

        Iterator<Entity> iter = affected.iterator();
        while (iter.hasNext()) {
            Entity entity = iter.next();
            DamageAttribution.AttributedVictim victim = DamageAttribution.resolveVictim(entity);
            if (!victim.hasProtectedSubject()) continue;

            ServerPlayer responsible = sourcePlayer != null ? sourcePlayer : lookupAttribution(sl, entity, nowTick);

            if (responsible == null) {
                if (rules.blockUnattributedExplosionsNearPeace && victim.onlinePlayer() != null && !victim.indirect()) {
                    if (!CombatPolicyService.effectiveMode(victim.onlinePlayer()).effectiveCombat()) {
                        iter.remove();
                    }
                }
                continue;
            }

            if (responsible.getUUID().equals(victim.ownerUuid())) continue;

            if (victim.onlinePlayer() == null && victim.offlineOwnerProtected()) {
                iter.remove();
                CombatDecision offline = new CombatDecision(
                        CombatVerdict.DENY, DenialReason.VICTIM_PEACE,
                        false, false, false, false, null, null, null, null,
                        responsible.getUUID(), victim.ownerUuid(), true, false, false, false);
                CombatEnforcementEvents.reportExternalBlock(responsible, null, entity, offline);
                continue;
            }

            if (victim.onlinePlayer() == null) continue;
            CombatDecision decision = CombatEnforcementEvents.evaluateExternal(responsible, victim.onlinePlayer(), launchOrigin);
            if (decision.isDenied()) {
                iter.remove();
                CombatEnforcementEvents.reportExternalBlock(responsible, victim.onlinePlayer(), entity, decision);
            }
        }
    }

    private static ServerPlayer lookupAttribution(ServerLevel level, Entity near, long nowTick) {
        if (RECENT.isEmpty()) return null;
        ResourceKey<Level> dim = level.dimension();
        Attribution best = null;
        for (int i = RECENT.size() - 1; i >= 0; i--) {
            Attribution a = RECENT.get(i);
            if (a.dimension() != dim) continue;
            if ((nowTick - a.tick()) > ATTRIBUTION_TTL_TICKS) continue;
            double dx = a.x() - near.getX();
            double dy = a.y() - near.getY();
            double dz = a.z() - near.getZ();
            if ((dx * dx + dy * dy + dz * dz) > ATTRIBUTION_RADIUS_SQ) continue;
            if (best == null || a.tick() > best.tick()) best = a;
        }
        if (best == null) return null;
        ServerPlayer sp = level.getServer().getPlayerList().getPlayer(best.player());
        return DamageAttribution.isRealPlayer(sp) ? sp : null;
    }
}
