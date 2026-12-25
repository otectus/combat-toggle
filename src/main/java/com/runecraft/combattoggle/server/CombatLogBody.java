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
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.UUID;

import static com.runecraft.combattoggle.CombatToggle.MODID;

/**
 * Hardened {@code combatLogAction = KEEP_BODY} stand-in handler.
 *
 * <p>Inventory safety invariants:
 * <ul>
 *   <li>Never spawns for dead, dying, or spectator players.</li>
 *   <li>Respects {@code keepInventory=true} (refuses to strip/drop inventory; caller keeps frozen tag).</li>
 *   <li>Never overwrites an already-outstanding record for the same player UUID.</li>
 *   <li>Persists custody record and confirms entity spawn <em>before</em> clearing player inventory.</li>
 *   <li>Marks {@code looted=true} and nulls {@code inventory} <em>before</em> spawning item entities on
 *       body death so re-entrant death hooks can never double-drop.</li>
 *   <li>Orphaned stand-in entities loaded from chunks after their owner already recovered are discarded
 *       safely on first tick without dropping anything.</li>
 *   <li>Merges recovered items safely on login without overwriting unexpected items.</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = MODID)
public final class CombatLogBody {

    private CombatLogBody() {}

    private static final String TAG_OWNER = "ct_body_owner";
    private static final String TAG_EXPIRY = "ct_body_expiry";

    /**
     * Attempts to spawn a lootable stand-in for a disconnecting combat-tagged player.
     *
     * @return true if a body was spawned and took custody of the inventory
     */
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
        body.finalizeSpawn(level, level.getCurrentDifficultyAt(body.blockPosition()), MobSpawnType.COMMAND, null, null);
        body.setNoAi(true);
        body.setPersistenceRequired();
        body.setCustomName(Component.translatable("combattoggle.entity.body", player.getScoreboardName()));
        body.setCustomNameVisible(true);
        body.setBaby(false);
        body.setHealth(Math.max(1.0F, (float) (player.getHealth() * settings.combatLogBodyHealthMultiplier())));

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

        // Clear player inventory ONLY after both entity spawn and SavedData record succeeded.
        player.getInventory().clearContent();

        if (settings.auditLog()) {
            CombatToggle.LOGGER.info("[audit] actor=SELF target={} ({}) origin=COMBAT_LOG change=body_spawned lifetime={}s",
                    player.getScoreboardName(), player.getUUID(), lifetime / 20L);
        }
        return true;
    }

    /** Settles any outstanding body at login before other login mutations run. */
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

        if (record.looted || record.inventory == null) {
            ServerFeedback.tell(player, Component.translatable("combattoggle.msg.body_looted"));
        } else {
            restoreInventorySafely(player, record.inventory);
            ServerFeedback.tell(player, Component.translatable("combattoggle.msg.body_recovered"));
        }
        data.remove(player.getUUID());
    }

    /**
     * Restores stored inventory without overwriting any unexpected items already in the player's
     * slots (if the player's inventory is empty, loads slots verbatim; otherwise merges cleanly).
     */
    static void restoreInventorySafely(ServerPlayer player, ListTag saved) {
        Inventory inv = player.getInventory();
        if (inv.isEmpty()) {
            inv.load(saved);
            return;
        }
        // Merge slot-by-slot; any collision goes into free inventory space or drops at player's feet.
        for (int i = 0; i < saved.size(); i++) {
            CompoundTag entry = saved.getCompound(i);
            ItemStack stack = ItemStack.of(entry);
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

    @SubscribeEvent
    public static void onBodyTick(LivingEvent.LivingTickEvent event) {
        if (!(event.getEntity() instanceof Zombie body)) return;
        if (body.level().isClientSide()) return;
        CompoundTag persist = body.getPersistentData();
        if (!persist.hasUUID(TAG_OWNER)) return;

        MinecraftServer server = body.getServer();
        if (server == null) return;

        UUID ownerId = persist.getUUID(TAG_OWNER);
        CombatLogBodyData data = CombatLogBodyData.get(server);
        CombatLogBodyData.Record record = data.get(ownerId);

        // Orphan check: if owner already reconnected and recovered while this chunk was unloaded, discard immediately.
        if (record == null || record.looted || !body.getUUID().equals(record.bodyEntityId)) {
            body.discard();
            return;
        }

        long nowTick = GameClock.now(server);
        if (nowTick >= persist.getLong(TAG_EXPIRY)) {
            record.bodyEntityId = null;
            data.touch();
            body.discard();
        }
    }

    /** Only real players may damage a stand-in body (sunlight, fall damage, mobs cannot destroy loot). */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onBodyAttacked(LivingAttackEvent event) {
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

        // Flip record state BEFORE dropping items so a re-entrant death hook can never double-drop.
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
        for (int i = 0; i < inventory.size(); i++) {
            ItemStack stack = ItemStack.of(inventory.getCompound(i));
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
