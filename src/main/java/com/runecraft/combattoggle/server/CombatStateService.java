package com.runecraft.combattoggle.server;

import com.runecraft.combattoggle.CombatToggle;
import com.runecraft.combattoggle.api.CombatDecision;
import com.runecraft.combattoggle.api.CooldownSource;
import com.runecraft.combattoggle.api.ModeChangeOutcome;
import com.runecraft.combattoggle.api.ModeChangeResult;
import com.runecraft.combattoggle.api.TagChangeResult;
import com.runecraft.combattoggle.api.ToggleDirection;
import com.runecraft.combattoggle.api.events.CombatTagAppliedEvent;
import com.runecraft.combattoggle.api.events.CombatTagExpiredEvent;
import com.runecraft.combattoggle.api.events.CombatToggleStateChangeEvent;
import com.runecraft.combattoggle.config.CTConfig;
import com.runecraft.combattoggle.config.ServerSettings;
import com.runecraft.combattoggle.data.CombatToggleData;
import com.runecraft.combattoggle.network.PacketHandler;
import com.runecraft.combattoggle.network.S2CSyncStatePacket;
import com.runecraft.combattoggle.policy.CooldownPolicy;
import com.runecraft.combattoggle.policy.CooldownState;
import com.runecraft.combattoggle.policy.EffectiveModeResult;
import com.runecraft.combattoggle.policy.PolicySettings;
import com.runecraft.combattoggle.policy.TagPolicy;
import com.runecraft.combattoggle.policy.TogglePolicy;
import com.runecraft.combattoggle.util.GameClock;
import com.runecraft.combattoggle.util.TeamManager;
import com.runecraft.combattoggle.util.TextUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraftforge.common.MinecraftForge;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;

/**
 * The single authoritative service for mutating Combat Toggle player state.
 *
 * <p>Unifies keybinds, {@code /ct}, {@code /combat}, {@code /peace}, admin commands, warm-ups,
 * PvP tagging/forcing, and the public API through one policy and audit pipeline.
 */
public final class CombatStateService {

    private static CombatTagTracker tracker = new CombatTagTracker();
    private static final Set<UUID> WATCH_SET = new LinkedHashSet<>();
    private static final Map<UUID, Long> NOTICE_DUE = new HashMap<>();

    private CombatStateService() {}

    public static CombatTagTracker tracker() {
        return tracker;
    }

    public static Set<UUID> watchSet() {
        return WATCH_SET;
    }

    public static Map<UUID, Long> noticeDue() {
        return NOTICE_DUE;
    }

    public static void watchPlayer(ServerPlayer player) {
        if (player != null) WATCH_SET.add(player.getUUID());
    }

    public static void scheduleClientNotice(ServerPlayer player, long dueTick) {
        if (player == null) return;
        NOTICE_DUE.put(player.getUUID(), dueTick);
        WATCH_SET.add(player.getUUID());
    }

    public static void forgetPlayer(UUID playerId) {
        WATCH_SET.remove(playerId);
        NOTICE_DUE.remove(playerId);
        tracker.markUntagged(playerId);
    }

    public static void resetForServer() {
        tracker = new CombatTagTracker();
        WATCH_SET.clear();
        NOTICE_DUE.clear();
    }

    // ------------------------------------------------------------ mode changes

    public record ChangeOptions(
            TogglePolicy.Bypass bypass,
            boolean startsToggleCooldown,
            boolean marksForcedByTag,
            boolean clearsForcedByTag,
            boolean notifiesTarget,
            boolean checkSelfAuthorization,
            boolean checkDimensionActive,
            @Nullable String actor
    ) {
        /** Backward-compatible 5-arg constructor. */
        public ChangeOptions(TogglePolicy.Bypass bypass,
                             boolean startsToggleCooldown,
                             boolean marksForcedByTag,
                             boolean clearsForcedByTag,
                             boolean notifiesTarget) {
            this(bypass, startsToggleCooldown, marksForcedByTag, clearsForcedByTag,
                    notifiesTarget, false, false, null);
        }

        public static ChangeOptions playerToggle() {
            return new ChangeOptions(TogglePolicy.Bypass.NONE, true, false, true, true, true, true, "SELF");
        }

        public static ChangeOptions adminSet(boolean bypassRequested, PolicySettings settings, boolean notify) {
            return adminSet(bypassRequested, settings, notify, "ADMIN");
        }

        public static ChangeOptions adminSet(boolean bypassRequested, PolicySettings settings, boolean notify, String actor) {
            return new ChangeOptions(TogglePolicy.Bypass.forAdmin(bypassRequested, settings),
                    true, false, true, notify, false, false, actor);
        }

        public static ChangeOptions forcedByTag() {
            return new ChangeOptions(new TogglePolicy.Bypass(true, true), false, true, false, true, false, false, "SYSTEM");
        }

        public static ChangeOptions tagExpiredRestore() {
            return new ChangeOptions(new TogglePolicy.Bypass(true, true), false, false, true, true, false, false, "SYSTEM");
        }

        public static ChangeOptions initialAssignment() {
            return new ChangeOptions(new TogglePolicy.Bypass(true, true), false, false, false, false, false, false, "SYSTEM");
        }
    }

    /**
     * Unified self-service toggle entry point shared by {@code /ct}, {@code /combattoggle toggle},
     * the keybind packet, and non-admin API calls.
     */
    public static ModeChangeResult requestSelfToggle(ServerPlayer player) {
        CombatToggleData data = CombatToggleData.get(player);
        boolean current = data.hasPendingMode() ? data.isPendingModeCombat() : data.isEnabled();
        return requestSelfMode(player, !current, false);
    }

    /**
     * Unified explicit self-set entry point shared by {@code /combat}, {@code /peace}, and
     * {@code /combattoggle combat|peace}.
     */
    public static ModeChangeResult requestSelfSet(ServerPlayer player, boolean targetCombat) {
        return requestSelfMode(player, targetCombat, true);
    }

    private static ModeChangeResult requestSelfMode(ServerPlayer player, boolean targetCombat, boolean explicitSet) {
        ServerSettings settings = CTConfig.server();
        PolicySettings policy = settings.policy();
        long nowTick = GameClock.now(player);
        CombatToggleData data = CombatToggleData.get(player);
        CooldownState cooldown = data.resolveCooldown(nowTick, policy);

        // 1. Authorization check FIRST (cannot be bypassed by keybind, command, or API)
        boolean authorized = explicitSet ? Permissions.canSelfSet(player) : Permissions.canSelfToggle(player);
        if (!authorized) {
            denySelf(player, Component.translatable("combattoggle.msg.toggle_not_allowed"));
            return result(ModeChangeOutcome.DENIED_POLICY, data, nowTick, cooldown, policy);
        }

        // 2. Dimension check
        String dimId = player.serverLevel().dimension().location().toString();
        if (!settings.isDimensionActive(dimId)) {
            denySelf(player, Component.translatable("combattoggle.msg.dimension_disabled"));
            return result(ModeChangeOutcome.DENIED_DIMENSION, data, nowTick, cooldown, policy);
        }

        // 3. Unified rate limit across commands, keybind, and self API
        if (settings.toggleRateLimitMs() > 0) {
            switch (ToggleRateLimiter.check(player.getUUID(), nowTick, player.getScoreboardName(), settings.toggleRateLimitMs())) {
                case DENY_SILENT -> {
                    return result(ModeChangeOutcome.DENIED_RATE_LIMITED, data, nowTick, cooldown, policy);
                }
                case DENY_WITH_SYNC -> {
                    sync(player);
                    return result(ModeChangeOutcome.DENIED_RATE_LIMITED, data, nowTick, cooldown, policy);
                }
                case DENY_WITH_FEEDBACK -> {
                    ServerFeedback.tell(player, Component.translatable("combattoggle.msg.toggle_rate_limited"));
                    sync(player);
                    return result(ModeChangeOutcome.DENIED_RATE_LIMITED, data, nowTick, cooldown, policy);
                }
                case ALLOW -> { /* continue */ }
            }
        }

        // 4. Cancel pending warm-up if asking for the opposite of what's pending
        if (data.hasPendingMode() && data.isPendingModeCombat() != targetCombat) {
            data.clearPendingMode();
            ServerFeedback.clearCountdown(player);
            ServerFeedback.tell(player, Component.translatable("combattoggle.msg.warmup_cancelled_self"));
            sync(player, data, nowTick, policy);
            return result(ModeChangeOutcome.WARMUP_CANCELLED, data, nowTick, cooldown, policy);
        }

        // 5. Evaluate transition guards once
        TogglePolicy.Gate gate = TogglePolicy.evaluate(
                data.isEnabled(), targetCombat, data.isTagged(nowTick), cooldown, policy,
                TogglePolicy.Bypass.NONE, true, true);
        switch (gate) {
            case UNCHANGED -> {
                ServerFeedback.tell(player, Component.translatable("combattoggle.msg.already_in_mode",
                        TextUtil.modeName(targetCombat)));
                sync(player, data, nowTick, policy);
                return result(ModeChangeOutcome.UNCHANGED, data, nowTick, cooldown, policy);
            }
            case DENIED_TAGGED -> {
                denySelf(player, Component.translatable("combattoggle.msg.cannot_toggle_tagged",
                        TextUtil.formatRemaining(data.getCombatTagRemainingMs(nowTick))));
                return result(ModeChangeOutcome.DENIED_TAGGED, data, nowTick, cooldown, policy);
            }
            case DENIED_COOLDOWN -> {
                Component reason = cooldown.dominantSource() == CooldownSource.PVP
                        ? Component.translatable("combattoggle.msg.cooldown_reason_pvp")
                        : Component.translatable("combattoggle.msg.cooldown_reason_toggle");
                denySelf(player, Component.translatable("combattoggle.msg.cooldown_active",
                        reason, TextUtil.formatRemaining(cooldown.dominantRemainingMs())));
                return result(ModeChangeOutcome.DENIED_COOLDOWN, data, nowTick, cooldown, policy);
            }
            case DENIED_POLICY -> {
                denySelf(player, Component.translatable("combattoggle.msg.toggle_not_allowed"));
                return result(ModeChangeOutcome.DENIED_POLICY, data, nowTick, cooldown, policy);
            }
            case DENIED_DIMENSION -> {
                denySelf(player, Component.translatable("combattoggle.msg.dimension_disabled"));
                return result(ModeChangeOutcome.DENIED_DIMENSION, data, nowTick, cooldown, policy);
            }
            case ALLOWED -> { /* proceed */ }
        }

        // 6. Optional warm-up delay
        if (settings.toggleWarmupTicks() > 0L) {
            data.setPendingMode(targetCombat, nowTick + settings.toggleWarmupTicks());
            watchPlayer(player);
            ServerFeedback.tell(player, Component.translatable("combattoggle.msg.warmup_started",
                    TextUtil.modeName(targetCombat), settings.toggleWarmupSeconds()));
            sync(player, data, nowTick, policy);
            return result(ModeChangeOutcome.PENDING_WARMUP, data, nowTick, cooldown, policy);
        }

        ModeChangeResult res = requestModeChange(player, targetCombat,
                CombatToggleStateChangeEvent.Reason.PLAYER_TOGGLE,
                ChangeOptions.playerToggle());
        if (res.outcome() == ModeChangeOutcome.CANCELLED_BY_EVENT) {
            denySelf(player, Component.translatable("combattoggle.msg.toggle_refused_by_mod"));
        }
        return res;
    }

    /** Commits a pending warm-up once its timer completes, re-checking authorization and guards. */
    public static void commitPendingWarmup(ServerPlayer player, CombatToggleData data) {
        boolean targetCombat = data.isPendingModeCombat();
        data.clearPendingMode();
        ServerFeedback.clearCountdown(player);

        if (!Permissions.canSelfToggle(player)) {
            ServerFeedback.tell(player, Component.translatable("combattoggle.msg.toggle_not_allowed"));
            sync(player);
            return;
        }
        requestModeChange(player, targetCombat,
                CombatToggleStateChangeEvent.Reason.WARMUP_COMMIT,
                ChangeOptions.playerToggle());
    }

    /** Cancels a pending warm-up (e.g. player took/dealt damage or policy changed). */
    public static void cancelPendingWarmup(ServerPlayer player, CombatToggleData data, String messageKey) {
        if (!data.hasPendingMode()) return;
        data.clearPendingMode();
        ServerFeedback.clearCountdown(player);
        ServerFeedback.tell(player, Component.translatable(messageKey));
        sync(player);
    }

    /** Cancels pending warm-ups for anyone who lost self-toggle authorization on config reload. */
    public static void cancelDisallowedWarmups(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            CombatToggleData.find(player).ifPresent(data -> {
                if (data.hasPendingMode() && !Permissions.canSelfToggle(player)) {
                    cancelPendingWarmup(player, data, "combattoggle.msg.warmup_cancelled_policy");
                }
            });
        }
    }

    /**
     * Evaluates and, if permitted, performs a preferred-mode change.
     */
    public static ModeChangeResult requestModeChange(ServerPlayer player,
                                                     boolean targetCombat,
                                                     CombatToggleStateChangeEvent.Reason reason,
                                                     ChangeOptions options) {
        ServerSettings settings = CTConfig.server();
        PolicySettings policy = settings.policy();
        long nowTick = GameClock.now(player);
        CombatToggleData data = CombatToggleData.get(player);

        boolean currentCombat = data.isEnabled();
        boolean tagged = data.isTagged(nowTick);
        CooldownState cooldown = data.resolveCooldown(nowTick, policy);

        boolean selfAuthorized = !options.checkSelfAuthorization() || Permissions.canSelfToggle(player);
        boolean dimActive = !options.checkDimensionActive()
                || settings.isDimensionActive(player.serverLevel().dimension().location().toString());

        TogglePolicy.Gate gate = TogglePolicy.evaluate(
                currentCombat, targetCombat, tagged, cooldown, policy,
                options.bypass(), selfAuthorized, dimActive);

        switch (gate) {
            case UNCHANGED -> {
                return result(ModeChangeOutcome.UNCHANGED, data, nowTick, cooldown, policy);
            }
            case DENIED_POLICY -> {
                return result(ModeChangeOutcome.DENIED_POLICY, data, nowTick, cooldown, policy);
            }
            case DENIED_DIMENSION -> {
                return result(ModeChangeOutcome.DENIED_DIMENSION, data, nowTick, cooldown, policy);
            }
            case DENIED_TAGGED -> {
                return result(ModeChangeOutcome.DENIED_TAGGED, data, nowTick, cooldown, policy);
            }
            case DENIED_COOLDOWN -> {
                return result(ModeChangeOutcome.DENIED_COOLDOWN, data, nowTick, cooldown, policy);
            }
            case ALLOWED -> { /* fall through */ }
        }

        CombatToggleStateChangeEvent event =
                new CombatToggleStateChangeEvent(player, currentCombat, targetCombat, reason);
        if (MinecraftForge.EVENT_BUS.post(event)) {
            CombatMetrics.modeChangeCancelled();
            CombatToggle.LOGGER.debug("Mode change for {} ({}) cancelled by another mod",
                    player.getScoreboardName(), reason);
            return result(ModeChangeOutcome.CANCELLED_BY_EVENT, data, nowTick, cooldown, policy);
        }

        data.setEnabled(targetCombat);
        data.setInitialized(true);
        data.clearPendingMode();

        if (options.startsToggleCooldown() && policy.cooldownTriggersOnToggle()) {
            data.setLastToggleTick(nowTick);
        }
        if (options.marksForcedByTag()) {
            if (!data.isForcedByTag()) data.markForcedByTag(currentCombat);
        }
        if (options.clearsForcedByTag()) {
            data.clearForcedByTag();
        }

        // Entering Peace mode calls off nearby owned pets pursuing now-disallowed PvP targets
        if (!targetCombat) {
            PetAggressionService.clearDisallowedTargetsNear(player);
        }

        EffectiveModeResult eff = CombatPolicyService.effectiveModeFor(player);
        TeamManager.updatePlayerTeam(player, eff.effectiveCombat());
        CombatMetrics.modeChanged();

        if (settings.auditLog()) {
            CombatToggle.LOGGER.info(
                    "[audit] actor={} target={} ({}) reason={} preferred={}->{} effective={} region={}",
                    options.actor() == null ? "SYSTEM" : options.actor(),
                    player.getScoreboardName(),
                    player.getUUID(),
                    reason,
                    currentCombat ? "COMBAT" : "PEACE",
                    targetCombat ? "COMBAT" : "PEACE",
                    eff.effectiveCombat() ? "COMBAT" : "PEACE",
                    eff.regionId() == null ? "none" : eff.regionId());
        }

        CooldownState after = data.resolveCooldown(nowTick, policy);

        if (options.notifiesTarget()) {
            ServerFeedback.tell(player, changeMessage(reason, targetCombat, data.getCombatTagRemainingMs(nowTick)));
            ServerFeedback.modeChanged(player, eff.effectiveCombat());
            playAccepted(player);
        }
        sync(player, data, nowTick, policy);

        return result(ModeChangeOutcome.CHANGED, data, nowTick, after, policy);
    }

    private static Component changeMessage(CombatToggleStateChangeEvent.Reason reason,
                                           boolean targetCombat,
                                           long tagRemainingMs) {
        String remaining = TextUtil.formatRemaining(tagRemainingMs);
        return switch (reason) {
            case PLAYER_TOGGLE, WARMUP_COMMIT, INITIAL_ASSIGNMENT, JOIN_RESET ->
                    Component.translatable("combattoggle.msg.mode_set", TextUtil.modeName(targetCombat));
            case ADMIN_SET, GROUP_BULK_SET ->
                    Component.translatable("combattoggle.msg.admin_set_mode", TextUtil.modeName(targetCombat));
            case FORCE_COMBAT_WHILE_TAGGED ->
                    Component.translatable("combattoggle.msg.forced_combat_pvp", remaining);
            case FORCE_COMBAT_ADMIN_TAG ->
                    Component.translatable("combattoggle.msg.forced_combat_admin_tag", remaining);
            case FORCE_COMBAT_ON_LOGIN ->
                    Component.translatable("combattoggle.msg.forced_combat_login", remaining);
            case TAG_EXPIRED_RESTORE ->
                    Component.translatable("combattoggle.msg.mode_restored_after_tag", TextUtil.modeName(targetCombat));
        };
    }

    private static ModeChangeResult result(ModeChangeOutcome outcome,
                                           CombatToggleData data,
                                           long nowTick,
                                           CooldownState cooldown,
                                           PolicySettings policy) {
        ToggleDirection next = ToggleDirection.nextFor(data.isEnabled());
        return new ModeChangeResult(
                outcome,
                data.isEnabled(),
                data.getCombatTagRemainingTicks(nowTick),
                cooldown.dominantRemainingTicks(),
                cooldown.dominantSource(),
                cooldown.blocks(policy.cooldownScope(), next));
    }

    // ------------------------------------------------------------------- tags

    public static TagChangeResult applyOrExtendTag(ServerPlayer player, long durationTicks) {
        PolicySettings policy = CTConfig.server().policy();
        long nowTick = GameClock.now(player);
        CombatToggleData data = CombatToggleData.get(player);

        TagChangeResult result = applyTagWithoutSync(player, data, durationTicks, nowTick);
        if (result.deadlineMoved()) {
            data.setTaggedInArenaOnly(false);
            watchPlayer(player);
        }
        sync(player, data, nowTick, policy);
        return result;
    }

    private static TagChangeResult applyTagWithoutSync(ServerPlayer player, CombatToggleData data,
                                                       long durationTicks, long nowTick) {
        if (durationTicks <= 0L) {
            return new TagChangeResult(TagChangeResult.Outcome.DISABLED,
                    data.getCombatTagUntilTick(), data.getCombatTagRemainingTicks(nowTick));
        }

        TagPolicy.Result applied = TagPolicy.apply(nowTick, data.getCombatTagUntilTick(), durationTicks);
        if (!applied.extended()) {
            return new TagChangeResult(TagChangeResult.Outcome.UNCHANGED,
                    data.getCombatTagUntilTick(), data.getCombatTagRemainingTicks(nowTick));
        }

        data.setCombatTagUntilTick(applied.deadlineTick());
        tracker.markTagged(player.getUUID(), applied.deadlineTick());
        watchPlayer(player);

        TagChangeResult.Outcome outcome = applied.freshTag()
                ? TagChangeResult.Outcome.APPLIED
                : TagChangeResult.Outcome.EXTENDED;
        if (applied.freshTag()) {
            CombatMetrics.tagApplied();
        } else {
            CombatMetrics.tagExtended();
        }

        MinecraftForge.EVENT_BUS.post(
                new CombatTagAppliedEvent(player, durationTicks, applied.deadlineTick(), outcome));

        return new TagChangeResult(outcome, applied.deadlineTick(), applied.deadlineTick() - nowTick);
    }

    /** Backward-compatible 3-arg PvP interaction commit (defaults to non-arena mutual hit). */
    public static void applyPvpInteraction(ServerPlayer attacker, ServerPlayer victim, long nowTick) {
        CombatDecision decision = CombatPolicyService.evaluatePlayers(attacker, victim, null);
        applyPvpInteraction(attacker, victim, decision, nowTick, true);
    }

    /**
     * Applies every consequence of one authorized PvP engagement.
     *
     * @param applyCooldowns true on landed positive damage ({@code LivingHurtEvent}); false on
     *                       attempted-hit pre-tagging ({@code tagOnAttemptedHit}) so cooldowns and
     *                       events are not applied twice for the same swing.
     */
    public static void applyPvpInteraction(@Nullable ServerPlayer attacker,
                                           @Nullable ServerPlayer victim,
                                           CombatDecision decision,
                                           long nowTick,
                                           boolean applyCooldowns) {
        PolicySettings policy = CTConfig.server().policy();
        if (attacker != null) {
            applyPvpTo(attacker, policy, nowTick, true,
                    decision.tagAttacker(), applyCooldowns, decision.arenaForcedEngagement());
        }
        if (victim != null) {
            applyPvpTo(victim, policy, nowTick, false,
                    decision.tagVictim(), applyCooldowns && policy.cooldownAppliesToVictim(),
                    decision.arenaForcedEngagement());
        }
    }

    private static void applyPvpTo(ServerPlayer player,
                                   PolicySettings policy,
                                   long nowTick,
                                   boolean isAttacker,
                                   boolean shouldTag,
                                   boolean applyCooldown,
                                   boolean arenaForcedEngagement) {
        CombatToggleData data = CombatToggleData.find(player).orElse(null);
        if (data == null) return;

        if (shouldTag && policy.taggingEnabled()) {
            long tagTicks = policy.tagTicksFor(isAttacker);
            TagChangeResult tag = applyTagWithoutSync(player, data, tagTicks, nowTick);
            if (tag.outcome() == TagChangeResult.Outcome.APPLIED) {
                ServerFeedback.tell(player, Component.translatable(
                        "combattoggle.msg.combat_tagged", policy.tagSecondsFor(isAttacker)));
            }
            if (arenaForcedEngagement && !data.isEnabled()) {
                // Forced arena hit tags the player for anti-combat-log / exit guard, but NEVER
                // overwrites their saved Peace preference into global Combat!
                data.setTaggedInArenaOnly(true);
            } else if (!arenaForcedEngagement) {
                data.setTaggedInArenaOnly(false);
            }
        }

        if (applyCooldown && policy.cooldownTriggersOnPvp()) {
            data.setLastPvpTick(nowTick);
        }

        // Never force-flip saved preference to global Combat for a forced arena engagement!
        boolean forced = false;
        if (!arenaForcedEngagement
                && !data.isTaggedInArenaOnly()
                && policy.forceCombatWhileTagged()
                && data.isTagged(nowTick)
                && !data.isEnabled()) {
            forced = requestModeChange(player, true,
                    CombatToggleStateChangeEvent.Reason.FORCE_COMBAT_WHILE_TAGGED,
                    ChangeOptions.forcedByTag()).changed();
        }

        if (!forced) {
            sync(player, data, nowTick, policy);
        }
    }

    public static boolean clearTag(ServerPlayer player) {
        long nowTick = GameClock.now(player);
        CombatToggleData data = CombatToggleData.get(player);
        boolean hadTag = data.hasTagRecord() || data.getFrozenTagRemainingTicks() > 0L;

        data.setCombatTagUntilTick(TagPolicy.NO_TAG_TICK);
        data.setFrozenTagRemainingTicks(0L);
        data.setTagExpiryNotified(true);
        data.clearForcedByTag();
        data.setTaggedInArenaOnly(false);
        tracker.markUntagged(player.getUUID());
        RegionTracker.clearExitGuardAnchor(player.getUUID());
        ServerFeedback.clearCountdown(player);

        sync(player, data, nowTick, CTConfig.server().policy());
        return hadTag;
    }

    public static void handleTagExpiry(ServerPlayer player, boolean deferred) {
        ServerSettings settings = CTConfig.server();
        long nowTick = GameClock.now(player);
        CombatToggleData data = CombatToggleData.get(player);

        if (data.isTagExpiryNotified()) return;
        data.setTagExpiryNotified(true);
        data.setTaggedInArenaOnly(false);
        RegionTracker.clearExitGuardAnchor(player.getUUID());
        ServerFeedback.clearCountdown(player);

        ServerFeedback.tell(player, Component.translatable("combattoggle.msg.tag_expired"));
        CombatMetrics.tagExpired();
        MinecraftForge.EVENT_BUS.post(new CombatTagExpiredEvent(player, deferred));

        if (data.isForcedByTag() && settings.policy().restoreModeAfterTag()) {
            boolean restoreTo = data.isPreForceCombat();
            ModeChangeResult restore = requestModeChange(player, restoreTo,
                    CombatToggleStateChangeEvent.Reason.TAG_EXPIRED_RESTORE,
                    ChangeOptions.tagExpiredRestore());
            if (!restore.changed()) {
                data.clearForcedByTag();
                sync(player, data, nowTick, settings.policy());
            }
        } else if (data.isForcedByTag()) {
            data.clearForcedByTag();
            sync(player, data, nowTick, settings.policy());
        } else {
            sync(player, data, nowTick, settings.policy());
        }
    }

    public static void resetCooldown(ServerPlayer player) {
        CombatToggleData data = CombatToggleData.get(player);
        data.setLastToggleTick(CooldownPolicy.NO_ACTIVITY_TICK);
        data.setLastPvpTick(CooldownPolicy.NO_ACTIVITY_TICK);
        sync(player);
    }

    // ------------------------------------------------------------------ sync

    public static void sync(ServerPlayer player) {
        if (player == null || player.server == null) return;
        long nowTick = GameClock.now(player);
        CombatToggleData.find(player).ifPresent(data ->
                sync(player, data, nowTick, CTConfig.server().policy()));
    }

    private static void sync(ServerPlayer player, CombatToggleData data, long nowTick, PolicySettings policy) {
        EffectiveModeResult eff = CombatPolicyService.effectiveModeFor(player);
        boolean canToggle = Permissions.canSelfToggle(player);
        PacketHandler.sendToPlayer(player, S2CSyncStatePacket.of(data, eff, canToggle, nowTick, policy));
    }

    public static void syncAll(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            sync(player);
        }
    }

    public static OptionalLong liveDeadline(MinecraftServer server, UUID playerId) {
        ServerPlayer player = server.getPlayerList().getPlayer(playerId);
        if (player == null) return OptionalLong.empty();
        return CombatToggleData.find(player)
                .map(d -> OptionalLong.of(d.getCombatTagUntilTick()))
                .orElseGet(OptionalLong::empty);
    }

    private static void denySelf(ServerPlayer player, Component message) {
        ServerFeedback.tell(player, message);
        playDenied(player);
        sync(player);
    }

    public static void playAccepted(ServerPlayer player) {
        if (!CTConfig.server().playToggleSounds() || !ServerFeedback.canReceive(player)) return;
        player.playNotifySound(SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.5F, 1.4F);
    }

    public static void playDenied(ServerPlayer player) {
        if (!CTConfig.server().playToggleSounds() || !ServerFeedback.canReceive(player)) return;
        player.playNotifySound(SoundEvents.VILLAGER_NO, SoundSource.PLAYERS, 0.4F, 1.2F);
    }
}
