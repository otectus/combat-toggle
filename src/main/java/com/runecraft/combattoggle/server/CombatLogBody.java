package com.runecraft.combattoggle.server;

import com.runecraft.combattoggle.CombatToggle;
import com.runecraft.combattoggle.common.ServerRules;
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
 * Hardened {@code combatLogAction = KEEP_BODY} stand-in lifecycle with strict anti-dupe and
 * inventory-safety invariants:
 * <ul>
 *   <li>Skips dead/dying/spectator players, {@code keepInventory=true} worlds, and duplicate records.</li>
 *   <li>Moves inventory atomically (only clears player inventory after body spawn &amp; record save succeed).</li>
 *   <li>Clears stored inventory reference <em>before</em> dropping items on body death so double-death
 *       hooks can never duplicate loot.</li>
 *   <li>Safe merge on login: restores into empty slots and drops overflow safely at player's feet if
 *       slots were modified offline rather than overwriting items.</li>
 *   <li>Orphan stand-in zombies whose owner already reclaimed their record self-discard cleanly.</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = MODID)
public final class CombatLogBody {

    private CombatLogBody() {}

    private static final String TAG_OWNER = "ct_body_owner";
    private static final String TAG_EXPIRY = "ct_body_expiry";

    public static void spawnFor(ServerPlayer player, long remainingTagTicks) {
        if (player == null || !player.isAlive() || player.isDeadOrDying() || player.isSpectator()) return;
        MinecraftServer server = player.getServer();
        if (server == null) return;
        ServerLevel level = player.getLevel();
        if (level.getGameRules().getBoolean(GameRules.RULE_KEEPINVENTORY)) {
            CombatToggle.LOGGER.debug("Skipping KEEP_BODY for {} because keepInventory=true", player.getScoreboardName());
            return;
        }

        CombatLogBodyData bodyData = CombatLogBodyData.get(server);
        if (bodyData.get(player.getUUID()) != null) {
            CombatToggle.LOGGER.warn("Skipping duplicate KEEP_BODY spawn for {} (active record already exists)",
                    player.getScoreboardName());
            return;
        }

        ServerRules.Rules rules = ServerRules.get();
        long lifetime = rules.bodyDurationSeconds >= 0
                ? rules.bodyDurationSeconds * 20L
                : remainingTagTicks;
        if (lifetime <= 0) return;

        ListTag inventory = player.getInventory().save(new ListTag());
        if (inventory.isEmpty()) return;

        Zombie body = EntityType.ZOMBIE.create(level);
        if (body == null) return;

        long expiryTick = GameClock.now(server) + lifetime;
        body.moveTo(player.getX(), player.getY(), player.getZ(), player.getYRot(), 0.0F);
        body.finalizeSpawn(level, level.getCurrentDifficultyAt(body.blockPosition()), MobSpawnType.COMMAND, null, null);
        body.setNoAi(true);
        body.setPersistenceRequired();
        body.setCustomName(Component.translatable("combattoggle.entity.body", player.getScoreboardName()));
        body.setCustomNameVisible(true);
        body.setBaby(false);
        body.setHealth(Math.max(1.0F, Math.min(body.getMaxHealth(), (float) (player.getHealth() * rules.bodyHealthMultiplier))));

        for (EquipmentSlot slot : EquipmentSlot.values()) {
            body.setItemSlot(slot, player.getItemBySlot(slot).copy());
            body.setDropChance(slot, 0.0F);
        }

        CompoundTag persist = body.getPersistentData();
        persist.putUUID(TAG_OWNER, player.getUUID());
        persist.putLong(TAG_EXPIRY, expiryTick);

        if (!level.addFreshEntity(body)) {
            CombatToggle.LOGGER.warn("Failed to spawn KEEP_BODY stand-in for {}; keeping player inventory intact",
                    player.getScoreboardName());
            return;
        }

        CombatLogBodyData.Record record = new CombatLogBodyData.Record();
        record.bodyEntityId = body.getUUID();
        record.expiryTick = expiryTick;
        record.inventory = inventory;
        record.looted = false;
        record.health = player.getHealth();
        bodyData.put(player.getUUID(), record);

        // Only clear player inventory AFTER both entity spawn and SavedData persistence succeeded.
        player.getInventory().clearContent();

        CombatToggle.LOGGER.info("[audit] actor=SELF target={} origin=COMBAT_LOG change=body spawned for {}s",
                player.getScoreboardName(), lifetime / 20L);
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

        // Remove record before mutating inventory so re-entry cannot double-restore.
        ListTag savedInv = record.inventory;
        boolean wasLooted = record.looted || savedInv == null;
        record.inventory = null;
        record.bodyEntityId = null;
        data.remove(player.getUUID());

        if (wasLooted) {
            ServerFeedback.tell(player, Component.translatable("combattoggle.msg.body_looted"));
        } else {
            restoreInventorySafely(player, savedInv);
            ServerFeedback.tell(player, Component.translatable("combattoggle.msg.body_recovered"));
        }
    }

    /** Restores saved items into player inventory without overwriting any existing items. */
    private static void restoreInventorySafely(ServerPlayer player, ListTag savedInv) {
        if (player.getInventory().isEmpty()) {
            player.getInventory().load(savedInv);
            return;
        }
        // Fallback safe merge if player already holds items (e.g. granted offline or by another mod)
        for (int i = 0; i < savedInv.size(); i++) {
            ItemStack stack = ItemStack.of(savedInv.getCompound(i));
            if (stack.isEmpty()) continue;
            if (!player.getInventory().add(stack)) {
                player.drop(stack, false);
            }
        }
    }

    @SubscribeEvent
    public static void onBodyTick(LivingEvent.LivingTickEvent event) {
        if (!(event.getEntity() instanceof Zombie body)) return;
        if (body.level.isClientSide) return;
        CompoundTag persist = body.getPersistentData();
        if (!persist.contains(TAG_EXPIRY) || !persist.hasUUID(TAG_OWNER)) return;

        MinecraftServer server = body.getServer();
        if (server == null) return;

        UUID ownerId = persist.getUUID(TAG_OWNER);
        CombatLogBodyData data = CombatLogBodyData.get(server);
        CombatLogBodyData.Record record = data.get(ownerId);

        // Orphan check: if owner already reclaimed/looted or a different entity owns the record, discard!
        if (record == null || record.looted || !body.getUUID().equals(record.bodyEntityId)) {
            body.discard();
            return;
        }

        long nowTick = GameClock.now(server);
        if (nowTick < persist.getLong(TAG_EXPIRY)) return;

        record.bodyEntityId = null;
        data.touch();
        body.discard();
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onBodyAttacked(LivingAttackEvent event) {
        if (!isBody(event.getEntity())) return;
        if (CombatEnforcementEvents.resolveAttacker(event.getSource()) == null) {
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

        // Flip state BEFORE dropping so a re-entrant death event can never duplicate items.
        ListTag toDrop = record.inventory;
        record.inventory = null;
        record.looted = true;
        record.bodyEntityId = null;
        data.touch();

        dropInventory(entity, toDrop);

        ServerPlayer killer = CombatEnforcementEvents.resolveAttacker(event.getSource());
        if (killer != null) {
            ServerFeedback.tell(killer, Component.translatable("combattoggle.msg.body_killed",
                    entity.getDisplayName()));
        }
        CombatToggle.LOGGER.info("[audit] actor={} target={} origin=COMBAT_LOG change=body looted",
                killer == null ? "UNKNOWN" : killer.getScoreboardName(), ownerId);
    }

    private static boolean isBody(Entity entity) {
        return entity instanceof Zombie && entity.getPersistentData().hasUUID(TAG_OWNER);
    }

    private static void dropInventory(LivingEntity body, ListTag inventory) {
        for (int i = 0; i < inventory.size(); i++) {
            ItemStack stack = ItemStack.of(inventory.getCompound(i));
            if (stack.isEmpty()) continue;
            ItemEntity item = new ItemEntity(body.level, body.getX(), body.getY() + 0.5D, body.getZ(), stack);
            item.setDefaultPickUpDelay();
            body.level.addFreshEntity(item);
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
