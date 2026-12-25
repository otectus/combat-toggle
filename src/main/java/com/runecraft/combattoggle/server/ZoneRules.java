package com.runecraft.combattoggle.server;

import com.runecraft.combattoggle.policy.CombatPolicyEngine;
import com.runecraft.combattoggle.policy.RegionBounds;
import com.runecraft.combattoggle.server.region.RegionManager;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

/**
 * Compatibility facade over {@link CombatPolicyService} and {@link RegionManager}.
 *
 * <p>Retained so existing 2.0.0 callers keep compiling while all PvP decisions route through
 * {@link CombatPolicyEngine}.
 */
public final class ZoneRules {

    private ZoneRules() {}

    public enum Verdict {
        NORMAL,
        PEACE_REGION,
        PEACE_SPAWN,
        COMBAT_REGION;

        public boolean forcesPeace() {
            return this == PEACE_REGION || this == PEACE_SPAWN;
        }

        public boolean forcesCombat() {
            return this == COMBAT_REGION;
        }
    }

    public static boolean isActiveIn(Level level) {
        return CombatPolicyService.isDimensionActive(level);
    }

    public static boolean isActiveFor(Entity entity) {
        return entity != null && isActiveIn(entity.level);
    }

    public static Verdict verdictAt(Entity entity) {
        if (entity == null || !(entity.level instanceof ServerLevel level)) return Verdict.NORMAL;
        return verdictAt(level, entity.getX(), entity.getY(), entity.getZ());
    }

    public static Verdict verdictAt(ServerLevel level, double x, double y, double z) {
        RegionBounds region = RegionManager.boundsAt(level, x, y, z);
        if (region != null && region.policy().isHardSafe()) {
            return Verdict.PEACE_REGION;
        }
        boolean inSpawn = CombatPolicyService.isInSpawnSafe(level, x, z);
        if (CombatPolicyEngine.isSpawnSafeEffective(inSpawn, region)) {
            return Verdict.PEACE_SPAWN;
        }
        if (region != null) {
            return switch (region.policy()) {
                case FORCE_PEACE -> Verdict.PEACE_REGION;
                case FORCE_COMBAT -> Verdict.COMBAT_REGION;
                case NORMAL, OPTIONAL_CONSENT -> Verdict.NORMAL;
            };
        }
        return Verdict.NORMAL;
    }

    public static boolean effectiveCombat(boolean ownMode, Verdict verdict) {
        if (verdict.forcesPeace()) return false;
        if (verdict.forcesCombat()) return true;
        return ownMode;
    }

    public static boolean suppressesTagging(Verdict verdict) {
        return verdict.forcesPeace();
    }
}
