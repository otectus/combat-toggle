package com.runecraft.combattoggle.server;

import com.runecraft.combattoggle.api.CombatDecision;
import com.runecraft.combattoggle.common.ServerRules;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.UUID;

import static com.runecraft.combattoggle.CombatToggle.MODID;

/**
 * Prevents player-owned pets, wolves, and summons from acquiring or holding retaliatory PvP targets
 * against protected players or protected players' pets.
 *
 * <p>Wild mobs and unowned NPCs are completely unaffected, and owned pets remain free to defend
 * their owners against hostile PvE mobs or lawful Combat-mode opponents.
 */
@Mod.EventBusSubscriber(modid = MODID)
public final class PetAggressionService {

    private PetAggressionService() {}

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onLivingChangeTarget(LivingChangeTargetEvent event) {
        if (!ServerRules.get().suppressPetPvpTargeting) return;
        LivingEntity mob = event.getEntity();
        LivingEntity newTarget = event.getNewTarget();
        if (newTarget == null || !(mob.level instanceof ServerLevel sl)) return;
        if (!CombatPolicyService.isDimensionActive(sl)) return;

        // Only act when the targeting entity is owned by a player (never block PvE mob targeting).
        ServerPlayer petOwner = DamageAttribution.resolvePlayerOwner(mob);
        UUID petOwnerUuid = petOwner != null ? petOwner.getUUID() : DamageAttribution.resolveOwnerUuid(mob);
        if (petOwner == null && petOwnerUuid == null) return;

        // Only act when the target is a player or a player's protected pet/mount (never block pet PvE).
        DamageAttribution.AttributedVictim victim = DamageAttribution.resolveVictim(newTarget);
        if (!victim.hasProtectedSubject()) return;

        // Pet targeting its own owner shouldn't happen; leave to vanilla.
        if (petOwnerUuid != null && petOwnerUuid.equals(victim.ownerUuid())) return;

        boolean deny;
        if (petOwner == null || victim.onlinePlayer() == null) {
            deny = true; // offline owner: fail closed
        } else {
            CombatDecision decision = CombatPolicyService.evaluatePlayers(petOwner, victim.onlinePlayer(), true, null, null);
            deny = decision.isDenied();
        }

        if (deny) {
            event.setNewTarget(null);
            event.setCanceled(true);
            clearRetaliationState(mob, newTarget);
        }
    }

    /** Clears stale retaliatory anger/revenge memory when an unauthorized attack is blocked. */
    public static void clearRetaliationState(LivingEntity mob, LivingEntity protectedTarget) {
        if (mob == null) return;
        if (mob instanceof Mob m && m.getTarget() == protectedTarget) {
            m.setTarget(null);
        }
        if (mob.getLastHurtByMob() == protectedTarget) {
            mob.setLastHurtByMob(null);
        }
        if (mob instanceof NeutralMob neutral) {
            if (protectedTarget == null || neutral.isAngryAt(protectedTarget)) {
                neutral.stopBeingAngry();
            }
        }
    }
}
