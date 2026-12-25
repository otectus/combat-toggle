package com.runecraft.combattoggle.server.region;

import com.runecraft.combattoggle.api.RegionInfo;
import com.runecraft.combattoggle.api.RegionPolicy;
import com.runecraft.combattoggle.policy.RegionBounds;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * An axis-aligned cuboid PvP region backed by {@link RegionBounds}.
 *
 * <p>Backward-compatible with 2.0.0 NBT ({@code name}, {@code min_x..max_z}, {@code rule},
 * {@code priority}) while supporting 2.1.0 stable IDs, display names, group admission lists, and
 * tagged arena exit restrictions.
 */
public final class CombatRegion {

    private final RegionBounds bounds;
    private final RegionRule rule;

    /** 2.0.0-compatible constructor. */
    public CombatRegion(String name, BlockPos a, BlockPos b, RegionRule rule, int priority) {
        this(RegionBounds.normalizeId(name) != null ? RegionBounds.normalizeId(name) : "region",
                name, a, b, rule == null ? RegionRule.NORMAL : rule, priority, Set.of(), false);
    }

    public CombatRegion(String id, String displayName, BlockPos a, BlockPos b,
                        RegionRule rule, int priority, Set<String> allowedGroups,
                        boolean exitRestrictedWhileTagged) {
        this(new RegionBounds(
                id,
                displayName,
                a.getX(), a.getY(), a.getZ(),
                b.getX(), b.getY(), b.getZ(),
                (rule == null ? RegionRule.NORMAL : rule).toPolicy(),
                priority,
                allowedGroups,
                exitRestrictedWhileTagged));
    }

    public CombatRegion(RegionBounds bounds) {
        this.bounds = bounds;
        this.rule = RegionRule.fromPolicy(bounds.policy());
    }

    public RegionBounds toBounds() { return bounds; }

    public String getId() { return bounds.id(); }

    public String getDisplayName() { return bounds.displayName(); }

    /** 2.0.0 accessor — returns the display name (which equals {@code id} for slug-named regions). */
    public String getName() { return bounds.displayName(); }

    public RegionRule getRule() { return rule; }

    public RegionPolicy getPolicy() { return bounds.policy(); }

    public int getPriority() { return bounds.priority(); }

    public Set<String> getAllowedGroups() { return bounds.allowedGroups(); }

    public boolean isExitRestrictedWhileTagged() { return bounds.exitRestrictedWhileTagged(); }

    public BlockPos getMin() { return new BlockPos(bounds.minX(), bounds.minY(), bounds.minZ()); }

    public BlockPos getMax() { return new BlockPos(bounds.maxX(), bounds.maxY(), bounds.maxZ()); }

    public boolean contains(double x, double y, double z) {
        return bounds.contains(x, y, z);
    }

    public boolean contains(BlockPos pos) {
        return bounds.containsBlock(pos.getX(), pos.getY(), pos.getZ());
    }

    public long volume() {
        return bounds.volume();
    }

    public RegionInfo toInfo(String dimension) {
        return bounds.toInfo(dimension);
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putString("id", bounds.id());
        t.putString("name", bounds.displayName());
        t.putInt("min_x", bounds.minX());
        t.putInt("min_y", bounds.minY());
        t.putInt("min_z", bounds.minZ());
        t.putInt("max_x", bounds.maxX());
        t.putInt("max_y", bounds.maxY());
        t.putInt("max_z", bounds.maxZ());
        t.putString("rule", rule.name());
        t.putString("policy", bounds.policy().name());
        t.putInt("priority", bounds.priority());
        t.putBoolean("exit_restricted", bounds.exitRestrictedWhileTagged());
        if (!bounds.allowedGroups().isEmpty()) {
            ListTag groups = new ListTag();
            for (String g : bounds.allowedGroups()) groups.add(StringTag.valueOf(g));
            t.put("allowed_groups", groups);
        }
        return t;
    }

    public static @Nullable CombatRegion load(CompoundTag t) {
        if (t == null) return null;
        String rawId = t.contains("id", Tag.TAG_STRING) ? t.getString("id") : t.getString("name");
        String id = RegionBounds.normalizeId(rawId);
        if (id == null) return null;

        String displayName = t.contains("name", Tag.TAG_STRING) && !t.getString("name").isBlank()
                ? t.getString("name") : id;

        if (!t.contains("min_x") || !t.contains("max_x") || !t.contains("min_z") || !t.contains("max_z")) {
            return null;
        }

        RegionPolicy policy = null;
        if (t.contains("policy", Tag.TAG_STRING)) {
            policy = RegionPolicy.parse(t.getString("policy"));
        }
        if (policy == null && t.contains("rule", Tag.TAG_STRING)) {
            policy = RegionRule.byName(t.getString("rule")).toPolicy();
        }
        if (policy == null) {
            return null;
        }

        int priority = t.getInt("priority");
        boolean exitRestricted = t.getBoolean("exit_restricted");
        Set<String> allowedGroups = Collections.emptySet();
        if (t.contains("allowed_groups", Tag.TAG_LIST)) {
            ListTag list = t.getList("allowed_groups", Tag.TAG_STRING);
            Set<String> set = new LinkedHashSet<>(list.size());
            for (int i = 0; i < list.size(); i++) {
                String g = list.getString(i).trim();
                if (!g.isEmpty()) set.add(g);
            }
            allowedGroups = set;
        }

        try {
            RegionBounds bounds = new RegionBounds(
                    id, displayName,
                    t.getInt("min_x"), t.getInt("min_y"), t.getInt("min_z"),
                    t.getInt("max_x"), t.getInt("max_y"), t.getInt("max_z"),
                    policy, priority, allowedGroups, exitRestricted);
            return new CombatRegion(bounds);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
