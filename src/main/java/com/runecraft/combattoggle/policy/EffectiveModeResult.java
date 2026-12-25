package com.runecraft.combattoggle.policy;

import com.runecraft.combattoggle.api.RegionPolicy;
import org.jetbrains.annotations.Nullable;

/**
 * Resolved effective mode for a single player at a point in space and time, kept cleanly separate
 * from their persisted {@code preferredCombat} choice.
 *
 * <p>Drives {@code /status}, {@code /get}, {@code /region here}, HUD sync packets, and API queries
 * so every surface reports the exact same effective truth.
 */
public record EffectiveModeResult(
        boolean preferredCombat,
        boolean effectiveCombat,
        OverrideKind overrideKind,
        @Nullable String regionId,
        @Nullable String label,
        @Nullable RegionPolicy regionPolicy
) {
    /** Why the player's effective mode or combat context differs from (or is qualified by) a rule. */
    public enum OverrideKind {
        NONE(0),
        SPAWN_SAFE(1),
        SAFE_REGION(2),
        COMBAT_ARENA(3),
        OPTIONAL_ARENA(4),
        GROUP_POLICY(5),
        ARENA_ONLY_WORLD(6);

        private final byte wireId;

        OverrideKind(int wireId) {
            this.wireId = (byte) wireId;
        }

        public byte wireId() {
            return wireId;
        }

        public static OverrideKind fromWireId(int id) {
            for (OverrideKind k : values()) {
                if (k.wireId == id) return k;
            }
            return NONE;
        }
    }

    public boolean isOverridden() {
        return overrideKind != OverrideKind.NONE;
    }
}
