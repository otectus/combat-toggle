package com.runecraft.combattoggle.events;

import com.runecraft.combattoggle.data.CombatToggleData;
import com.runecraft.combattoggle.server.DamageAttribution;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import static com.runecraft.combattoggle.CombatToggle.MODID;

/**
 * Stamps owner UUID, preferred mode, and launch coordinates onto delayed carriers (projectiles,
 * primed TNT, and lingering area-effect clouds) at spawn time.
 */
@Mod.EventBusSubscriber(modid = MODID)
public final class OwnerSnapshotEvents {

    private OwnerSnapshotEvents() {}

    @SubscribeEvent
    public static void onEntityJoinLevel(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()) return;

        Entity entity = event.getEntity();
        Entity owner;
        if (entity instanceof Projectile projectile) {
            owner = projectile.getOwner();
        } else if (entity instanceof PrimedTnt tnt) {
            owner = tnt.getOwner();
        } else if (entity instanceof AreaEffectCloud cloud) {
            owner = cloud.getOwner();
        } else {
            return;
        }

        if (!(owner instanceof ServerPlayer player) || owner instanceof FakePlayer) return;

        CombatToggleData.find(player).ifPresent(data ->
                DamageAttribution.writeSnapshot(entity, player, data.isEnabled()));
    }
}
