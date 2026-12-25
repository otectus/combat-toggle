package com.runecraft.combattoggle.api;

import java.util.Set;

/**
 * Immutable public read-only view of a configured PvP region or arena.
 */
public record RegionInfo(
        String id,
        String displayName,
        String dimension,
        int minX,
        int minY,
        int minZ,
        int maxX,
        int maxY,
        int maxZ,
        RegionPolicy policy,
        int priority,
        Set<String> allowedGroups,
        boolean exitRestrictedWhileTagged
) {
    public RegionInfo {
        allowedGroups = allowedGroups == null ? Set.of() : Set.copyOf(allowedGroups);
    }

    public long volume() {
        return (long) (maxX - minX + 1) * (long) (maxY - minY + 1) * (long) (maxZ - minZ + 1);
    }
}
