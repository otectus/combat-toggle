package com.runecraft.combattoggle.server;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Overworld {@link SavedData} storing custody of {@code KEEP_BODY} combat-log stand-ins.
 *
 * <p>Because a stand-in can be looted while its owner is offline, inventory custody must live here
 * rather than in the offline player's capability file. Items exist in at most one place at a time.
 */
public final class CombatLogBodyData extends SavedData {

    public static final String FILE_ID = "combattoggle_bodies";

    public static final class Record {
        public @Nullable UUID bodyEntityId;
        public long expiryTick;
        public @Nullable ListTag inventory;
        public boolean looted;
        public float health = 20.0F;

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            if (bodyEntityId != null) t.putUUID("entity", bodyEntityId);
            t.putLong("expiry", expiryTick);
            if (inventory != null) t.put("inventory", inventory.copy());
            t.putBoolean("looted", looted);
            t.putFloat("health", health);
            return t;
        }

        static Record load(CompoundTag t) {
            Record r = new Record();
            r.bodyEntityId = t.hasUUID("entity") ? t.getUUID("entity") : null;
            r.expiryTick = t.getLong("expiry");
            r.inventory = t.contains("inventory", Tag.TAG_LIST) ? t.getList("inventory", Tag.TAG_COMPOUND) : null;
            r.looted = t.getBoolean("looted");
            r.health = t.contains("health") ? t.getFloat("health") : 20.0F;
            return r;
        }
    }

    private final Map<UUID, Record> records = new HashMap<>();

    public CombatLogBodyData() {}

    public static CombatLogBodyData get(MinecraftServer server) {
        return server.overworld().getDataStorage()
                .computeIfAbsent(new SavedData.Factory<>(CombatLogBodyData::new, CombatLogBodyData::load), FILE_ID);
    }

    public static CombatLogBodyData load(CompoundTag tag, HolderLookup.Provider registries) {
        CombatLogBodyData data = new CombatLogBodyData();
        CompoundTag all = tag.getCompound("bodies");
        for (String key : all.getAllKeys()) {
            try {
                data.records.put(UUID.fromString(key), Record.load(all.getCompound(key)));
            } catch (IllegalArgumentException ignored) {}
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        CompoundTag all = new CompoundTag();
        records.forEach((id, record) -> all.put(id.toString(), record.save()));
        tag.put("bodies", all);
        return tag;
    }

    public boolean isEmpty() { return records.isEmpty(); }
    public @Nullable Record get(UUID playerId) { return records.get(playerId); }

    public void put(UUID playerId, Record record) {
        records.put(playerId, record);
        setDirty();
    }

    public void remove(UUID playerId) {
        if (records.remove(playerId) != null) setDirty();
    }

    public void touch() {
        setDirty();
    }

    public java.util.List<Map.Entry<UUID, Record>> entriesSnapshot() {
        return new java.util.ArrayList<>(records.entrySet());
    }
}
