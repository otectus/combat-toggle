package com.runecraft.combattoggle.server;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.neoforged.neoforge.common.util.FakePlayer;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Resolves the player responsible for a damage source, entity, or protected pet/mount.
 *
 * <p>Guarantees:
 * <ul>
 *   <li>Cycle-safe and depth-bounded ({@link #MAX_OWNER_DEPTH}) with zero allocation on the common
 *       direct-hit and mob-hit paths.</li>
 *   <li>Never forces chunk loads and never trusts a detached {@code ServerPlayer} reference.</li>
 *   <li>Excludes Forge {@link FakePlayer}s so automation never impersonates human opt-in.</li>
 *   <li>Stamps owner UUID, preferred mode, and launch-origin coordinates onto delayed carriers
 *       (projectiles, primed TNT, area-effect clouds) so cross-border arena shots and mid-flight
 *       disconnects remain decidable.</li>
 *   <li>Resolves offline owners of owned pets/summons fail-closed as {@link Kind#OFFLINE_PLAYER}
 *       rather than silently degrading established player-owned entities to environmental damage.</li>
 * </ul>
 */
public final class DamageAttribution {

    /** How confidently an actor could be traced to a player. */
    public enum Kind {
        /** No player is responsible: environmental damage, mob damage, or a Forge fake player. */
        UNATTRIBUTED,
        /** A currently-connected human player is responsible; live state is authoritative. */
        ONLINE_PLAYER,
        /** A disconnected player is responsible; mode comes from spawn snapshot or fail-closed Peace. */
        OFFLINE_PLAYER
    }

    /** Spawn-time launch origin captured on delayed carriers for cross-border policy evaluation. */
    public record LaunchOrigin(String dimensionId, double x, double y, double z) {}

    /**
     * Resolved player attribution.
     *
     * @param kind           how the player was identified
     * @param playerId       responsible player UUID, or null when {@link Kind#UNATTRIBUTED}
     * @param online         live player instance, non-null only for {@link Kind#ONLINE_PLAYER}
     * @param snapshotCombat owner's saved preference at spawn time (for offline delayed carriers; false = fail-closed Peace)
     * @param launchOrigin   captured launch position for projectiles/TNT/clouds, or null
     */
    public record Attribution(
            Kind kind,
            @Nullable UUID playerId,
            @Nullable ServerPlayer online,
            boolean snapshotCombat,
            @Nullable LaunchOrigin launchOrigin
    ) {
        /** Backward-compatible 4-arg constructor preserved for binary/source compatibility. */
        public Attribution(Kind kind, @Nullable UUID playerId, @Nullable ServerPlayer online, boolean snapshotCombat) {
            this(kind, playerId, online, snapshotCombat, null);
        }

        public static final Attribution UNATTRIBUTED =
                new Attribution(Kind.UNATTRIBUTED, null, null, false, null);

        public boolean isPlayer() {
            return kind != Kind.UNATTRIBUTED;
        }

        public boolean isOnline() {
            return kind == Kind.ONLINE_PLAYER && online != null;
        }
    }

    private static final int MAX_OWNER_DEPTH = 8;

    private static final String KEY_OWNER = "combattoggle_owner";
    private static final String KEY_OWNER_COMBAT = "combattoggle_owner_combat";
    private static final String KEY_LAUNCH_DIM = "combattoggle_launch_dim";
    private static final String KEY_LAUNCH_X = "combattoggle_launch_x";
    private static final String KEY_LAUNCH_Y = "combattoggle_launch_y";
    private static final String KEY_LAUNCH_Z = "combattoggle_launch_z";

    private DamageAttribution() {}

    public static boolean isDelayedCarrier(DamageSource source) {
        if (source == null) return false;
        return canCarrySnapshot(source.getDirectEntity()) || canCarrySnapshot(source.getEntity());
    }

    public static boolean canCarrySnapshot(@Nullable Entity entity) {
        return entity instanceof Projectile || entity instanceof PrimedTnt || entity instanceof AreaEffectCloud;
    }

    /** Stamps owner UUID, preferred mode, and launch-origin coordinates onto a delayed carrier. */
    public static void writeSnapshot(Entity entity, ServerPlayer owner, boolean combatMode) {
        if (entity == null || owner == null || isFake(owner)) return;
        CompoundTag data = entity.getPersistentData();
        data.putUUID(KEY_OWNER, owner.getUUID());
        data.putBoolean(KEY_OWNER_COMBAT, combatMode);
        if (owner.level() instanceof ServerLevel sl) {
            data.putString(KEY_LAUNCH_DIM, sl.dimension().location().toString());
        }
        data.putDouble(KEY_LAUNCH_X, owner.getX());
        data.putDouble(KEY_LAUNCH_Y, owner.getY());
        data.putDouble(KEY_LAUNCH_Z, owner.getZ());
    }

    public static @Nullable LaunchOrigin readLaunchOrigin(@Nullable Entity entity) {
        if (!canCarrySnapshot(entity)) return null;
        CompoundTag data = entity.getPersistentData();
        if (!data.contains(KEY_LAUNCH_DIM)) return null;
        return new LaunchOrigin(
                data.getString(KEY_LAUNCH_DIM),
                data.getDouble(KEY_LAUNCH_X),
                data.getDouble(KEY_LAUNCH_Y),
                data.getDouble(KEY_LAUNCH_Z));
    }

    private static Optional<UUID> readSnapshotOwner(@Nullable Entity entity) {
        if (!canCarrySnapshot(entity)) return Optional.empty();
        CompoundTag data = entity.getPersistentData();
        if (!data.hasUUID(KEY_OWNER)) return Optional.empty();
        return Optional.of(data.getUUID(KEY_OWNER));
    }

    private static boolean readSnapshotCombat(@Nullable Entity entity) {
        return canCarrySnapshot(entity) && entity.getPersistentData().getBoolean(KEY_OWNER_COMBAT);
    }

    /** Resolves the player behind a {@link DamageSource}. Never throws and never returns a FakePlayer. */
    public static Attribution resolve(MinecraftServer server, DamageSource source) {
        if (server == null || source == null) return Attribution.UNATTRIBUTED;
        Entity direct = source.getDirectEntity();
        Entity cause = source.getEntity();
        if (direct == null && cause == null) return Attribution.UNATTRIBUTED;

        LaunchOrigin origin = readLaunchOrigin(direct);
        if (origin == null) origin = readLaunchOrigin(cause);

        // 1. Live Player entity walk (excluding FakePlayers)
        Optional<ServerPlayer> livePlayer = walkToRealPlayer(server, cause)
                .or(() -> walkToRealPlayer(server, direct));
        if (livePlayer.isPresent()) {
            ServerPlayer online = livePlayer.get();
            return new Attribution(Kind.ONLINE_PLAYER, online.getUUID(), online, false, origin);
        }

        // If the cause/direct entity was explicitly a FakePlayer (e.g. Create deployer), defer to vanilla.
        if (cause instanceof FakePlayer || direct instanceof FakePlayer) {
            return Attribution.UNATTRIBUTED;
        }

        // 2. Spawn-time snapshot on delayed carrier (projectile / TNT / area-effect cloud)
        Optional<Attribution> fromSnapshot = snapshotAttribution(server, direct, cause, origin);
        if (fromSnapshot.isPresent()) return fromSnapshot.get();

        // 3. Owned entity (wolf, cat, modded summon, recruit) whose owner may be online OR offline!
        Optional<UUID> ownerId = walkToOwnerId(cause).or(() -> walkToOwnerId(direct));
        if (ownerId.isPresent()) {
            UUID uid = ownerId.get();
            ServerPlayer online = findOnlinePlayer(server, uid);
            if (online != null) {
                return new Attribution(Kind.ONLINE_PLAYER, uid, online, false, origin);
            }
            // Established player-owned entity whose owner disconnected: fail-closed Peace rather than
            // treating the pet as an unowned wild mob that bypasses PvP protection.
            return new Attribution(Kind.OFFLINE_PLAYER, uid, null, false, origin);
        }

        return Attribution.UNATTRIBUTED;
    }

    /**
     * Resolves the player owner of a non-damage entity (e.g. a pet/summon acquiring a target, or a
     * thrown potion/fishing hook/area cloud). Never loads chunks.
     */
    public static Attribution resolveEntityOwner(MinecraftServer server, @Nullable Entity entity) {
        if (server == null || entity == null) return Attribution.UNATTRIBUTED;
        if (entity instanceof FakePlayer) return Attribution.UNATTRIBUTED;
        if (entity instanceof ServerPlayer sp) {
            ServerPlayer live = confirmOnline(server, sp);
            return live != null
                    ? new Attribution(Kind.ONLINE_PLAYER, live.getUUID(), live, false, null)
                    : Attribution.UNATTRIBUTED;
        }

        LaunchOrigin origin = readLaunchOrigin(entity);
        Optional<ServerPlayer> livePlayer = walkToRealPlayer(server, entity);
        if (livePlayer.isPresent()) {
            ServerPlayer online = livePlayer.get();
            return new Attribution(Kind.ONLINE_PLAYER, online.getUUID(), online, false, origin);
        }

        Optional<Attribution> snap = snapshotAttribution(server, entity, null, origin);
        if (snap.isPresent()) return snap.get();

        Optional<UUID> ownerId = walkToOwnerId(entity);
        if (ownerId.isPresent()) {
            UUID uid = ownerId.get();
            ServerPlayer online = findOnlinePlayer(server, uid);
            if (online != null) {
                return new Attribution(Kind.ONLINE_PLAYER, uid, online, false, origin);
            }
            return new Attribution(Kind.OFFLINE_PLAYER, uid, null, false, origin);
        }
        return Attribution.UNATTRIBUTED;
    }

    /**
     * Resolves the protected player responsible for a victim entity (the player themselves, an owned
     * pet/mount/summon, or whoever is currently riding the entity).
     */
    public static Attribution resolveProtectedVictim(MinecraftServer server,
                                                     @Nullable Entity victimEntity,
                                                     boolean protectPets,
                                                     boolean protectOfflineOwnersPets) {
        if (server == null || victimEntity == null) return Attribution.UNATTRIBUTED;
        if (victimEntity instanceof FakePlayer) return Attribution.UNATTRIBUTED;
        if (victimEntity instanceof ServerPlayer sp) {
            ServerPlayer live = confirmOnline(server, sp);
            return live != null
                    ? new Attribution(Kind.ONLINE_PLAYER, live.getUUID(), live, false, null)
                    : Attribution.UNATTRIBUTED;
        }
        if (!protectPets) return Attribution.UNATTRIBUTED;

        // Check passenger rider first (attacking a mount someone is actively riding)
        for (Entity passenger : victimEntity.getPassengers()) {
            if (passenger instanceof ServerPlayer sp && !isFake(sp)) {
                ServerPlayer live = confirmOnline(server, sp);
                if (live != null) {
                    return new Attribution(Kind.ONLINE_PLAYER, live.getUUID(), live, false, null);
                }
            }
        }

        // Owned pet / tamed horse / modded summon / recruit
        Optional<ServerPlayer> liveOwner = walkToRealPlayer(server, victimEntity);
        if (liveOwner.isPresent()) {
            ServerPlayer online = liveOwner.get();
            return new Attribution(Kind.ONLINE_PLAYER, online.getUUID(), online, false, null);
        }

        Optional<UUID> ownerId = walkToOwnerId(victimEntity);
        if (ownerId.isPresent()) {
            UUID uid = ownerId.get();
            ServerPlayer online = findOnlinePlayer(server, uid);
            if (online != null) {
                return new Attribution(Kind.ONLINE_PLAYER, uid, online, false, null);
            }
            if (protectOfflineOwnersPets) {
                return new Attribution(Kind.OFFLINE_PLAYER, uid, null, false, null);
            }
        }

        return Attribution.UNATTRIBUTED;
    }

    private static Optional<Attribution> snapshotAttribution(MinecraftServer server,
                                                             @Nullable Entity direct,
                                                             @Nullable Entity cause,
                                                             @Nullable LaunchOrigin origin) {
        Entity carrier = readSnapshotOwner(direct).isPresent() ? direct
                : readSnapshotOwner(cause).isPresent() ? cause
                : null;
        if (carrier == null) return Optional.empty();

        UUID ownerId = readSnapshotOwner(carrier).orElseThrow();
        ServerPlayer online = findOnlinePlayer(server, ownerId);
        if (online != null) {
            return Optional.of(new Attribution(Kind.ONLINE_PLAYER, ownerId, online, false, origin));
        }
        return Optional.of(new Attribution(Kind.OFFLINE_PLAYER, ownerId, null, readSnapshotCombat(carrier), origin));
    }

    private static Optional<ServerPlayer> walkToRealPlayer(MinecraftServer server, @Nullable Entity start) {
        Entity current = start;
        Set<UUID> visited = null;
        for (int depth = 0; current != null && depth < MAX_OWNER_DEPTH; depth++) {
            if (current instanceof FakePlayer) return Optional.empty();
            if (current instanceof Player player) {
                ServerPlayer live = confirmOnline(server, player);
                return Optional.ofNullable(live);
            }
            Entity next = nextOwner(current);
            if (next == null) return Optional.empty();
            if (visited == null) visited = new HashSet<>();
            if (!visited.add(current.getUUID())) return Optional.empty();
            current = next;
        }
        return Optional.empty();
    }

    private static Optional<UUID> walkToOwnerId(@Nullable Entity start) {
        Entity current = start;
        Set<UUID> visited = null;
        for (int depth = 0; current != null && depth < MAX_OWNER_DEPTH; depth++) {
            if (current instanceof OwnableEntity owned && owned.getOwnerUUID() != null) {
                return Optional.of(owned.getOwnerUUID());
            }
            UUID compatId = ModCompatOwners.resolveOwnerUuid(current);
            if (compatId != null) {
                return Optional.of(compatId);
            }
            Entity next = nextOwner(current);
            if (next == null) return Optional.empty();
            if (visited == null) visited = new HashSet<>();
            if (!visited.add(current.getUUID())) return Optional.empty();
            current = next;
        }
        return Optional.empty();
    }

    private static @Nullable Entity nextOwner(Entity entity) {
        if (entity instanceof Projectile projectile) return projectile.getOwner();
        if (entity instanceof PrimedTnt tnt) return tnt.getOwner();
        if (entity instanceof AreaEffectCloud cloud) return cloud.getOwner();
        if (entity instanceof OwnableEntity owned) return owned.getOwner();
        return ModCompatOwners.resolveLiveOwner(entity);
    }

    private static boolean isFake(Entity entity) {
        return entity instanceof FakePlayer;
    }

    /**
     * Confirms {@code player} is a live non-FakePlayer. Checks {@code server.getPlayerList()} first,
     * and also accepts a live non-FakePlayer {@code ServerPlayer} directly attached to a level (e.g.
     * isolated GameTest harness players) only if not removed and capability-valid.
     */
    private static @Nullable ServerPlayer confirmOnline(MinecraftServer server, Player player) {
        if (player instanceof FakePlayer) return null;
        ServerPlayer listed = server.getPlayerList().getPlayer(player.getUUID());
        if (listed != null) return listed;
        if (player instanceof ServerPlayer sp && !sp.isRemoved()
                && com.runecraft.combattoggle.data.CombatToggleData.find(sp).isPresent()) {
            return sp;
        }
        return null;
    }

    private static @Nullable ServerPlayer findOnlinePlayer(MinecraftServer server, UUID uuid) {
        return server.getPlayerList().getPlayer(uuid);
    }
}
