package com.runecraft.combattoggle.server;

import com.runecraft.combattoggle.CombatToggle;
import com.runecraft.combattoggle.api.ChangeCause;
import com.runecraft.combattoggle.api.CombatMode;
import com.runecraft.combattoggle.api.ToggleAccessPolicy;
import com.runecraft.combattoggle.api.event.CombatModeChangeEvent;
import com.runecraft.combattoggle.api.event.CombatTagEvent;
import com.runecraft.combattoggle.common.PerPlayerThrottle;
import com.runecraft.combattoggle.common.ServerRules;
import com.runecraft.combattoggle.common.TextHelper;
import com.runecraft.combattoggle.common.data.CombatToggleData;
import com.runecraft.combattoggle.common.network.PacketHandler;
import com.runecraft.combattoggle.common.network.S2CSyncStatePacket;
import com.runecraft.combattoggle.policy.EffectiveModeResult;
import com.runecraft.combattoggle.util.GameClock;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.server.ServerLifecycleHooks;

import java.util.UUID;

/**
 * Central authoritative toggle service on Forge 1.19.2.
 *
 * <p>Commands, keybind packets, and player-initiated API requests all converge here so permission
 * checks ({@link ToggleAccessPolicy}), rate limiting, cooldowns, tags, warm-ups, audit logs, and
 * events can never drift apart or be bypassed.
 */
public final class ToggleService {

    private ToggleService() {}

    /** Outcome of a mode-change attempt. Preserves all 2.0.0 constants verbatim. */
    public enum Status {
        SUCCESS,
        PENDING_WARMUP,
        WARMUP_CANCELLED,
        ALREADY_IN_MODE,
        RATE_LIMITED,
        BLOCKED_TAG,
        BLOCKED_COOLDOWN,
        BLOCKED_DIMENSION,
        VETOED,
        /** 2.1.0: denied by {@link ToggleAccessPolicy} or missing self-toggle permission node. */
        BLOCKED_PERMISSION
    }

    public record Result(Status status, long remainingMs) {
        public static Result of(Status status) {
            return new Result(status, 0L);
        }

        public boolean applied() {
            return status == Status.SUCCESS;
        }
    }

    private static final PerPlayerThrottle TOGGLE_THROTTLE = new PerPlayerThrottle(500L);
    private static final PerPlayerThrottle RATE_LIMIT_MSG = new PerPlayerThrottle(5000L);

    public static void clearPlayerEntries(UUID playerId) {
        PerPlayerThrottle.clearAllForPlayer(playerId);
    }

    // ----- entry points

    public static void requestToggleFromKeybind(ServerPlayer p) {
        toggle(p, ChangeCause.KEYBIND);
    }

    public static Result toggle(ServerPlayer p, ChangeCause cause) {
        if (!Permissions.canSelfToggle(p)) {
            notifyPermissionDenied(p);
            sendSync(p);
            return Result.of(Status.BLOCKED_PERMISSION);
        }
        CombatToggleData d = CombatToggleData.get(p);
        boolean current = d.hasPendingMode() ? d.isPendingModeCombat() : d.isEnabled();
        return requestMode(p, d, !current, cause, true);
    }

    public static Result setMode(ServerPlayer p, boolean wantCombat, ChangeCause cause) {
        boolean selfInitiated = (cause == ChangeCause.COMMAND || cause == ChangeCause.KEYBIND);
        if (selfInitiated && !Permissions.canSelfSet(p)) {
            notifyPermissionDenied(p);
            sendSync(p);
            return Result.of(Status.BLOCKED_PERMISSION);
        }
        CombatToggleData d = CombatToggleData.get(p);
        boolean effective = d.hasPendingMode() ? d.isPendingModeCombat() : d.isEnabled();
        if (effective == wantCombat) {
            ServerFeedback.tell(p, Component.translatable("combattoggle.msg.already_in_mode", TextHelper.modeName(wantCombat)));
            sendSync(p);
            return Result.of(Status.ALREADY_IN_MODE);
        }
        return requestMode(p, d, wantCombat, cause, true);
    }

    /** Player-scoped API entry point that honors {@link ToggleAccessPolicy} and permission nodes. */
    public static Result requestPlayerToggle(ServerPlayer p, boolean wantCombat, ChangeCause cause) {
        if (!Permissions.canSelfSet(p)) {
            notifyPermissionDenied(p);
            sendSync(p);
            return Result.of(Status.BLOCKED_PERMISSION);
        }
        return setMode(p, wantCombat, cause == null ? ChangeCause.API : cause);
    }

    private static void notifyPermissionDenied(ServerPlayer p) {
        if (ServerRules.get().toggleAccessPolicy == ToggleAccessPolicy.ADMIN_ONLY) {
            ServerFeedback.tell(p, Component.translatable("combattoggle.msg.toggle_admin_only"));
        } else {
            ServerFeedback.tell(p, Component.translatable("combattoggle.msg.toggle_no_permission"));
        }
    }

    private static Result requestMode(ServerPlayer p, CombatToggleData d, boolean wantCombat,
                                      ChangeCause cause, boolean notify) {
        ServerRules.Rules rules = ServerRules.get();
        long nowTick = GameClock.now(p.server);

        if (rules.toggleRateLimitMs > 0 && !TOGGLE_THROTTLE.tryAcquire(p.getUUID(), rules.toggleRateLimitMs)) {
            CombatToggle.LOGGER.debug("Toggle rate-limited for {}", p.getScoreboardName());
            sendSync(p);
            if (notify && RATE_LIMIT_MSG.tryAcquire(p.getUUID())) {
                ServerFeedback.tell(p, Component.translatable("combattoggle.msg.toggle_rate_limited"));
            }
            return Result.of(Status.RATE_LIMITED);
        }

        if (d.hasPendingMode() && d.isPendingModeCombat() != wantCombat) {
            d.clearPendingMode();
            ServerFeedback.clearCountdown(p);
            if (notify) {
                ServerFeedback.tell(p, Component.translatable("combattoggle.msg.warmup_cancelled_self"));
            }
            sendSync(p);
            return Result.of(Status.WARMUP_CANCELLED);
        }

        Result guard = checkGuards(p, d, nowTick, wantCombat, notify);
        if (guard != null) return guard;

        if (rules.toggleWarmupTicks > 0) {
            d.setPendingMode(wantCombat, nowTick + rules.toggleWarmupTicks);
            CombatToggleTicker.watch(p);
            if (notify) {
                ServerFeedback.tell(p, Component.translatable("combattoggle.msg.warmup_started",
                        TextHelper.modeName(wantCombat), rules.toggleWarmupSeconds));
            }
            sendSync(p);
            return Result.of(Status.PENDING_WARMUP);
        }

        return applyMode(p, d, wantCombat, cause, notify, null);
    }

    private static Result checkGuards(ServerPlayer p, CombatToggleData d, long nowTick,
                                      boolean wantCombat, boolean notify) {
        ServerRules.Rules rules = ServerRules.get();

        if (!CombatPolicyService.isDimensionActive(p.getLevel())) {
            if (notify) ServerFeedback.tell(p, Component.translatable("combattoggle.msg.dimension_disabled"));
            return Result.of(Status.BLOCKED_DIMENSION);
        }

        if (!wantCombat && d.isTagged(nowTick) && (rules.forceCombatWhileTagged || !rules.allowToggleWhileTagged)) {
            long remainingMs = d.getCombatTagRemainingMs(nowTick);
            if (notify) {
                ServerFeedback.tell(p, Component.translatable("combattoggle.msg.cannot_toggle_tagged",
                        TextHelper.formatRemaining(remainingMs)));
            }
            return new Result(Status.BLOCKED_TAG, remainingMs);
        }

        if (d.isCooldownActiveForDirection(nowTick, wantCombat)) {
            long remainingMs = d.getRemainingCooldownMs(nowTick);
            if (notify) {
                CombatToggleData.CooldownSource src = d.getDominantCooldownSource(nowTick);
                Component reason = src == CombatToggleData.CooldownSource.PVP
                        ? Component.translatable("combattoggle.msg.cooldown_reason_pvp")
                        : Component.translatable("combattoggle.msg.cooldown_reason_toggle");
                ServerFeedback.tell(p, Component.translatable("combattoggle.msg.cooldown_active", reason,
                        TextHelper.formatRemaining(remainingMs)));
            }
            return new Result(Status.BLOCKED_COOLDOWN, remainingMs);
        }

        return null;
    }

    private static Result applyMode(ServerPlayer p, CombatToggleData d, boolean wantCombat,
                                    ChangeCause cause, boolean notify, String actor) {
        CombatMode from = CombatMode.of(d.isEnabled());
        CombatMode to = CombatMode.of(wantCombat);

        if (MinecraftForge.EVENT_BUS.post(new CombatModeChangeEvent.Pre(p, from, to, cause))) {
            if (notify) ServerFeedback.tell(p, Component.translatable("combattoggle.msg.change_vetoed"));
            sendSync(p);
            return Result.of(Status.VETOED);
        }

        long nowTick = GameClock.now(p.server);
        d.setEnabled(wantCombat);
        d.clearPendingMode();
        if (!d.isTagged(nowTick)) {
            d.setPreTagEnabled(wantCombat);
        }
        if (ServerRules.get().cooldownTriggersOnToggle && cause != ChangeCause.ADMIN && cause != ChangeCause.JOIN) {
            d.setLastToggleTick(nowTick);
        }

        EffectiveModeResult eff = CombatPolicyService.effectiveMode(p);
        TeamManager.updatePlayerTeam(p, eff.effectiveCombat());

        if (notify) {
            ServerFeedback.tell(p, Component.translatable("combattoggle.msg.mode_set", TextHelper.modeName(wantCombat)));
            if (eff.isOverridden() && eff.effectiveCombat() != wantCombat) {
                ServerFeedback.tell(p, Component.translatable("combattoggle.msg.mode_effective_override",
                        TextHelper.modeName(eff.effectiveCombat()),
                        eff.label() != null ? eff.label() : eff.overrideKind().name()));
            }
        }
        ServerFeedback.modeChanged(p, eff.effectiveCombat());
        sendSync(p);

        audit(actor, p, cause, from.name() + " -> " + to.name() + " (effective=" + (eff.effectiveCombat() ? "COMBAT" : "PEACE") + ")");
        MinecraftForge.EVENT_BUS.post(new CombatModeChangeEvent.Post(p, from, to, cause));
        return Result.of(Status.SUCCESS);
    }

    // ----- warm-up resolution

    public static void commitPendingMode(ServerPlayer p, CombatToggleData d) {
        // Re-verify authorization at commit time (policy may have switched to ADMIN_ONLY mid-warmup)
        if (!Permissions.canSelfToggle(p)) {
            cancelPendingMode(p, d, "combattoggle.msg.warmup_cancelled_policy");
            return;
        }
        boolean wantCombat = d.isPendingModeCombat();
        d.clearPendingMode();
        ServerFeedback.clearCountdown(p);
        applyMode(p, d, wantCombat, ChangeCause.WARMUP, true, null);
    }

    public static void cancelPendingMode(ServerPlayer p, CombatToggleData d, String reasonKey) {
        if (!d.hasPendingMode()) return;
        d.clearPendingMode();
        ServerFeedback.clearCountdown(p);
        ServerFeedback.tell(p, Component.translatable(reasonKey));
        sendSync(p);
    }

    /** Called on config reload to drop pending warmups that are no longer authorized. */
    public static void onConfigReloaded() {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            CombatToggleData d = CombatToggleData.getOrNull(p);
            if (d != null && d.hasPendingMode() && !Permissions.canSelfToggle(p)) {
                cancelPendingMode(p, d, "combattoggle.msg.warmup_cancelled_policy");
            }
            sendSync(p);
        }
    }

    // ----- admin path

    public static Result adminSet(ServerPlayer target, boolean wantCombat, boolean bypass, String actor) {
        ServerRules.Rules rules = ServerRules.get();
        long nowTick = GameClock.now(target.server);
        CombatToggleData d = CombatToggleData.get(target);

        if (d.isEnabled() == wantCombat && !d.hasPendingMode()) {
            return Result.of(Status.ALREADY_IN_MODE);
        }

        boolean bypassTag = bypass && rules.allowAdminBypassTag;
        if (!wantCombat && d.isTagged(nowTick) && rules.forceCombatWhileTagged && !bypassTag) {
            return new Result(Status.BLOCKED_TAG, d.getCombatTagRemainingMs(nowTick));
        }

        boolean bypassCooldown = bypass && rules.allowAdminBypassCooldown;
        if (!bypassCooldown && d.isCooldownActiveForDirection(nowTick, wantCombat)) {
            return new Result(Status.BLOCKED_COOLDOWN, d.getRemainingCooldownMs(nowTick));
        }

        Result r = applyMode(target, d, wantCombat, ChangeCause.ADMIN, false, actor);
        if (r.applied()) {
            EffectiveModeResult eff = CombatPolicyService.effectiveMode(target);
            ServerFeedback.tell(target, Component.translatable("combattoggle.msg.admin_set_mode", TextHelper.modeName(wantCombat)));
            if (eff.isOverridden() && eff.effectiveCombat() != wantCombat) {
                ServerFeedback.tell(target, Component.translatable("combattoggle.msg.mode_effective_override",
                        TextHelper.modeName(eff.effectiveCombat()),
                        eff.label() != null ? eff.label() : eff.overrideKind().name()));
            }
        }
        return r;
    }

    // ----- tagging

    /** 2.0.0-compatible 5-arg overload. */
    public static long applyPvpTag(ServerPlayer p, CombatToggleData d, long nowTick,
                                   boolean isAttacker, ServerPlayer other) {
        return applyPvpTag(p, d, nowTick, isAttacker, other, false);
    }

    public static long applyPvpTag(ServerPlayer p, CombatToggleData d, long nowTick,
                                   boolean isAttacker, ServerPlayer other, boolean arenaForcedEngagement) {
        long duration = ServerRules.get().tagTicksFor(isAttacker);
        if (duration <= 0) return d.getCombatTagRemainingTicks(nowTick);

        CombatTagEvent event = new CombatTagEvent(p, other, isAttacker, duration);
        if (MinecraftForge.EVENT_BUS.post(event)) return d.getCombatTagRemainingTicks(nowTick);
        if (event.getDurationTicks() <= 0) return d.getCombatTagRemainingTicks(nowTick);

        boolean wasTagged = d.isTagged(nowTick);
        if (!wasTagged) {
            d.setPreTagEnabled(d.isEnabled());
            d.setTaggedInArenaOnly(arenaForcedEngagement && !d.isEnabled());
        } else if (!arenaForcedEngagement) {
            // An ordinary open-world PvP hit promotes any earlier arena-only tag
            d.setTaggedInArenaOnly(false);
        }
        long remaining = d.applyTagTicks(nowTick, event.getDurationTicks());
        CombatToggleTicker.watch(p);
        return remaining;
    }

    public static long applyAdminTag(ServerPlayer target, int seconds, String actor) {
        long nowTick = GameClock.now(target.server);
        CombatToggleData d = CombatToggleData.get(target);
        long before = d.getCombatTagRemainingTicks(nowTick);

        if (!d.isTagged(nowTick)) d.setPreTagEnabled(d.isEnabled());
        d.setTaggedInArenaOnly(false);
        d.setTagTicks(nowTick, seconds * CombatToggleData.TICKS_PER_SECOND);
        CombatToggleTicker.watch(target);

        if (ServerRules.get().forceCombatWhileTagged && !d.isEnabled()) {
            applyMode(target, d, true, ChangeCause.TAG_FORCE, false, actor);
        }

        ServerFeedback.tell(target, Component.translatable("combattoggle.msg.you_tagged", seconds));
        sendSync(target);
        audit(actor, target, ChangeCause.ADMIN,
                "tag " + TextHelper.secondsCeil(before) + "s -> " + seconds + "s");
        return d.getCombatTagRemainingTicks(nowTick);
    }

    public static void clearTag(ServerPlayer target, String actor) {
        long nowTick = GameClock.now(target.server);
        CombatToggleData d = CombatToggleData.get(target);
        long before = d.getCombatTagRemainingTicks(nowTick);
        d.clearTag();
        ServerFeedback.clearCountdown(target);
        ServerFeedback.tell(target, Component.translatable("combattoggle.msg.tag_cleared"));
        sendSync(target);
        audit(actor, target, ChangeCause.ADMIN, "tag " + TextHelper.secondsCeil(before) + "s -> 0s");
    }

    public static void resetCooldown(ServerPlayer target, String actor) {
        CombatToggleData d = CombatToggleData.get(target);
        long before = d.getRemainingCooldownTicks(GameClock.now(target.server));
        d.resetCooldown();
        sendSync(target);
        audit(actor, target, ChangeCause.ADMIN, "cooldown " + TextHelper.secondsCeil(before) + "s -> 0s");
    }

    public static boolean forceCombatIfNeeded(ServerPlayer p, CombatToggleData d, long nowTick) {
        if (d.isEnabled() || d.isTaggedInArenaOnly()) return false;
        if (!ServerRules.get().forceCombatWhileTagged) return false;
        applyMode(p, d, true, ChangeCause.TAG_FORCE, false, null);
        ServerFeedback.tell(p, Component.translatable("combattoggle.msg.admin_force_flipped",
                TextHelper.formatRemaining(d.getCombatTagRemainingMs(nowTick))));
        return true;
    }

    public static void revertToPreTagMode(ServerPlayer p, CombatToggleData d) {
        if (d.isEnabled() == d.isPreTagEnabled()) return;
        applyMode(p, d, d.isPreTagEnabled(), ChangeCause.TAG_EXPIRY, false, null);
        ServerFeedback.tell(p, Component.translatable("combattoggle.msg.mode_reverted",
                TextHelper.modeName(d.isPreTagEnabled())));
    }

    public static void applyJoinMode(ServerPlayer p, CombatToggleData d, boolean wantCombat) {
        if (d.isEnabled() == wantCombat) return;
        applyMode(p, d, wantCombat, ChangeCause.JOIN, false, null);
    }

    // ----- sync + audit

    public static void sendSync(ServerPlayer p) {
        if (p == null || p.connection == null) return;
        long nowTick = GameClock.now(p.server);
        CombatToggleData d = CombatToggleData.getOrNull(p);
        if (d == null) return;

        EffectiveModeResult eff = CombatPolicyService.effectiveMode(p);
        boolean selfAllowed = Permissions.canSelfToggle(p);
        String label = eff.label() != null ? eff.label() : "";

        PacketHandler.sendToPlayer(p, new S2CSyncStatePacket(
                d.isEnabled(),
                eff.effectiveCombat(),
                d.getCombatTagRemainingMs(nowTick),
                d.getRemainingCooldownMs(nowTick),
                d.getPendingRemainingTicks(nowTick) * CombatToggleData.MS_PER_TICK,
                d.isPendingModeCombat(),
                d.getArenaGraceRemainingMs(nowTick),
                selfAllowed,
                eff.overrideKind().wireId(),
                label));
    }

    static void audit(String actor, ServerPlayer target, ChangeCause cause, String change) {
        if (!ServerRules.get().auditLog) return;
        CombatToggle.LOGGER.info("[audit] actor={} target={} ({}) origin={} change={}",
                actor == null ? "SELF" : actor, target.getScoreboardName(), target.getUUID(), cause, change);
    }

    static void auditOffline(String actor, String targetName, ChangeCause cause, String change) {
        if (!ServerRules.get().auditLog) return;
        CombatToggle.LOGGER.info("[audit] actor={} target={} (offline) origin={} change={}",
                actor == null ? "SELF" : actor, targetName, cause, change);
    }
}
