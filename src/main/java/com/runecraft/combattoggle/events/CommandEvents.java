package com.runecraft.combattoggle.events;

import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.runecraft.combattoggle.api.CooldownSource;
import com.runecraft.combattoggle.api.GroupInfo;
import com.runecraft.combattoggle.api.ModeChangeOutcome;
import com.runecraft.combattoggle.api.ModeChangeResult;
import com.runecraft.combattoggle.api.TagChangeResult;
import com.runecraft.combattoggle.api.ToggleDirection;
import com.runecraft.combattoggle.api.events.CombatToggleStateChangeEvent;
import com.runecraft.combattoggle.config.CTConfig;
import com.runecraft.combattoggle.config.ConfigReloadHandler;
import com.runecraft.combattoggle.config.ServerSettings;
import com.runecraft.combattoggle.data.CombatToggleData;
import com.runecraft.combattoggle.data.StateMigration;
import com.runecraft.combattoggle.policy.CooldownState;
import com.runecraft.combattoggle.policy.EffectiveModeResult;
import com.runecraft.combattoggle.policy.PolicySettings;
import com.runecraft.combattoggle.server.ClientModPresence;
import com.runecraft.combattoggle.server.CombatMetrics;
import com.runecraft.combattoggle.server.CombatPolicyService;
import com.runecraft.combattoggle.server.CombatStateService;
import com.runecraft.combattoggle.server.OfflinePlayerEdits;
import com.runecraft.combattoggle.server.Permissions;
import com.runecraft.combattoggle.server.ServerFeedback;
import com.runecraft.combattoggle.server.group.GroupService;
import com.runecraft.combattoggle.server.region.RegionManager;
import com.runecraft.combattoggle.util.GameClock;
import com.runecraft.combattoggle.util.TeamManager;
import com.runecraft.combattoggle.util.TextUtil;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import static com.runecraft.combattoggle.CombatToggle.LOGGER;
import static com.runecraft.combattoggle.CombatToggle.MODID;

/**
 * Registers canonical {@code /combattoggle} commands plus optional short aliases
 * ({@code /ct}, {@code /combat}, {@code /peace}).
 *
 * <p>Command visibility uses {@link Permissions}, and every handler re-checks authorization inside
 * execution so stale command trees or direct invocations can never escalate privileges.
 */
@Mod.EventBusSubscriber(modid = MODID)
public final class CommandEvents {

    private static final int LIST_PAGE_SIZE = 8;

    private CommandEvents() {}

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        if (CTConfig.server().enableShortCommandAliases()) {
            event.getDispatcher().register(Commands.literal("ct")
                    .requires(s -> Permissions.checkPlayer(s, Permissions.TOGGLE))
                    .executes(CommandEvents::toggleSelf));
            event.getDispatcher().register(Commands.literal("combat")
                    .requires(s -> Permissions.checkPlayer(s, Permissions.SELF_SET))
                    .executes(ctx -> setSelf(ctx, true)));
            event.getDispatcher().register(Commands.literal("peace")
                    .requires(s -> Permissions.checkPlayer(s, Permissions.SELF_SET))
                    .executes(ctx -> setSelf(ctx, false)));
        }

        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("combattoggle")
                .executes(CommandEvents::help)
                .then(Commands.literal("toggle")
                        .requires(s -> Permissions.checkPlayer(s, Permissions.TOGGLE))
                        .executes(CommandEvents::toggleSelf))
                .then(Commands.literal("combat")
                        .requires(s -> Permissions.checkPlayer(s, Permissions.SELF_SET))
                        .executes(ctx -> setSelf(ctx, true)))
                .then(Commands.literal("peace")
                        .requires(s -> Permissions.checkPlayer(s, Permissions.SELF_SET))
                        .executes(ctx -> setSelf(ctx, false)))
                .then(Commands.literal("status")
                        .requires(s -> Permissions.checkPlayer(s, Permissions.STATUS))
                        .executes(CommandEvents::status))
                .then(Commands.literal("client")
                        .requires(s -> Permissions.checkPlayer(s, Permissions.CLIENT))
                        .executes(CommandEvents::client))
                .then(Commands.literal("help")
                        .requires(s -> Permissions.checkPlayer(s, Permissions.HELP))
                        .executes(CommandEvents::help))
                .then(Commands.literal("get")
                        .requires(s -> Permissions.checkAdmin(s, Permissions.ADMIN_GET))
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(ctx -> get(ctx, EntityArgument.getPlayer(ctx, "player")))))
                .then(Commands.literal("set")
                        .requires(s -> Permissions.checkAdmin(s, Permissions.ADMIN_SET))
                        .then(Commands.argument("players", EntityArgument.players())
                                .then(setModeBranch("combat", true))
                                .then(setModeBranch("peace", false))))
                .then(Commands.literal("resetcooldown")
                        .requires(s -> Permissions.checkAdmin(s, Permissions.ADMIN_RESET_COOLDOWN))
                        .then(Commands.argument("players", EntityArgument.players())
                                .executes(CommandEvents::resetCooldown)))
                .then(Commands.literal("tag")
                        .requires(s -> Permissions.checkAdmin(s, Permissions.ADMIN_TAG))
                        .then(Commands.argument("players", EntityArgument.players())
                                .executes(ctx -> tag(ctx, CTConfig.server().policy().combatTagSeconds()))
                                .then(Commands.argument("seconds", IntegerArgumentType.integer(1, 3600))
                                        .executes(ctx -> tag(ctx, IntegerArgumentType.getInteger(ctx, "seconds"))))))
                .then(Commands.literal("untag")
                        .requires(s -> Permissions.checkAdmin(s, Permissions.ADMIN_UNTAG))
                        .then(Commands.argument("players", EntityArgument.players())
                                .executes(CommandEvents::untag)))
                .then(Commands.literal("list")
                        .requires(s -> Permissions.checkAdmin(s, Permissions.ADMIN_LIST))
                        .executes(ctx -> list(ctx, "all", 1))
                        .then(Commands.literal("combat").executes(ctx -> list(ctx, "combat", 1)).then(pageArg("combat")))
                        .then(Commands.literal("peace").executes(ctx -> list(ctx, "peace", 1)).then(pageArg("peace")))
                        .then(Commands.literal("tagged").executes(ctx -> list(ctx, "tagged", 1)).then(pageArg("tagged"))))
                .then(Commands.literal("resync")
                        .requires(s -> Permissions.checkAdmin(s, Permissions.ADMIN_RESYNC))
                        .executes(CommandEvents::resync))
                .then(Commands.literal("reload")
                        .requires(s -> Permissions.checkAdmin(s, Permissions.ADMIN_RELOAD))
                        .executes(CommandEvents::reload))
                .then(Commands.literal("debug")
                        .requires(s -> Permissions.checkAdmin(s, Permissions.ADMIN_DEBUG))
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(ctx -> debug(ctx, EntityArgument.getPlayer(ctx, "player")))))
                .then(RegionCommands.branch())
                .then(GroupCommands.branch())
                .then(offlineBranch());

        event.getDispatcher().register(root);
    }

    private static LiteralArgumentBuilder<CommandSourceStack> setModeBranch(String literal, boolean wantCombat) {
        return Commands.literal(literal)
                .executes(ctx -> set(ctx, wantCombat, false))
                .then(Commands.argument("bypass", BoolArgumentType.bool())
                        .executes(ctx -> set(ctx, wantCombat, BoolArgumentType.getBool(ctx, "bypass"))));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, Integer> pageArg(String filter) {
        return Commands.argument("page", IntegerArgumentType.integer(1))
                .executes(ctx -> list(ctx, filter, IntegerArgumentType.getInteger(ctx, "page")));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> offlineBranch() {
        return Commands.literal("offline")
                .requires(s -> Permissions.checkAdmin(s, Permissions.ADMIN_OFFLINE))
                .then(Commands.argument("name", StringArgumentType.word())
                        .then(Commands.literal("get").executes(ctx -> offline(ctx, OfflinePlayerEdits.Action.GET)))
                        .then(Commands.literal("combat").executes(ctx -> offline(ctx, OfflinePlayerEdits.Action.SET_COMBAT)))
                        .then(Commands.literal("peace").executes(ctx -> offline(ctx, OfflinePlayerEdits.Action.SET_PEACE)))
                        .then(Commands.literal("resetcooldown").executes(ctx -> offline(ctx, OfflinePlayerEdits.Action.RESET_COOLDOWN)))
                        .then(Commands.literal("untag").executes(ctx -> offline(ctx, OfflinePlayerEdits.Action.UNTAG))));
    }

    // ------------------------------------------------------------------ player

    private static int toggleSelf(CommandContext<CommandSourceStack> ctx) {
        ServerPlayer player = playerOrFail(ctx);
        if (player == null) return 0;
        ModeChangeResult res = CombatStateService.requestSelfToggle(player);
        return res.denied() ? 0 : 1;
    }

    private static int setSelf(CommandContext<CommandSourceStack> ctx, boolean wantCombat) {
        ServerPlayer player = playerOrFail(ctx);
        if (player == null) return 0;
        ModeChangeResult res = CombatStateService.requestSelfSet(player, wantCombat);
        return res.denied() ? 0 : 1;
    }

    private static int status(CommandContext<CommandSourceStack> ctx) {
        ServerPlayer player = playerOrFail(ctx);
        if (player == null) return 0;
        if (!Permissions.checkPlayer(ctx.getSource(), Permissions.STATUS)) {
            ctx.getSource().sendFailure(Component.translatable("combattoggle.cmd.no_permission"));
            return 0;
        }

        PolicySettings policy = CTConfig.server().policy();
        long nowTick = GameClock.now(player);
        CombatToggleData data = CombatToggleData.get(player);
        CooldownState cooldown = data.resolveCooldown(nowTick, policy);
        ToggleDirection next = ToggleDirection.nextFor(data.isEnabled());
        EffectiveModeResult eff = CombatPolicyService.effectiveModeFor(player);

        ServerFeedback.tell(player, Component.translatable("combattoggle.msg.status_header"));
        ServerFeedback.tell(player, Component.translatable("combattoggle.msg.status_mode",
                TextUtil.modeName(eff.effectiveCombat())));
        if (eff.isOverridden()) {
            ServerFeedback.tell(player, Component.translatable("combattoggle.msg.status_override",
                    TextUtil.modeName(eff.preferredCombat()),
                    eff.overrideKind().name(),
                    eff.label() == null ? "-" : eff.label()));
        }
        if (!Permissions.canSelfToggle(player)) {
            ServerFeedback.tell(player, Component.translatable("combattoggle.msg.status_self_toggle_locked"));
        }

        if (data.isTagged(nowTick)) {
            ServerFeedback.tell(player, Component.translatable("combattoggle.msg.status_tagged_yes",
                    TextUtil.formatRemainingTicks(data.getCombatTagRemainingTicks(nowTick))));
        } else {
            ServerFeedback.tell(player, Component.translatable("combattoggle.msg.status_tagged_no"));
        }

        if (cooldown.blocks(policy.cooldownScope(), next)) {
            ServerFeedback.tell(player, Component.translatable("combattoggle.msg.status_cooldown_yes",
                    TextUtil.formatRemaining(cooldown.dominantRemainingMs()),
                    cooldownReason(cooldown.dominantSource())));
        } else {
            ServerFeedback.tell(player, Component.translatable("combattoggle.msg.status_cooldown_no"));
        }

        if (data.hasPendingMode()) {
            ServerFeedback.tell(player, Component.translatable("combattoggle.msg.status_pending",
                    TextUtil.modeName(data.isPendingModeCombat()),
                    TextUtil.formatRemainingTicks(data.getPendingRemainingTicks(nowTick))));
        }
        if (data.isRespawnProtected(nowTick)) {
            ServerFeedback.tell(player, Component.translatable("combattoggle.msg.status_protected",
                    TextUtil.formatRemainingTicks(data.getRespawnProtectionRemainingTicks(nowTick))));
        }
        if (data.isArenaGraceActive(nowTick)) {
            ServerFeedback.tell(player, Component.translatable("combattoggle.msg.status_arena_grace",
                    TextUtil.formatRemainingTicks(data.getArenaGraceRemainingTicks(nowTick))));
        }
        List<GroupInfo> groups = GroupService.resolveGroups(player);
        if (!groups.isEmpty()) {
            String names = String.join(", ", groups.stream().map(GroupInfo::displayName).toList());
            ServerFeedback.tell(player, Component.translatable("combattoggle.msg.status_groups", names));
        }
        return 1;
    }

    private static int client(CommandContext<CommandSourceStack> ctx) {
        ServerPlayer player = playerOrFail(ctx);
        if (player == null) return 0;
        if (ClientModPresence.hasClientMod(player)) {
            ServerFeedback.tell(player, Component.translatable("combattoggle.msg.client_mod_already",
                    ClientModPresence.versionOf(player)));
            return 1;
        }
        ClientModPresence.sendNotice(player, CTConfig.server().clientModDownloadUrl());
        return 1;
    }

    private static int help(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        source.sendSuccess(() -> Component.translatable("combattoggle.cmd.help_header"), false);
        if (Permissions.checkPlayer(source, Permissions.TOGGLE)) {
            source.sendSuccess(() -> runnable("combattoggle.cmd.help_ct", "/combattoggle toggle"), false);
        }
        if (Permissions.checkPlayer(source, Permissions.SELF_SET)) {
            source.sendSuccess(() -> suggestion("combattoggle.cmd.help_combat_peace", "/combattoggle combat"), false);
        }
        if (Permissions.checkPlayer(source, Permissions.STATUS)) {
            source.sendSuccess(() -> runnable("combattoggle.cmd.help_status", "/combattoggle status"), false);
            source.sendSuccess(() -> runnable("combattoggle.cmd.help_group_status", "/combattoggle group status"), false);
        }
        if (Permissions.checkPlayer(source, Permissions.CLIENT)) {
            source.sendSuccess(() -> runnable("combattoggle.cmd.help_client", "/combattoggle client"), false);
        }
        source.sendSuccess(() -> runnable("combattoggle.cmd.help_help", "/combattoggle help"), false);

        if (Permissions.hasAnyAdminPermission(source)) {
            source.sendSuccess(() -> Component.translatable("combattoggle.cmd.help_admin_header"), false);
            if (Permissions.checkAdmin(source, Permissions.ADMIN_GET))
                source.sendSuccess(() -> suggestion("combattoggle.cmd.help_get", "/combattoggle get "), false);
            if (Permissions.checkAdmin(source, Permissions.ADMIN_SET))
                source.sendSuccess(() -> suggestion("combattoggle.cmd.help_set", "/combattoggle set "), false);
            if (Permissions.checkAdmin(source, Permissions.ADMIN_RESET_COOLDOWN))
                source.sendSuccess(() -> suggestion("combattoggle.cmd.help_resetcooldown", "/combattoggle resetcooldown "), false);
            if (Permissions.checkAdmin(source, Permissions.ADMIN_TAG))
                source.sendSuccess(() -> suggestion("combattoggle.cmd.help_tag", "/combattoggle tag "), false);
            if (Permissions.checkAdmin(source, Permissions.ADMIN_UNTAG))
                source.sendSuccess(() -> suggestion("combattoggle.cmd.help_untag", "/combattoggle untag "), false);
            if (Permissions.checkAdmin(source, Permissions.ADMIN_LIST))
                source.sendSuccess(() -> runnable("combattoggle.cmd.help_list", "/combattoggle list"), false);
            if (Permissions.checkAdmin(source, Permissions.ADMIN_RESYNC))
                source.sendSuccess(() -> runnable("combattoggle.cmd.help_resync", "/combattoggle resync"), false);
            if (Permissions.checkAdmin(source, Permissions.ADMIN_RELOAD))
                source.sendSuccess(() -> runnable("combattoggle.cmd.help_reload", "/combattoggle reload"), false);
            if (Permissions.checkAdmin(source, Permissions.ADMIN_REGION))
                source.sendSuccess(() -> suggestion("combattoggle.cmd.help_region", "/combattoggle region "), false);
            if (Permissions.checkAdmin(source, Permissions.ADMIN_GROUP))
                source.sendSuccess(() -> suggestion("combattoggle.cmd.help_group", "/combattoggle group "), false);
            if (Permissions.checkAdmin(source, Permissions.ADMIN_OFFLINE))
                source.sendSuccess(() -> suggestion("combattoggle.cmd.help_offline", "/combattoggle offline "), false);
            if (Permissions.checkAdmin(source, Permissions.ADMIN_DEBUG))
                source.sendSuccess(() -> suggestion("combattoggle.cmd.help_debug", "/combattoggle debug "), false);
        }
        return 1;
    }

    private static MutableComponent runnable(String key, String command) {
        return Component.translatable(key).withStyle(style -> style
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                        Component.translatable("combattoggle.cmd.hover_run", command))));
    }

    private static MutableComponent suggestion(String key, String command) {
        return Component.translatable(key).withStyle(style -> style
                .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, command))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                        Component.translatable("combattoggle.cmd.hover_suggest", command))));
    }

    // ------------------------------------------------------------------- admin

    private static int get(CommandContext<CommandSourceStack> ctx, ServerPlayer target) {
        CommandSourceStack source = ctx.getSource();
        if (!Permissions.checkAdmin(source, Permissions.ADMIN_GET)) {
            source.sendFailure(Component.translatable("combattoggle.cmd.no_permission"));
            return 0;
        }
        ServerSettings settings = CTConfig.server();
        PolicySettings policy = settings.policy();
        long nowTick = GameClock.now(target);
        CombatToggleData data = CombatToggleData.get(target);
        CooldownState cooldown = data.resolveCooldown(nowTick, policy);
        ToggleDirection next = ToggleDirection.nextFor(data.isEnabled());
        EffectiveModeResult eff = CombatPolicyService.effectiveModeFor(target);

        source.sendSuccess(() -> Component.translatable("combattoggle.cmd.get_header", target.getScoreboardName()), false);
        source.sendSuccess(() -> Component.translatable("combattoggle.cmd.get_mode",
                TextUtil.modeName(data.isEnabled())), false);
        source.sendSuccess(() -> Component.translatable("combattoggle.cmd.get_effective",
                TextUtil.modeName(eff.effectiveCombat()),
                eff.overrideKind().name(),
                eff.label() == null ? "-" : eff.label()), false);

        if (data.isTagged(nowTick)) {
            source.sendSuccess(() -> Component.translatable("combattoggle.cmd.get_tagged_yes",
                    TextUtil.formatRemainingTicks(data.getCombatTagRemainingTicks(nowTick))), false);
        } else {
            source.sendSuccess(() -> Component.translatable("combattoggle.cmd.get_tagged_no"), false);
        }

        if (cooldown.blocks(policy.cooldownScope(), next)) {
            source.sendSuccess(() -> Component.translatable("combattoggle.cmd.get_cooldown_blocking",
                    TextUtil.formatRemaining(cooldown.dominantRemainingMs()),
                    cooldownReason(cooldown.dominantSource()),
                    directionName(next)), false);
        } else if (cooldown.active()) {
            source.sendSuccess(() -> Component.translatable("combattoggle.cmd.get_cooldown_informational",
                    TextUtil.formatRemaining(cooldown.dominantRemainingMs()),
                    cooldownReason(cooldown.dominantSource())), false);
        } else {
            source.sendSuccess(() -> Component.translatable("combattoggle.cmd.get_cooldown_none"), false);
        }

        boolean forceApplies = policy.forceCombatWhileTagged() && data.isTagged(nowTick) && !data.isTaggedInArenaOnly();
        source.sendSuccess(() -> Component.translatable(forceApplies
                ? "combattoggle.cmd.get_force_active"
                : "combattoggle.cmd.get_force_inactive"), false);

        source.sendSuccess(() -> Component.translatable("combattoggle.cmd.get_client",
                ClientModPresence.hasClientMod(target)
                        ? Component.translatable("combattoggle.cmd.client_yes", ClientModPresence.versionOf(target))
                        : Component.translatable("combattoggle.cmd.client_no")), false);

        List<GroupInfo> groups = GroupService.resolveGroups(target);
        if (!groups.isEmpty()) {
            String names = String.join(", ", groups.stream().map(GroupInfo::qualifiedId).toList());
            source.sendSuccess(() -> Component.translatable("combattoggle.cmd.get_groups", names), false);
        }
        return 1;
    }

    private static int set(CommandContext<CommandSourceStack> ctx, boolean wantCombat, boolean bypass)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        CommandSourceStack source = ctx.getSource();
        if (!Permissions.checkAdmin(source, Permissions.ADMIN_SET)) {
            source.sendFailure(Component.translatable("combattoggle.cmd.no_permission"));
            return 0;
        }
        if (bypass && !Permissions.checkAdmin(source, Permissions.ADMIN_BYPASS)) {
            source.sendFailure(Component.translatable("combattoggle.cmd.no_bypass_permission"));
            return 0;
        }

        ServerSettings settings = CTConfig.server();
        PolicySettings policy = settings.policy();
        Collection<ServerPlayer> targets = EntityArgument.getPlayers(ctx, "players");
        int changedCount = 0;

        for (ServerPlayer target : targets) {
            long nowTick = GameClock.now(target);
            CombatToggleData data = CombatToggleData.get(target);
            boolean tagClearNeeded = bypass && policy.allowAdminBypassTag() && !wantCombat
                    && data.isTagged(nowTick) && policy.forceCombatWhileTagged();

            ModeChangeResult result = CombatStateService.requestModeChange(target, wantCombat,
                    CombatToggleStateChangeEvent.Reason.ADMIN_SET,
                    CombatStateService.ChangeOptions.adminSet(
                            bypass, policy, settings.announceAdminActionsToTarget(), source.getTextName()));

            boolean tagWasCleared = false;
            if (tagClearNeeded && result.outcome() == ModeChangeOutcome.CHANGED) {
                CombatStateService.clearTag(target);
                tagWasCleared = true;
            }

            switch (result.outcome()) {
                case CHANGED -> {
                    changedCount++;
                    EffectiveModeResult eff = CombatPolicyService.effectiveModeFor(target);
                    source.sendSuccess(() -> Component.translatable("combattoggle.cmd.set_success",
                            target.getScoreboardName(), TextUtil.modeName(wantCombat)), true);
                    if (eff.effectiveCombat() != wantCombat) {
                        source.sendSuccess(() -> Component.translatable("combattoggle.cmd.set_effective_note",
                                target.getScoreboardName(),
                                TextUtil.modeName(eff.effectiveCombat()),
                                eff.overrideKind().name()), false);
                    }
                    if (tagWasCleared) {
                        source.sendSuccess(() -> Component.translatable("combattoggle.cmd.set_tag_cleared",
                                target.getScoreboardName()), true);
                    }
                }
                case UNCHANGED -> source.sendSuccess(() -> Component.translatable("combattoggle.cmd.set_unchanged",
                        target.getScoreboardName(), TextUtil.modeName(wantCombat)), false);
                case DENIED_TAGGED -> source.sendFailure(Component.translatable("combattoggle.cmd.set_blocked_tagged",
                        target.getScoreboardName(), TextUtil.formatRemaining(result.tagRemainingMs())));
                case DENIED_COOLDOWN -> source.sendFailure(Component.translatable(
                        policy.allowAdminBypassCooldown()
                                ? "combattoggle.cmd.cooldown_remaining"
                                : "combattoggle.cmd.cooldown_remaining_no_bypass",
                        TextUtil.formatRemaining(result.cooldownRemainingMs())));
                case CANCELLED_BY_EVENT -> source.sendFailure(
                        Component.translatable("combattoggle.cmd.state_change_cancelled"));
                default -> source.sendFailure(Component.translatable("combattoggle.cmd.no_permission"));
            }
        }
        return changedCount;
    }

    private static int resetCooldown(CommandContext<CommandSourceStack> ctx)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        CommandSourceStack source = ctx.getSource();
        if (!Permissions.checkAdmin(source, Permissions.ADMIN_RESET_COOLDOWN)) {
            source.sendFailure(Component.translatable("combattoggle.cmd.no_permission"));
            return 0;
        }
        ServerSettings settings = CTConfig.server();
        PolicySettings policy = settings.policy();
        Collection<ServerPlayer> targets = EntityArgument.getPlayers(ctx, "players");
        int count = 0;

        for (ServerPlayer target : targets) {
            long nowTick = GameClock.now(target);
            boolean hadCooldown = CombatToggleData.get(target).resolveCooldown(nowTick, policy).active();
            CombatStateService.resetCooldown(target);
            if (settings.auditLog()) {
                LOGGER.info("[audit] actor={} target={} ({}) origin=ADMIN change=cooldown_reset",
                        source.getTextName(), target.getScoreboardName(), target.getUUID());
            }
            source.sendSuccess(() -> Component.translatable(hadCooldown
                            ? "combattoggle.cmd.cooldown_reset"
                            : "combattoggle.cmd.cooldown_reset_none",
                    target.getScoreboardName()), true);
            if (hadCooldown && settings.announceAdminActionsToTarget()) {
                ServerFeedback.tell(target, Component.translatable("combattoggle.msg.admin_cooldown_reset"));
            }
            count++;
        }
        return count;
    }

    private static int tag(CommandContext<CommandSourceStack> ctx, int seconds)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        CommandSourceStack source = ctx.getSource();
        if (!Permissions.checkAdmin(source, Permissions.ADMIN_TAG)) {
            source.sendFailure(Component.translatable("combattoggle.cmd.no_permission"));
            return 0;
        }
        if (seconds <= 0) {
            source.sendFailure(Component.translatable("combattoggle.cmd.tag_disabled_in_config"));
            return 0;
        }
        ServerSettings settings = CTConfig.server();
        Collection<ServerPlayer> targets = EntityArgument.getPlayers(ctx, "players");
        int appliedCount = 0;

        for (ServerPlayer target : targets) {
            TagChangeResult result = CombatStateService.applyOrExtendTag(
                    target, seconds * CombatToggleData.TICKS_PER_SECOND);
            String remaining = TextUtil.formatRemainingTicks(result.remainingTicks());

            switch (result.outcome()) {
                case APPLIED -> {
                    appliedCount++;
                    source.sendSuccess(() -> Component.translatable("combattoggle.cmd.tagged",
                            target.getScoreboardName(), remaining), true);
                    if (settings.announceAdminActionsToTarget()) {
                        ServerFeedback.tell(target, Component.translatable("combattoggle.msg.you_tagged", seconds));
                    }
                }
                case EXTENDED -> {
                    appliedCount++;
                    source.sendSuccess(() -> Component.translatable("combattoggle.cmd.tag_extended",
                            target.getScoreboardName(), remaining), true);
                    if (settings.announceAdminActionsToTarget()) {
                        ServerFeedback.tell(target, Component.translatable("combattoggle.msg.tag_extended", remaining));
                    }
                }
                case UNCHANGED -> source.sendSuccess(() -> Component.translatable("combattoggle.cmd.tag_unchanged",
                        target.getScoreboardName(), remaining), false);
                case DISABLED -> source.sendFailure(Component.translatable("combattoggle.cmd.tag_disabled_in_config"));
            }

            if (result.deadlineMoved() && settings.policy().forceCombatWhileTagged()) {
                CombatStateService.requestModeChange(target, true,
                        CombatToggleStateChangeEvent.Reason.FORCE_COMBAT_ADMIN_TAG,
                        CombatStateService.ChangeOptions.forcedByTag());
            }
        }
        return appliedCount;
    }

    private static int untag(CommandContext<CommandSourceStack> ctx)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        CommandSourceStack source = ctx.getSource();
        if (!Permissions.checkAdmin(source, Permissions.ADMIN_UNTAG)) {
            source.sendFailure(Component.translatable("combattoggle.cmd.no_permission"));
            return 0;
        }
        Collection<ServerPlayer> targets = EntityArgument.getPlayers(ctx, "players");
        int cleared = 0;
        for (ServerPlayer target : targets) {
            boolean hadTag = CombatStateService.clearTag(target);
            if (hadTag) cleared++;
            if (CTConfig.server().auditLog()) {
                LOGGER.info("[audit] actor={} target={} ({}) origin=ADMIN change=tag_cleared",
                        source.getTextName(), target.getScoreboardName(), target.getUUID());
            }
            source.sendSuccess(() -> Component.translatable(hadTag
                            ? "combattoggle.cmd.untagged"
                            : "combattoggle.cmd.untagged_none",
                    target.getScoreboardName()), true);
            if (hadTag && CTConfig.server().announceAdminActionsToTarget()) {
                ServerFeedback.tell(target, Component.translatable("combattoggle.msg.tag_cleared"));
            }
        }
        return cleared;
    }

    private static int list(CommandContext<CommandSourceStack> ctx, String filter, int page) {
        CommandSourceStack source = ctx.getSource();
        if (!Permissions.checkAdmin(source, Permissions.ADMIN_LIST)) {
            source.sendFailure(Component.translatable("combattoggle.cmd.no_permission"));
            return 0;
        }
        MinecraftServer server = source.getServer();
        long nowTick = GameClock.now(server);
        PolicySettings policy = CTConfig.server().policy();

        List<ServerPlayer> matching = new ArrayList<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            CombatToggleData d = CombatToggleData.get(p);
            EffectiveModeResult eff = CombatPolicyService.effectiveModeFor(p);
            boolean keep = switch (filter) {
                case "combat" -> eff.effectiveCombat();
                case "peace" -> !eff.effectiveCombat();
                case "tagged" -> d.isTagged(nowTick);
                default -> true;
            };
            if (keep) matching.add(p);
        }

        int pages = Math.max(1, (matching.size() + LIST_PAGE_SIZE - 1) / LIST_PAGE_SIZE);
        int shown = Math.min(page, pages);
        source.sendSuccess(() -> Component.translatable("combattoggle.cmd.list_header",
                matching.size(), filter, shown, pages), false);

        int start = (shown - 1) * LIST_PAGE_SIZE;
        for (int i = start; i < Math.min(start + LIST_PAGE_SIZE, matching.size()); i++) {
            ServerPlayer p = matching.get(i);
            CombatToggleData d = CombatToggleData.get(p);
            EffectiveModeResult eff = CombatPolicyService.effectiveModeFor(p);
            CooldownState cd = d.resolveCooldown(nowTick, policy);
            source.sendSuccess(() -> Component.translatable("combattoggle.cmd.list_row",
                    p.getScoreboardName(),
                    TextUtil.modeName(eff.effectiveCombat()),
                    TextUtil.formatRemaining(d.getCombatTagRemainingMs(nowTick)),
                    TextUtil.formatRemaining(cd.dominantRemainingMs()),
                    ClientModPresence.hasClientMod(p) ? "Y" : "-"), false);
        }
        return matching.size();
    }

    private static int resync(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        if (!Permissions.checkAdmin(source, Permissions.ADMIN_RESYNC)) {
            source.sendFailure(Component.translatable("combattoggle.cmd.no_permission"));
            return 0;
        }
        LOGGER.info("Admin {} triggered a Combat Toggle resync", source.getTextName());
        TeamManager.reconcile(source.getServer());
        CombatStateService.syncAll(source.getServer());
        source.sendSuccess(() -> Component.translatable("combattoggle.cmd.resync"), false);
        return 1;
    }

    private static int reload(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        if (!Permissions.checkAdmin(source, Permissions.ADMIN_RELOAD)) {
            source.sendFailure(Component.translatable("combattoggle.cmd.no_permission"));
            return 0;
        }
        LOGGER.info("Admin {} triggered /combattoggle reload", source.getTextName());
        CTConfig.rebuildServerSnapshot();
        ConfigReloadHandler.applyLiveReload(source.getServer());
        source.sendSuccess(() -> Component.translatable("combattoggle.cmd.reloaded"), true);
        return 1;
    }

    private static int offline(CommandContext<CommandSourceStack> ctx, OfflinePlayerEdits.Action action) {
        CommandSourceStack source = ctx.getSource();
        if (!Permissions.checkAdmin(source, Permissions.ADMIN_OFFLINE)) {
            source.sendFailure(Component.translatable("combattoggle.cmd.no_permission"));
            return 0;
        }
        String name = StringArgumentType.getString(ctx, "name");
        OfflinePlayerEdits.Result result = OfflinePlayerEdits.apply(source.getServer(), name, action, source.getTextName());
        switch (result.outcome()) {
            case OK -> {
                if (action == OfflinePlayerEdits.Action.GET) {
                    source.sendSuccess(() -> Component.translatable("combattoggle.cmd.offline_get",
                            name, TextUtil.modeName(result.mode())), false);
                } else {
                    source.sendSuccess(() -> Component.translatable("combattoggle.cmd.offline_done",
                            name, result.detail()), true);
                }
                return 1;
            }
            case PLAYER_ONLINE -> source.sendFailure(Component.translatable("combattoggle.cmd.offline_online", name));
            case UNKNOWN_PLAYER -> source.sendFailure(Component.translatable("combattoggle.cmd.offline_unknown", name));
            case NO_DATA -> source.sendFailure(Component.translatable("combattoggle.cmd.offline_no_data", name));
            default -> source.sendFailure(Component.translatable("combattoggle.cmd.offline_io_error", name));
        }
        return 0;
    }

    private static int debug(CommandContext<CommandSourceStack> ctx, ServerPlayer target) {
        CommandSourceStack source = ctx.getSource();
        if (!Permissions.checkAdmin(source, Permissions.ADMIN_DEBUG)) {
            source.sendFailure(Component.translatable("combattoggle.cmd.no_permission"));
            return 0;
        }
        ServerSettings settings = CTConfig.server();
        PolicySettings policy = settings.policy();
        long nowTick = GameClock.now(target);
        CombatToggleData data = CombatToggleData.get(target);
        CooldownState cooldown = data.resolveCooldown(nowTick, policy);
        EffectiveModeResult eff = CombatPolicyService.effectiveModeFor(target);
        List<GroupInfo> groups = GroupService.resolveGroups(target);

        PlayerTeam team = target.getScoreboard().getPlayersTeam(target.getScoreboardName());
        String trackerDeadline = CombatStateService.tracker().cachedDeadline(target.getUUID())
                .stream().mapToObj(Long::toString).findFirst().orElse("none");

        line(source, "--- Combat Toggle debug: " + target.getScoreboardName() + " ---");
        line(source, "schema=v" + StateMigration.CURRENT_SCHEMA + "  gameTime=" + nowTick
                + "  regionsTotal=" + RegionManager.totalRegionCount());
        line(source, "preferred=" + (data.isEnabled() ? "COMBAT" : "PEACE")
                + "  effective=" + (eff.effectiveCombat() ? "COMBAT" : "PEACE")
                + "  override=" + eff.overrideKind() + "(" + eff.label() + ")"
                + "  canSelfToggle=" + Permissions.canSelfToggle(target));
        line(source, "tagDeadline=" + data.getCombatTagUntilTick()
                + "  tagged=" + data.isTagged(nowTick)
                + "  arenaOnlyTag=" + data.isTaggedInArenaOnly()
                + "  frozenTag=" + data.getFrozenTagRemainingTicks());
        line(source, "trackerDeadline=" + trackerDeadline + "  trackedPlayers=" + CombatStateService.tracker().size());
        line(source, "forcedByTag=" + data.isForcedByTag() + "  preForceMode="
                + (data.isPreForceCombat() ? "COMBAT" : "PEACE"));
        line(source, "cooldownTicks toggle=" + cooldown.toggleRemainingTicks()
                + " pvp=" + cooldown.pvpRemainingTicks()
                + " dominant=" + cooldown.dominantSource()
                + " blocksNext=" + cooldown.blocks(policy.cooldownScope(), ToggleDirection.nextFor(data.isEnabled())));
        line(source, "policy: access=" + policy.toggleAccessPolicy()
                + " requireBoth=" + policy.requireBothCombatEnabled()
                + " arenaOnlyWorld=" + policy.arenaOnlyWorld()
                + " crossBorderArena=" + policy.allowCrossBorderArenaPvp()
                + " groupFF=" + policy.groupFriendlyFireEnabled()
                + " groupMode=" + policy.groupModePolicy());
        line(source, "groups=" + groups.stream().map(GroupInfo::qualifiedId).toList()
                + "  scoreboardTeam=" + (team == null ? "none" : team.getName())
                + "  teamsActive=" + TeamManager.active());
        line(source, "metrics since server start:");
        for (Map.Entry<String, Long> entry : CombatMetrics.snapshot().entrySet()) {
            line(source, "  " + entry.getKey() + "=" + entry.getValue());
        }
        return 1;
    }

    private static ServerPlayer playerOrFail(CommandContext<CommandSourceStack> ctx) {
        if (ctx.getSource().getEntity() instanceof ServerPlayer player) return player;
        ctx.getSource().sendFailure(Component.translatable("combattoggle.cmd.player_only"));
        return null;
    }

    private static void line(CommandSourceStack source, String text) {
        source.sendSuccess(() -> Component.literal(text), false);
    }

    private static Component cooldownReason(CooldownSource cooldownSource) {
        return cooldownSource == CooldownSource.PVP
                ? Component.translatable("combattoggle.msg.cooldown_reason_pvp")
                : Component.translatable("combattoggle.msg.cooldown_reason_toggle");
    }

    private static Component directionName(ToggleDirection direction) {
        return TextUtil.modeName(direction.targetsCombat());
    }
}
