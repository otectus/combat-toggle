package com.runecraft.combattoggle.server.group;

import com.runecraft.combattoggle.api.GroupInfo;
import com.runecraft.combattoggle.api.GroupPolicyMode;
import com.runecraft.combattoggle.policy.RegionBounds;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * An administrator-managed lightweight group persisted in world {@code SavedData}.
 *
 * <p>Uses stable lowercase slug IDs and player UUIDs rather than display names.
 */
public final class ManagedGroup {

    public static final String PROVIDER_ID = "ct";

    private final String id;
    private String displayName;
    private final Set<UUID> members = new LinkedHashSet<>();
    private final Set<UUID> leaders = new LinkedHashSet<>();
    private @Nullable Boolean friendlyFireOverride; // null = inherit server default
    private GroupPolicyMode policyMode = GroupPolicyMode.INDIVIDUAL;

    public ManagedGroup(String id, String displayName) {
        if (!RegionBounds.isValidId(id)) {
            throw new IllegalArgumentException("Invalid group id: '" + id + "'");
        }
        this.id = id;
        this.displayName = (displayName == null || displayName.isBlank()) ? id : displayName.trim();
    }

    public String id() { return id; }
    public String qualifiedId() { return PROVIDER_ID + ":" + id; }
    public String displayName() { return displayName; }

    public void setDisplayName(String displayName) {
        this.displayName = (displayName == null || displayName.isBlank()) ? id : displayName.trim();
    }

    public Set<UUID> members() { return Collections.unmodifiableSet(members); }
    public Set<UUID> leaders() { return Collections.unmodifiableSet(leaders); }

    public boolean hasMember(UUID playerId) { return members.contains(playerId); }
    public boolean isLeader(UUID playerId) { return leaders.contains(playerId); }

    public boolean addMember(UUID playerId) { return members.add(playerId); }

    public boolean removeMember(UUID playerId) {
        leaders.remove(playerId);
        return members.remove(playerId);
    }

    public boolean addLeader(UUID playerId) {
        members.add(playerId);
        return leaders.add(playerId);
    }

    public boolean removeLeader(UUID playerId) {
        return leaders.remove(playerId);
    }

    public Optional<Boolean> friendlyFireOverride() {
        return Optional.ofNullable(friendlyFireOverride);
    }

    public void setFriendlyFireOverride(@Nullable Boolean value) {
        this.friendlyFireOverride = value;
    }

    public GroupPolicyMode policyMode() { return policyMode; }

    public void setPolicyMode(GroupPolicyMode policyMode) {
        this.policyMode = policyMode == null ? GroupPolicyMode.INDIVIDUAL : policyMode;
    }

    public GroupInfo toInfo() {
        return new GroupInfo(PROVIDER_ID, id, displayName, friendlyFireOverride(), policyMode);
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putString("id", id);
        t.putString("name", displayName);
        t.putString("policy", policyMode.name());
        if (friendlyFireOverride != null) {
            t.putBoolean("friendly_fire", friendlyFireOverride);
        }
        ListTag mList = new ListTag();
        for (UUID u : members) mList.add(StringTag.valueOf(u.toString()));
        t.put("members", mList);

        ListTag lList = new ListTag();
        for (UUID u : leaders) lList.add(StringTag.valueOf(u.toString()));
        t.put("leaders", lList);
        return t;
    }

    public static @Nullable ManagedGroup load(CompoundTag t) {
        String id = RegionBounds.normalizeId(t.getString("id"));
        if (id == null) return null;
        String name = t.contains("name", Tag.TAG_STRING) ? t.getString("name") : id;
        ManagedGroup g = new ManagedGroup(id, name);

        if (t.contains("policy", Tag.TAG_STRING)) {
            GroupPolicyMode mode = GroupPolicyMode.parse(t.getString("policy"));
            if (mode != null) g.setPolicyMode(mode);
        }
        if (t.contains("friendly_fire")) {
            g.setFriendlyFireOverride(t.getBoolean("friendly_fire"));
        }

        ListTag mList = t.getList("members", Tag.TAG_STRING);
        for (int i = 0; i < mList.size(); i++) {
            try {
                g.members.add(UUID.fromString(mList.getString(i)));
            } catch (IllegalArgumentException ignored) {}
        }
        ListTag lList = t.getList("leaders", Tag.TAG_STRING);
        for (int i = 0; i < lList.size(); i++) {
            try {
                UUID uid = UUID.fromString(lList.getString(i));
                g.members.add(uid);
                g.leaders.add(uid);
            } catch (IllegalArgumentException ignored) {}
        }
        return g;
    }
}
