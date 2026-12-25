package com.runecraft.combattoggle.server;

import net.minecraft.nbt.CompoundTag;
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
 * Snapshots launch coordinates and player owner UUID on projectiles, primed TNT, and lingering
 * clouds when they enter a server level.
 *
 * <p>This allows {@link DamageAttribution} and {@link CombatPolicyService} to evaluate both
 * launch-time and impact-time arena/safe-zone boundaries (e.g. an arrow fired from inside a safe
 * zone or forced arena that travels across the border) and to preserve attribution if the shooter
 * disconnects before impact.
 */
@Mod.EventBusSubscriber(modid = MODID)
public final class OwnerSnapshotEvents {

    public static final String TAG_LAUNCH_X = "ct_launch_x";
    public static final String TAG_LAUNCH_Y = "ct_launch_y";
    public static final String TAG_LAUNCH_Z = "ct_launch_z";
    public static final String TAG_LAUNCH_DIM = "ct_launch_dim";
    public static final String TAG_OWNER_UUID = "ct_owner_uuid";

    private OwnerSnapshotEvents() {}

    @SubscribeEvent
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()) return;
        Entity entity = event.getEntity();

        Entity owner = null;
        if (entity instanceof Projectile proj) {
            owner = proj.getOwner();
        } else if (entity instanceof PrimedTnt tnt) {
            owner = tnt.getOwner();
        } else if (entity instanceof AreaEffectCloud cloud) {
            owner = cloud.getOwner();
        } else {
            return;
        }

        CompoundTag data = entity.getPersistentData();
        if (!data.contains(TAG_LAUNCH_DIM)) {
            data.putDouble(TAG_LAUNCH_X, entity.getX());
            data.putDouble(TAG_LAUNCH_Y, entity.getY());
            data.putDouble(TAG_LAUNCH_Z, entity.getZ());
            data.putString(TAG_LAUNCH_DIM, event.getLevel().dimension().location().toString());
        }

        if (!data.hasUUID(TAG_OWNER_UUID) && owner != null) {
            ServerPlayer player = DamageAttribution.resolvePlayerOwner(owner);
            if (player != null && !(player instanceof FakePlayer)) {
                data.putUUID(TAG_OWNER_UUID, player.getUUID());
            }
        }
    }
}
