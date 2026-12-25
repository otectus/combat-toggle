package com.runecraft.combattoggle.server;

import com.runecraft.combattoggle.api.CombatDecision;
import com.runecraft.combattoggle.api.CombatVerdict;
import com.runecraft.combattoggle.api.DenialReason;
import com.runecraft.combattoggle.common.ServerRules;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.event.entity.living.MobEffectEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;
import java.util.UUID;

import static com.runecraft.combattoggle.CombatToggle.MODID;

/**
 * Gates non-damage PvP vectors (splash/lingering potions, fishing hooks, and lingering clouds)
 * through {@link CombatPolicyService} and {@link DamageAttribution}.
 */
@Mod.EventBusSubscriber(modid = MODID)
public final class ProjectileGate {

    private ProjectileGate() {}

    private static final double SPLASH_X = 4.0D;
    private static final double SPLASH_Y = 2.0D;
    private static final double CLOUD_SEARCH_RADIUS = 8.0D;

    @SubscribeEvent
    public static void onProjectileImpact(ProjectileImpactEvent event) {
        if (!ServerRules.get().gatePotionsAndHooks) return;
        Entity projectile = event.getProjectile();
        if (!(projectile.level instanceof ServerLevel sl)) return;

        if (projectile instanceof ThrownPotion potion) {
            handlePotion(event, potion, sl);
        } else if (projectile instanceof FishingHook hook) {
            handleHook(event, hook, sl);
        }
    }

    private static void handlePotion(ProjectileImpactEvent event, ThrownPotion potion, ServerLevel sl) {
        if (!CombatPolicyService.isDimensionActive(sl)) return;
        if (!isHarmful(potion.getItem())) return;

        ServerPlayer thrower = DamageAttribution.resolvePlayerOwner(potion);
        UUID throwerUuid = thrower != null ? thrower.getUUID() : DamageAttribution.resolveOwnerUuid(potion);
        if (thrower == null && throwerUuid == null) return;

        DamageAttribution.LaunchOrigin origin = DamageAttribution.readLaunchOrigin(potion);
        AABB splash = potion.getBoundingBox().inflate(SPLASH_X, SPLASH_Y, SPLASH_X);
        List<ServerPlayer> nearby = sl.getEntitiesOfClass(ServerPlayer.class, splash);
        for (ServerPlayer victim : nearby) {
            if (!DamageAttribution.isRealPlayer(victim)) continue;
            if (throwerUuid != null && throwerUuid.equals(victim.getUUID())) continue;

            if (thrower == null) {
                // Offline thrower: fail closed if victim is not freely in combat
                if (!CombatPolicyService.effectiveMode(victim).effectiveCombat()) {
                    event.setCanceled(true);
                    potion.discard();
                    return;
                }
                continue;
            }

            CombatDecision decision = CombatEnforcementEvents.evaluateExternal(thrower, victim, origin);
            if (decision.isDenied()) {
                event.setCanceled(true);
                potion.discard();
                CombatEnforcementEvents.reportExternalBlock(thrower, victim, victim, decision);
                return;
            }
        }
    }

    private static void handleHook(ProjectileImpactEvent event, FishingHook hook, ServerLevel sl) {
        if (!(event.getRayTraceResult() instanceof EntityHitResult hit)) return;
        if (!CombatPolicyService.isDimensionActive(sl)) return;

        ServerPlayer angler = DamageAttribution.resolvePlayerOwner(hook);
        if (angler == null) return;

        Entity target = hit.getEntity();
        DamageAttribution.AttributedVictim victim = DamageAttribution.resolveVictim(target);
        if (!victim.hasProtectedSubject()) return;
        if (angler.getUUID().equals(victim.ownerUuid())) return;

        if (victim.onlinePlayer() == null && victim.offlineOwnerProtected()) {
            event.setCanceled(true);
            hook.discard();
            CombatDecision offline = new CombatDecision(
                    CombatVerdict.DENY, DenialReason.VICTIM_PEACE,
                    false, false, false, false, null, null, null, null,
                    angler.getUUID(), victim.ownerUuid(), true, false, false, false);
            CombatEnforcementEvents.reportExternalBlock(angler, null, target, offline);
            return;
        }

        if (victim.onlinePlayer() == null) return;
        DamageAttribution.LaunchOrigin origin = DamageAttribution.readLaunchOrigin(hook);
        CombatDecision decision = CombatEnforcementEvents.evaluateExternal(angler, victim.onlinePlayer(), origin);
        if (decision.isDenied()) {
            event.setCanceled(true);
            hook.discard();
            CombatEnforcementEvents.reportExternalBlock(angler, victim.onlinePlayer(), target, decision);
        }
    }

    @SubscribeEvent
    public static void onEffectApplicable(MobEffectEvent.Applicable event) {
        if (!ServerRules.get().gatePotionsAndHooks) return;
        LivingEntity target = event.getEntity();
        if (!(target instanceof ServerPlayer victim) || !DamageAttribution.isRealPlayer(victim)) return;
        MobEffectInstance instance = event.getEffectInstance();
        if (instance == null || instance.getEffect().getCategory() != MobEffectCategory.HARMFUL) return;
        if (!(victim.level instanceof ServerLevel sl) || !CombatPolicyService.isDimensionActive(sl)) return;

        AABB search = victim.getBoundingBox().inflate(CLOUD_SEARCH_RADIUS);
        for (AreaEffectCloud cloud : sl.getEntitiesOfClass(AreaEffectCloud.class, search)) {
            ServerPlayer owner = DamageAttribution.resolvePlayerOwner(cloud);
            UUID ownerUuid = owner != null ? owner.getUUID() : DamageAttribution.resolveOwnerUuid(cloud);
            if (owner == null && ownerUuid == null) continue;
            if (ownerUuid != null && ownerUuid.equals(victim.getUUID())) continue;

            if (owner == null) {
                if (!CombatPolicyService.effectiveMode(victim).effectiveCombat()) {
                    event.setResult(Event.Result.DENY);
                    return;
                }
                continue;
            }

            DamageAttribution.LaunchOrigin origin = DamageAttribution.readLaunchOrigin(cloud);
            CombatDecision decision = CombatEnforcementEvents.evaluateExternal(owner, victim, origin);
            if (decision.isDenied()) {
                event.setResult(Event.Result.DENY);
                return;
            }
        }
    }

    private static boolean isHarmful(ItemStack stack) {
        for (MobEffectInstance effect : PotionUtils.getMobEffects(stack)) {
            if (effect.getEffect().getCategory() == MobEffectCategory.HARMFUL) return true;
        }
        return false;
    }
}
