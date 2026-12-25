package com.runecraft.combattoggle.events;

import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.runecraft.combattoggle.CombatToggle;
import com.runecraft.combattoggle.api.GroupInfo;
import com.runecraft.combattoggle.api.GroupModePolicy;
import com.runecraft.combattoggle.api.GroupPolicyMode;
import com.runecraft.combattoggle.api.ModeChangeResult;
import com.runecraft.combattoggle.api.events.CombatGroupPolicyChangedEvent;
import com.runecraft.combattoggle.api.events.CombatToggleStateChangeEvent;
import com.runecraft.combattoggle.config.CTConfig;
import com.runecraft.combattoggle.config.ServerSettings;
import com.runecraft.combattoggle.policy.RegionBounds;
import com.runecraft.combattoggle.server.CombatStateService;
import com.runecraft.combattoggle.server.Permissions;
import com.runecraft.combattoggle.server.ServerFeedback;
import com.runecraft.combattoggle.server.group.GroupSavedData;
import com.runecraft.combattoggle.server.group.GroupService;
import com.runecraft.combattoggle.server.group.ManagedGroup;
import com.runecraft.combattoggle.util.TeamManager;
import com.runecraft.combattoggle.util.TextUtil;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.MinecraftForge;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * {@code /combattoggle group ...} command tree for lightweight groups, friendly-fire rules,
 * optional group-controlled mode overlays, and safe bulk mode mutations.
 */
final class GroupCommands {

    private static final SuggestionProvider<CommandSourceStack> GROUP_ID_SUGGESTIONS = (ctx, builder) -> {
        Collection<ManagedGroup> groups = GroupSavedData.get(ctx.getSource().getServer()).all();
        return SharedSuggestionProvider.suggest(groups.stream().map(ManagedGroup::id), builder);
    };

    private GroupCommands() {}

    static LiteralArgumentBuilder<CommandSourceStack> branch() {
        return Commands.literal("group")
                .then(Commands.literal("status")
                        .requires(s -> Permissions.checkPlayer(s, Permissions.STATUS))
                        .executes(GroupCommands::playerStatus))
                .then(Commands.literal("mode")
                        .requires(s -> s.getEntity() instanceof ServerPlayer)
                        .then(Commands.argument("id", StringArgumentType.word())
                                .suggests(GROUP_ID_SUGGESTIONS)
                                .then(Commands.literal("individual").executes(ctx -> leaderPolicy(ctx, GroupPolicyMode.INDIVIDUAL)))
                                .then(Commands.literal("combat").executes(ctx -> leaderPolicy(ctx, GroupPolicyMode.COMBAT)))
                                .then(Commands.literal("peace").executes(ctx -> leaderPolicy(ctx, GroupPolicyMode.PEACE)))))
                .then(Commands.literal("create")
                        .requires(s -> Permissions.checkAdmin(s, Permissions.ADMIN_GROUP))
                        .then(Commands.argument("id", StringArgumentType.word())
                                .executes(ctx -> create(ctx, StringArgumentType.getString(ctx, "id")))
                                .then(Commands.argument("displayName", StringArgumentType.greedyString())
                                        .executes(ctx -> create(ctx, StringArgumentType.getString(ctx, "displayName"))))))
                .then(Commands.literal("delete")
                        .requires(s -> Permissions.checkAdmin(s, Permissions.ADMIN_GROUP))
                        .then(Commands.argument("id", StringArgumentType.word())
                                .suggests(GROUP_ID_SUGGESTIONS)
                                .executes(GroupCommands::delete)))
                .then(Commands.literal("list")
                        .requires(s -> Permissions.checkAdmin(s, Permissions.ADMIN_GROUP))
                        .executes(GroupCommands::list))
                .then(Commands.literal("info")
                        .requires(s -> Permissions.checkAdmin(s, Permissions.ADMIN_GROUP))
                        .then(Commands.argument("id", StringArgumentType.word())
                                .suggests(GROUP_ID_SUGGESTIONS)
                                .executes(GroupCommands::info)))
                .then(Commands.literal("add")
                        .requires(s -> Permissions.checkAdmin(s, Permissions.ADMIN_GROUP))
                        .then(Commands.argument("id", StringArgumentType.word())
                                .suggests(GROUP_ID_SUGGESTIONS)
                                .then(Commands.argument("players", EntityArgument.players())
                                        .executes(ctx -> mutateMembers(ctx, true)))))
                .then(Commands.literal("remove")
                        .requires(s -> Permissions.checkAdmin(s, Permissions.ADMIN_GROUP))
                        .then(Commands.argument("id", StringArgumentType.word())
                                .suggests(GROUP_ID_SUGGESTIONS)
                                .then(Commands.argument("players", EntityArgument.players())
                                        .executes(ctx -> mutateMembers(ctx, false)))))
                .then(Commands.literal("leader")
                        .requires(s -> Permissions.checkAdmin(s, Permissions.ADMIN_GROUP))
                        .then(Commands.argument("id", StringArgumentType.word())
                                .suggests(GROUP_ID_SUGGESTIONS)
                                .then(Commands.literal("add")
                                        .then(Commands.argument("player", EntityArgument.player())
                                                .executes(ctx -> mutateLeader(ctx, true))))
                                .then(Commands.literal("remove")
                                        .then(Commands.argument("player", EntityArgument.player())
                                                .executes(ctx -> mutateLeader(ctx, false))))))
                .then(Commands.literal("friendlyfire")
                        .requires(s -> Permissions.checkAdmin(s, Permissions.ADMIN_GROUP))
                        .then(Commands.argument("id", StringArgumentType.word())
                                .suggests(GROUP_ID_SUGGESTIONS)
                                .then(Commands.literal("default").executes(ctx -> setFriendlyFire(ctx, null)))
                                .then(Commands.literal("allow").executes(ctx -> setFriendlyFire(ctx, Boolean.TRUE)))
                                .then(Commands.literal("deny").executes(ctx -> setFriendlyFire(ctx, Boolean.FALSE)))))
                .then(Commands.literal("policy")
                        .requires(s -> Permissions.checkAdmin(s, Permissions.ADMIN_GROUP))
                        .then(Commands.argument("id", StringArgumentType.word())
                                .suggests(GROUP_ID_SUGGESTIONS)
                                .then(Commands.literal("individual").executes(ctx -> adminPolicy(ctx, GroupPolicyMode.INDIVIDUAL)))
                                .then(Commands.literal("combat").executes(ctx -> adminPolicy(ctx, GroupPolicyMode.COMBAT)))
                                .then(Commands.literal("peace").executes(ctx -> adminPolicy(ctx, GroupPolicyMode.PEACE)))))
                .then(Commands.literal("setmode")
                        .requires(s -> Permissions.checkAdmin(s, Permissions.ADMIN_GROUP)
                                && Permissions.checkAdmin(s, Permissions.ADMIN_SET))
                        .then(Commands.argument("id", StringArgumentType.word())
                                .suggests(GROUP_ID_SUGGESTIONS)
                                .then(setModeBranch("combat", true))
                                .then(setModeBranch("peace", false))));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> setModeBranch(String literal, boolean wantCombat) {
        return Commands.literal(literal)
                .executes(ctx -> bulkSetMode(ctx, wantCombat, false))
                .then(Commands.argument("bypass", BoolArgumentType.bool())
                        .executes(ctx -> bulkSetMode(ctx, wantCombat, BoolArgumentType.getBool(ctx, "bypass"))));
    }

    private static boolean checkAdmin(CommandSourceStack src) {
        if (!Permissions.checkAdmin(src, Permissions.ADMIN_GROUP)) {
            src.sendFailure(Component.translatable("combattoggle.cmd.no_permission"));
            return false;
        }
        return true;
    }

    private static int playerStatus(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        if (!(src.getEntity() instanceof ServerPlayer player)) {
            src.sendFailure(Component.translatable("combattoggle.cmd.player_only"));
            return 0;
        }
        List<GroupInfo> groups = GroupService.resolveGroups(player);
        if (groups.isEmpty()) {
            ServerFeedback.tell(player, Component.translatable("combattoggle.msg.group_status_none"));
            return 1;
        }
        boolean defaultFf = CTConfig.server().policy().groupFriendlyFireEnabled();
        ServerFeedback.tell(player, Component.translatable("combattoggle.msg.group_status_header", groups.size()));
        for (GroupInfo g : groups) {
            boolean ff = g.friendlyFireOverride().orElse(defaultFf);
            ServerFeedback.tell(player, Component.translatable("combattoggle.msg.group_status_row",
                    g.qualifiedId(), g.displayName(), ff ? "ON" : "OFF", g.policyMode().name()));
        }
        return 1;
    }

    private static int create(CommandContext<CommandSourceStack> ctx, String displayName) {
        CommandSourceStack src = ctx.getSource();
        if (!checkAdmin(src)) return 0;
        String rawId = StringArgumentType.getString(ctx, "id");
        String id = RegionBounds.normalizeId(rawId);
        if (id == null) {
            src.sendFailure(Component.translatable("combattoggle.cmd.group_invalid_id", rawId));
            return 0;
        }
        ManagedGroup group = new ManagedGroup(id, displayName);
        GroupSavedData data = GroupSavedData.get(src.getServer());
        if (!data.create(group)) {
            src.sendFailure(Component.translatable("combattoggle.cmd.group_exists", id));
            return 0;
        }
        MinecraftForge.EVENT_BUS.post(new CombatGroupPolicyChangedEvent(
                src.getServer(), group.toInfo(), CombatGroupPolicyChangedEvent.Action.CREATED));
        audit(src, "group_create id=" + group.qualifiedId());
        src.sendSuccess(() -> Component.translatable("combattoggle.cmd.group_created",
                group.qualifiedId(), group.displayName()), true);
        return 1;
    }

    private static int delete(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        if (!checkAdmin(src)) return 0;
        String id = StringArgumentType.getString(ctx, "id");
        GroupSavedData data = GroupSavedData.get(src.getServer());
        ManagedGroup deleted = data.delete(id);
        if (deleted == null) {
            src.sendFailure(Component.translatable("combattoggle.cmd.group_unknown", id));
            return 0;
        }
        resyncMembers(src.getServer(), deleted.members());
        MinecraftForge.EVENT_BUS.post(new CombatGroupPolicyChangedEvent(
                src.getServer(), deleted.toInfo(), CombatGroupPolicyChangedEvent.Action.DELETED));
        audit(src, "group_delete id=" + deleted.qualifiedId());
        src.sendSuccess(() -> Component.translatable("combattoggle.cmd.group_deleted", deleted.qualifiedId()), true);
        return 1;
    }

    private static int list(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        if (!checkAdmin(src)) return 0;
        Collection<ManagedGroup> groups = GroupSavedData.get(src.getServer()).all();
        src.sendSuccess(() -> Component.translatable("combattoggle.cmd.group_list_header", groups.size()), false);
        for (ManagedGroup g : groups) {
            String ff = g.friendlyFireOverride().map(b -> b ? "allow" : "deny").orElse("default");
            src.sendSuccess(() -> Component.translatable("combattoggle.cmd.group_list_row",
                    g.qualifiedId(), g.displayName(), g.members().size(), ff, g.policyMode().name()), false);
        }
        return groups.size();
    }

    private static int info(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        if (!checkAdmin(src)) return 0;
        String id = StringArgumentType.getString(ctx, "id");
        ManagedGroup g = GroupSavedData.get(src.getServer()).byId(id);
        if (g == null) {
            src.sendFailure(Component.translatable("combattoggle.cmd.group_unknown", id));
            return 0;
        }
        String ff = g.friendlyFireOverride().map(b -> b ? "allow" : "deny").orElse("default");
        src.sendSuccess(() -> Component.translatable("combattoggle.cmd.group_info",
                g.qualifiedId(), g.displayName(), g.members().size(), g.leaders().size(), ff, g.policyMode().name()), false);
        return 1;
    }

    private static int mutateMembers(CommandContext<CommandSourceStack> ctx, boolean add)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        CommandSourceStack src = ctx.getSource();
        if (!checkAdmin(src)) return 0;
        String id = StringArgumentType.getString(ctx, "id");
        GroupSavedData data = GroupSavedData.get(src.getServer());
        ManagedGroup g = data.byId(id);
        if (g == null) {
            src.sendFailure(Component.translatable("combattoggle.cmd.group_unknown", id));
            return 0;
        }
        Collection<ServerPlayer> targets = EntityArgument.getPlayers(ctx, "players");
        int changed = 0;
        for (ServerPlayer p : targets) {
            boolean ok = add ? g.addMember(p.getUUID()) : g.removeMember(p.getUUID());
            if (ok) {
                changed++;
                CombatStateService.sync(p);
                TeamManager.updatePlayerTeam(p, com.runecraft.combattoggle.server.CombatPolicyService.effectiveModeFor(p).effectiveCombat());
            }
        }
        if (changed > 0) {
            data.touch();
            MinecraftForge.EVENT_BUS.post(new CombatGroupPolicyChangedEvent(
                    src.getServer(), g.toInfo(), CombatGroupPolicyChangedEvent.Action.MEMBERSHIP_CHANGED));
            audit(src, (add ? "group_add" : "group_remove") + " id=" + g.qualifiedId() + " count=" + changed);
        }
        final int finalChanged = changed;
        src.sendSuccess(() -> Component.translatable(
                add ? "combattoggle.cmd.group_members_added" : "combattoggle.cmd.group_members_removed",
                finalChanged, g.qualifiedId()), true);
        return changed;
    }

    private static int mutateLeader(CommandContext<CommandSourceStack> ctx, boolean add)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        CommandSourceStack src = ctx.getSource();
        if (!checkAdmin(src)) return 0;
        String id = StringArgumentType.getString(ctx, "id");
        ServerPlayer target = EntityArgument.getPlayer(ctx, "player");
        GroupSavedData data = GroupSavedData.get(src.getServer());
        ManagedGroup g = data.byId(id);
        if (g == null) {
            src.sendFailure(Component.translatable("combattoggle.cmd.group_unknown", id));
            return 0;
        }
        boolean changed = add ? g.addLeader(target.getUUID()) : g.removeLeader(target.getUUID());
        if (changed) {
            data.touch();
            MinecraftForge.EVENT_BUS.post(new CombatGroupPolicyChangedEvent(
                    src.getServer(), g.toInfo(), CombatGroupPolicyChangedEvent.Action.UPDATED));
            audit(src, (add ? "group_leader_add" : "group_leader_remove") + " id=" + g.qualifiedId()
                    + " target=" + target.getScoreboardName());
        }
        src.sendSuccess(() -> Component.translatable(
                add ? "combattoggle.cmd.group_leader_added" : "combattoggle.cmd.group_leader_removed",
                target.getScoreboardName(), g.qualifiedId()), true);
        return changed ? 1 : 0;
    }

    private static int setFriendlyFire(CommandContext<CommandSourceStack> ctx, Boolean value) {
        CommandSourceStack src = ctx.getSource();
        if (!checkAdmin(src)) return 0;
        String id = StringArgumentType.getString(ctx, "id");
        GroupSavedData data = GroupSavedData.get(src.getServer());
        ManagedGroup g = data.byId(id);
        if (g == null) {
            src.sendFailure(Component.translatable("combattoggle.cmd.group_unknown", id));
            return 0;
        }
        g.setFriendlyFireOverride(value);
        data.touch();
        MinecraftForge.EVENT_BUS.post(new CombatGroupPolicyChangedEvent(
                src.getServer(), g.toInfo(), CombatGroupPolicyChangedEvent.Action.UPDATED));
        String label = value == null ? "default" : (value ? "allow" : "deny");
        audit(src, "group_ff id=" + g.qualifiedId() + " ff=" + label);
        src.sendSuccess(() -> Component.translatable("combattoggle.cmd.group_ff_set", g.qualifiedId(), label), true);
        return 1;
    }

    private static int adminPolicy(CommandContext<CommandSourceStack> ctx, GroupPolicyMode mode) {
        CommandSourceStack src = ctx.getSource();
        if (!checkAdmin(src)) return 0;
        return applyGroupPolicy(src, StringArgumentType.getString(ctx, "id"), mode);
    }

    private static int leaderPolicy(CommandContext<CommandSourceStack> ctx, GroupPolicyMode mode) {
        CommandSourceStack src = ctx.getSource();
        if (!(src.getEntity() instanceof ServerPlayer player)) {
            src.sendFailure(Component.translatable("combattoggle.cmd.player_only"));
            return 0;
        }
        ServerSettings settings = CTConfig.server();
        if (settings.policy().groupModePolicy() != GroupModePolicy.GROUP_CONTROLLED
                || !settings.allowGroupLeadersToggleGroupMode()) {
            src.sendFailure(Component.translatable("combattoggle.cmd.group_leader_disabled"));
            return 0;
        }
        String id = StringArgumentType.getString(ctx, "id");
        ManagedGroup g = GroupSavedData.get(src.getServer()).byId(id);
        if (g == null) {
            src.sendFailure(Component.translatable("combattoggle.cmd.group_unknown", id));
            return 0;
        }
        if (!g.isLeader(player.getUUID())) {
            src.sendFailure(Component.translatable("combattoggle.cmd.group_not_leader", g.displayName()));
            return 0;
        }
        return applyGroupPolicy(src, g.id(), mode);
    }

    private static int applyGroupPolicy(CommandSourceStack src, String id, GroupPolicyMode mode) {
        MinecraftServer server = src.getServer();
        GroupSavedData data = GroupSavedData.get(server);
        ManagedGroup g = data.byId(id);
        if (g == null) {
            src.sendFailure(Component.translatable("combattoggle.cmd.group_unknown", id));
            return 0;
        }
        g.setPolicyMode(mode);
        data.touch();

        // Disclose policy change to all online group members and resync HUD/nameplate
        for (UUID memberId : g.members()) {
            ServerPlayer member = server.getPlayerList().getPlayer(memberId);
            if (member == null) continue;
            ServerFeedback.tell(member, Component.translatable(
                    "combattoggle.msg.group_policy_notice", g.displayName(), mode.name()));
            TeamManager.updatePlayerTeam(member,
                    com.runecraft.combattoggle.server.CombatPolicyService.effectiveModeFor(member).effectiveCombat());
            CombatStateService.sync(member);
        }

        MinecraftForge.EVENT_BUS.post(new CombatGroupPolicyChangedEvent(
                server, g.toInfo(), CombatGroupPolicyChangedEvent.Action.UPDATED));
        audit(src, "group_policy id=" + g.qualifiedId() + " policy=" + mode.name());
        src.sendSuccess(() -> Component.translatable("combattoggle.cmd.group_policy_set",
                g.qualifiedId(), mode.name()), true);
        return 1;
    }

    private static int bulkSetMode(CommandContext<CommandSourceStack> ctx, boolean wantCombat, boolean bypassRequested) {
        CommandSourceStack src = ctx.getSource();
        if (!checkAdmin(src) || !Permissions.checkAdmin(src, Permissions.ADMIN_SET)) {
            src.sendFailure(Component.translatable("combattoggle.cmd.no_permission"));
            return 0;
        }
        if (bypassRequested && !Permissions.checkAdmin(src, Permissions.ADMIN_BYPASS)) {
            src.sendFailure(Component.translatable("combattoggle.cmd.no_bypass_permission"));
            return 0;
        }
        String id = StringArgumentType.getString(ctx, "id");
        MinecraftServer server = src.getServer();
        ManagedGroup g = GroupSavedData.get(server).byId(id);
        if (g == null) {
            src.sendFailure(Component.translatable("combattoggle.cmd.group_unknown", id));
            return 0;
        }

        ServerSettings settings = CTConfig.server();
        int changed = 0, unchanged = 0, denied = 0, offline = 0;
        for (UUID memberId : g.members()) {
            ServerPlayer member = server.getPlayerList().getPlayer(memberId);
            if (member == null) {
                offline++;
                continue;
            }
            ModeChangeResult res = CombatStateService.requestModeChange(member, wantCombat,
                    CombatToggleStateChangeEvent.Reason.GROUP_BULK_SET,
                    CombatStateService.ChangeOptions.adminSet(
                            bypassRequested, settings.policy(), settings.announceAdminActionsToTarget(), src.getTextName()));
            if (res.changed()) {
                if (bypassRequested && !wantCombat && settings.policy().allowAdminBypassTag()
                        && settings.policy().forceCombatWhileTagged()) {
                    CombatStateService.clearTag(member);
                }
                changed++;
            } else if (res.outcome() == com.runecraft.combattoggle.api.ModeChangeOutcome.UNCHANGED) {
                unchanged++;
            } else {
                denied++;
            }
        }
        final int fChanged = changed, fUnchanged = unchanged, fDenied = denied, fOffline = offline;
        src.sendSuccess(() -> Component.translatable("combattoggle.cmd.group_bulk_set",
                g.qualifiedId(), TextUtil.modeName(wantCombat), fChanged, fUnchanged, fDenied, fOffline), true);
        return changed;
    }

    private static void resyncMembers(MinecraftServer server, Collection<UUID> members) {
        for (UUID id : members) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p != null) {
                TeamManager.updatePlayerTeam(p,
                        com.runecraft.combattoggle.server.CombatPolicyService.effectiveModeFor(p).effectiveCombat());
                CombatStateService.sync(p);
            }
        }
    }

    private static void audit(CommandSourceStack src, String detail) {
        if (CTConfig.server().auditLog()) {
            CombatToggle.LOGGER.info("[audit] actor={} origin=ADMIN change={}", src.getTextName(), detail);
        }
    }
}
