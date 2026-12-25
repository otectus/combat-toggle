package com.runecraft.combattoggle.server;

import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.runecraft.combattoggle.CombatToggle;
import com.runecraft.combattoggle.api.GroupModePolicy;
import com.runecraft.combattoggle.api.GroupPolicyMode;
import com.runecraft.combattoggle.api.event.CombatGroupPolicyChangedEvent;
import com.runecraft.combattoggle.common.ServerRules;
import com.runecraft.combattoggle.common.TextHelper;
import com.runecraft.combattoggle.policy.RegionBounds;
import com.runecraft.combattoggle.server.group.GroupSavedData;
import com.runecraft.combattoggle.server.group.ManagedGroup;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.MinecraftForge;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * {@code /combattoggle group} command branch for lightweight administrator-managed groups,
 * friendly-fire policies, explicit group-controlled policy mode (opt-in), and bulk member setting.
 */
final class GroupCommands {

    private static final SuggestionProvider<CommandSourceStack> GROUP_SUGGESTIONS = (ctx, builder) -> {
        Collection<ManagedGroup> all = GroupSavedData.get(ctx.getSource().getServer()).all();
        List<String> ids = new ArrayList<>(all.size());
        for (ManagedGroup g : all) ids.add(g.id());
        return SharedSuggestionProvider.suggest(ids, builder);
    };

    private GroupCommands() {}

    static LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("group")
                .requires(s -> Permissions.checkAdmin(s, Permissions.ADMIN_GROUP)
                        || (ServerRules.get().groupModePolicy == GroupModePolicy.GROUP_CONTROLLED
                        && ServerRules.get().allowGroupLeadersToggleGroupMode))
                .then(Commands.literal("create")
                        .requires(s -> Permissions.checkAdmin(s, Permissions.ADMIN_GROUP))
                        .then(Commands.argument("id", StringArgumentType.word())
                                .executes(ctx -> cmdCreate(ctx, StringArgumentType.getString(ctx, "id")))
                                .then(Commands.argument("displayName", StringArgumentType.greedyString())
                                        .executes(ctx -> cmdCreate(ctx, StringArgumentType.getString(ctx, "displayName"))))))
                .then(Commands.literal("delete")
                        .requires(s -> Permissions.checkAdmin(s, Permissions.ADMIN_GROUP))
                        .then(Commands.argument("id", StringArgumentType.word())
                                .suggests(GROUP_SUGGESTIONS)
                                .executes(GroupCommands::cmdDelete)))
                .then(Commands.literal("add")
                        .requires(s -> Permissions.checkAdmin(s, Permissions.ADMIN_GROUP))
                        .then(Commands.argument("id", StringArgumentType.word())
                                .suggests(GROUP_SUGGESTIONS)
                                .then(Commands.argument("players", EntityArgument.players())
                                        .executes(ctx -> cmdMembers(ctx, true)))))
                .then(Commands.literal("remove")
                        .requires(s -> Permissions.checkAdmin(s, Permissions.ADMIN_GROUP))
                        .then(Commands.argument("id", StringArgumentType.word())
                                .suggests(GROUP_SUGGESTIONS)
                                .then(Commands.argument("players", EntityArgument.players())
                                        .executes(ctx -> cmdMembers(ctx, false)))))
                .then(Commands.literal("leader")
                        .requires(s -> Permissions.checkAdmin(s, Permissions.ADMIN_GROUP))
                        .then(Commands.argument("id", StringArgumentType.word())
                                .suggests(GROUP_SUGGESTIONS)
                                .then(Commands.literal("add")
                                        .then(Commands.argument("player", EntityArgument.player())
                                                .executes(ctx -> cmdLeader(ctx, true))))
                                .then(Commands.literal("remove")
                                        .then(Commands.argument("player", EntityArgument.player())
                                                .executes(ctx -> cmdLeader(ctx, false))))))
                .then(Commands.literal("friendlyfire")
                        .requires(s -> Permissions.checkAdmin(s, Permissions.ADMIN_GROUP))
                        .then(Commands.argument("id", StringArgumentType.word())
                                .suggests(GROUP_SUGGESTIONS)
                                .then(Commands.literal("default").executes(ctx -> cmdFriendlyFire(ctx, null)))
                                .then(Commands.literal("on").executes(ctx -> cmdFriendlyFire(ctx, Boolean.TRUE)))
                                .then(Commands.literal("off").executes(ctx -> cmdFriendlyFire(ctx, Boolean.FALSE)))))
                .then(Commands.literal("mode")
                        .then(Commands.argument("id", StringArgumentType.word())
                                .suggests(GROUP_SUGGESTIONS)
                                .then(Commands.literal("individual").executes(ctx -> cmdGroupMode(ctx, GroupPolicyMode.INDIVIDUAL)))
                                .then(Commands.literal("combat").executes(ctx -> cmdGroupMode(ctx, GroupPolicyMode.COMBAT)))
                                .then(Commands.literal("peace").executes(ctx -> cmdGroupMode(ctx, GroupPolicyMode.PEACE)))))
                .then(Commands.literal("setall")
                        .requires(s -> Permissions.checkAdmin(s, Permissions.ADMIN_SET))
                        .then(Commands.argument("id", StringArgumentType.word())
                                .suggests(GROUP_SUGGESTIONS)
                                .then(setAllBranch("combat", true))
                                .then(setAllBranch("peace", false))))
                .then(Commands.literal("list")
                        .requires(s -> Permissions.checkAdmin(s, Permissions.ADMIN_GROUP))
                        .executes(GroupCommands::cmdList))
                .then(Commands.literal("info")
                        .requires(s -> Permissions.checkAdmin(s, Permissions.ADMIN_GROUP))
                        .then(Commands.argument("id", StringArgumentType.word())
                                .suggests(GROUP_SUGGESTIONS)
                                .executes(GroupCommands::cmdInfo)));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> setAllBranch(String literal, boolean wantCombat) {
        return Commands.literal(literal)
                .executes(ctx -> cmdSetAll(ctx, wantCombat, false))
                .then(Commands.argument("bypass", BoolArgumentType.bool())
                        .executes(ctx -> cmdSetAll(ctx, wantCombat, BoolArgumentType.getBool(ctx, "bypass"))));
    }

    private static boolean checkAdmin(CommandSourceStack src) {
        if (!Permissions.checkAdmin(src, Permissions.ADMIN_GROUP)) {
            src.sendFailure(Component.translatable("combattoggle.cmd.no_permission"));
            return false;
        }
        return true;
    }

    private static int cmdCreate(CommandContext<CommandSourceStack> ctx, String displayName) {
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
                CombatGroupPolicyChangedEvent.Action.CREATED, group.toInfo(), src.getTextName()));
        CombatToggle.LOGGER.info("[audit] actor={} origin=ADMIN change=group '{}' created", src.getTextName(), id);
        src.sendSuccess(Component.translatable("combattoggle.cmd.group_created", id, group.displayName()), true);
        return 1;
    }

    private static int cmdDelete(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        if (!checkAdmin(src)) return 0;
        String id = StringArgumentType.getString(ctx, "id");
        ManagedGroup removed = GroupSavedData.get(src.getServer()).delete(id);
        if (removed == null) {
            src.sendFailure(Component.translatable("combattoggle.cmd.group_unknown", id));
            return 0;
        }
        MinecraftForge.EVENT_BUS.post(new CombatGroupPolicyChangedEvent(
                CombatGroupPolicyChangedEvent.Action.DELETED, removed.toInfo(), src.getTextName()));
        RegionTracker.reevaluateAllOnline(src.getServer());
        CombatToggle.LOGGER.info("[audit] actor={} origin=ADMIN change=group '{}' deleted", src.getTextName(), removed.id());
        src.sendSuccess(Component.translatable("combattoggle.cmd.group_deleted", removed.id()), true);
        return 1;
    }

    private static int cmdMembers(CommandContext<CommandSourceStack> ctx, boolean add) throws CommandSyntaxException {
        CommandSourceStack src = ctx.getSource();
        if (!checkAdmin(src)) return 0;
        String id = StringArgumentType.getString(ctx, "id");
        GroupSavedData data = GroupSavedData.get(src.getServer());
        ManagedGroup g = data.byId(id);
        if (g == null) {
            src.sendFailure(Component.translatable("combattoggle.cmd.group_unknown", id));
            return 0;
        }
        Collection<ServerPlayer> players = EntityArgument.getPlayers(ctx, "players");
        int changed = 0;
        for (ServerPlayer p : players) {
            boolean ok = add ? g.addMember(p.getUUID()) : g.removeMember(p.getUUID());
            if (ok) changed++;
        }
        if (changed > 0) {
            data.touch();
            MinecraftForge.EVENT_BUS.post(new CombatGroupPolicyChangedEvent(
                    CombatGroupPolicyChangedEvent.Action.MEMBERSHIP_CHANGED, g.toInfo(), src.getTextName()));
            RegionTracker.reevaluateAllOnline(src.getServer());
        }
        src.sendSuccess(Component.translatable(
                add ? "combattoggle.cmd.group_members_added" : "combattoggle.cmd.group_members_removed",
                changed, g.id()), true);
        return changed;
    }

    private static int cmdLeader(CommandContext<CommandSourceStack> ctx, boolean add) throws CommandSyntaxException {
        CommandSourceStack src = ctx.getSource();
        if (!checkAdmin(src)) return 0;
        String id = StringArgumentType.getString(ctx, "id");
        GroupSavedData data = GroupSavedData.get(src.getServer());
        ManagedGroup g = data.byId(id);
        if (g == null) {
            src.sendFailure(Component.translatable("combattoggle.cmd.group_unknown", id));
            return 0;
        }
        ServerPlayer p = EntityArgument.getPlayer(ctx, "player");
        if (add) g.addLeader(p.getUUID()); else g.removeLeader(p.getUUID());
        data.touch();
        src.sendSuccess(Component.translatable(
                add ? "combattoggle.cmd.group_leader_added" : "combattoggle.cmd.group_leader_removed",
                p.getScoreboardName(), g.id()), true);
        return 1;
    }

    private static int cmdFriendlyFire(CommandContext<CommandSourceStack> ctx, Boolean value) {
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
                CombatGroupPolicyChangedEvent.Action.UPDATED, g.toInfo(), src.getTextName()));
        String label = value == null ? "default" : (value ? "on" : "off");
        src.sendSuccess(Component.translatable("combattoggle.cmd.group_ff_updated", g.id(), label), true);
        return 1;
    }

    private static int cmdGroupMode(CommandContext<CommandSourceStack> ctx, GroupPolicyMode mode) {
        CommandSourceStack src = ctx.getSource();
        String id = StringArgumentType.getString(ctx, "id");
        MinecraftServer server = src.getServer();
        GroupSavedData data = GroupSavedData.get(server);
        ManagedGroup g = data.byId(id);
        if (g == null) {
            src.sendFailure(Component.translatable("combattoggle.cmd.group_unknown", id));
            return 0;
        }

        boolean isAdmin = Permissions.checkAdmin(src, Permissions.ADMIN_GROUP);
        boolean isAuthorizedLeader = src.getEntity() instanceof ServerPlayer sp
                && ServerRules.get().groupModePolicy == GroupModePolicy.GROUP_CONTROLLED
                && ServerRules.get().allowGroupLeadersToggleGroupMode
                && g.isLeader(sp.getUUID());
        if (!isAdmin && !isAuthorizedLeader) {
            src.sendFailure(Component.translatable("combattoggle.cmd.no_permission"));
            return 0;
        }

        g.setPolicyMode(mode);
        data.touch();
        MinecraftForge.EVENT_BUS.post(new CombatGroupPolicyChangedEvent(
                CombatGroupPolicyChangedEvent.Action.MODE_CHANGED, g.toInfo(), src.getTextName()));
        RegionTracker.reevaluateAllOnline(server);

        // Disclose group mode changes clearly to online members when GROUP_CONTROLLED is active
        if (ServerRules.get().groupModePolicy == GroupModePolicy.GROUP_CONTROLLED) {
            for (UUID memberId : g.members()) {
                ServerPlayer member = server.getPlayerList().getPlayer(memberId);
                if (member != null) {
                    ServerFeedback.tell(member, Component.translatable(
                            "combattoggle.msg.group_mode_changed", g.displayName(), mode.name()));
                }
            }
        }
        CombatToggle.LOGGER.info("[audit] actor={} origin=GROUP change=group '{}' policyMode -> {}",
                src.getTextName(), g.id(), mode);
        src.sendSuccess(Component.translatable("combattoggle.cmd.group_mode_updated", g.id(), mode.name()), true);
        return 1;
    }

    private static int cmdSetAll(CommandContext<CommandSourceStack> ctx, boolean wantCombat, boolean bypass) {
        CommandSourceStack src = ctx.getSource();
        if (!Permissions.checkAdmin(src, Permissions.ADMIN_SET)) {
            src.sendFailure(Component.translatable("combattoggle.cmd.no_permission"));
            return 0;
        }
        if (bypass && !Permissions.hasBypass(src)) {
            src.sendFailure(Component.translatable("combattoggle.cmd.bypass_no_permission"));
            return 0;
        }
        String id = StringArgumentType.getString(ctx, "id");
        MinecraftServer server = src.getServer();
        ManagedGroup g = GroupSavedData.get(server).byId(id);
        if (g == null) {
            src.sendFailure(Component.translatable("combattoggle.cmd.group_unknown", id));
            return 0;
        }

        int changed = 0, already = 0, denied = 0, offline = 0;
        for (UUID uid : g.members()) {
            ServerPlayer p = server.getPlayerList().getPlayer(uid);
            if (p == null) {
                offline++;
                continue;
            }
            ToggleService.Result r = ToggleService.adminSet(p, wantCombat, bypass, src.getTextName());
            switch (r.status()) {
                case SUCCESS -> changed++;
                case ALREADY_IN_MODE -> already++;
                default -> denied++;
            }
        }
        src.sendSuccess(Component.translatable("combattoggle.cmd.group_setall_result",
                g.id(), TextHelper.modeName(wantCombat), changed, already, denied, offline), true);
        return changed;
    }

    private static int cmdList(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        if (!checkAdmin(src)) return 0;
        Collection<ManagedGroup> groups = GroupSavedData.get(src.getServer()).all();
        src.sendSuccess(Component.translatable("combattoggle.cmd.group_list_header", groups.size()), false);
        for (ManagedGroup g : groups) {
            String ff = g.friendlyFireOverride().map(b -> b ? "on" : "off").orElse("default");
            src.sendSuccess(Component.translatable("combattoggle.cmd.group_list_row",
                    g.id(), g.displayName(), g.members().size(), g.policyMode().name(), ff), false);
        }
        return groups.size();
    }

    private static int cmdInfo(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        if (!checkAdmin(src)) return 0;
        String id = StringArgumentType.getString(ctx, "id");
        ManagedGroup g = GroupSavedData.get(src.getServer()).byId(id);
        if (g == null) {
            src.sendFailure(Component.translatable("combattoggle.cmd.group_unknown", id));
            return 0;
        }
        String ff = g.friendlyFireOverride().map(b -> b ? "on" : "off").orElse("default");
        src.sendSuccess(Component.translatable("combattoggle.cmd.group_info",
                g.id(), g.displayName(), g.members().size(), g.leaders().size(), g.policyMode().name(), ff), false);
        return 1;
    }
}
