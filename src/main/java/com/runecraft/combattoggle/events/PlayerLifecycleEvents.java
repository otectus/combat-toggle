package com.runecraft.combattoggle.events;

import com.runecraft.combattoggle.api.ClientModNotice;
import com.runecraft.combattoggle.api.events.CombatLoggedOutEvent;
import com.runecraft.combattoggle.api.events.CombatToggleStateChangeEvent;
import com.runecraft.combattoggle.config.CTConfig;
import com.runecraft.combattoggle.config.ServerSettings;
import com.runecraft.combattoggle.data.CombatToggleData;
import com.runecraft.combattoggle.policy.EffectiveModeResult;
import com.runecraft.combattoggle.server.ClientModPresence;
import com.runecraft.combattoggle.server.CombatLogBody;
import com.runecraft.combattoggle.server.CombatPolicyService;
import com.runecraft.combattoggle.server.CombatStateService;
import com.runecraft.combattoggle.server.RegionTracker;
import com.runecraft.combattoggle.server.ServerFeedback;
import com.runecraft.combattoggle.server.ToggleRateLimiter;
import com.runecraft.combattoggle.server.region.RegionManager;
import com.runecraft.combattoggle.util.GameClock;
import com.runecraft.combattoggle.util.TeamManager;
import com.runecraft.combattoggle.util.TextUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import static com.runecraft.combattoggle.CombatToggle.LOGGER;
import static com.runecraft.combattoggle.CombatToggle.MODID;

/**
 * Login, respawn, dimension-change, and logout handling.
 */
@Mod.EventBusSubscriber(modid = MODID)
public final class PlayerLifecycleEvents {

    private static final String LEGACY_ROOT = "combat_toggle";

    private PlayerLifecycleEvents() {}

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;

        ServerSettings settings = CTConfig.server();
        long nowTick = GameClock.now(player);
        CombatToggleData data = CombatToggleData.get(player);

        migrateLegacyData(player, data);
        data.sanitize(nowTick, player.getScoreboardName());

        // Settle any KEEP_BODY stand-in before anything else touches the player.
        CombatLogBody.resolveOnLogin(player);

        // Restore any offline-frozen tag or cooldown remainders exactly once.
        boolean thawedTag = data.thawForLogin(nowTick, settings.policy());

        applyInitialOrResetMode(player, data, settings);
        sendWelcomeIfDue(player, data, settings);
        settleTagState(player, data, nowTick, settings, thawedTag);

        RegionTracker.seedPlayer(player);
        EffectiveModeResult eff = CombatPolicyService.effectiveModeFor(player);
        TeamManager.updatePlayerTeam(player, eff.effectiveCombat());
        CombatStateService.sync(player);

        if (settings.clientModNotice() != ClientModNotice.OFF) {
            CombatStateService.scheduleClientNotice(player, nowTick + settings.clientModNoticeDelayTicks());
        }

        if (LOGGER.isDebugEnabled()) {
            LOGGER.debug("Login state for {}: preferred={}, effective={}, tagged={}",
                    player.getScoreboardName(),
                    data.isEnabled() ? "COMBAT" : "PEACE",
                    eff.effectiveCombat() ? "COMBAT" : "PEACE",
                    data.isTagged(nowTick));
        }
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;

        ServerSettings settings = CTConfig.server();
        long nowTick = GameClock.now(player);
        CombatToggleData data = CombatToggleData.get(player);
        data.sanitize(nowTick, player.getScoreboardName());

        RegionTracker.clearExitGuardAnchor(player.getUUID());

        if (!event.isEndConquered() && settings.respawnProtectionSeconds() > 0) {
            data.setRespawnProtectionUntilTick(nowTick + settings.respawnProtectionTicks());
            CombatStateService.watchPlayer(player);
            ServerFeedback.tell(player, Component.translatable(
                    "combattoggle.msg.respawn_protection_granted", settings.respawnProtectionSeconds()));
        }

        if (data.isTagged(nowTick)) {
            CombatStateService.tracker().markTagged(player.getUUID(), data.getCombatTagUntilTick());
            CombatStateService.watchPlayer(player);
        }

        RegionTracker.seedPlayer(player);
        EffectiveModeResult eff = CombatPolicyService.effectiveModeFor(player);
        TeamManager.updatePlayerTeam(player, eff.effectiveCombat());
        CombatStateService.sync(player);
    }

    @SubscribeEvent
    public static void onDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        RegionTracker.clearExitGuardAnchor(player.getUUID());
        RegionTracker.seedPlayer(player);
        EffectiveModeResult eff = CombatPolicyService.effectiveModeFor(player);
        TeamManager.updatePlayerTeam(player, eff.effectiveCombat());
        CombatStateService.sync(player);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;

        long nowTick = GameClock.now(player);
        CombatToggleData.find(player).ifPresent(data -> {
            long remainingTag = data.getCombatTagRemainingTicks(nowTick);
            data.clearPendingMode();
            data.clearArenaGrace();

            // Post CombatLoggedOutEvent before combat-log handling tears down or freezes state
            MinecraftForge.EVENT_BUS.post(new CombatLoggedOutEvent(player, remainingTag));

            handleCombatLog(player, data, nowTick, remainingTag);
        });

        TeamManager.removePlayerFromTeams(player);
        ToggleRateLimiter.clear(player.getUUID());
        CombatStateService.forgetPlayer(player.getUUID());
        CombatEnforcementEvents.clearFeedbackEntry(player.getUUID());
        CombatTagTickHandler.clearPlayer(player.getUUID());
        TaggedRestrictionEvents.clearPlayer(player.getUUID());
        ServerFeedback.remove(player.getUUID());
        ClientModPresence.clear(player.getUUID());
        RegionTracker.forget(player.getUUID());
        RegionManager.clearSelection(player.getUUID());
    }

    private static void handleCombatLog(ServerPlayer player, CombatToggleData data, long nowTick, long remainingTag) {
        ServerSettings settings = CTConfig.server();

        if (settings.freezeCooldownOffline()) {
            data.freezeForLogout(nowTick, false, true, settings.policy());
        }
        if (remainingTag <= 0L) return;

        if (settings.announceCombatLog()) {
            announceCombatLog(player, nowTick);
        }

        switch (settings.combatLogAction()) {
            case FREEZE_TAG -> {
                data.freezeForLogout(nowTick, true, false, settings.policy());
                if (settings.auditLog()) {
                    LOGGER.info("[audit] actor=SELF target={} ({}) origin=COMBAT_LOG change=tag_frozen remaining={}s",
                            player.getScoreboardName(), player.getUUID(), TextUtil.formatRemainingTicks(remainingTag));
                }
            }
            case KILL -> {
                if (player.isAlive() && !player.isDeadOrDying() && !player.isSpectator()) {
                    data.setCombatTagUntilTick(com.runecraft.combattoggle.policy.TagPolicy.NO_TAG_TICK);
                    data.setFrozenTagRemainingTicks(0L);
                    data.setTagExpiryNotified(true);
                    data.clearForcedByTag();
                    data.setTaggedInArenaOnly(false);
                    if (settings.auditLog()) {
                        LOGGER.info("[audit] actor=SELF target={} ({}) origin=COMBAT_LOG change=killed_on_logout",
                                player.getScoreboardName(), player.getUUID());
                    }
                    player.kill();
                }
            }
            case KEEP_BODY -> {
                data.freezeForLogout(nowTick, true, false, settings.policy());
                CombatLogBody.spawnFor(player, remainingTag);
            }
            case NONE -> {
                // Tag keeps elapsing against world game time while offline.
            }
        }
    }

    private static void announceCombatLog(ServerPlayer loggedOut, long nowTick) {
        MinecraftServer server = loggedOut.getServer();
        if (server == null) return;
        Component msg = Component.translatable("combattoggle.msg.player_combat_logged",
                loggedOut.getScoreboardName());
        for (ServerPlayer other : server.getPlayerList().getPlayers()) {
            if (other == loggedOut) continue;
            CombatToggleData.find(other).ifPresent(od -> {
                if (od.isTagged(nowTick)) {
                    ServerFeedback.tell(other, msg);
                }
            });
        }
    }

    private static void applyInitialOrResetMode(ServerPlayer player, CombatToggleData data, ServerSettings settings) {
        boolean defaultCombat = settings.policy().defaultCombatMode();
        if (!data.isInitialized()) {
            if (data.isEnabled() != defaultCombat) {
                CombatStateService.requestModeChange(player, defaultCombat,
                        CombatToggleStateChangeEvent.Reason.INITIAL_ASSIGNMENT,
                        CombatStateService.ChangeOptions.initialAssignment());
            }
            data.setInitialized(true);
        } else if (settings.resetModeOnJoin() && data.isEnabled() != defaultCombat) {
            CombatStateService.requestModeChange(player, defaultCombat,
                    CombatToggleStateChangeEvent.Reason.JOIN_RESET,
                    CombatStateService.ChangeOptions.initialAssignment());
        }
    }

    private static void sendWelcomeIfDue(ServerPlayer player, CombatToggleData data, ServerSettings settings) {
        if (data.hasSeenWelcome() || !settings.sendWelcomeMessage()) return;
        data.setSeenWelcome(true);

        ServerFeedback.tell(player, Component.translatable("combattoggle.msg.welcome_header"));
        ServerFeedback.tell(player, Component.translatable("combattoggle.msg.welcome_mode",
                TextUtil.modeName(data.isEnabled())));
        ServerFeedback.tell(player, Component.translatable("combattoggle.msg.welcome_keybind"));
        ServerFeedback.tell(player, Component.translatable("combattoggle.msg.welcome_status"));
    }

    private static void settleTagState(ServerPlayer player, CombatToggleData data, long nowTick,
                                       ServerSettings settings, boolean thawedTag) {
        if (data.isTagged(nowTick)) {
            CombatStateService.tracker().markTagged(player.getUUID(), data.getCombatTagUntilTick());
            CombatStateService.watchPlayer(player);

            if (thawedTag) {
                ServerFeedback.tell(player, Component.translatable("combattoggle.msg.tag_resumed",
                        TextUtil.formatRemaining(data.getCombatTagRemainingMs(nowTick))));
            }

            if (!data.isTaggedInArenaOnly() && settings.policy().forceCombatWhileTagged() && !data.isEnabled()) {
                CombatStateService.requestModeChange(player, true,
                        CombatToggleStateChangeEvent.Reason.FORCE_COMBAT_ON_LOGIN,
                        CombatStateService.ChangeOptions.forcedByTag());
            }
            return;
        }

        if (data.hasTagRecord() && !data.isTagExpiryNotified()) {
            CombatStateService.handleTagExpiry(player, true);
        }
    }

    private static void migrateLegacyData(ServerPlayer player, CombatToggleData data) {
        CompoundTag persistent = player.getPersistentData();
        if (!persistent.contains(LEGACY_ROOT)) return;

        CompoundTag legacy = persistent.getCompound(LEGACY_ROOT);
        persistent.remove(LEGACY_ROOT);
        if (legacy.isEmpty()) return;

        if (legacy.contains("enabled")) {
            data.setEnabled(legacy.getBoolean("enabled"));
        }
        data.setInitialized(true);
        data.setSeenWelcome(true);

        LOGGER.info("Migrated pre-1.2.0 combat_toggle data for {} (kept mode={}, dropped wall-clock timers)",
                player.getScoreboardName(), data.isEnabled() ? "COMBAT" : "PEACE");
    }
}
