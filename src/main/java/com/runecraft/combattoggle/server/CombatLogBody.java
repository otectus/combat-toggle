package com.runecraft.combattoggle.server;

import com.runecraft.combattoggle.CombatToggle;
import com.runecraft.combattoggle.config.CTConfig;
import com.runecraft.combattoggle.config.ServerSettings;
import com.runecraft.combattoggle.util.GameClock;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

import java.util.UUID;

import static com.runecraft.combattoggle.CombatToggle.MODID;

/**
 * Hardened {@code combatLogAction = KEEP_BODY} stand-in handler on NeoForge 1.21.1.
 */
@EventBusSubscriber(modid = MODID)
public final class CombatLogBody {

    private CombatLogBody() {}

    private static final String TAG_OWNER = "ct_body_owner";
    private static final String TAG_EXPIRY = "ct_body_expiry";

    public static boolean spawnFor(ServerPlayer player, long remainingTagTicks) {
        MinecraftServer server = player.getServer();
        if (server == null) return false;
        if (!player.isAlive() || player.isDeadOrDying() || player.isSpectator()) return false;

        ServerLevel level = player.serverLevel();
        if (level.getGameRules().getBoolean(GameRules.RULE_KEEPINVENTORY)) {
            CombatToggle.LOGGER.debug("Skipping KEEP_BODY for {} because keepInventory=true; tag remains frozen.",
                    player.getScoreboardName());
            return false;
        }

        CombatLogBodyData bodyData = CombatLogBodyData.get(server);
        if (bodyData.get(player.getUUID()) != null) {
            CombatToggle.LOGGER.warn("Outstanding combat-log body record already exists for {}; refusing to duplicate.",
                    player.getScoreboardName());
            return false;
        }

        ServerSettings settings = CTConfig.server();
        long lifetime = settings.combatLogBodyDurationSeconds() >= 0
                ? settings.combatLogBodyDurationSeconds() * 20L
                : remainingTagTicks;
        if (lifetime <= 0L) return false;

        ListTag inventory = player.getInventory().save(new ListTag());
        if (inventory.isEmpty()) return false;

        Zombie body = EntityType.ZOMBIE.create(level);
        if (body == null) return false;

        long nowTick = GameClock.now(server);
        long expiryTick = nowTick + lifetime;

        body.moveTo(player.getX(), player.getY(), player.getZ(), player.getYRot(), 0.0F);
        body.finalizeSpawn(level, level.getCurrentDifficultyAt(body.blockPosition()), MobSpawnType.COMMAND, null);
        body.setNoAi(true);
        body.setPersistenceRequired();
        body.setCustomName(Component.translatable("combattoggle.entity.body", player.getScoreboardName()));
        body.setCustomNameVisible(true);
        body.setBaby(false);
        body.setHealth(Math.max(1.0F, Math.min(body.getMaxHealth(),
                (float) (player.getHealth() * settings.combatLogBodyHealthMultiplier()))));

        for (EquipmentSlot slot : EquipmentSlot.values()) {
            body.setItemSlot(slot, player.getItemBySlot(slot).copy());
            body.setDropChance(slot, 0.0F);
        }

        CompoundTag persist = body.getPersistentData();
        persist.putUUID(TAG_OWNER, player.getUUID());
        persist.putLong(TAG_EXPIRY, expiryTick);

        if (!level.addFreshEntity(body)) {
            CombatToggle.LOGGER.warn("Failed to spawn KEEP_BODY stand-in for {}; keeping inventory on player.",
                    player.getScoreboardName());
            return false;
        }

        CombatLogBodyData.Record record = new CombatLogBodyData.Record();
        record.bodyEntityId = body.getUUID();
        record.expiryTick = expiryTick;
        record.inventory = inventory;
        record.looted = false;
        record.health = player.getHealth();
        bodyData.put(player.getUUID(), record);

        player.getInventory().clearContent();

        if (settings.auditLog()) {
            CombatToggle.LOGGER.info("[audit] actor=SELF target={} ({}) origin=COMBAT_LOG change=body_spawned lifetime={}s",
                    player.getScoreboardName(), player.getUUID(), lifetime / 20L);
        }
        return true;
    }

    public static void resolveOnLogin(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        if (server == null) return;
        CombatLogBodyData data = CombatLogBodyData.get(server);
        if (data.isEmpty()) return;

        CombatLogBodyData.Record record = data.get(player.getUUID());
        if (record == null) return;

        if (record.bodyEntityId != null) {
            Entity body = findEntity(server, record.bodyEntityId);
            if (body != null) body.discard();
        }

        ListTag saved = record.inventory;
        boolean looted = record.looted || saved == null;
        record.inventory = null;
        record.bodyEntityId = null;
        data.remove(player.getUUID());

        if (looted) {
            ServerFeedback.tell(player, Component.translatable("combattoggle.msg.body_looted"));
        } else {
            restoreInventorySafely(player, saved);
            ServerFeedback.tell(player, Component.translatable("combattoggle.msg.body_recovered"));
        }
    }

    static void restoreInventorySafely(ServerPlayer player, ListTag saved) {
        Inventory inv = player.getInventory();
        if (inv.isEmpty()) {
            inv.load(saved);
            return;
        }
        var registries = player.registryAccess();
        for (int i = 0; i < saved.size(); i++) {
            CompoundTag entry = saved.getCompound(i);
            ItemStack stack = ItemStack.parseOptional(registries, entry);
            if (stack.isEmpty()) continue;
            int slot = entry.getByte("Slot") & 255;
            if (slot < inv.items.size() && inv.items.get(slot).isEmpty()) {
                inv.items.set(slot, stack);
            } else if (slot >= 100 && slot < inv.armor.size() + 100 && inv.armor.get(slot - 100).isEmpty()) {
                inv.armor.set(slot - 100, stack);
            } else if (slot >= 150 && slot < inv.offhand.size() + 150 && inv.offhand.get(slot - 150).isEmpty()) {
                inv.offhand.set(slot - 150, stack);
            } else {
                inv.placeItemBackInInventory(stack);
            }
        }
    }

    /** Called once per second from {@link com.runecraft.combattoggle.events.CombatTagTickHandler}; O(active bodies). */
    public static void tickBodies(MinecraftServer server, long nowTick) {
        CombatLogBodyData data = CombatLogBodyData.get(server);
        if (data.isEmpty()) return;

        for (var entry : data.entriesSnapshot()) {
            CombatLogBodyData.Record record = entry.getValue();
            if (record.bodyEntityId == null) continue;
            if (nowTick >= record.expiryTick) {
                Entity body = findEntity(server, record.bodyEntityId);
                if (body != null) body.discard();
                record.bodyEntityId = null;
                data.touch();
            }
        }
    }

    /** Discard orphaned stand-in zombies immediately if a chunk loads after the owner recovered. */
    @SubscribeEvent
    public static void onBodyJoinLevel(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()) return;
        Entity entity = event.getEntity();
        if (!isBody(entity)) return;
        MinecraftServer server = entity.getServer();
        if (server == null) return;

        UUID ownerId = entity.getPersistentData().getUUID(TAG_OWNER);
        CombatLogBodyData data = CombatLogBodyData.get(server);
        CombatLogBodyData.Record record = data.get(ownerId);
        if (record == null || record.looted || !entity.getUUID().equals(record.bodyEntityId)) {
            entity.discard();
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onBodyAttacked(LivingIncomingDamageEvent event) {
        if (!isBody(event.getEntity())) return;
        MinecraftServer server = event.getEntity().getServer();
        if (server == null) return;
        DamageAttribution.Attribution attr = DamageAttribution.resolve(server, event.getSource());
        if (!attr.isOnline()) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onBodyDeath(LivingDeathEvent event) {
        LivingEntity entity = event.getEntity();
        if (!isBody(entity)) return;
        MinecraftServer server = entity.getServer();
        if (server == null) return;

        UUID ownerId = entity.getPersistentData().getUUID(TAG_OWNER);
        CombatLogBodyData data = CombatLogBodyData.get(server);
        CombatLogBodyData.Record record = data.get(ownerId);
        if (record == null || record.looted || record.inventory == null) return;
        if (record.bodyEntityId != null && !entity.getUUID().equals(record.bodyEntityId)) return;

        ListTag toDrop = record.inventory;
        record.inventory = null;
        record.looted = true;
        record.bodyEntityId = null;
        data.touch();

        dropInventory(entity, toDrop);

        DamageAttribution.Attribution killerAttr = DamageAttribution.resolve(server, event.getSource());
        ServerPlayer killer = killerAttr.online();
        if (killer != null) {
            ServerFeedback.tell(killer, Component.translatable("combattoggle.msg.body_killed",
                    entity.getDisplayName()));
        }
        if (CTConfig.server().auditLog()) {
            CombatToggle.LOGGER.info("[audit] actor={} target={} origin=COMBAT_LOG change=body_looted",
                    killer == null ? "UNKNOWN" : killer.getScoreboardName(), ownerId);
        }
    }

    public static boolean isBody(Entity entity) {
        return entity instanceof Zombie && entity.getPersistentData().hasUUID(TAG_OWNER);
    }

    private static void dropInventory(LivingEntity body, ListTag inventory) {
        var registries = body.registryAccess();
        for (int i = 0; i < inventory.size(); i++) {
            ItemStack stack = ItemStack.parseOptional(registries, inventory.getCompound(i));
            if (stack.isEmpty()) continue;
            ItemEntity item = new ItemEntity(body.level(), body.getX(), body.getY() + 0.5D, body.getZ(), stack);
            item.setDefaultPickUpDelay();
            body.level().addFreshEntity(item);
        }
    }

    private static Entity findEntity(MinecraftServer server, UUID entityId) {
        for (ServerLevel level : server.getAllLevels()) {
            Entity e = level.getEntity(entityId);
            if (e != null) return e;
        }
        return null;
    }
}
