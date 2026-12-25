package com.runecraft.combattoggle.policy;

import com.runecraft.combattoggle.api.RegionInfo;
import com.runecraft.combattoggle.api.RegionPolicy;

import java.util.Comparator;
import java.util.Locale;
import java.util.Set;

/**
 * Pure immutable representation of a named PvP region or arena.
 *
 * <p>Coordinates are normalized on construction so min &lt;= max along every axis, handling
 * negative coordinates and inclusive block bounds accurately.
 */
public record RegionBounds(
        String id,
        String displayName,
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
    public static final int MIN_PRIORITY = -1000;
    public static final int MAX_PRIORITY = 1000;
    public static final int MAX_ID_LENGTH = 48;
    public static final int MAX_DISPLAY_NAME_LENGTH = 64;

    /**
     * Deterministic overlap precedence comparator:
     * <ol>
     *   <li>Higher numeric {@code priority} wins.</li>
     *   <li>On equal priority, stricter safety policy wins ({@code FORCE_PEACE > OPTIONAL_CONSENT > NORMAL > FORCE_COMBAT}).</li>
     *   <li>On equal priority and policy, lexicographical {@code id} ascending wins.</li>
     * </ol>
     * Never depends on insertion order or hash-map order.
     */
    public static final Comparator<RegionBounds> PRECEDENCE_ORDER = Comparator
            .comparingInt(RegionBounds::priority).reversed()
            .thenComparing(Comparator.comparingInt((RegionBounds r) -> r.policy().safetyTieRank()).reversed())
            .thenComparing(RegionBounds::id);

    public RegionBounds {
        if (!isValidId(id)) {
            throw new IllegalArgumentException("Invalid region id: '" + id + "'");
        }
        if (policy == null) {
            throw new IllegalArgumentException("Region policy must not be null");
        }
        int nMinX = Math.min(minX, maxX);
        int nMaxX = Math.max(minX, maxX);
        int nMinY = Math.min(minY, maxY);
        int nMaxY = Math.max(minY, maxY);
        int nMinZ = Math.min(minZ, maxZ);
        int nMaxZ = Math.max(minZ, maxZ);
        minX = nMinX;
        maxX = nMaxX;
        minY = nMinY;
        maxY = nMaxY;
        minZ = nMinZ;
        maxZ = nMaxZ;
        priority = Math.max(MIN_PRIORITY, Math.min(MAX_PRIORITY, priority));
        String cleanDisplay = (displayName == null || displayName.isBlank()) ? id : displayName.trim();
        if (cleanDisplay.length() > MAX_DISPLAY_NAME_LENGTH) {
            cleanDisplay = cleanDisplay.substring(0, MAX_DISPLAY_NAME_LENGTH);
        }
        displayName = cleanDisplay;
        allowedGroups = allowedGroups == null ? Set.of() : Set.copyOf(allowedGroups);
    }

    /** Inclusive entity-coordinate containment covering block column {@code [min, max + 1]}. */
    public boolean contains(double x, double y, double z) {
        return x >= minX && x <= (maxX + 1.0D)
                && y >= minY && y <= (maxY + 1.0D)
                && z >= minZ && z <= (maxZ + 1.0D);
    }

    /** Inclusive integer block containment covering {@code [min, max]}. */
    public boolean containsBlock(int x, int y, int z) {
        return x >= minX && x <= maxX
                && y >= minY && y <= maxY
                && z >= minZ && z <= maxZ;
    }

    /** True if two cuboids share at least one block. */
    public boolean intersects(RegionBounds other) {
        return this.minX <= other.maxX && this.maxX >= other.minX
                && this.minY <= other.maxY && this.maxY >= other.minY
                && this.minZ <= other.maxZ && this.maxZ >= other.minZ;
    }

    /** Block volume (saturated against long overflow for gigantic selections). */
    public long volume() {
        long dx = (long) maxX - (long) minX + 1L;
        long dy = (long) maxY - (long) minY + 1L;
        long dz = (long) maxZ - (long) minZ + 1L;
        try {
            return Math.multiplyExact(Math.multiplyExact(dx, dy), dz);
        } catch (ArithmeticException overflow) {
            return Long.MAX_VALUE;
        }
    }

    public RegionInfo toInfo(String dimension) {
        return new RegionInfo(id, displayName, dimension, minX, minY, minZ, maxX, maxY, maxZ,
                policy, priority, allowedGroups, exitRestrictedWhileTagged);
    }

    public static boolean isValidId(String id) {
        if (id == null || id.isEmpty() || id.length() > MAX_ID_LENGTH) return false;
        for (int i = 0; i < id.length(); i++) {
            char c = id.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_' || c == '-';
            if (!ok) return false;
        }
        return true;
    }

    /** Converts a user-supplied region name into a stable lowercase slug ID, or null if impossible. */
    public static String normalizeId(String raw) {
        if (raw == null || raw.isBlank()) return null;
        StringBuilder sb = new StringBuilder();
        String lower = raw.trim().toLowerCase(Locale.ROOT);
        for (int i = 0; i < lower.length() && sb.length() < MAX_ID_LENGTH; i++) {
            char c = lower.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_' || c == '-') {
                sb.append(c);
            } else if (c == ' ' || c == '.') {
                sb.append('_');
            }
        }
        return isValidId(sb.toString()) ? sb.toString() : null;
    }
}
