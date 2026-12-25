package com.runecraft.combattoggle.server;

import com.runecraft.combattoggle.CombatToggle;
import com.runecraft.combattoggle.common.ServerRules;
import com.runecraft.combattoggle.common.TextHelper;
import com.runecraft.combattoggle.common.data.CombatToggleData;
import com.runecraft.combattoggle.policy.EffectiveModeResult;
import com.runecraft.combattoggle.server.region.RegionManager;
import com.runecraft.combattoggle.util.GameClock;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import static com.runecraft.combattoggle.CombatToggle.MODID;

/**
 * Player lifecycle hooks: legacy migration, combat-log handling on logout, tag/cooldown thaw,
 * body recovery on login, respawn protection, dimension change resync, and per-player cleanup.
 */
@Mod.EventBusSubscriber(modid = MODID)
public final class PlayerLifecycleEvents {

    private PlayerLifecycleEvents() {}

    private static final String LEGACY_ROOT = "combat_toggle";

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        CombatToggleData d = CombatToggleData.get(p);
        ServerRules.Rules rules = ServerRules.get();
        long nowTick = GameClock.now(p.server);

        migrateLegacyData(p, d);

        CombatLogBody.resolveOnLogin(p);

        d.thawForLogin(nowTick);

        if (!d.hasJoinedBefore()) {
            d.applyFirstJoinDefaults(rules.defaultModeCombat);
        } else if (rules.resetModeOnJoin && d.isEnabled() != rules.defaultModeCombat) {
            ToggleService.applyJoinMode(p, d, rules.defaultModeCombat);
        }

        RegionTracker.primeOnLogin(p);
        syncAndEnforce(p, d, nowTick);

        if (d.isTagged(nowTick)) {
            CombatToggleTicker.watch(p);
            ServerFeedback.tell(p, Component.translatable("combattoggle.msg.tag_resumed",
                    TextHelper.formatRemaining(d.getCombatTagRemainingMs(nowTick))));
        }

        if (rules.clientModNotice != com.runecraft.combattoggle.common.ClientModNotice.OFF) {
            CombatToggleTicker.scheduleClientNotice(p, nowTick + rules.clientModNoticeDelayTicks);
        }
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        CombatToggleData d = CombatToggleData.get(p);
        long nowTick = GameClock.now(p.server);
        ServerRules.Rules rules = ServerRules.get();

        if (!event.isEndConquered() && rules.respawnProtectionSeconds > 0) {
            d.setRespawnProtectionUntilTick(nowTick + rules.respawnProtectionTicks);
            CombatToggleTicker.watch(p);
            ServerFeedback.tell(p, Component.translatable("combattoggle.msg.respawn_protection_granted",
                    rules.respawnProtectionSeconds));
        }

        RegionTracker.primeOnLogin(p);
        syncAndEnforce(p, d, nowTick);
    }

    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        CombatToggleData d = CombatToggleData.getOrNull(p);
        if (d == null) return;
        d.clearArenaGrace();
        RegionTracker.primeOnLogin(p);
        EffectiveModeResult eff = CombatPolicyService.effectiveMode(p);
        TeamManager.updatePlayerTeam(p, eff.effectiveCombat());
        ToggleService.sendSync(p);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        CombatToggleData d = CombatToggleData.get(p);
        long nowTick = GameClock.now(p.server);

        d.clearPendingMode();
        d.clearArenaGrace();
        handleCombatLog(p, d, nowTick);

        TeamManager.removePlayerFromTeams(p);
        ToggleService.clearPlayerEntries(p.getUUID());
        ServerFeedback.remove(p.getUUID());
        ClientModPresence.clear(p.getUUID());
        CombatToggleTicker.forget(p.getUUID());
        RegionTracker.forget(p.getUUID());
        RegionManager.clearSelection(p.getUUID());
    }

    private static void handleCombatLog(ServerPlayer p, CombatToggleData d, long nowTick) {
        ServerRules.Rules rules = ServerRules.get();
        boolean tagged = d.isTagged(nowTick);

        if (rules.freezeCooldownOffline) {
            d.freezeForLogout(nowTick, false, true);
        }
        if (!tagged) return;

        if (rules.announceCombatLog) {
            announceCombatLog(p, nowTick);
        }

        switch (rules.combatLogAction) {
            case FREEZE_TAG -> {
                d.freezeForLogout(nowTick, true, false);
                CombatToggle.LOGGER.info("[audit] actor=SELF target={} origin=COMBAT_LOG change=tag frozen at {}s",
                        p.getScoreboardName(), TextHelper.secondsCeil(d.getTagRemainingTicks()));
            }
            case KILL -> {
                d.clearTag();
                if (p.isAlive() && !p.isDeadOrDying() && !p.isSpectator()) {
                    CombatToggle.LOGGER.info("[audit] actor=SELF target={} origin=COMBAT_LOG change=killed on logout",
                            p.getScoreboardName());
                    p.kill();
                }
            }
            case KEEP_BODY -> {
                long remaining = d.getCombatTagRemainingTicks(nowTick);
                d.freezeForLogout(nowTick, true, false);
                CombatLogBody.spawnFor(p, remaining);
            }
            case NONE -> {
                // Tag keeps decaying on the monotonic overworld clock while offline.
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
            CombatToggleData od = CombatToggleData.getOrNull(other);
            if (od != null && od.isTagged(nowTick)) {
                ServerFeedback.tell(other, msg);
            }
        }
    }

    private static void migrateLegacyData(ServerPlayer p, CombatToggleData d) {
        CompoundTag persistent = p.getPersistentData();
        if (!persistent.contains(LEGACY_ROOT)) return;
        CompoundTag legacy = persistent.getCompound(LEGACY_ROOT);
        if (legacy.isEmpty()) {
            persistent.remove(LEGACY_ROOT);
            return;
        }
        if (legacy.contains("enabled")) {
            d.setEnabled(legacy.getBoolean("enabled"));
            d.setPreTagEnabled(d.isEnabled());
        }
        d.setTagExpiryNotified(true);
        d.setHasJoinedBefore(true);
        persistent.remove(LEGACY_ROOT);
        CombatToggle.LOGGER.info("Migrated legacy combat_toggle data for {} (preserved mode={}, dropped expired timers)",
                p.getScoreboardName(), d.isEnabled() ? "COMBAT" : "PEACE");
    }

    private static void syncAndEnforce(ServerPlayer p, CombatToggleData d, long nowTick) {
        if (CombatToggle.LOGGER.isDebugEnabled()) {
            CombatToggle.LOGGER.debug("Syncing state for {} (enabled={}, tagged={})",
                    p.getScoreboardName(), d.isEnabled(), d.isTagged(nowTick));
        }

        if (d.isTagged(nowTick) && ServerRules.get().forceCombatWhileTagged
                && !d.isEnabled() && !d.isTaggedInArenaOnly()) {
            ToggleService.forceCombatIfNeeded(p, d, nowTick);
            ServerFeedback.tell(p, Component.translatable("combattoggle.msg.forcing_combat",
                    TextHelper.formatRemaining(d.getCombatTagRemainingMs(nowTick))));
        } else if (!d.isTagged(nowTick) && !d.isTagExpiryNotified()) {
            ServerFeedback.tell(p, Component.translatable("combattoggle.msg.tag_expired"));
            d.setTagExpiryNotified(true);
            d.setTaggedInArenaOnly(false);
        }

        EffectiveModeResult eff = CombatPolicyService.effectiveMode(p);
        TeamManager.updatePlayerTeam(p, eff.effectiveCombat());
        ToggleService.sendSync(p);
    }
}
