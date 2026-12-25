package com.runecraft.combattoggle.server;

import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.runecraft.combattoggle.CombatToggle;
import com.runecraft.combattoggle.api.ChangeCause;
import com.runecraft.combattoggle.api.CombatDecision;
import com.runecraft.combattoggle.api.GroupInfo;
import com.runecraft.combattoggle.api.event.CombatPolicyReloadedEvent;
import com.runecraft.combattoggle.common.ServerRules;
import com.runecraft.combattoggle.common.TextHelper;
import com.runecraft.combattoggle.common.data.CombatToggleData;
import com.runecraft.combattoggle.policy.EffectiveModeResult;
import com.runecraft.combattoggle.server.group.GroupService;
import com.runecraft.combattoggle.util.GameClock;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import static com.runecraft.combattoggle.CombatToggle.MODID;

/**
 * Registers canonical {@code /combattoggle} commands and optional short aliases
 * ({@code /ct}, {@code /combat}, {@code /peace}).
 *
 * <p>Command visibility ({@code .requires(...)}) reflects what the caller can run, and every
 * handler re-checks authorization at execution time so stale command trees or direct dispatch can
 * never escalate privileges.
 */
@Mod.EventBusSubscriber(modid = MODID)
public final class CommandRegistry {

    private CommandRegistry() {}

    private static final int LIST_PAGE_SIZE = 8;

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        if (ServerRules.get().enableShortCommandAliases) {
            event.getDispatcher().register(
                    Commands.literal("ct")
                            .requires(Permissions::canSelfToggle)
                            .executes(CommandRegistry::cmdToggleSelf));
            event.getDispatcher().register(
                    Commands.literal("combat")
                            .requires(Permissions::canSelfSet)
                            .executes(ctx -> cmdSetSelfMode(ctx, true)));
            event.getDispatcher().register(
                    Commands.literal("peace")
                            .requires(Permissions::canSelfSet)
                            .executes(ctx -> cmdSetSelfMode(ctx, false)));
        }

        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("combattoggle")
                .then(Commands.literal("toggle")
                        .requires(Permissions::canSelfToggle)
                        .executes(CommandRegistry::cmdToggleSelf))
                .then(Commands.literal("combat")
                        .requires(Permissions::canSelfSet)
                        .executes(ctx -> cmdSetSelfMode(ctx, true)))
                .then(Commands.literal("peace")
                        .requires(Permissions::canSelfSet)
                        .executes(ctx -> cmdSetSelfMode(ctx, false)))
                .then(Commands.literal("status")
                        .requires(s -> Permissions.checkPlayer(s, Permissions.STATUS))
                        .executes(CommandRegistry::cmdStatus))
                .then(Commands.literal("client")
                        .requires(s -> Permissions.checkPlayer(s, Permissions.CLIENT))
                        .executes(CommandRegistry::cmdClient))
                .then(Commands.literal("help")
                        .requires(s -> Permissions.checkPlayer(s, Permissions.HELP))
                        .executes(CommandRegistry::cmdHelp))
                .then(Commands.literal("get")
                        .requires(s -> Permissions.checkAdmin(s, Permissions.ADMIN_GET))
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(ctx -> cmdGet(ctx, EntityArgument.getPlayer(ctx, "player")))))
                .then(Commands.literal("set")
                        .requires(s -> Permissions.checkAdmin(s, Permissions.ADMIN_SET))
                        .then(Commands.argument("players", EntityArgument.players())
                                .then(setModeBranch("combat", true))
                                .then(setModeBranch("peace", false))))
                .then(Commands.literal("resetcooldown")
                        .requires(s -> Permissions.checkAdmin(s, Permissions.ADMIN_RESET_COOLDOWN))
                        .then(Commands.argument("players", EntityArgument.players())
                                .executes(CommandRegistry::cmdResetCooldown)))
                .then(Commands.literal("tag")
                        .requires(s -> Permissions.checkAdmin(s, Permissions.ADMIN_TAG))
                        .then(Commands.argument("players", EntityArgument.players())
                                .executes(ctx -> cmdTag(ctx, ServerRules.get().combatTagSeconds))
                                .then(Commands.argument("seconds", IntegerArgumentType.integer(1, 3600))
                                        .executes(ctx -> cmdTag(ctx, IntegerArgumentType.getInteger(ctx, "seconds"))))))
                .then(Commands.literal("untag")
                        .requires(s -> Permissions.checkAdmin(s, Permissions.ADMIN_UNTAG))
                        .then(Commands.argument("players", EntityArgument.players())
                                .executes(CommandRegistry::cmdUntag)))
                .then(Commands.literal("list")
                        .requires(s -> Permissions.checkAdmin(s, Permissions.ADMIN_LIST))
                        .executes(ctx -> cmdList(ctx, "all", 1))
                        .then(Commands.literal("combat").executes(ctx -> cmdList(ctx, "combat", 1))
                                .then(pageArg("combat")))
                        .then(Commands.literal("peace").executes(ctx -> cmdList(ctx, "peace", 1))
                                .then(pageArg("peace")))
                        .then(Commands.literal("tagged").executes(ctx -> cmdList(ctx, "tagged", 1))
                                .then(pageArg("tagged"))))
                .then(Commands.literal("resync")
                        .requires(s -> Permissions.checkAdmin(s, Permissions.ADMIN_RESYNC))
                        .executes(CommandRegistry::cmdResync))
                .then(Commands.literal("reload")
                        .requires(s -> Permissions.checkAdmin(s, Permissions.ADMIN_RELOAD))
                        .executes(CommandRegistry::cmdReload))
                .then(Commands.literal("debug")
                        .requires(s -> Permissions.checkAdmin(s, Permissions.ADMIN_DEBUG))
                        .executes(CommandRegistry::cmdDebugSummary)
                        .then(Commands.argument("attacker", EntityArgument.player())
                                .then(Commands.argument("victim", EntityArgument.player())
                                        .executes(CommandRegistry::cmdDebugPair))))
                .then(RegionCommands.build())
                .then(GroupCommands.build())
                .then(offlineBranch());

        event.getDispatcher().register(root);
    }

    private static LiteralArgumentBuilder<CommandSourceStack> setModeBranch(String literal, boolean wantCombat) {
        return Commands.literal(literal)
                .executes(ctx -> cmdAdminSet(ctx, wantCombat, false))
                .then(Commands.argument("bypass", BoolArgumentType.bool())
                        .executes(ctx -> cmdAdminSet(ctx, wantCombat, BoolArgumentType.getBool(ctx, "bypass"))));
    }

    private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, Integer> pageArg(String filter) {
        return Commands.argument("page", IntegerArgumentType.integer(1))
                .executes(ctx -> cmdList(ctx, filter, IntegerArgumentType.getInteger(ctx, "page")));
    }

    // ----- player commands

    private static int cmdToggleSelf(CommandContext<CommandSourceStack> ctx) {
        ServerPlayer p = playerOrFail(ctx);
        if (p == null) return 0;
        ToggleService.toggle(p, ChangeCause.COMMAND);
        return 1;
    }

    private static int cmdSetSelfMode(CommandContext<CommandSourceStack> ctx, boolean wantCombat) {
        ServerPlayer p = playerOrFail(ctx);
        if (p == null) return 0;
        ToggleService.setMode(p, wantCombat, ChangeCause.COMMAND);
        return 1;
    }

    private static int cmdStatus(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        if (!Permissions.checkPlayer(src, Permissions.STATUS)) {
            src.sendFailure(Component.translatable("combattoggle.cmd.no_permission"));
            return 0;
        }
        ServerPlayer p = playerOrFail(ctx);
        if (p == null) return 0;
        long nowTick = GameClock.now(p.server);
        CombatToggleData d = CombatToggleData.get(p);
        EffectiveModeResult eff = CombatPolicyService.effectiveMode(p);

        ServerFeedback.tell(p, Component.translatable("combattoggle.msg.status_header"));
        ServerFeedback.tell(p, Component.translatable("combattoggle.msg.status_mode", TextHelper.modeName(d.isEnabled())));
        if (eff.isOverridden()) {
            ServerFeedback.tell(p, Component.translatable("combattoggle.msg.status_effective",
                    TextHelper.modeName(eff.effectiveCombat()),
                    eff.label() != null ? eff.label() : eff.overrideKind().name()));
        }
        if (!Permissions.canSelfToggle(p)) {
            ServerFeedback.tell(p, Component.translatable("combattoggle.msg.status_self_locked"));
        }
        List<GroupInfo> groups = GroupService.resolveGroups(p);
        if (!groups.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < groups.size(); i++) {
                if (i > 0) sb.append(", ");
                sb.append(groups.get(i).displayName());
            }
            ServerFeedback.tell(p, Component.translatable("combattoggle.msg.status_groups", sb.toString()));
        }
        if (d.isTagged(nowTick)) {
            ServerFeedback.tell(p, Component.translatable("combattoggle.msg.status_tagged_yes",
                    TextHelper.formatRemaining(d.getCombatTagRemainingMs(nowTick))));
        } else {
            ServerFeedback.tell(p, Component.translatable("combattoggle.msg.status_tagged_no"));
        }
        boolean wantCombatNext = !d.isEnabled();
        if (d.isCooldownActiveForDirection(nowTick, wantCombatNext)) {
            ServerFeedback.tell(p, Component.translatable("combattoggle.msg.status_cooldown_yes",
                    TextHelper.formatRemaining(d.getRemainingCooldownMs(nowTick))));
        } else {
            ServerFeedback.tell(p, Component.translatable("combattoggle.msg.status_cooldown_no"));
        }
        if (d.hasPendingMode()) {
            ServerFeedback.tell(p, Component.translatable("combattoggle.msg.status_pending",
                    TextHelper.modeName(d.isPendingModeCombat()),
                    TextHelper.formatRemainingTicks(d.getPendingRemainingTicks(nowTick))));
        }
        if (d.isRespawnProtected(nowTick)) {
            ServerFeedback.tell(p, Component.translatable("combattoggle.msg.status_protected",
                    TextHelper.formatRemainingTicks(d.getRespawnProtectionUntilTick() - nowTick)));
        }
        if (d.isArenaGraceActive(nowTick)) {
            ServerFeedback.tell(p, Component.translatable("combattoggle.msg.status_arena_grace",
                    TextHelper.formatRemaining(d.getArenaGraceRemainingMs(nowTick))));
        }
        return 1;
    }

    private static int cmdClient(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        if (!Permissions.checkPlayer(src, Permissions.CLIENT)) {
            src.sendFailure(Component.translatable("combattoggle.cmd.no_permission"));
            return 0;
        }
        ServerPlayer p = playerOrFail(ctx);
        if (p == null) return 0;
        if (ClientModPresence.hasClientMod(p)) {
            ServerFeedback.tell(p, Component.translatable("combattoggle.msg.client_mod_already",
                    ClientModPresence.versionOf(p)));
            return 1;
        }
        ClientModPresence.sendNotice(p, ServerRules.get().clientModDownloadUrl);
        return 1;
    }

    private static int cmdHelp(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        src.sendSuccess(Component.translatable("combattoggle.cmd.help_header"), false);
        if (Permissions.canSelfToggle(src)) {
            src.sendSuccess(runnable("combattoggle.cmd.help_ct", "/ct"), false);
        }
        if (Permissions.canSelfSet(src)) {
            src.sendSuccess(runnable("combattoggle.cmd.help_combat_peace", "/combat"), false);
        }
        if (Permissions.checkPlayer(src, Permissions.STATUS)) {
            src.sendSuccess(runnable("combattoggle.cmd.help_status", "/combattoggle status"), false);
        }
        if (Permissions.checkPlayer(src, Permissions.CLIENT)) {
            src.sendSuccess(runnable("combattoggle.cmd.help_client", "/combattoggle client"), false);
        }
        src.sendSuccess(runnable("combattoggle.cmd.help_help", "/combattoggle help"), false);

        if (Permissions.hasAnyAdminPermission(src)) {
            src.sendSuccess(Component.translatable("combattoggle.cmd.help_admin_header"), false);
            if (Permissions.checkAdmin(src, Permissions.ADMIN_GET))
                src.sendSuccess(suggestion("combattoggle.cmd.help_get", "/combattoggle get "), false);
            if (Permissions.checkAdmin(src, Permissions.ADMIN_SET))
                src.sendSuccess(suggestion("combattoggle.cmd.help_set", "/combattoggle set "), false);
            if (Permissions.checkAdmin(src, Permissions.ADMIN_RESET_COOLDOWN))
                src.sendSuccess(suggestion("combattoggle.cmd.help_resetcooldown", "/combattoggle resetcooldown "), false);
            if (Permissions.checkAdmin(src, Permissions.ADMIN_TAG))
                src.sendSuccess(suggestion("combattoggle.cmd.help_tag", "/combattoggle tag "), false);
            if (Permissions.checkAdmin(src, Permissions.ADMIN_UNTAG))
                src.sendSuccess(suggestion("combattoggle.cmd.help_untag", "/combattoggle untag "), false);
            if (Permissions.checkAdmin(src, Permissions.ADMIN_LIST))
                src.sendSuccess(runnable("combattoggle.cmd.help_list", "/combattoggle list"), false);
            if (Permissions.checkAdmin(src, Permissions.ADMIN_RESYNC))
                src.sendSuccess(runnable("combattoggle.cmd.help_resync", "/combattoggle resync"), false);
            if (Permissions.checkAdmin(src, Permissions.ADMIN_RELOAD))
                src.sendSuccess(runnable("combattoggle.cmd.help_reload", "/combattoggle reload"), false);
            if (Permissions.checkAdmin(src, Permissions.ADMIN_REGION))
                src.sendSuccess(suggestion("combattoggle.cmd.help_region", "/combattoggle region "), false);
            if (Permissions.checkAdmin(src, Permissions.ADMIN_GROUP))
                src.sendSuccess(suggestion("combattoggle.cmd.help_group", "/combattoggle group "), false);
            if (Permissions.checkAdmin(src, Permissions.ADMIN_DEBUG))
                src.sendSuccess(runnable("combattoggle.cmd.help_debug", "/combattoggle debug"), false);
            if (Permissions.checkAdmin(src, Permissions.ADMIN_OFFLINE))
                src.sendSuccess(suggestion("combattoggle.cmd.help_offline", "/combattoggle offline "), false);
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

    // ----- admin commands

    private static int cmdGet(CommandContext<CommandSourceStack> ctx, ServerPlayer target) {
        CommandSourceStack src = ctx.getSource();
        if (!Permissions.checkAdmin(src, Permissions.ADMIN_GET)) {
            src.sendFailure(Component.translatable("combattoggle.cmd.no_permission"));
            return 0;
        }
        long nowTick = GameClock.now(target.server);
        CombatToggleData d = CombatToggleData.get(target);
        EffectiveModeResult eff = CombatPolicyService.effectiveMode(target);
        src.sendSuccess(Component.translatable("combattoggle.cmd.get",
                TextHelper.modeName(d.isEnabled()), d.isTagged(nowTick)), false);
        if (eff.isOverridden()) {
            src.sendSuccess(Component.translatable("combattoggle.msg.status_effective",
                    TextHelper.modeName(eff.effectiveCombat()),
                    eff.label() != null ? eff.label() : eff.overrideKind().name()), false);
        }
        src.sendSuccess(Component.translatable("combattoggle.cmd.get_detail",
                TextHelper.formatRemaining(d.getCombatTagRemainingMs(nowTick)),
                TextHelper.formatRemaining(d.getRemainingCooldownMs(nowTick)),
                ClientModPresence.hasClientMod(target)
                        ? Component.translatable("combattoggle.cmd.client_yes", ClientModPresence.versionOf(target))
                        : Component.translatable("combattoggle.cmd.client_no")), false);
        return 1;
    }

    private static int cmdAdminSet(CommandContext<CommandSourceStack> ctx, boolean wantCombat, boolean bypass)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        CommandSourceStack src = ctx.getSource();
        if (!Permissions.checkAdmin(src, Permissions.ADMIN_SET)) {
            src.sendFailure(Component.translatable("combattoggle.cmd.no_permission"));
            return 0;
        }
        if (bypass && !Permissions.hasBypass(src)) {
            src.sendFailure(Component.translatable("combattoggle.cmd.bypass_no_permission"));
            return 0;
        }

        String actor = src.getTextName();
        Collection<ServerPlayer> targets = EntityArgument.getPlayers(ctx, "players");

        int changed = 0;
        for (ServerPlayer target : targets) {
            ToggleService.Result result = ToggleService.adminSet(target, wantCombat, bypass, actor);
            switch (result.status()) {
                case SUCCESS -> changed++;
                case ALREADY_IN_MODE -> src.sendSuccess(Component.translatable("combattoggle.cmd.set_already",
                        target.getScoreboardName(), TextHelper.modeName(wantCombat)), false);
                case BLOCKED_TAG -> src.sendFailure(Component.translatable("combattoggle.cmd.set_blocked_tagged",
                        target.getScoreboardName(), TextHelper.formatRemaining(result.remainingMs())));
                case BLOCKED_COOLDOWN -> src.sendFailure(Component.translatable("combattoggle.cmd.cooldown_remaining",
                        target.getScoreboardName(), TextHelper.formatRemaining(result.remainingMs())));
                case VETOED -> src.sendFailure(Component.translatable("combattoggle.cmd.set_vetoed",
                        target.getScoreboardName()));
                default -> src.sendFailure(Component.translatable("combattoggle.cmd.set_failed",
                        target.getScoreboardName()));
            }
        }

        if (changed > 0) {
            src.sendSuccess(Component.translatable("combattoggle.cmd.set_success",
                    changed, TextHelper.modeName(wantCombat)), true);
        }
        return changed;
    }

    private static int cmdResetCooldown(CommandContext<CommandSourceStack> ctx)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        CommandSourceStack src = ctx.getSource();
        if (!Permissions.checkAdmin(src, Permissions.ADMIN_RESET_COOLDOWN)) {
            src.sendFailure(Component.translatable("combattoggle.cmd.no_permission"));
            return 0;
        }
        Collection<ServerPlayer> targets = EntityArgument.getPlayers(ctx, "players");
        for (ServerPlayer target : targets) {
            ToggleService.resetCooldown(target, src.getTextName());
        }
        src.sendSuccess(Component.translatable("combattoggle.cmd.cooldown_reset", targets.size()), true);
        return targets.size();
    }

    private static int cmdTag(CommandContext<CommandSourceStack> ctx, int seconds)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        CommandSourceStack src = ctx.getSource();
        if (!Permissions.checkAdmin(src, Permissions.ADMIN_TAG)) {
            src.sendFailure(Component.translatable("combattoggle.cmd.no_permission"));
            return 0;
        }
        if (seconds <= 0) {
            src.sendFailure(Component.translatable("combattoggle.cmd.tag_disabled_in_config"));
            return 0;
        }
        Collection<ServerPlayer> targets = EntityArgument.getPlayers(ctx, "players");
        for (ServerPlayer target : targets) {
            long remaining = ToggleService.applyAdminTag(target, seconds, src.getTextName());
            src.sendSuccess(Component.translatable("combattoggle.cmd.tagged",
                    target.getScoreboardName(), TextHelper.secondsCeil(remaining)), true);
        }
        return targets.size();
    }

    private static int cmdUntag(CommandContext<CommandSourceStack> ctx)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        CommandSourceStack src = ctx.getSource();
        if (!Permissions.checkAdmin(src, Permissions.ADMIN_UNTAG)) {
            src.sendFailure(Component.translatable("combattoggle.cmd.no_permission"));
            return 0;
        }
        Collection<ServerPlayer> targets = EntityArgument.getPlayers(ctx, "players");
        for (ServerPlayer target : targets) {
            ToggleService.clearTag(target, src.getTextName());
        }
        src.sendSuccess(Component.translatable("combattoggle.cmd.untagged", targets.size()), true);
        return targets.size();
    }

    private static int cmdList(CommandContext<CommandSourceStack> ctx, String filter, int page) {
        CommandSourceStack src = ctx.getSource();
        if (!Permissions.checkAdmin(src, Permissions.ADMIN_LIST)) {
            src.sendFailure(Component.translatable("combattoggle.cmd.no_permission"));
            return 0;
        }
        MinecraftServer server = src.getServer();
        long nowTick = GameClock.now(server);

        List<ServerPlayer> matching = new ArrayList<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            CombatToggleData d = CombatToggleData.get(p);
            boolean keep = switch (filter) {
                case "combat" -> CombatPolicyService.effectiveMode(p).effectiveCombat();
                case "peace" -> !CombatPolicyService.effectiveMode(p).effectiveCombat();
                case "tagged" -> d.isTagged(nowTick);
                default -> true;
            };
            if (keep) matching.add(p);
        }

        int pages = Math.max(1, (matching.size() + LIST_PAGE_SIZE - 1) / LIST_PAGE_SIZE);
        int shown = Math.min(page, pages);
        src.sendSuccess(Component.translatable("combattoggle.cmd.list_header",
                matching.size(), filter, shown, pages), false);

        int start = (shown - 1) * LIST_PAGE_SIZE;
        for (int i = start; i < Math.min(start + LIST_PAGE_SIZE, matching.size()); i++) {
            ServerPlayer p = matching.get(i);
            CombatToggleData d = CombatToggleData.get(p);
            EffectiveModeResult eff = CombatPolicyService.effectiveMode(p);
            String modeCol = eff.isOverridden()
                    ? TextHelper.modeName(eff.effectiveCombat()).getString() + "*"
                    : TextHelper.modeName(d.isEnabled()).getString();
            src.sendSuccess(Component.translatable("combattoggle.cmd.list_row",
                    p.getScoreboardName(),
                    modeCol,
                    TextHelper.formatRemaining(d.getCombatTagRemainingMs(nowTick)),
                    TextHelper.formatRemaining(d.getRemainingCooldownMs(nowTick)),
                    ClientModPresence.hasClientMod(p) ? "Y" : "-"), false);
        }
        return matching.size();
    }

    private static int cmdResync(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        if (!Permissions.checkAdmin(src, Permissions.ADMIN_RESYNC)) {
            src.sendFailure(Component.translatable("combattoggle.cmd.no_permission"));
            return 0;
        }
        MinecraftServer server = src.getServer();
        CombatToggle.LOGGER.info("Admin {} used /combattoggle resync", src.getTextName());

        if (ServerRules.get().useScoreboardTeams) {
            TeamManager.styleTeams(server);
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                TeamManager.updatePlayerTeam(p, CombatPolicyService.effectiveMode(p).effectiveCombat());
            }
        } else {
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                TeamManager.removePlayerFromTeams(p);
            }
            TeamManager.cleanupTeams(server);
        }
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            ToggleService.sendSync(p);
        }
        src.sendSuccess(Component.translatable("combattoggle.cmd.resync"), false);
        return 1;
    }

    private static int cmdReload(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        if (!Permissions.checkAdmin(src, Permissions.ADMIN_RELOAD)) {
            src.sendFailure(Component.translatable("combattoggle.cmd.no_permission"));
            return 0;
        }
        CombatToggle.LOGGER.info("Admin {} used /combattoggle reload", src.getTextName());
        boolean accepted = ServerRules.rebuildFromConfig();
        if (accepted) {
            ServerRules.ReloadHooks.fire();
            RegionTracker.reevaluateAllOnline(src.getServer());
            src.sendSuccess(Component.translatable("combattoggle.cmd.reloaded"), true);
        } else {
            src.sendFailure(Component.translatable("combattoggle.cmd.reload_failed"));
        }
        MinecraftForge.EVENT_BUS.post(new CombatPolicyReloadedEvent(accepted, src.getTextName()));
        return accepted ? 1 : 0;
    }

    private static int cmdDebugSummary(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        if (!Permissions.checkAdmin(src, Permissions.ADMIN_DEBUG)) {
            src.sendFailure(Component.translatable("combattoggle.cmd.no_permission"));
            return 0;
        }
        ServerRules.Rules r = ServerRules.get();
        src.sendSuccess(Component.translatable("combattoggle.cmd.debug_summary",
                r.toggleAccessPolicy.name(),
                r.arenaOnlyWorld,
                r.groupModePolicy.name(),
                r.groupFriendlyFireEnabled,
                CombatMetrics.allowedCount(),
                CombatMetrics.deniedCount(),
                CombatMetrics.deferredCount()), false);
        return 1;
    }

    private static int cmdDebugPair(CommandContext<CommandSourceStack> ctx)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        CommandSourceStack src = ctx.getSource();
        if (!Permissions.checkAdmin(src, Permissions.ADMIN_DEBUG)) {
            src.sendFailure(Component.translatable("combattoggle.cmd.no_permission"));
            return 0;
        }
        ServerPlayer attacker = EntityArgument.getPlayer(ctx, "attacker");
        ServerPlayer victim = EntityArgument.getPlayer(ctx, "victim");
        CombatDecision d = CombatPolicyService.evaluatePlayers(attacker, victim, false, null, null);
        src.sendSuccess(Component.translatable("combattoggle.cmd.debug_pair",
                attacker.getScoreboardName(), victim.getScoreboardName(),
                d.verdict().name(), d.reason().name(),
                d.relevantRegionId() != null ? d.relevantRegionId() : "none",
                d.relevantGroupId() != null ? d.relevantGroupId() : "none"), false);
        return 1;
    }

    // ----- offline edits

    private static LiteralArgumentBuilder<CommandSourceStack> offlineBranch() {
        return Commands.literal("offline")
                .requires(s -> Permissions.checkAdmin(s, Permissions.ADMIN_OFFLINE))
                .then(Commands.argument("name", StringArgumentType.word())
                        .then(Commands.literal("get")
                                .executes(ctx -> cmdOffline(ctx, OfflinePlayerEdits.Action.GET)))
                        .then(Commands.literal("combat")
                                .executes(ctx -> cmdOffline(ctx, OfflinePlayerEdits.Action.SET_COMBAT)))
                        .then(Commands.literal("peace")
                                .executes(ctx -> cmdOffline(ctx, OfflinePlayerEdits.Action.SET_PEACE)))
                        .then(Commands.literal("resetcooldown")
                                .executes(ctx -> cmdOffline(ctx, OfflinePlayerEdits.Action.RESET_COOLDOWN)))
                        .then(Commands.literal("untag")
                                .executes(ctx -> cmdOffline(ctx, OfflinePlayerEdits.Action.UNTAG))));
    }

    private static int cmdOffline(CommandContext<CommandSourceStack> ctx, OfflinePlayerEdits.Action action) {
        CommandSourceStack src = ctx.getSource();
        if (!Permissions.checkAdmin(src, Permissions.ADMIN_OFFLINE)) {
            src.sendFailure(Component.translatable("combattoggle.cmd.no_permission"));
            return 0;
        }
        String name = StringArgumentType.getString(ctx, "name");
        OfflinePlayerEdits.Result result =
                OfflinePlayerEdits.apply(src.getServer(), name, action, src.getTextName());

        switch (result.outcome()) {
            case OK -> {
                if (action == OfflinePlayerEdits.Action.GET) {
                    src.sendSuccess(Component.translatable("combattoggle.cmd.offline_get",
                            name, TextHelper.modeName(result.mode())), false);
                } else {
                    src.sendSuccess(Component.translatable("combattoggle.cmd.offline_done",
                            name, result.detail()), true);
                }
                return 1;
            }
            case PLAYER_ONLINE -> src.sendFailure(Component.translatable("combattoggle.cmd.offline_online", name));
            case UNKNOWN_PLAYER -> src.sendFailure(Component.translatable("combattoggle.cmd.offline_unknown", name));
            case NO_DATA -> src.sendFailure(Component.translatable("combattoggle.cmd.offline_no_data", name));
            default -> src.sendFailure(Component.translatable("combattoggle.cmd.offline_io_error", name));
        }
        return 0;
    }

    private static ServerPlayer playerOrFail(CommandContext<CommandSourceStack> ctx) {
        if (ctx.getSource().getEntity() instanceof ServerPlayer p) return p;
        ctx.getSource().sendFailure(Component.translatable("combattoggle.cmd.player_only"));
        return null;
    }
}
