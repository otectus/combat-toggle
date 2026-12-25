package com.runecraft.combattoggle.events;

import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.runecraft.combattoggle.CombatToggle;
import com.runecraft.combattoggle.api.RegionPolicy;
import com.runecraft.combattoggle.config.CTConfig;
import com.runecraft.combattoggle.policy.EffectiveModeResult;
import com.runecraft.combattoggle.policy.RegionBounds;
import com.runecraft.combattoggle.server.CombatPolicyService;
import com.runecraft.combattoggle.server.Permissions;
import com.runecraft.combattoggle.server.RegionTracker;
import com.runecraft.combattoggle.server.region.RegionManager;
import com.runecraft.combattoggle.util.TextUtil;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * {@code /combattoggle region ...} command tree for vanilla-client server administration.
 */
final class RegionCommands {

    private static final int PAGE_SIZE = 8;

    private static final SuggestionProvider<CommandSourceStack> REGION_ID_SUGGESTIONS = (ctx, builder) -> {
        List<RegionBounds> regions = RegionManager.list(ctx.getSource().getLevel());
        return SharedSuggestionProvider.suggest(regions.stream().map(RegionBounds::id), builder);
    };

    private RegionCommands() {}

    static LiteralArgumentBuilder<CommandSourceStack> branch() {
        return Commands.literal("region")
                .requires(s -> Permissions.checkAdmin(s, Permissions.ADMIN_REGION))
                .then(Commands.literal("pos1")
                        .executes(ctx -> setCorner(ctx, true, BlockPos.containing(ctx.getSource().getPosition())))
                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .executes(ctx -> setCorner(ctx, true, BlockPosArgument.getBlockPos(ctx, "pos")))))
                .then(Commands.literal("pos2")
                        .executes(ctx -> setCorner(ctx, false, BlockPos.containing(ctx.getSource().getPosition())))
                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .executes(ctx -> setCorner(ctx, false, BlockPosArgument.getBlockPos(ctx, "pos")))))
                .then(Commands.literal("create")
                        .then(Commands.argument("id", StringArgumentType.word())
                                .then(policyBranchCreate("peace", RegionPolicy.FORCE_PEACE))
                                .then(policyBranchCreate("combat", RegionPolicy.FORCE_COMBAT))
                                .then(policyBranchCreate("optional", RegionPolicy.OPTIONAL_CONSENT))
                                .then(policyBranchCreate("normal", RegionPolicy.NORMAL))))
                .then(Commands.literal("add")
                        .then(Commands.argument("id", StringArgumentType.word())
                                .then(Commands.argument("from", BlockPosArgument.blockPos())
                                        .then(Commands.argument("to", BlockPosArgument.blockPos())
                                                .then(policyBranchAdd("peace", RegionPolicy.FORCE_PEACE))
                                                .then(policyBranchAdd("combat", RegionPolicy.FORCE_COMBAT))
                                                .then(policyBranchAdd("optional", RegionPolicy.OPTIONAL_CONSENT))
                                                .then(policyBranchAdd("normal", RegionPolicy.NORMAL))))))
                .then(Commands.literal("remove")
                        .then(Commands.argument("id", StringArgumentType.word())
                                .suggests(REGION_ID_SUGGESTIONS)
                                .executes(RegionCommands::remove)))
                .then(Commands.literal("list")
                        .executes(ctx -> list(ctx, 1))
                        .then(Commands.argument("page", IntegerArgumentType.integer(1))
                                .executes(ctx -> list(ctx, IntegerArgumentType.getInteger(ctx, "page")))))
                .then(Commands.literal("info")
                        .then(Commands.argument("id", StringArgumentType.word())
                                .suggests(REGION_ID_SUGGESTIONS)
                                .executes(RegionCommands::info)))
                .then(Commands.literal("here")
                        .executes(RegionCommands::here))
                .then(Commands.literal("rename")
                        .then(Commands.argument("id", StringArgumentType.word())
                                .suggests(REGION_ID_SUGGESTIONS)
                                .then(Commands.argument("displayName", StringArgumentType.greedyString())
                                        .executes(RegionCommands::rename))))
                .then(Commands.literal("edit")
                        .then(Commands.argument("id", StringArgumentType.word())
                                .suggests(REGION_ID_SUGGESTIONS)
                                .then(Commands.literal("policy")
                                        .then(Commands.literal("peace").executes(ctx -> editPolicy(ctx, RegionPolicy.FORCE_PEACE)))
                                        .then(Commands.literal("combat").executes(ctx -> editPolicy(ctx, RegionPolicy.FORCE_COMBAT)))
                                        .then(Commands.literal("optional").executes(ctx -> editPolicy(ctx, RegionPolicy.OPTIONAL_CONSENT)))
                                        .then(Commands.literal("normal").executes(ctx -> editPolicy(ctx, RegionPolicy.NORMAL))))
                                .then(Commands.literal("priority")
                                        .then(Commands.argument("priority",
                                                        IntegerArgumentType.integer(RegionBounds.MIN_PRIORITY, RegionBounds.MAX_PRIORITY))
                                                .executes(RegionCommands::editPriority)))
                                .then(Commands.literal("bounds")
                                        .then(Commands.argument("from", BlockPosArgument.blockPos())
                                                .then(Commands.argument("to", BlockPosArgument.blockPos())
                                                        .executes(RegionCommands::editBounds))))
                                .then(Commands.literal("exitguard")
                                        .then(Commands.argument("enabled", BoolArgumentType.bool())
                                                .executes(RegionCommands::editExitGuard)))))
                .then(Commands.literal("group")
                        .then(Commands.argument("id", StringArgumentType.word())
                                .suggests(REGION_ID_SUGGESTIONS)
                                .then(Commands.literal("add")
                                        .then(Commands.argument("groupId", StringArgumentType.word())
                                                .executes(ctx -> editGroup(ctx, true))))
                                .then(Commands.literal("remove")
                                        .then(Commands.argument("groupId", StringArgumentType.word())
                                                .executes(ctx -> editGroup(ctx, false))))
                                .then(Commands.literal("clear")
                                        .executes(RegionCommands::clearGroups))));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> policyBranchCreate(String literal, RegionPolicy policy) {
        return Commands.literal(literal)
                .executes(ctx -> createFromSelection(ctx, policy, 0))
                .then(Commands.argument("priority", IntegerArgumentType.integer(RegionBounds.MIN_PRIORITY, RegionBounds.MAX_PRIORITY))
                        .executes(ctx -> createFromSelection(ctx, policy, IntegerArgumentType.getInteger(ctx, "priority"))));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> policyBranchAdd(String literal, RegionPolicy policy) {
        return Commands.literal(literal)
                .executes(ctx -> add(ctx, policy, 0))
                .then(Commands.argument("priority", IntegerArgumentType.integer(RegionBounds.MIN_PRIORITY, RegionBounds.MAX_PRIORITY))
                        .executes(ctx -> add(ctx, policy, IntegerArgumentType.getInteger(ctx, "priority"))));
    }

    private static boolean checkAuth(CommandSourceStack src) {
        if (!Permissions.checkAdmin(src, Permissions.ADMIN_REGION)) {
            src.sendFailure(Component.translatable("combattoggle.cmd.no_permission"));
            return false;
        }
        return true;
    }

    private static int setCorner(CommandContext<CommandSourceStack> ctx, boolean first, BlockPos pos) {
        CommandSourceStack src = ctx.getSource();
        if (!checkAuth(src)) return 0;
        if (!(src.getEntity() instanceof ServerPlayer player)) {
            src.sendFailure(Component.translatable("combattoggle.cmd.player_only"));
            return 0;
        }
        ServerLevel level = player.serverLevel();
        RegionManager.CornerSelection sel = first
                ? RegionManager.setPos1(player.getUUID(), level, pos)
                : RegionManager.setPos2(player.getUUID(), level, pos);

        src.sendSuccess(() -> Component.translatable(
                first ? "combattoggle.cmd.region_pos1_set" : "combattoggle.cmd.region_pos2_set",
                posText(pos), level.dimension().location().toString()), false);

        if (sel.pos1 != null && sel.pos2 != null) {
            RegionBounds preview = new RegionBounds("preview", "preview",
                    sel.pos1.getX(), sel.pos1.getY(), sel.pos1.getZ(),
                    sel.pos2.getX(), sel.pos2.getY(), sel.pos2.getZ(),
                    RegionPolicy.NORMAL, 0, Set.of(), false);
            src.sendSuccess(() -> Component.translatable("combattoggle.cmd.region_selection_ready",
                    posText(new BlockPos(preview.minX(), preview.minY(), preview.minZ())),
                    posText(new BlockPos(preview.maxX(), preview.maxY(), preview.maxZ())),
                    preview.volume()), false);
        }
        return 1;
    }

    private static int createFromSelection(CommandContext<CommandSourceStack> ctx, RegionPolicy policy, int priority) {
        CommandSourceStack src = ctx.getSource();
        if (!checkAuth(src)) return 0;
        if (!(src.getEntity() instanceof ServerPlayer player)) {
            src.sendFailure(Component.translatable("combattoggle.cmd.player_only"));
            return 0;
        }
        RegionManager.CornerSelection sel = RegionManager.getSelection(player.getUUID());
        if (sel == null || sel.pos1 == null || sel.pos2 == null
                || !player.serverLevel().dimension().equals(sel.dimension)) {
            src.sendFailure(Component.translatable("combattoggle.cmd.region_selection_incomplete"));
            return 0;
        }
        return createRegion(src, player.serverLevel(), StringArgumentType.getString(ctx, "id"),
                sel.pos1, sel.pos2, policy, priority);
    }

    private static int add(CommandContext<CommandSourceStack> ctx, RegionPolicy policy, int priority)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        CommandSourceStack src = ctx.getSource();
        if (!checkAuth(src)) return 0;
        String rawId = StringArgumentType.getString(ctx, "id");
        BlockPos from = BlockPosArgument.getBlockPos(ctx, "from");
        BlockPos to = BlockPosArgument.getBlockPos(ctx, "to");
        return createRegion(src, src.getLevel(), rawId, from, to, policy, priority);
    }

    private static int createRegion(CommandSourceStack src, ServerLevel level, String rawId,
                                    BlockPos from, BlockPos to, RegionPolicy policy, int priority) {
        String id = RegionBounds.normalizeId(rawId);
        if (id == null) {
            src.sendFailure(Component.translatable("combattoggle.cmd.region_invalid_id", rawId));
            return 0;
        }
        RegionBounds region = new RegionBounds(id, rawId,
                from.getX(), from.getY(), from.getZ(),
                to.getX(), to.getY(), to.getZ(),
                policy, priority, Set.of(), false);
        if (!RegionManager.add(level, region)) {
            src.sendFailure(Component.translatable("combattoggle.cmd.region_exists", id));
            return 0;
        }

        if (CTConfig.server().auditLog()) {
            CombatToggle.LOGGER.info("[audit] actor={} origin=ADMIN change=region_add id={} policy={} priority={} dim={}",
                    src.getTextName(), id, policy, priority, level.dimension().location());
        }

        RegionTracker.reevaluateDimension(level);
        src.sendSuccess(() -> Component.translatable("combattoggle.cmd.region_added",
                id, policy.name(), region.volume()), true);

        List<RegionBounds> ambiguous = RegionManager.findAmbiguousOverlaps(level, region);
        if (!ambiguous.isEmpty()) {
            String names = String.join(", ", ambiguous.stream().map(RegionBounds::id).toList());
            src.sendSuccess(() -> Component.translatable("combattoggle.cmd.region_overlap_warn",
                    id, names, priority), false);
        }
        return 1;
    }

    private static int remove(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        if (!checkAuth(src)) return 0;
        String id = StringArgumentType.getString(ctx, "id");
        ServerLevel level = src.getLevel();
        if (!RegionManager.remove(level, id)) {
            src.sendFailure(Component.translatable("combattoggle.cmd.region_unknown", id));
            return 0;
        }
        if (CTConfig.server().auditLog()) {
            CombatToggle.LOGGER.info("[audit] actor={} origin=ADMIN change=region_remove id={} dim={}",
                    src.getTextName(), id, level.dimension().location());
        }
        RegionTracker.reevaluateDimension(level);
        src.sendSuccess(() -> Component.translatable("combattoggle.cmd.region_removed", id), true);
        return 1;
    }

    private static int list(CommandContext<CommandSourceStack> ctx, int page) {
        CommandSourceStack src = ctx.getSource();
        if (!checkAuth(src)) return 0;
        ServerLevel level = src.getLevel();
        List<RegionBounds> regions = RegionManager.list(level);
        int pages = Math.max(1, (regions.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        int shown = Math.min(page, pages);

        src.sendSuccess(() -> Component.translatable("combattoggle.cmd.region_list_header",
                regions.size(), level.dimension().location().toString(), shown, pages), false);

        int start = (shown - 1) * PAGE_SIZE;
        for (int i = start; i < Math.min(start + PAGE_SIZE, regions.size()); i++) {
            RegionBounds r = regions.get(i);
            src.sendSuccess(() -> Component.translatable("combattoggle.cmd.region_list_row",
                    r.id(), r.displayName(), r.policy().name(), r.priority()), false);
        }
        return regions.size();
    }

    private static int info(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        if (!checkAuth(src)) return 0;
        ServerLevel level = src.getLevel();
        String id = StringArgumentType.getString(ctx, "id");
        RegionBounds r = RegionManager.byId(level, id);
        if (r == null) {
            src.sendFailure(Component.translatable("combattoggle.cmd.region_unknown", id));
            return 0;
        }
        src.sendSuccess(() -> Component.translatable("combattoggle.cmd.region_info",
                r.id(), r.displayName(), r.policy().name(), r.priority(),
                posText(new BlockPos(r.minX(), r.minY(), r.minZ())),
                posText(new BlockPos(r.maxX(), r.maxY(), r.maxZ())),
                r.volume()), false);
        String groupsText = r.allowedGroups().isEmpty() ? "all" : String.join(", ", r.allowedGroups());
        src.sendSuccess(() -> Component.translatable("combattoggle.cmd.region_info_extra",
                groupsText, r.exitRestrictedWhileTagged()), false);
        List<RegionBounds> overlaps = RegionManager.findOverlaps(level, r);
        if (!overlaps.isEmpty()) {
            String names = String.join(", ", overlaps.stream().map(o -> o.id() + "(p=" + o.priority() + ")").toList());
            src.sendSuccess(() -> Component.translatable("combattoggle.cmd.region_info_overlaps", names), false);
        }
        return 1;
    }

    private static int here(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        if (!checkAuth(src)) return 0;
        ServerLevel level = src.getLevel();
        double x = src.getPosition().x;
        double y = src.getPosition().y;
        double z = src.getPosition().z;

        List<RegionBounds> all = RegionManager.allAt(level, x, y, z);
        boolean spawnSafe = RegionManager.isInSpawnSafe(level, x, z);

        if (all.isEmpty()) {
            src.sendSuccess(() -> Component.translatable(spawnSafe
                    ? "combattoggle.cmd.region_here_spawn_safe"
                    : "combattoggle.cmd.region_here_none"), false);
        } else {
            RegionBounds winner = all.get(0);
            src.sendSuccess(() -> Component.translatable("combattoggle.cmd.region_here",
                    winner.id(), winner.displayName(), winner.policy().name(), winner.priority()), false);
            if (all.size() > 1) {
                String others = String.join(", ", all.subList(1, all.size()).stream()
                        .map(r -> r.id() + "(" + r.policy().name() + ",p=" + r.priority() + ")").toList());
                src.sendSuccess(() -> Component.translatable("combattoggle.cmd.region_info_overlaps", others), false);
            }
        }

        if (src.getEntity() instanceof ServerPlayer player) {
            EffectiveModeResult eff = CombatPolicyService.effectiveModeFor(player);
            src.sendSuccess(() -> Component.translatable("combattoggle.cmd.region_here_preview",
                    TextUtil.modeName(eff.effectiveCombat()),
                    TextUtil.modeName(eff.preferredCombat()),
                    eff.overrideKind().name()), false);
        }
        return all.isEmpty() ? 0 : 1;
    }

    private static int rename(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        if (!checkAuth(src)) return 0;
        ServerLevel level = src.getLevel();
        String id = StringArgumentType.getString(ctx, "id");
        String displayName = StringArgumentType.getString(ctx, "displayName");
        RegionBounds r = RegionManager.byId(level, id);
        if (r == null) {
            src.sendFailure(Component.translatable("combattoggle.cmd.region_unknown", id));
            return 0;
        }
        RegionBounds updated = new RegionBounds(r.id(), displayName,
                r.minX(), r.minY(), r.minZ(), r.maxX(), r.maxY(), r.maxZ(),
                r.policy(), r.priority(), r.allowedGroups(), r.exitRestrictedWhileTagged());
        RegionManager.update(level, updated);
        RegionTracker.reevaluateDimension(level);
        src.sendSuccess(() -> Component.translatable("combattoggle.cmd.region_updated",
                updated.id(), "name=" + updated.displayName()), true);
        return 1;
    }

    private static int editPolicy(CommandContext<CommandSourceStack> ctx, RegionPolicy policy) {
        CommandSourceStack src = ctx.getSource();
        if (!checkAuth(src)) return 0;
        ServerLevel level = src.getLevel();
        String id = StringArgumentType.getString(ctx, "id");
        RegionBounds r = RegionManager.byId(level, id);
        if (r == null) {
            src.sendFailure(Component.translatable("combattoggle.cmd.region_unknown", id));
            return 0;
        }
        RegionBounds updated = new RegionBounds(r.id(), r.displayName(),
                r.minX(), r.minY(), r.minZ(), r.maxX(), r.maxY(), r.maxZ(),
                policy, r.priority(), r.allowedGroups(), r.exitRestrictedWhileTagged());
        RegionManager.update(level, updated);
        RegionTracker.reevaluateDimension(level);
        src.sendSuccess(() -> Component.translatable("combattoggle.cmd.region_updated",
                updated.id(), "policy=" + policy.name()), true);
        return 1;
    }

    private static int editPriority(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        if (!checkAuth(src)) return 0;
        ServerLevel level = src.getLevel();
        String id = StringArgumentType.getString(ctx, "id");
        int priority = IntegerArgumentType.getInteger(ctx, "priority");
        RegionBounds r = RegionManager.byId(level, id);
        if (r == null) {
            src.sendFailure(Component.translatable("combattoggle.cmd.region_unknown", id));
            return 0;
        }
        RegionBounds updated = new RegionBounds(r.id(), r.displayName(),
                r.minX(), r.minY(), r.minZ(), r.maxX(), r.maxY(), r.maxZ(),
                r.policy(), priority, r.allowedGroups(), r.exitRestrictedWhileTagged());
        RegionManager.update(level, updated);
        RegionTracker.reevaluateDimension(level);
        src.sendSuccess(() -> Component.translatable("combattoggle.cmd.region_updated",
                updated.id(), "priority=" + priority), true);
        return 1;
    }

    private static int editBounds(CommandContext<CommandSourceStack> ctx)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        CommandSourceStack src = ctx.getSource();
        if (!checkAuth(src)) return 0;
        ServerLevel level = src.getLevel();
        String id = StringArgumentType.getString(ctx, "id");
        BlockPos from = BlockPosArgument.getBlockPos(ctx, "from");
        BlockPos to = BlockPosArgument.getBlockPos(ctx, "to");
        RegionBounds r = RegionManager.byId(level, id);
        if (r == null) {
            src.sendFailure(Component.translatable("combattoggle.cmd.region_unknown", id));
            return 0;
        }
        RegionBounds updated = new RegionBounds(r.id(), r.displayName(),
                from.getX(), from.getY(), from.getZ(), to.getX(), to.getY(), to.getZ(),
                r.policy(), r.priority(), r.allowedGroups(), r.exitRestrictedWhileTagged());
        RegionManager.update(level, updated);
        RegionTracker.reevaluateDimension(level);
        src.sendSuccess(() -> Component.translatable("combattoggle.cmd.region_updated",
                updated.id(), "volume=" + updated.volume()), true);
        return 1;
    }

    private static int editExitGuard(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        if (!checkAuth(src)) return 0;
        ServerLevel level = src.getLevel();
        String id = StringArgumentType.getString(ctx, "id");
        boolean enabled = BoolArgumentType.getBool(ctx, "enabled");
        RegionBounds r = RegionManager.byId(level, id);
        if (r == null) {
            src.sendFailure(Component.translatable("combattoggle.cmd.region_unknown", id));
            return 0;
        }
        RegionBounds updated = new RegionBounds(r.id(), r.displayName(),
                r.minX(), r.minY(), r.minZ(), r.maxX(), r.maxY(), r.maxZ(),
                r.policy(), r.priority(), r.allowedGroups(), enabled);
        RegionManager.update(level, updated);
        RegionTracker.reevaluateDimension(level);
        src.sendSuccess(() -> Component.translatable("combattoggle.cmd.region_updated",
                updated.id(), "exitguard=" + enabled), true);
        return 1;
    }

    private static int editGroup(CommandContext<CommandSourceStack> ctx, boolean add) {
        CommandSourceStack src = ctx.getSource();
        if (!checkAuth(src)) return 0;
        ServerLevel level = src.getLevel();
        String id = StringArgumentType.getString(ctx, "id");
        String groupId = StringArgumentType.getString(ctx, "groupId").trim();
        RegionBounds r = RegionManager.byId(level, id);
        if (r == null) {
            src.sendFailure(Component.translatable("combattoggle.cmd.region_unknown", id));
            return 0;
        }
        Set<String> groups = new LinkedHashSet<>(r.allowedGroups());
        if (add) groups.add(groupId);
        else groups.remove(groupId);

        RegionBounds updated = new RegionBounds(r.id(), r.displayName(),
                r.minX(), r.minY(), r.minZ(), r.maxX(), r.maxY(), r.maxZ(),
                r.policy(), r.priority(), groups, r.exitRestrictedWhileTagged());
        RegionManager.update(level, updated);
        RegionTracker.reevaluateDimension(level);
        src.sendSuccess(() -> Component.translatable("combattoggle.cmd.region_updated",
                updated.id(), "groups=" + (groups.isEmpty() ? "all" : String.join(",", groups))), true);
        return 1;
    }

    private static int clearGroups(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        if (!checkAuth(src)) return 0;
        ServerLevel level = src.getLevel();
        String id = StringArgumentType.getString(ctx, "id");
        RegionBounds r = RegionManager.byId(level, id);
        if (r == null) {
            src.sendFailure(Component.translatable("combattoggle.cmd.region_unknown", id));
            return 0;
        }
        RegionBounds updated = new RegionBounds(r.id(), r.displayName(),
                r.minX(), r.minY(), r.minZ(), r.maxX(), r.maxY(), r.maxZ(),
                r.policy(), r.priority(), Set.of(), r.exitRestrictedWhileTagged());
        RegionManager.update(level, updated);
        RegionTracker.reevaluateDimension(level);
        src.sendSuccess(() -> Component.translatable("combattoggle.cmd.region_updated",
                updated.id(), "groups=all"), true);
        return 1;
    }

    private static String posText(BlockPos pos) {
        return pos.getX() + " " + pos.getY() + " " + pos.getZ();
    }
}
