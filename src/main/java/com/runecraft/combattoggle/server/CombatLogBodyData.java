package com.runecraft.combattoggle.server;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Server-wide record of outstanding {@code KEEP_BODY} combat-log stand-ins.
 *
 * <p>This is a {@code SavedData} rather than capability state for one decisive reason: a body can be
 * killed and looted while its owner is <em>offline</em>, and an offline player's capability is a
 * closed file on disk. The custody of someone's entire inventory cannot depend on them happening to
 * be connected, so the authoritative record lives here, keyed by player UUID, and is consulted when
 * they next log in.
 *
 * <p>Stored on the overworld's data storage, so one file covers every dimension.
 */
public final class CombatLogBodyData extends SavedData {

    public static final String FILE_ID = "combattoggle_bodies";

    /** One outstanding body. {@code inventory} is null once the body has been looted. */
    public static final class Record {
        public UUID bodyEntityId;
        public long expiryTick;
        public ListTag inventory;
        public boolean looted;
        public float health = 20.0F;

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            if (bodyEntityId != null) t.putUUID("entity", bodyEntityId);
            t.putLong("expiry", expiryTick);
            if (inventory != null) t.put("inventory", inventory);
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
                .computeIfAbsent(CombatLogBodyData::load, CombatLogBodyData::new, FILE_ID);
    }

    public static CombatLogBodyData load(CompoundTag tag) {
        CombatLogBodyData data = new CombatLogBodyData();
        CompoundTag all = tag.getCompound("bodies");
        for (String key : all.getAllKeys()) {
            try {
                data.records.put(UUID.fromString(key), Record.load(all.getCompound(key)));
            } catch (IllegalArgumentException ignored) {
                // A malformed key means a hand-edited file; skip it rather than failing world load.
            }
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        CompoundTag all = new CompoundTag();
        records.forEach((id, record) -> all.put(id.toString(), record.save()));
        tag.put("bodies", all);
        return tag;
    }

    public boolean isEmpty() {
        return records.isEmpty();
    }

    public Record get(UUID playerId) {
        return records.get(playerId);
    }

    public void put(UUID playerId, Record record) {
        records.put(playerId, record);
        setDirty();
    }

    public void remove(UUID playerId) {
        if (records.remove(playerId) != null) setDirty();
    }

    /** Finds the record owning a given body entity. */
    public Map.Entry<UUID, Record> byBodyEntity(UUID entityId) {
        for (Map.Entry<UUID, Record> e : records.entrySet()) {
            if (entityId.equals(e.getValue().bodyEntityId)) return e;
        }
        return null;
    }

    public void touch() {
        setDirty();
    }
}
