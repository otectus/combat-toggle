package com.runecraft.combattoggle.server;

import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.runecraft.combattoggle.CombatToggle;
import com.runecraft.combattoggle.api.RegionPolicy;
import com.runecraft.combattoggle.common.TextHelper;
import com.runecraft.combattoggle.policy.EffectiveModeResult;
import com.runecraft.combattoggle.policy.RegionBounds;
import com.runecraft.combattoggle.server.region.CombatRegion;
import com.runecraft.combattoggle.server.region.RegionManager;
import com.runecraft.combattoggle.server.region.RegionRule;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.commands.arguments.coordinates.Coordinates;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * {@code /combattoggle region} command branch with vanilla-client corner selection
 * ({@code pos1}/{@code pos2}/{@code create}), explicit coordinate {@code add}, {@code edit},
 * {@code rename}, {@code group}, {@code remove}, paginated {@code list}, {@code info}, and
 * {@code here} with effective-policy preview and overlap diagnostics.
 */
final class RegionCommands {

    private static final int PAGE_SIZE = 8;

    private static final SuggestionProvider<CommandSourceStack> REGION_ID_SUGGESTIONS = (ctx, builder) -> {
        List<CombatRegion> regions = RegionManager.list(ctx.getSource().getLevel());
        List<String> ids = new ArrayList<>(regions.size());
        for (CombatRegion r : regions) ids.add(r.getId());
        return SharedSuggestionProvider.suggest(ids, builder);
    };

    private RegionCommands() {}

    static LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("region")
                .requires(s -> Permissions.checkAdmin(s, Permissions.ADMIN_REGION))
                .then(Commands.literal("pos1")
                        .executes(ctx -> cmdSetCorner(ctx, true, null))
                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .executes(ctx -> cmdSetCorner(ctx, true, ctx.getArgument("pos", Coordinates.class).getBlockPos(ctx.getSource())))))
                .then(Commands.literal("pos2")
                        .executes(ctx -> cmdSetCorner(ctx, false, null))
                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .executes(ctx -> cmdSetCorner(ctx, false, ctx.getArgument("pos", Coordinates.class).getBlockPos(ctx.getSource())))))
                .then(Commands.literal("create")
                        .then(Commands.argument("name", StringArgumentType.word())
                                .then(createRuleBranch("peace", RegionRule.FORCE_PEACE))
                                .then(createRuleBranch("combat", RegionRule.FORCE_COMBAT))
                                .then(createRuleBranch("arena", RegionRule.FORCE_COMBAT))
                                .then(createRuleBranch("optional", RegionRule.OPTIONAL_CONSENT))
                                .then(createRuleBranch("normal", RegionRule.NORMAL))))
                .then(Commands.literal("add")
                        .then(Commands.argument("name", StringArgumentType.word())
                                .then(Commands.argument("from", BlockPosArgument.blockPos())
                                        .then(Commands.argument("to", BlockPosArgument.blockPos())
                                                .then(addRuleBranch("peace", RegionRule.FORCE_PEACE))
                                                .then(addRuleBranch("combat", RegionRule.FORCE_COMBAT))
                                                .then(addRuleBranch("arena", RegionRule.FORCE_COMBAT))
                                                .then(addRuleBranch("optional", RegionRule.OPTIONAL_CONSENT))
                                                .then(addRuleBranch("normal", RegionRule.NORMAL))))))
                .then(Commands.literal("edit")
                        .then(Commands.argument("name", StringArgumentType.word())
                                .suggests(REGION_ID_SUGGESTIONS)
                                .then(Commands.literal("policy")
                                        .then(Commands.literal("peace").executes(ctx -> cmdEditPolicy(ctx, RegionRule.FORCE_PEACE)))
                                        .then(Commands.literal("combat").executes(ctx -> cmdEditPolicy(ctx, RegionRule.FORCE_COMBAT)))
                                        .then(Commands.literal("arena").executes(ctx -> cmdEditPolicy(ctx, RegionRule.FORCE_COMBAT)))
                                        .then(Commands.literal("optional").executes(ctx -> cmdEditPolicy(ctx, RegionRule.OPTIONAL_CONSENT)))
                                        .then(Commands.literal("normal").executes(ctx -> cmdEditPolicy(ctx, RegionRule.NORMAL))))
                                .then(Commands.literal("priority")
                                        .then(Commands.argument("priority", IntegerArgumentType.integer(RegionBounds.MIN_PRIORITY, RegionBounds.MAX_PRIORITY))
                                                .executes(RegionCommands::cmdEditPriority)))
                                .then(Commands.literal("exitlock")
                                        .then(Commands.argument("enabled", BoolArgumentType.bool())
                                                .executes(RegionCommands::cmdEditExitLock)))))
                .then(Commands.literal("rename")
                        .then(Commands.argument("name", StringArgumentType.word())
                                .suggests(REGION_ID_SUGGESTIONS)
                                .then(Commands.argument("displayName", StringArgumentType.greedyString())
                                        .executes(RegionCommands::cmdRename))))
                .then(Commands.literal("group")
                        .then(Commands.argument("name", StringArgumentType.word())
                                .suggests(REGION_ID_SUGGESTIONS)
                                .then(Commands.literal("add")
                                        .then(Commands.argument("groupId", StringArgumentType.string())
                                                .executes(ctx -> cmdRegionGroup(ctx, "add"))))
                                .then(Commands.literal("remove")
                                        .then(Commands.argument("groupId", StringArgumentType.string())
                                                .executes(ctx -> cmdRegionGroup(ctx, "remove"))))
                                .then(Commands.literal("clear")
                                        .executes(ctx -> cmdRegionGroup(ctx, "clear")))))
                .then(Commands.literal("remove")
                        .then(Commands.argument("name", StringArgumentType.word())
                                .suggests(REGION_ID_SUGGESTIONS)
                                .executes(RegionCommands::cmdRemove)))
                .then(Commands.literal("list")
                        .executes(ctx -> cmdList(ctx, 1))
                        .then(Commands.argument("page", IntegerArgumentType.integer(1))
                                .executes(ctx -> cmdList(ctx, IntegerArgumentType.getInteger(ctx, "page")))))
                .then(Commands.literal("info")
                        .then(Commands.argument("name", StringArgumentType.word())
                                .suggests(REGION_ID_SUGGESTIONS)
                                .executes(RegionCommands::cmdInfo)))
                .then(Commands.literal("here")
                        .executes(RegionCommands::cmdHere));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> createRuleBranch(String literal, RegionRule rule) {
        return Commands.literal(literal)
                .executes(ctx -> cmdCreateFromSelection(ctx, rule, 0))
                .then(Commands.argument("priority", IntegerArgumentType.integer(RegionBounds.MIN_PRIORITY, RegionBounds.MAX_PRIORITY))
                        .executes(ctx -> cmdCreateFromSelection(ctx, rule, IntegerArgumentType.getInteger(ctx, "priority"))));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> addRuleBranch(String literal, RegionRule rule) {
        return Commands.literal(literal)
                .executes(ctx -> cmdAdd(ctx, rule, 0))
                .then(Commands.argument("priority", IntegerArgumentType.integer(RegionBounds.MIN_PRIORITY, RegionBounds.MAX_PRIORITY))
                        .executes(ctx -> cmdAdd(ctx, rule, IntegerArgumentType.getInteger(ctx, "priority"))));
    }

    private static boolean checkAuth(CommandSourceStack src) {
        if (!Permissions.checkAdmin(src, Permissions.ADMIN_REGION)) {
            src.sendFailure(Component.translatable("combattoggle.cmd.no_permission"));
            return false;
        }
        return true;
    }

    private static int cmdSetCorner(CommandContext<CommandSourceStack> ctx, boolean first, BlockPos explicit) {
        CommandSourceStack src = ctx.getSource();
        if (!checkAuth(src)) return 0;
        if (!(src.getEntity() instanceof ServerPlayer player)) {
            src.sendFailure(Component.translatable("combattoggle.cmd.player_only"));
            return 0;
        }
        BlockPos pos = explicit != null ? explicit : player.blockPosition();
        RegionManager.CornerSelection sel = first
                ? RegionManager.setPos1(player.getUUID(), player.getLevel().dimension().location(), pos)
                : RegionManager.setPos2(player.getUUID(), player.getLevel().dimension().location(), pos);

        src.sendSuccess(Component.translatable(
                first ? "combattoggle.cmd.region_pos1_set" : "combattoggle.cmd.region_pos2_set",
                posText(pos), player.getLevel().dimension().location().toString()), false);

        if (sel.complete()) {
            String suggest = "/combattoggle region create arena1 combat 10";
            src.sendSuccess(Component.translatable("combattoggle.cmd.region_selection_ready",
                    posText(sel.pos1()), posText(sel.pos2()))
                    .withStyle(style -> style
                            .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, suggest))
                            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                                    Component.translatable("combattoggle.cmd.hover_suggest", suggest)))), false);
        }
        return 1;
    }

    private static int cmdCreateFromSelection(CommandContext<CommandSourceStack> ctx, RegionRule rule, int priority) {
        CommandSourceStack src = ctx.getSource();
        if (!checkAuth(src)) return 0;
        if (!(src.getEntity() instanceof ServerPlayer player)) {
            src.sendFailure(Component.translatable("combattoggle.cmd.player_only"));
            return 0;
        }
        RegionManager.CornerSelection sel = RegionManager.getSelection(player.getUUID());
        if (sel == null || !sel.complete() || !player.getLevel().dimension().location().equals(sel.dimension())) {
            src.sendFailure(Component.translatable("combattoggle.cmd.region_selection_incomplete"));
            return 0;
        }
        return createRegion(src, player.getLevel(), StringArgumentType.getString(ctx, "name"),
                sel.pos1(), sel.pos2(), rule, priority);
    }

    private static int cmdAdd(CommandContext<CommandSourceStack> ctx, RegionRule rule, int priority) {
        CommandSourceStack src = ctx.getSource();
        if (!checkAuth(src)) return 0;
        String name = StringArgumentType.getString(ctx, "name");
        BlockPos from = ctx.getArgument("from", Coordinates.class).getBlockPos(src);
        BlockPos to = ctx.getArgument("to", Coordinates.class).getBlockPos(src);
        return createRegion(src, src.getLevel(), name, from, to, rule, priority);
    }

    private static int createRegion(CommandSourceStack src, ServerLevel level, String rawName,
                                    BlockPos from, BlockPos to, RegionRule rule, int priority) {
        String id = RegionBounds.normalizeId(rawName);
        if (id == null) {
            src.sendFailure(Component.translatable("combattoggle.cmd.region_invalid_id", rawName));
            return 0;
        }
        CombatRegion region = new CombatRegion(id, rawName, from, to, rule, priority, Set.of(), false);
        List<RegionBounds> ambiguous = RegionManager.findAmbiguousOverlaps(level, region.toBounds());

        if (!RegionManager.add(level, region, src.getTextName())) {
            src.sendFailure(Component.translatable("combattoggle.cmd.region_exists", id));
            return 0;
        }

        CombatToggle.LOGGER.info("[audit] actor={} origin=ADMIN change=region '{}' added ({} priority {}) in {}",
                src.getTextName(), id, rule, priority, level.dimension().location());
        src.sendSuccess(Component.translatable("combattoggle.cmd.region_added",
                region.getId(), rule.name(), region.volume()), true);

        if (!ambiguous.isEmpty()) {
            StringBuilder names = new StringBuilder();
            for (int i = 0; i < ambiguous.size(); i++) {
                if (i > 0) names.append(", ");
                names.append(ambiguous.get(i).id());
            }
            src.sendSuccess(Component.translatable("combattoggle.cmd.region_overlap_warn",
                    region.getId(), names.toString()), false);
        }
        return 1;
    }

    private static int cmdEditPolicy(CommandContext<CommandSourceStack> ctx, RegionRule newRule) {
        CommandSourceStack src = ctx.getSource();
        if (!checkAuth(src)) return 0;
        ServerLevel level = src.getLevel();
        String name = StringArgumentType.getString(ctx, "name");
        CombatRegion old = RegionManager.byName(level, name);
        if (old == null) {
            src.sendFailure(Component.translatable("combattoggle.cmd.region_unknown", name));
            return 0;
        }
        RegionBounds b = old.toBounds();
        CombatRegion updated = new CombatRegion(new RegionBounds(
                b.id(), b.displayName(), b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ(),
                newRule.toPolicy(), b.priority(), b.allowedGroups(), b.exitRestrictedWhileTagged()));
        RegionManager.update(level, updated, src.getTextName());
        CombatToggle.LOGGER.info("[audit] actor={} origin=ADMIN change=region '{}' policy -> {}",
                src.getTextName(), updated.getId(), newRule);
        src.sendSuccess(Component.translatable("combattoggle.cmd.region_updated",
                updated.getId(), newRule.name(), updated.getPriority()), true);
        return 1;
    }

    private static int cmdEditPriority(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        if (!checkAuth(src)) return 0;
        ServerLevel level = src.getLevel();
        String name = StringArgumentType.getString(ctx, "name");
        int priority = IntegerArgumentType.getInteger(ctx, "priority");
        CombatRegion old = RegionManager.byName(level, name);
        if (old == null) {
            src.sendFailure(Component.translatable("combattoggle.cmd.region_unknown", name));
            return 0;
        }
        RegionBounds b = old.toBounds();
        CombatRegion updated = new CombatRegion(new RegionBounds(
                b.id(), b.displayName(), b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ(),
                b.policy(), priority, b.allowedGroups(), b.exitRestrictedWhileTagged()));
        RegionManager.update(level, updated, src.getTextName());
        CombatToggle.LOGGER.info("[audit] actor={} origin=ADMIN change=region '{}' priority -> {}",
                src.getTextName(), updated.getId(), priority);
        src.sendSuccess(Component.translatable("combattoggle.cmd.region_updated",
                updated.getId(), updated.getRule().name(), updated.getPriority()), true);
        return 1;
    }

    private static int cmdEditExitLock(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        if (!checkAuth(src)) return 0;
        ServerLevel level = src.getLevel();
        String name = StringArgumentType.getString(ctx, "name");
        boolean enabled = BoolArgumentType.getBool(ctx, "enabled");
        CombatRegion old = RegionManager.byName(level, name);
        if (old == null) {
            src.sendFailure(Component.translatable("combattoggle.cmd.region_unknown", name));
            return 0;
        }
        RegionBounds b = old.toBounds();
        CombatRegion updated = new CombatRegion(new RegionBounds(
                b.id(), b.displayName(), b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ(),
                b.policy(), b.priority(), b.allowedGroups(), enabled));
        RegionManager.update(level, updated, src.getTextName());
        src.sendSuccess(Component.translatable("combattoggle.cmd.region_exitlock_updated",
                updated.getId(), enabled), true);
        return 1;
    }

    private static int cmdRename(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        if (!checkAuth(src)) return 0;
        ServerLevel level = src.getLevel();
        String name = StringArgumentType.getString(ctx, "name");
        String displayName = StringArgumentType.getString(ctx, "displayName").trim();
        CombatRegion old = RegionManager.byName(level, name);
        if (old == null) {
            src.sendFailure(Component.translatable("combattoggle.cmd.region_unknown", name));
            return 0;
        }
        RegionBounds b = old.toBounds();
        CombatRegion updated = new CombatRegion(new RegionBounds(
                b.id(), displayName, b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ(),
                b.policy(), b.priority(), b.allowedGroups(), b.exitRestrictedWhileTagged()));
        RegionManager.update(level, updated, src.getTextName());
        src.sendSuccess(Component.translatable("combattoggle.cmd.region_renamed",
                updated.getId(), updated.getDisplayName()), true);
        return 1;
    }

    private static int cmdRegionGroup(CommandContext<CommandSourceStack> ctx, String op) {
        CommandSourceStack src = ctx.getSource();
        if (!checkAuth(src)) return 0;
        ServerLevel level = src.getLevel();
        String name = StringArgumentType.getString(ctx, "name");
        CombatRegion old = RegionManager.byName(level, name);
        if (old == null) {
            src.sendFailure(Component.translatable("combattoggle.cmd.region_unknown", name));
            return 0;
        }
        RegionBounds b = old.toBounds();
        Set<String> groups = new LinkedHashSet<>(b.allowedGroups());
        if ("clear".equals(op)) {
            groups.clear();
        } else {
            String groupId = StringArgumentType.getString(ctx, "groupId").trim();
            if ("add".equals(op)) {
                groups.add(groupId);
            } else {
                groups.remove(groupId);
            }
        }
        CombatRegion updated = new CombatRegion(new RegionBounds(
                b.id(), b.displayName(), b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ(),
                b.policy(), b.priority(), groups, b.exitRestrictedWhileTagged()));
        RegionManager.update(level, updated, src.getTextName());
        src.sendSuccess(Component.translatable("combattoggle.cmd.region_groups_updated",
                updated.getId(), groups.isEmpty() ? "any" : String.join(", ", groups)), true);
        return 1;
    }

    private static int cmdRemove(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        if (!checkAuth(src)) return 0;
        String name = StringArgumentType.getString(ctx, "name");
        if (!RegionManager.remove(src.getLevel(), name, src.getTextName())) {
            src.sendFailure(Component.translatable("combattoggle.cmd.region_unknown", name));
            return 0;
        }
        CombatToggle.LOGGER.info("[audit] actor={} origin=ADMIN change=region '{}' removed from {}",
                src.getTextName(), name, src.getLevel().dimension().location());
        src.sendSuccess(Component.translatable("combattoggle.cmd.region_removed", name), true);
        return 1;
    }

    private static int cmdList(CommandContext<CommandSourceStack> ctx, int page) {
        CommandSourceStack src = ctx.getSource();
        if (!checkAuth(src)) return 0;
        List<CombatRegion> regions = RegionManager.list(src.getLevel());
        int pages = Math.max(1, (regions.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        int shown = Math.min(page, pages);
        src.sendSuccess(Component.translatable("combattoggle.cmd.region_list_header",
                regions.size(), src.getLevel().dimension().location().toString()), false);
        int start = (shown - 1) * PAGE_SIZE;
        for (int i = start; i < Math.min(start + PAGE_SIZE, regions.size()); i++) {
            CombatRegion r = regions.get(i);
            src.sendSuccess(Component.translatable("combattoggle.cmd.region_list_row",
                    r.getId() + (r.getId().equals(r.getDisplayName()) ? "" : " (" + r.getDisplayName() + ")"),
                    r.getRule().name(), r.getPriority()), false);
        }
        return regions.size();
    }

    private static int cmdInfo(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        if (!checkAuth(src)) return 0;
        String name = StringArgumentType.getString(ctx, "name");
        CombatRegion r = RegionManager.byName(src.getLevel(), name);
        if (r == null) {
            src.sendFailure(Component.translatable("combattoggle.cmd.region_unknown", name));
            return 0;
        }
        src.sendSuccess(Component.translatable("combattoggle.cmd.region_info",
                r.getId(), r.getRule().name(), r.getPriority(),
                posText(r.getMin()), posText(r.getMax()), r.volume()), false);
        src.sendSuccess(Component.translatable("combattoggle.cmd.region_info_extra",
                r.getDisplayName(),
                r.getAllowedGroups().isEmpty() ? "any" : String.join(", ", r.getAllowedGroups()),
                r.isExitRestrictedWhileTagged()), false);
        return 1;
    }

    private static int cmdHere(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        if (!checkAuth(src)) return 0;
        BlockPos pos = new BlockPos(src.getPosition());
        CombatRegion r = RegionManager.regionAt(src.getLevel(), pos);
        if (r == null) {
            src.sendSuccess(Component.translatable("combattoggle.cmd.region_here_none"), false);
        } else {
            src.sendSuccess(Component.translatable("combattoggle.cmd.region_here", r.getDisplayName(), r.getRule().name()), false);
        }
        if (src.getEntity() instanceof ServerPlayer player) {
            EffectiveModeResult eff = CombatPolicyService.effectiveMode(player);
            src.sendSuccess(Component.translatable("combattoggle.cmd.region_here_effective",
                    TextHelper.modeName(eff.effectiveCombat()), eff.overrideKind().name()), false);
        }
        return r != null ? 1 : 0;
    }

    private static String posText(BlockPos pos) {
        return pos.getX() + " " + pos.getY() + " " + pos.getZ();
    }
}
