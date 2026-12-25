package com.runecraft.combattoggle.common.data;

import com.runecraft.combattoggle.common.ServerRules;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.common.util.INBTSerializable;

/**
 * Per-player Combat Toggle state, stored as a Forge capability on every {@link Player} entity.
 *
 * <p>Schema history:
 * <ul>
 *   <li>v1 (1.2.0): 0-sentinel ticks</li>
 *   <li>v2 (2.0.0): {@link #NEVER} sentinel, offline freeze remainders, respawn protection, pre-tag mode</li>
 *   <li>v3 (2.1.0): debounced arena entry grace + {@code taggedInArenaOnly} flag so forced arena
 *       engagements never permanently flip a Peace player's saved preference</li>
 * </ul>
 */
public final class CombatToggleData implements INBTSerializable<CompoundTag> {

    // schema 1 (1.2.0)
    private static final String KEY_ENABLED = "enabled";
    private static final String KEY_LAST_TOGGLE_TICK = "last_toggle_tick";
    private static final String KEY_COMBAT_TAG_UNTIL_TICK = "combat_tag_until_tick";
    private static final String KEY_LAST_PVP_TICK = "last_pvp_tick";
    private static final String KEY_TAG_EXPIRY_NOTIFIED = "tag_expiry_notified";
    // schema 2 (2.0.0)
    private static final String KEY_SCHEMA_VERSION = "schema_version";
    private static final String KEY_TAG_REMAINING_TICKS = "tag_remaining_ticks";
    private static final String KEY_TOGGLE_CD_REMAINING = "toggle_cd_remaining_ticks";
    private static final String KEY_PVP_CD_REMAINING = "pvp_cd_remaining_ticks";
    private static final String KEY_RESPAWN_PROTECTION_UNTIL = "respawn_protection_until";
    private static final String KEY_PRE_TAG_ENABLED = "pre_tag_enabled";
    private static final String KEY_HAS_JOINED = "has_joined";
    private static final String KEY_CLIENT_NOTICE_SENT = "client_notice_sent";
    // schema 3 (2.1.0)
    private static final String KEY_ARENA_GRACE_UNTIL = "arena_grace_until_tick";
    private static final String KEY_ARENA_GRACE_DEBOUNCE_UNTIL = "arena_grace_debounce_until_tick";
    private static final String KEY_TAGGED_IN_ARENA_ONLY = "tagged_in_arena_only";

    public static final long TICKS_PER_SECOND = 20L;
    public static final long MS_PER_TICK = 50L;

    /** "This has never happened." Distinct from tick 0, which is a real instant on a fresh world. */
    public static final long NEVER = Long.MIN_VALUE;

    public static final int SCHEMA_VERSION = 3;

    private boolean enabled;
    private long lastToggleTick = NEVER;
    private long combatTagUntilTick = NEVER;
    private long lastPvpTick = NEVER;
    private boolean tagExpiryNotified = true;

    private long tagRemainingTicks;
    private long toggleCooldownRemainingTicks;
    private long pvpCooldownRemainingTicks;
    private long respawnProtectionUntilTick = NEVER;
    private boolean preTagEnabled;
    private boolean hasJoinedBefore;
    private boolean clientNoticeSent;

    // schema 3 (2.1.0)
    private long arenaGraceUntilTick = NEVER;
    private long arenaGraceDebounceUntilTick = NEVER;
    private boolean taggedInArenaOnly;

    // Transient: a pending warm-up never needs to survive a disconnect (logging out cancels it).
    private boolean pendingModeCombat;
    private long pendingModeAtTick = NEVER;

    // ----- accessors

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean v) { this.enabled = v; }

    public long getLastToggleTick() { return lastToggleTick; }
    public void setLastToggleTick(long v) { this.lastToggleTick = v; }

    public long getLastPvpTick() { return lastPvpTick; }
    public void setLastPvpTick(long v) { this.lastPvpTick = v; }

    public long getCombatTagUntilTick() { return combatTagUntilTick; }

    public void setCombatTagUntilTick(long v) {
        this.combatTagUntilTick = v;
        this.tagExpiryNotified = false;
    }

    public boolean isTagExpiryNotified() { return tagExpiryNotified; }
    public void setTagExpiryNotified(boolean v) { this.tagExpiryNotified = v; }

    public long getTagRemainingTicks() { return tagRemainingTicks; }
    public void setTagRemainingTicks(long v) { this.tagRemainingTicks = v; }

    public long getRespawnProtectionUntilTick() { return respawnProtectionUntilTick; }
    public void setRespawnProtectionUntilTick(long v) { this.respawnProtectionUntilTick = v; }

    public boolean isRespawnProtected(long nowTick) {
        return respawnProtectionUntilTick != NEVER && respawnProtectionUntilTick > nowTick;
    }

    public void clearRespawnProtection() { this.respawnProtectionUntilTick = NEVER; }

    public boolean isPreTagEnabled() { return preTagEnabled; }
    public void setPreTagEnabled(boolean v) { this.preTagEnabled = v; }

    public boolean hasJoinedBefore() { return hasJoinedBefore; }
    public void setHasJoinedBefore(boolean v) { this.hasJoinedBefore = v; }

    public boolean isClientNoticeSent() { return clientNoticeSent; }
    public void setClientNoticeSent(boolean v) { this.clientNoticeSent = v; }

    // ----- arena entry grace (debounced against border bounce)

    public long getArenaGraceUntilTick() { return arenaGraceUntilTick; }
    public long getArenaGraceDebounceUntilTick() { return arenaGraceDebounceUntilTick; }

    public boolean isArenaGraceActive(long nowTick) {
        return arenaGraceUntilTick != NEVER && arenaGraceUntilTick > nowTick;
    }

    public long getArenaGraceRemainingTicks(long nowTick) {
        if (arenaGraceUntilTick == NEVER) return 0L;
        long left = arenaGraceUntilTick - nowTick;
        return left > 0 ? left : 0L;
    }

    public long getArenaGraceRemainingMs(long nowTick) {
        return getArenaGraceRemainingTicks(nowTick) * MS_PER_TICK;
    }

    /**
     * Grants arena entry grace only if the re-entry debounce window has expired.
     *
     * @return true if grace was granted
     */
    public boolean tryGrantArenaGrace(long nowTick, long graceTicks, long debounceTicks) {
        if (graceTicks <= 0L) return false;
        if (arenaGraceDebounceUntilTick != NEVER && nowTick < arenaGraceDebounceUntilTick) {
            return false;
        }
        arenaGraceUntilTick = nowTick + graceTicks;
        arenaGraceDebounceUntilTick = nowTick + Math.max(graceTicks, debounceTicks);
        return true;
    }

    public void clearArenaGrace() {
        arenaGraceUntilTick = NEVER;
    }

    public boolean isTaggedInArenaOnly() { return taggedInArenaOnly; }
    public void setTaggedInArenaOnly(boolean v) { this.taggedInArenaOnly = v; }

    // ----- capability lookup

    public static CombatToggleData get(ServerPlayer player) {
        return player.getCapability(CombatToggleCapability.CAPABILITY)
                .orElseThrow(() -> new IllegalStateException("CombatToggle capability missing on " + player.getScoreboardName()));
    }

    public static CombatToggleData getOrNull(Player player) {
        if (player == null) return null;
        return player.getCapability(CombatToggleCapability.CAPABILITY).orElse(null);
    }

    // ----- combat tag

    public boolean isTagged(long nowTick) {
        return combatTagUntilTick != NEVER && combatTagUntilTick > nowTick;
    }

    public long getCombatTagRemainingTicks(long nowTick) {
        if (combatTagUntilTick == NEVER) return 0L;
        long left = combatTagUntilTick - nowTick;
        return left > 0 ? left : 0L;
    }

    public long getCombatTagRemainingMs(long nowTick) {
        return getCombatTagRemainingTicks(nowTick) * MS_PER_TICK;
    }

    public long applyTagTicks(long nowTick, long durationTicks) {
        if (durationTicks <= 0) return getCombatTagRemainingTicks(nowTick);
        long until = nowTick + durationTicks;
        if (combatTagUntilTick == NEVER || until > combatTagUntilTick) {
            combatTagUntilTick = until;
            tagExpiryNotified = false;
        }
        return getCombatTagRemainingTicks(nowTick);
    }

    public void setTagTicks(long nowTick, long durationTicks) {
        if (durationTicks <= 0) {
            clearTag();
            return;
        }
        combatTagUntilTick = nowTick + durationTicks;
        tagExpiryNotified = false;
    }

    public long applyCombatTag(long nowTick, boolean isAttacker) {
        return applyTagTicks(nowTick, ServerRules.get().tagTicksFor(isAttacker));
    }

    public void clearTag() {
        combatTagUntilTick = NEVER;
        tagRemainingTicks = 0L;
        tagExpiryNotified = true;
        taggedInArenaOnly = false;
    }

    // ----- PvP permission

    public static boolean isPvpAllowed(CombatToggleData attacker, CombatToggleData victim) {
        if (attacker == null || victim == null) return true;
        return ServerRules.get().requireBoth
                ? (attacker.isEnabled() && victim.isEnabled())
                : attacker.isEnabled();
    }

    public static boolean isPvpAllowed(ServerPlayer attacker, ServerPlayer victim) {
        return isPvpAllowed(get(attacker), get(victim));
    }

    // ----- cooldown

    public enum CooldownSource { NONE, TOGGLE, PVP }

    private static long remainingFor(long stampTick, long nowTick, long cooldownTicks) {
        if (stampTick == NEVER) return 0L;
        long elapsed = nowTick - stampTick;
        if (elapsed < 0) return 0L;
        long left = cooldownTicks - elapsed;
        return left > 0 ? left : 0L;
    }

    public long getRemainingCooldownTicks(long nowTick) {
        ServerRules.Rules r = ServerRules.get();
        if (r.cooldownTicks <= 0) return 0L;
        long toggleRem = r.cooldownTriggersOnToggle ? remainingFor(lastToggleTick, nowTick, r.cooldownTicks) : 0L;
        long pvpRem = r.cooldownTriggersOnPvp ? remainingFor(lastPvpTick, nowTick, r.cooldownTicks) : 0L;
        return Math.max(toggleRem, pvpRem);
    }

    public long getRemainingCooldownMs(long nowTick) {
        return getRemainingCooldownTicks(nowTick) * MS_PER_TICK;
    }

    public CooldownSource getDominantCooldownSource(long nowTick) {
        ServerRules.Rules r = ServerRules.get();
        if (r.cooldownTicks <= 0) return CooldownSource.NONE;
        long toggleRem = r.cooldownTriggersOnToggle ? remainingFor(lastToggleTick, nowTick, r.cooldownTicks) : 0L;
        long pvpRem = r.cooldownTriggersOnPvp ? remainingFor(lastPvpTick, nowTick, r.cooldownTicks) : 0L;
        if (toggleRem <= 0 && pvpRem <= 0) return CooldownSource.NONE;
        return pvpRem >= toggleRem ? CooldownSource.PVP : CooldownSource.TOGGLE;
    }

    public boolean isCooldownActiveForDirection(long nowTick, boolean wantCombat) {
        if (getRemainingCooldownTicks(nowTick) <= 0) return false;
        if (ServerRules.get().cooldownAppliesToPeaceOnly) {
            return !wantCombat;
        }
        return true;
    }

    public void resetCooldown() {
        lastToggleTick = NEVER;
        lastPvpTick = NEVER;
        toggleCooldownRemainingTicks = 0L;
        pvpCooldownRemainingTicks = 0L;
    }

    // ----- offline freeze (combat logging)

    public void freezeForLogout(long nowTick, boolean freezeTag, boolean freezeCooldowns) {
        if (freezeTag && isTagged(nowTick)) {
            tagRemainingTicks = getCombatTagRemainingTicks(nowTick);
            combatTagUntilTick = NEVER;
        }
        if (freezeCooldowns) {
            ServerRules.Rules r = ServerRules.get();
            if (r.cooldownTicks > 0) {
                toggleCooldownRemainingTicks = remainingFor(lastToggleTick, nowTick, r.cooldownTicks);
                pvpCooldownRemainingTicks = remainingFor(lastPvpTick, nowTick, r.cooldownTicks);
                lastToggleTick = NEVER;
                lastPvpTick = NEVER;
            }
        }
    }

    public void thawForLogin(long nowTick) {
        if (tagRemainingTicks > 0) {
            combatTagUntilTick = nowTick + tagRemainingTicks;
            tagRemainingTicks = 0L;
            tagExpiryNotified = false;
        }
        ServerRules.Rules r = ServerRules.get();
        if (toggleCooldownRemainingTicks > 0 && r.cooldownTicks > 0) {
            lastToggleTick = nowTick - (r.cooldownTicks - toggleCooldownRemainingTicks);
            toggleCooldownRemainingTicks = 0L;
        }
        if (pvpCooldownRemainingTicks > 0 && r.cooldownTicks > 0) {
            lastPvpTick = nowTick - (r.cooldownTicks - pvpCooldownRemainingTicks);
            pvpCooldownRemainingTicks = 0L;
        }
    }

    // ----- toggle warm-up (transient)

    public boolean hasPendingMode() { return pendingModeAtTick != NEVER; }
    public boolean isPendingModeCombat() { return pendingModeCombat; }
    public long getPendingModeAtTick() { return pendingModeAtTick; }

    public void setPendingMode(boolean wantCombat, long atTick) {
        this.pendingModeCombat = wantCombat;
        this.pendingModeAtTick = atTick;
    }

    public void clearPendingMode() {
        this.pendingModeAtTick = NEVER;
    }

    public long getPendingRemainingTicks(long nowTick) {
        if (pendingModeAtTick == NEVER) return 0L;
        long left = pendingModeAtTick - nowTick;
        return left > 0 ? left : 0L;
    }

    // ----- clone / persistence

    public void copyFrom(CombatToggleData other, boolean wasDeath, boolean clearTag) {
        this.enabled = other.enabled;
        this.lastToggleTick = other.lastToggleTick;
        this.lastPvpTick = other.lastPvpTick;
        this.toggleCooldownRemainingTicks = other.toggleCooldownRemainingTicks;
        this.pvpCooldownRemainingTicks = other.pvpCooldownRemainingTicks;
        this.preTagEnabled = other.preTagEnabled;
        this.hasJoinedBefore = other.hasJoinedBefore;
        this.clientNoticeSent = other.clientNoticeSent;
        this.arenaGraceDebounceUntilTick = other.arenaGraceDebounceUntilTick;

        if (wasDeath && clearTag) {
            this.combatTagUntilTick = NEVER;
            this.tagRemainingTicks = 0L;
            this.tagExpiryNotified = true;
            this.taggedInArenaOnly = false;
        } else {
            this.combatTagUntilTick = other.combatTagUntilTick;
            this.tagRemainingTicks = other.tagRemainingTicks;
            this.tagExpiryNotified = other.tagExpiryNotified;
            this.taggedInArenaOnly = other.taggedInArenaOnly;
        }
        this.respawnProtectionUntilTick = NEVER;
        this.arenaGraceUntilTick = NEVER;
        this.pendingModeAtTick = NEVER;
    }

    @Override
    public CompoundTag serializeNBT() {
        CompoundTag tag = new CompoundTag();
        tag.putInt(KEY_SCHEMA_VERSION, SCHEMA_VERSION);
        tag.putBoolean(KEY_ENABLED, enabled);
        tag.putLong(KEY_LAST_TOGGLE_TICK, lastToggleTick);
        tag.putLong(KEY_COMBAT_TAG_UNTIL_TICK, combatTagUntilTick);
        tag.putLong(KEY_LAST_PVP_TICK, lastPvpTick);
        tag.putBoolean(KEY_TAG_EXPIRY_NOTIFIED, tagExpiryNotified);
        tag.putLong(KEY_TAG_REMAINING_TICKS, tagRemainingTicks);
        tag.putLong(KEY_TOGGLE_CD_REMAINING, toggleCooldownRemainingTicks);
        tag.putLong(KEY_PVP_CD_REMAINING, pvpCooldownRemainingTicks);
        tag.putLong(KEY_RESPAWN_PROTECTION_UNTIL, respawnProtectionUntilTick);
        tag.putBoolean(KEY_PRE_TAG_ENABLED, preTagEnabled);
        tag.putBoolean(KEY_HAS_JOINED, hasJoinedBefore);
        tag.putBoolean(KEY_CLIENT_NOTICE_SENT, clientNoticeSent);
        tag.putLong(KEY_ARENA_GRACE_UNTIL, arenaGraceUntilTick);
        tag.putLong(KEY_ARENA_GRACE_DEBOUNCE_UNTIL, arenaGraceDebounceUntilTick);
        tag.putBoolean(KEY_TAGGED_IN_ARENA_ONLY, taggedInArenaOnly);
        return tag;
    }

    @Override
    public void deserializeNBT(CompoundTag tag) {
        int version = tag.contains(KEY_SCHEMA_VERSION) ? tag.getInt(KEY_SCHEMA_VERSION) : 1;

        enabled = tag.getBoolean(KEY_ENABLED);
        lastToggleTick = tag.getLong(KEY_LAST_TOGGLE_TICK);
        combatTagUntilTick = tag.getLong(KEY_COMBAT_TAG_UNTIL_TICK);
        lastPvpTick = tag.getLong(KEY_LAST_PVP_TICK);
        tagExpiryNotified = tag.getBoolean(KEY_TAG_EXPIRY_NOTIFIED);

        if (version < 2) {
            migrateV1ToV2();
        }

        tagRemainingTicks = tag.getLong(KEY_TAG_REMAINING_TICKS);
        toggleCooldownRemainingTicks = tag.getLong(KEY_TOGGLE_CD_REMAINING);
        pvpCooldownRemainingTicks = tag.getLong(KEY_PVP_CD_REMAINING);
        respawnProtectionUntilTick = tag.contains(KEY_RESPAWN_PROTECTION_UNTIL)
                ? tag.getLong(KEY_RESPAWN_PROTECTION_UNTIL) : NEVER;
        preTagEnabled = tag.getBoolean(KEY_PRE_TAG_ENABLED);
        hasJoinedBefore = tag.getBoolean(KEY_HAS_JOINED);
        clientNoticeSent = tag.getBoolean(KEY_CLIENT_NOTICE_SENT);

        // v2 -> v3 additions default cleanly when absent
        arenaGraceUntilTick = tag.contains(KEY_ARENA_GRACE_UNTIL)
                ? tag.getLong(KEY_ARENA_GRACE_UNTIL) : NEVER;
        arenaGraceDebounceUntilTick = tag.contains(KEY_ARENA_GRACE_DEBOUNCE_UNTIL)
                ? tag.getLong(KEY_ARENA_GRACE_DEBOUNCE_UNTIL) : NEVER;
        taggedInArenaOnly = tag.getBoolean(KEY_TAGGED_IN_ARENA_ONLY);

        pendingModeAtTick = NEVER;
    }

    private void migrateV1ToV2() {
        if (lastToggleTick == 0L) lastToggleTick = NEVER;
        if (lastPvpTick == 0L) lastPvpTick = NEVER;
        if (combatTagUntilTick == 0L) {
            combatTagUntilTick = NEVER;
            tagExpiryNotified = true;
        }
    }

    public void applyFirstJoinDefaults(boolean defaultCombat) {
        this.enabled = defaultCombat;
        this.preTagEnabled = defaultCombat;
        this.hasJoinedBefore = true;
    }
}
