package com.runecraft.combattoggle.data;

import com.runecraft.combattoggle.CombatToggle;
import com.runecraft.combattoggle.policy.CooldownPolicy;
import com.runecraft.combattoggle.policy.CooldownState;
import com.runecraft.combattoggle.policy.PolicySettings;
import com.runecraft.combattoggle.policy.TagPolicy;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.common.util.INBTSerializable;

import java.util.Optional;

/**
 * Per-player Combat Toggle state, stored as a Forge capability on the {@link Player}.
 *
 * <p>Persists the player's <em>preferred mode</em> ({@link #isEnabled()}), independent from
 * location/group effective mode overrides, alongside game-tick deadlines, offline-freeze remainders,
 * respawn protection, and arena entry-grace debounce.
 */
public final class CombatToggleData implements INBTSerializable<CompoundTag> {

    private static final String KEY_SCHEMA = "schema";
    private static final String KEY_ENABLED = "enabled";
    private static final String KEY_INITIALIZED = "initialized";
    private static final String KEY_LAST_TOGGLE_TICK = "last_toggle_tick";
    private static final String KEY_COMBAT_TAG_UNTIL_TICK = "combat_tag_until_tick";
    private static final String KEY_LAST_PVP_TICK = "last_pvp_tick";
    private static final String KEY_TAG_EXPIRY_NOTIFIED = "tag_expiry_notified";
    private static final String KEY_FORCED_BY_TAG = "forced_by_tag";
    private static final String KEY_PRE_FORCE_COMBAT = "pre_force_combat";
    private static final String KEY_SEEN_WELCOME = "seen_welcome";
    // --- schema 3 (2.1.0)
    private static final String KEY_TAG_REMAINING_TICKS = "tag_remaining_ticks";
    private static final String KEY_TOGGLE_CD_REMAINING_TICKS = "toggle_cd_remaining_ticks";
    private static final String KEY_PVP_CD_REMAINING_TICKS = "pvp_cd_remaining_ticks";
    private static final String KEY_RESPAWN_PROTECTION_UNTIL = "respawn_protection_until";
    private static final String KEY_CLIENT_NOTICE_SENT = "client_notice_sent";
    private static final String KEY_ARENA_GRACE_UNTIL = "arena_grace_until";
    private static final String KEY_ARENA_GRACE_DEBOUNCE_UNTIL = "arena_grace_debounce_until";
    private static final String KEY_TAGGED_IN_ARENA_ONLY = "tagged_in_arena_only";

    /** 1 second = 20 ticks. */
    public static final long TICKS_PER_SECOND = 20L;
    /** 1 tick = 50 ms. */
    public static final long MS_PER_TICK = 50L;

    private boolean enabled;
    private boolean initialized;
    private long lastToggleTick = CooldownPolicy.NO_ACTIVITY_TICK;
    private long combatTagUntilTick = TagPolicy.NO_TAG_TICK;
    private long lastPvpTick = CooldownPolicy.NO_ACTIVITY_TICK;
    private boolean tagExpiryNotified;
    private boolean forcedByTag;
    private boolean preForceCombat;
    private boolean seenWelcome;

    // schema 3 persisted fields
    private long frozenTagRemainingTicks;
    private long frozenToggleCdRemainingTicks;
    private long frozenPvpCdRemainingTicks;
    private long respawnProtectionUntilTick = TagPolicy.NO_TAG_TICK;
    private boolean clientNoticeSent;
    private long arenaGraceUntilTick = TagPolicy.NO_TAG_TICK;
    private long arenaGraceDebounceUntilTick = TagPolicy.NO_TAG_TICK;
    private boolean taggedInArenaOnly;

    // transient warm-up (cancelled on disconnect)
    private boolean pendingModeCombat;
    private long pendingModeAtTick = TagPolicy.NO_TAG_TICK;

    // ---------------------------------------------------------------- lookup

    public static CombatToggleData get(ServerPlayer player) {
        return player.getCapability(CombatToggleCapability.CAPABILITY)
                .orElseThrow(() -> new IllegalStateException(
                        "CombatToggle capability missing on " + player.getScoreboardName()));
    }

    public static Optional<CombatToggleData> find(Player player) {
        if (player == null) return Optional.empty();
        return player.getCapability(CombatToggleCapability.CAPABILITY).resolve();
    }

    // ------------------------------------------------------------ accessors

    /** Preferred (persisted) mode. True = Combat, false = Peace. */
    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }

    public boolean isInitialized() { return initialized; }
    public void setInitialized(boolean initialized) { this.initialized = initialized; }

    public long getLastToggleTick() { return lastToggleTick; }
    public void setLastToggleTick(long tick) { this.lastToggleTick = tick; }

    public long getLastPvpTick() { return lastPvpTick; }
    public void setLastPvpTick(long tick) { this.lastPvpTick = tick; }

    public long getCombatTagUntilTick() { return combatTagUntilTick; }

    public void setCombatTagUntilTick(long tick) {
        this.combatTagUntilTick = tick;
        this.tagExpiryNotified = false;
    }

    public boolean isTagExpiryNotified() { return tagExpiryNotified; }
    public void setTagExpiryNotified(boolean v) { this.tagExpiryNotified = v; }

    public boolean isForcedByTag() { return forcedByTag; }
    public boolean isPreForceCombat() { return preForceCombat; }

    public void markForcedByTag(boolean previousCombat) {
        this.forcedByTag = true;
        this.preForceCombat = previousCombat;
    }

    public void clearForcedByTag() {
        this.forcedByTag = false;
        this.preForceCombat = false;
    }

    public boolean hasSeenWelcome() { return seenWelcome; }
    public void setSeenWelcome(boolean seen) { this.seenWelcome = seen; }

    public long getFrozenTagRemainingTicks() { return frozenTagRemainingTicks; }
    public void setFrozenTagRemainingTicks(long ticks) { this.frozenTagRemainingTicks = Math.max(0L, ticks); }

    public long getRespawnProtectionUntilTick() { return respawnProtectionUntilTick; }
    public void setRespawnProtectionUntilTick(long tick) { this.respawnProtectionUntilTick = tick; }

    public boolean isRespawnProtected(long nowTick) {
        return respawnProtectionUntilTick != TagPolicy.NO_TAG_TICK && respawnProtectionUntilTick > nowTick;
    }

    public long getRespawnProtectionRemainingTicks(long nowTick) {
        return isRespawnProtected(nowTick) ? (respawnProtectionUntilTick - nowTick) : 0L;
    }

    public void clearRespawnProtection() {
        this.respawnProtectionUntilTick = TagPolicy.NO_TAG_TICK;
    }

    public boolean isClientNoticeSent() { return clientNoticeSent; }
    public void setClientNoticeSent(boolean sent) { this.clientNoticeSent = sent; }

    public long getArenaGraceUntilTick() { return arenaGraceUntilTick; }
    public long getArenaGraceDebounceUntilTick() { return arenaGraceDebounceUntilTick; }

    public boolean isArenaGraceActive(long nowTick) {
        return arenaGraceUntilTick != TagPolicy.NO_TAG_TICK && arenaGraceUntilTick > nowTick;
    }

    public long getArenaGraceRemainingTicks(long nowTick) {
        return isArenaGraceActive(nowTick) ? (arenaGraceUntilTick - nowTick) : 0L;
    }

    /**
     * Grants arena entry grace only if the debounce window has elapsed, preventing border-bounce
     * invulnerability exploits.
     *
     * @return true if grace was granted
     */
    public boolean tryGrantArenaGrace(long nowTick, long graceTicks, long debounceTicks) {
        if (graceTicks <= 0L) return false;
        if (arenaGraceDebounceUntilTick != TagPolicy.NO_TAG_TICK && arenaGraceDebounceUntilTick > nowTick) {
            return false;
        }
        arenaGraceUntilTick = nowTick + graceTicks;
        arenaGraceDebounceUntilTick = nowTick + Math.max(graceTicks, debounceTicks);
        return true;
    }

    public void clearArenaGrace() {
        this.arenaGraceUntilTick = TagPolicy.NO_TAG_TICK;
    }

    /**
     * True when the current tag originated solely from a forced arena engagement while the player's
     * personal preference was Peace — ensures the tag never promotes them into global Combat.
     */
    public boolean isTaggedInArenaOnly() { return taggedInArenaOnly; }
    public void setTaggedInArenaOnly(boolean v) { this.taggedInArenaOnly = v; }

    // --- transient warm-up

    public boolean hasPendingMode() { return pendingModeAtTick != TagPolicy.NO_TAG_TICK; }
    public boolean isPendingModeCombat() { return pendingModeCombat; }
    public long getPendingModeAtTick() { return pendingModeAtTick; }

    public void setPendingMode(boolean wantCombat, long atTick) {
        this.pendingModeCombat = wantCombat;
        this.pendingModeAtTick = atTick;
    }

    public void clearPendingMode() {
        this.pendingModeAtTick = TagPolicy.NO_TAG_TICK;
    }

    public long getPendingRemainingTicks(long nowTick) {
        if (!hasPendingMode()) return 0L;
        return Math.max(0L, pendingModeAtTick - nowTick);
    }

    // -------------------------------------------------------------- queries

    public boolean isTagged(long nowTick) {
        return TagPolicy.isTagged(combatTagUntilTick, nowTick);
    }

    public boolean hasTagRecord() {
        return combatTagUntilTick != TagPolicy.NO_TAG_TICK;
    }

    public long getCombatTagRemainingTicks(long nowTick) {
        return TagPolicy.remainingTicks(combatTagUntilTick, nowTick);
    }

    public long getCombatTagRemainingMs(long nowTick) {
        return getCombatTagRemainingTicks(nowTick) * MS_PER_TICK;
    }

    public CooldownState resolveCooldown(long nowTick, PolicySettings settings) {
        return CooldownPolicy.resolve(nowTick, lastToggleTick, lastPvpTick, settings);
    }

    // --------------------------------------------------- offline freeze/thaw

    /**
     * Converts active deadlines into exact remaining tick counts at logout so offline time stops
     * counting. Restored exactly once by {@link #thawForLogin(long, PolicySettings)}.
     */
    public void freezeForLogout(long nowTick, boolean freezeTag, boolean freezeCooldowns, PolicySettings settings) {
        if (freezeTag && isTagged(nowTick)) {
            frozenTagRemainingTicks = getCombatTagRemainingTicks(nowTick);
            combatTagUntilTick = TagPolicy.NO_TAG_TICK;
            // Keep tagExpiryNotified=false without firing expiry; the tag is paused, not expired.
        }
        if (freezeCooldowns && settings.cooldownTicks() > 0L) {
            CooldownState cd = resolveCooldown(nowTick, settings);
            if (cd.toggleRemainingTicks() > 0L) {
                frozenToggleCdRemainingTicks = cd.toggleRemainingTicks();
                lastToggleTick = CooldownPolicy.NO_ACTIVITY_TICK;
            }
            if (cd.pvpRemainingTicks() > 0L) {
                frozenPvpCdRemainingTicks = cd.pvpRemainingTicks();
                lastPvpTick = CooldownPolicy.NO_ACTIVITY_TICK;
            }
        }
    }

    /** Restores any frozen tag/cooldown remainders against {@code nowTick} once. */
    public boolean thawForLogin(long nowTick, PolicySettings settings) {
        boolean thawedTag = false;
        if (frozenTagRemainingTicks > 0L) {
            combatTagUntilTick = nowTick + frozenTagRemainingTicks;
            frozenTagRemainingTicks = 0L;
            tagExpiryNotified = false;
            thawedTag = true;
        }
        long cdTicks = settings.cooldownTicks();
        if (cdTicks > 0L) {
            if (frozenToggleCdRemainingTicks > 0L) {
                long rem = Math.min(frozenToggleCdRemainingTicks, cdTicks);
                lastToggleTick = Math.max(0L, nowTick - (cdTicks - rem));
                frozenToggleCdRemainingTicks = 0L;
            }
            if (frozenPvpCdRemainingTicks > 0L) {
                long rem = Math.min(frozenPvpCdRemainingTicks, cdTicks);
                lastPvpTick = Math.max(0L, nowTick - (cdTicks - rem));
                frozenPvpCdRemainingTicks = 0L;
            }
        } else {
            frozenToggleCdRemainingTicks = 0L;
            frozenPvpCdRemainingTicks = 0L;
        }
        return thawedTag;
    }

    // ---------------------------------------------------------- maintenance

    public void sanitize(long nowTick, String playerName) {
        long repairedToggle = StateMigration.sanitizeActivityTick(lastToggleTick, nowTick);
        if (repairedToggle != lastToggleTick) {
            CombatToggle.LOGGER.warn("Repaired implausible lastToggleTick for {}: {} -> {} (game time {})",
                    playerName, lastToggleTick, repairedToggle, nowTick);
            lastToggleTick = repairedToggle;
        }

        long repairedPvp = StateMigration.sanitizeActivityTick(lastPvpTick, nowTick);
        if (repairedPvp != lastPvpTick) {
            CombatToggle.LOGGER.warn("Repaired implausible lastPvpTick for {}: {} -> {} (game time {})",
                    playerName, lastPvpTick, repairedPvp, nowTick);
            lastPvpTick = repairedPvp;
        }

        long repairedTag = StateMigration.sanitizeTagDeadline(combatTagUntilTick, nowTick);
        if (repairedTag != combatTagUntilTick) {
            CombatToggle.LOGGER.warn("Repaired implausible combat tag deadline for {}: {} -> {} (game time {})",
                    playerName, combatTagUntilTick, repairedTag, nowTick);
            combatTagUntilTick = repairedTag;
        }

        frozenTagRemainingTicks = StateMigration.sanitizeFrozenDuration(
                frozenTagRemainingTicks, StateMigration.MAX_PLAUSIBLE_TAG_TICKS);
        frozenToggleCdRemainingTicks = StateMigration.sanitizeFrozenDuration(
                frozenToggleCdRemainingTicks, 86400L * TICKS_PER_SECOND);
        frozenPvpCdRemainingTicks = StateMigration.sanitizeFrozenDuration(
                frozenPvpCdRemainingTicks, 86400L * TICKS_PER_SECOND);
        respawnProtectionUntilTick = StateMigration.sanitizeGraceDeadline(respawnProtectionUntilTick, nowTick);
        arenaGraceUntilTick = StateMigration.sanitizeGraceDeadline(arenaGraceUntilTick, nowTick);
        arenaGraceDebounceUntilTick = StateMigration.sanitizeGraceDeadline(arenaGraceDebounceUntilTick, nowTick);
    }

    /** Backward-compatible full copy (preserves tag). */
    public void copyFrom(CombatToggleData other) {
        copyFrom(other, false, false);
    }

    /** Copies all state on clone, optionally clearing combat tag on death. */
    public void copyFrom(CombatToggleData other, boolean wasDeath, boolean clearTagOnDeath) {
        this.enabled = other.enabled;
        this.initialized = other.initialized;
        this.lastToggleTick = other.lastToggleTick;
        this.lastPvpTick = other.lastPvpTick;
        this.frozenToggleCdRemainingTicks = other.frozenToggleCdRemainingTicks;
        this.frozenPvpCdRemainingTicks = other.frozenPvpCdRemainingTicks;
        this.seenWelcome = other.seenWelcome;
        this.clientNoticeSent = other.clientNoticeSent;
        this.arenaGraceDebounceUntilTick = other.arenaGraceDebounceUntilTick;

        if (wasDeath && clearTagOnDeath) {
            this.combatTagUntilTick = TagPolicy.NO_TAG_TICK;
            this.frozenTagRemainingTicks = 0L;
            this.tagExpiryNotified = true;
            this.forcedByTag = false;
            this.preForceCombat = false;
            this.taggedInArenaOnly = false;
        } else {
            this.combatTagUntilTick = other.combatTagUntilTick;
            this.frozenTagRemainingTicks = other.frozenTagRemainingTicks;
            this.tagExpiryNotified = other.tagExpiryNotified;
            this.forcedByTag = other.forcedByTag;
            this.preForceCombat = other.preForceCombat;
            this.taggedInArenaOnly = other.taggedInArenaOnly;
        }

        this.respawnProtectionUntilTick = TagPolicy.NO_TAG_TICK;
        this.arenaGraceUntilTick = TagPolicy.NO_TAG_TICK;
        this.pendingModeAtTick = TagPolicy.NO_TAG_TICK;
    }

    // ------------------------------------------------------- serialization

    @Override
    public CompoundTag serializeNBT() {
        CompoundTag tag = new CompoundTag();
        tag.putInt(KEY_SCHEMA, StateMigration.CURRENT_SCHEMA);
        tag.putBoolean(KEY_ENABLED, enabled);
        tag.putBoolean(KEY_INITIALIZED, initialized);
        tag.putLong(KEY_LAST_TOGGLE_TICK, lastToggleTick);
        tag.putLong(KEY_COMBAT_TAG_UNTIL_TICK, combatTagUntilTick);
        tag.putLong(KEY_LAST_PVP_TICK, lastPvpTick);
        tag.putBoolean(KEY_TAG_EXPIRY_NOTIFIED, tagExpiryNotified);
        tag.putBoolean(KEY_FORCED_BY_TAG, forcedByTag);
        tag.putBoolean(KEY_PRE_FORCE_COMBAT, preForceCombat);
        tag.putBoolean(KEY_SEEN_WELCOME, seenWelcome);
        tag.putLong(KEY_TAG_REMAINING_TICKS, frozenTagRemainingTicks);
        tag.putLong(KEY_TOGGLE_CD_REMAINING_TICKS, frozenToggleCdRemainingTicks);
        tag.putLong(KEY_PVP_CD_REMAINING_TICKS, frozenPvpCdRemainingTicks);
        tag.putLong(KEY_RESPAWN_PROTECTION_UNTIL, respawnProtectionUntilTick);
        tag.putBoolean(KEY_CLIENT_NOTICE_SENT, clientNoticeSent);
        tag.putLong(KEY_ARENA_GRACE_UNTIL, arenaGraceUntilTick);
        tag.putLong(KEY_ARENA_GRACE_DEBOUNCE_UNTIL, arenaGraceDebounceUntilTick);
        tag.putBoolean(KEY_TAGGED_IN_ARENA_ONLY, taggedInArenaOnly);
        return tag;
    }

    @Override
    public void deserializeNBT(CompoundTag tag) {
        int schema = tag.contains(KEY_SCHEMA) ? tag.getInt(KEY_SCHEMA) : StateMigration.LEGACY_SCHEMA;

        enabled = tag.getBoolean(KEY_ENABLED);
        lastToggleTick = StateMigration.migrateActivityTick(tag.getLong(KEY_LAST_TOGGLE_TICK), schema);
        lastPvpTick = StateMigration.migrateActivityTick(tag.getLong(KEY_LAST_PVP_TICK), schema);
        combatTagUntilTick = StateMigration.migrateTagDeadline(tag.getLong(KEY_COMBAT_TAG_UNTIL_TICK), schema);
        tagExpiryNotified = tag.getBoolean(KEY_TAG_EXPIRY_NOTIFIED);

        if (schema >= StateMigration.SCHEMA_2_0_0) {
            initialized = tag.getBoolean(KEY_INITIALIZED);
            forcedByTag = tag.getBoolean(KEY_FORCED_BY_TAG);
            preForceCombat = tag.getBoolean(KEY_PRE_FORCE_COMBAT);
            seenWelcome = tag.getBoolean(KEY_SEEN_WELCOME);
        } else {
            initialized = true;
            seenWelcome = true;
            forcedByTag = false;
            preForceCombat = enabled;
        }

        if (schema >= StateMigration.CURRENT_SCHEMA) {
            frozenTagRemainingTicks = Math.max(0L, tag.getLong(KEY_TAG_REMAINING_TICKS));
            frozenToggleCdRemainingTicks = Math.max(0L, tag.getLong(KEY_TOGGLE_CD_REMAINING_TICKS));
            frozenPvpCdRemainingTicks = Math.max(0L, tag.getLong(KEY_PVP_CD_REMAINING_TICKS));
            respawnProtectionUntilTick = tag.contains(KEY_RESPAWN_PROTECTION_UNTIL)
                    ? tag.getLong(KEY_RESPAWN_PROTECTION_UNTIL) : TagPolicy.NO_TAG_TICK;
            clientNoticeSent = tag.getBoolean(KEY_CLIENT_NOTICE_SENT);
            arenaGraceUntilTick = tag.contains(KEY_ARENA_GRACE_UNTIL)
                    ? tag.getLong(KEY_ARENA_GRACE_UNTIL) : TagPolicy.NO_TAG_TICK;
            arenaGraceDebounceUntilTick = tag.contains(KEY_ARENA_GRACE_DEBOUNCE_UNTIL)
                    ? tag.getLong(KEY_ARENA_GRACE_DEBOUNCE_UNTIL) : TagPolicy.NO_TAG_TICK;
            taggedInArenaOnly = tag.getBoolean(KEY_TAGGED_IN_ARENA_ONLY);
        } else {
            frozenTagRemainingTicks = 0L;
            frozenToggleCdRemainingTicks = 0L;
            frozenPvpCdRemainingTicks = 0L;
            respawnProtectionUntilTick = TagPolicy.NO_TAG_TICK;
            clientNoticeSent = false;
            arenaGraceUntilTick = TagPolicy.NO_TAG_TICK;
            arenaGraceDebounceUntilTick = TagPolicy.NO_TAG_TICK;
            taggedInArenaOnly = false;
        }

        pendingModeAtTick = TagPolicy.NO_TAG_TICK;

        if (schema > StateMigration.CURRENT_SCHEMA) {
            CombatToggle.LOGGER.warn(
                    "Loaded Combat Toggle player data written by a newer schema (v{} > v{}). "
                            + "Unknown fields are dropped on the next save; downgrade at your own risk.",
                    schema, StateMigration.CURRENT_SCHEMA);
        }
    }
}
