package com.runecraft.combattoggle.server;

import com.runecraft.combattoggle.common.ServerRules;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraftforge.common.util.FakePlayer;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Authoritative, cycle-safe, depth-bounded player attribution for attackers, victims, pets, mounts,
 * projectiles, explosions, and lingering clouds on Forge 1.19.2.
 *
 * <p>Key 1.19.2 correctness guarantees:
 * <ul>
 *   <li>{@link FakePlayer} is explicitly excluded and never impersonates human opt-in.</li>
 *   <li>{@link AbstractHorse#getOwnerUUID()} is explicitly handled because {@code AbstractHorse}
 *       does <em>not</em> implement {@code OwnableEntity} in Minecraft 1.19.2!</li>
 *   <li>Ownership walks are cycle-guarded and capped at {@link #MAX_DEPTH} hops without forcing
 *       chunk loads.</li>
 *   <li>Offline owners of tamed pets/mounts fail closed when {@code protectOfflineOwnersPets=true}.</li>
 *   <li>Launch coordinates snapshotted by {@link OwnerSnapshotEvents} are preserved for cross-border checks.</li>
 * </ul>
 */
public final class DamageAttribution {

    private static final int MAX_DEPTH = 8;

    private DamageAttribution() {}

    public record LaunchOrigin(String dimension, double x, double y, double z) {}

    public record AttributedActor(
            @Nullable ServerPlayer onlinePlayer,
            @Nullable UUID ownerUuid,
            boolean indirect,
            @Nullable LaunchOrigin launchOrigin
    ) {
        public boolean hasPlayerOrigin() {
            return onlinePlayer != null || ownerUuid != null;
        }
    }

    public record AttributedVictim(
            @Nullable ServerPlayer onlinePlayer,
            @Nullable UUID ownerUuid,
            Entity directEntity,
            boolean indirect,
            boolean offlineOwnerProtected
    ) {
        public boolean hasProtectedSubject() {
            return onlinePlayer != null || offlineOwnerProtected;
        }
    }

    public static boolean isRealPlayer(@Nullable Entity e) {
        return e instanceof ServerPlayer && !(e instanceof FakePlayer);
    }

    /** Resolves an attacker from a {@link DamageSource}, preserving launch origin and offline UUIDs. */
    public static AttributedActor resolveAttacker(DamageSource source, @Nullable ServerLevel level) {
        if (source == null) {
            return new AttributedActor(null, null, false, null);
        }
        Entity direct = source.getDirectEntity();
        Entity root = source.getEntity();

        LaunchOrigin launch = readLaunchOrigin(direct);
        if (launch == null) launch = readLaunchOrigin(root);

        // 1. Direct or root entity chain resolution
        ServerPlayer player = resolvePlayerOwner(root);
        boolean indirect = player != null && root != player;
        if (player == null) {
            player = resolvePlayerOwner(direct);
            indirect = player != null && direct != player;
        }
        if (player != null) {
            if (direct != null && direct != player) indirect = true;
            return new AttributedActor(player, player.getUUID(), indirect, launch);
        }

        // 2. Offline player owner UUID (e.g. projectile/pet/summon whose owner logged out)
        UUID offlineUuid = resolveOwnerUuid(direct);
        if (offlineUuid == null) offlineUuid = resolveOwnerUuid(root);
        if (offlineUuid != null) {
            ServerPlayer online = lookupOnline(level, offlineUuid);
            if (online != null && !(online instanceof FakePlayer)) {
                return new AttributedActor(online, offlineUuid, true, launch);
            }
            return new AttributedActor(null, offlineUuid, true, launch);
        }

        return new AttributedActor(null, null, false, launch);
    }

    /** Resolves a victim entity to its human player or pet/mount owner. */
    public static AttributedVictim resolveVictim(Entity victimEntity) {
        if (victimEntity == null) {
            return new AttributedVictim(null, null, null, false, false);
        }
        if (victimEntity instanceof ServerPlayer sp) {
            if (sp instanceof FakePlayer) {
                return new AttributedVictim(null, null, victimEntity, false, false);
            }
            return new AttributedVictim(sp, sp.getUUID(), victimEntity, false, false);
        }

        ServerRules.Rules rules = ServerRules.get();
        if (!rules.protectPeacePlayersPets) {
            return new AttributedVictim(null, null, victimEntity, false, false);
        }

        // 1. Check direct owner chain (OwnableEntity, AbstractHorse, modded summons)
        ServerPlayer owner = resolvePlayerOwner(victimEntity);
        if (owner != null) {
            return new AttributedVictim(owner, owner.getUUID(), victimEntity, true, false);
        }

        // 2. Check offline owner UUID (tameable wolf/cat/parrot, tamed AbstractHorse, Recruits)
        UUID ownerUuid = resolveOwnerUuid(victimEntity);
        if (ownerUuid != null) {
            ServerLevel sl = victimEntity.level instanceof ServerLevel s ? s : null;
            ServerPlayer online = lookupOnline(sl, ownerUuid);
            if (online != null && !(online instanceof FakePlayer)) {
                return new AttributedVictim(online, ownerUuid, victimEntity, true, false);
            }
            return new AttributedVictim(null, ownerUuid, victimEntity, true, rules.protectOfflineOwnersPets);
        }

        // 3. Check mounted human passenger (unowned horse/boat/strider currently ridden by a player)
        for (Entity passenger : victimEntity.getPassengers()) {
            if (passenger instanceof ServerPlayer sp && !(sp instanceof FakePlayer)) {
                return new AttributedVictim(sp, sp.getUUID(), victimEntity, true, false);
            }
        }

        return new AttributedVictim(null, null, victimEntity, false, false);
    }

    /**
     * Cycle-safe, depth-bounded ownership traversal returning the owning real {@link ServerPlayer},
     * or null if none is online or the entity is owned by a {@link FakePlayer}.
     */
    public static @Nullable ServerPlayer resolvePlayerOwner(@Nullable Entity start) {
        if (start == null) return null;
        if (start instanceof ServerPlayer sp) {
            return sp instanceof FakePlayer ? null : sp;
        }
        Set<Integer> visited = null;
        Entity cursor = start;
        ServerLevel sl = start.level instanceof ServerLevel s ? s : null;

        for (int depth = 0; depth < MAX_DEPTH && cursor != null; depth++) {
            if (cursor instanceof ServerPlayer sp) {
                return sp instanceof FakePlayer ? null : sp;
            }
            if (visited == null) visited = new HashSet<>(4);
            if (!visited.add(cursor.getId())) return null; // cycle guard

            Entity next = stepOwnerEntity(cursor, sl);
            if (next == null) {
                UUID uid = directOwnerUuid(cursor);
                if (uid != null) {
                    ServerPlayer online = lookupOnline(sl, uid);
                    if (online != null && !(online instanceof FakePlayer)) return online;
                }
                return null;
            }
            cursor = next;
        }
        return null;
    }

    /** Resolves an owner UUID from an entity (even if the owner is currently offline). */
    public static @Nullable UUID resolveOwnerUuid(@Nullable Entity start) {
        if (start == null) return null;
        if (start instanceof ServerPlayer sp) {
            return sp instanceof FakePlayer ? null : sp.getUUID();
        }
        Set<Integer> visited = null;
        Entity cursor = start;
        ServerLevel sl = start.level instanceof ServerLevel s ? s : null;

        for (int depth = 0; depth < MAX_DEPTH && cursor != null; depth++) {
            if (cursor instanceof ServerPlayer sp) {
                return sp instanceof FakePlayer ? null : sp.getUUID();
            }
            if (visited == null) visited = new HashSet<>(4);
            if (!visited.add(cursor.getId())) return null;

            UUID directUuid = directOwnerUuid(cursor);
            if (directUuid != null) return directUuid;

            Entity next = stepOwnerEntity(cursor, sl);
            if (next == null) return null;
            cursor = next;
        }
        return null;
    }

    private static @Nullable Entity stepOwnerEntity(Entity entity, @Nullable ServerLevel sl) {
        if (entity instanceof Projectile proj) {
            return proj.getOwner();
        }
        if (entity instanceof PrimedTnt tnt) {
            return tnt.getOwner();
        }
        if (entity instanceof AreaEffectCloud cloud) {
            return cloud.getOwner();
        }
        if (entity instanceof OwnableEntity owned) {
            Entity owner = owned.getOwner();
            if (owner != null) return owner;
        }
        if (entity instanceof AbstractHorse horse) {
            UUID uid = horse.getOwnerUUID();
            if (uid != null) return lookupOnline(sl, uid);
        }
        Entity compat = ModCompatOwners.resolveModdedOwnerEntity(entity);
        if (compat != null) return compat;

        return null;
    }

    private static @Nullable UUID directOwnerUuid(Entity entity) {
        if (entity instanceof OwnableEntity owned) {
            UUID uid = owned.getOwnerUUID();
            if (uid != null) return uid;
        }
        if (entity instanceof AbstractHorse horse) {
            UUID uid = horse.getOwnerUUID();
            if (uid != null) return uid;
        }
        UUID compatUuid = ModCompatOwners.resolveModdedOwnerUuid(entity);
        if (compatUuid != null) return compatUuid;

        CompoundTag data = entity.getPersistentData();
        if (data.hasUUID(OwnerSnapshotEvents.TAG_OWNER_UUID)) {
            return data.getUUID(OwnerSnapshotEvents.TAG_OWNER_UUID);
        }
        return null;
    }

    public static @Nullable LaunchOrigin readLaunchOrigin(@Nullable Entity entity) {
        if (entity == null) return null;
        CompoundTag data = entity.getPersistentData();
        if (!data.contains(OwnerSnapshotEvents.TAG_LAUNCH_DIM)) return null;
        return new LaunchOrigin(
                data.getString(OwnerSnapshotEvents.TAG_LAUNCH_DIM),
                data.getDouble(OwnerSnapshotEvents.TAG_LAUNCH_X),
                data.getDouble(OwnerSnapshotEvents.TAG_LAUNCH_Y),
                data.getDouble(OwnerSnapshotEvents.TAG_LAUNCH_Z));
    }

    private static @Nullable ServerPlayer lookupOnline(@Nullable ServerLevel level, UUID uuid) {
        if (level == null || uuid == null) return null;
        MinecraftServer server = level.getServer();
        if (server != null) {
            ServerPlayer sp = server.getPlayerList().getPlayer(uuid);
            if (sp != null) return sp;
        }
        return level.getPlayerByUUID(uuid) instanceof ServerPlayer sp ? sp : null;
    }
}
