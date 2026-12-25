package com.runecraft.combattoggle.server;

import com.runecraft.combattoggle.api.ToggleAccessPolicy;
import com.runecraft.combattoggle.config.CTConfig;
import com.runecraft.combattoggle.policy.TogglePolicy;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.server.permission.PermissionAPI;
import net.neoforged.neoforge.server.permission.events.PermissionGatherEvent;
import net.neoforged.neoforge.server.permission.nodes.PermissionNode;
import net.neoforged.neoforge.server.permission.nodes.PermissionTypes;

import static com.runecraft.combattoggle.CombatToggle.MODID;

/**
 * Granular Forge {@link PermissionAPI} nodes with configurable vanilla OP-level fallback.
 *
 * <p>Works out-of-the-box with zero permission mod installed, and integrates natively with
 * LuckPerms / FTB Ranks. Non-OP staff granted a specific permission (such as {@code admin.set})
 * never receive unrelated authority (such as {@code admin.bypass} or {@code admin.region}).
 */
@EventBusSubscriber(modid = MODID)
public final class Permissions {

    private Permissions() {}

    // --- player nodes
    public static final PermissionNode<Boolean> TOGGLE = bool("toggle", (player, uuid, ctx) -> {
        ToggleAccessPolicy policy = CTConfig.server().policy().toggleAccessPolicy();
        return switch (policy) {
            case SELF_SERVICE -> true;
            case PERMISSION_GATED -> player != null && player.hasPermissions(CTConfig.server().adminPermissionLevel());
            case ADMIN_ONLY -> false;
        };
    });

    public static final PermissionNode<Boolean> SELF_SET = bool("self_set", (player, uuid, ctx) -> {
        ToggleAccessPolicy policy = CTConfig.server().policy().toggleAccessPolicy();
        return switch (policy) {
            case SELF_SERVICE -> true;
            case PERMISSION_GATED -> player != null && player.hasPermissions(CTConfig.server().adminPermissionLevel());
            case ADMIN_ONLY -> false;
        };
    });

    public static final PermissionNode<Boolean> STATUS = bool("status", (p, id, ctx) -> true);
    public static final PermissionNode<Boolean> HELP = bool("help", (p, id, ctx) -> true);
    public static final PermissionNode<Boolean> CLIENT = bool("client", (p, id, ctx) -> true);

    // --- admin nodes (each independently grantable; separate bypass authority)
    public static final PermissionNode<Boolean> ADMIN_GET = admin("admin.get");
    public static final PermissionNode<Boolean> ADMIN_SET = admin("admin.set");
    public static final PermissionNode<Boolean> ADMIN_BYPASS = admin("admin.bypass");
    public static final PermissionNode<Boolean> ADMIN_TAG = admin("admin.tag");
    public static final PermissionNode<Boolean> ADMIN_UNTAG = admin("admin.untag");
    public static final PermissionNode<Boolean> ADMIN_RESET_COOLDOWN = admin("admin.resetcooldown");
    public static final PermissionNode<Boolean> ADMIN_LIST = admin("admin.list");
    public static final PermissionNode<Boolean> ADMIN_RESYNC = admin("admin.resync");
    public static final PermissionNode<Boolean> ADMIN_RELOAD = admin("admin.reload");
    public static final PermissionNode<Boolean> ADMIN_DEBUG = admin("admin.debug");
    public static final PermissionNode<Boolean> ADMIN_REGION = admin("admin.region");
    public static final PermissionNode<Boolean> ADMIN_GROUP = admin("admin.group");
    public static final PermissionNode<Boolean> ADMIN_OFFLINE = admin("admin.offline");

    private static PermissionNode<Boolean> bool(String name, PermissionNode.PermissionResolver<Boolean> resolver) {
        return new PermissionNode<>(MODID, name, PermissionTypes.BOOLEAN, resolver);
    }

    private static PermissionNode<Boolean> admin(String name) {
        return bool(name, (player, uuid, context) ->
                player != null && player.hasPermissions(CTConfig.server().adminPermissionLevel()));
    }

    @SubscribeEvent
    public static void onGatherNodes(PermissionGatherEvent.Nodes event) {
        event.addNodes(
                TOGGLE, SELF_SET, STATUS, HELP, CLIENT,
                ADMIN_GET, ADMIN_SET, ADMIN_BYPASS, ADMIN_TAG, ADMIN_UNTAG,
                ADMIN_RESET_COOLDOWN, ADMIN_LIST, ADMIN_RESYNC, ADMIN_RELOAD,
                ADMIN_DEBUG, ADMIN_REGION, ADMIN_GROUP, ADMIN_OFFLINE);
    }

    /** Authoritative check for whether {@code player} may self-toggle right now. */
    public static boolean canSelfToggle(ServerPlayer player) {
        if (player == null) return false;
        ToggleAccessPolicy policy = CTConfig.server().policy().toggleAccessPolicy();
        if (policy == ToggleAccessPolicy.ADMIN_ONLY) return false;
        boolean node = safeGetPermission(player, TOGGLE,
                policy == ToggleAccessPolicy.SELF_SERVICE
                        || player.hasPermissions(CTConfig.server().adminPermissionLevel()));
        return TogglePolicy.isSelfToggleAllowed(policy, node);
    }

    /** Authoritative check for whether {@code player} may run explicit self set (/combat, /peace). */
    public static boolean canSelfSet(ServerPlayer player) {
        if (player == null) return false;
        ToggleAccessPolicy policy = CTConfig.server().policy().toggleAccessPolicy();
        if (policy == ToggleAccessPolicy.ADMIN_ONLY) return false;
        boolean fallback = policy == ToggleAccessPolicy.SELF_SERVICE
                || player.hasPermissions(CTConfig.server().adminPermissionLevel());
        boolean node = safeGetPermission(player, SELF_SET, fallback)
                && safeGetPermission(player, TOGGLE, fallback);
        return TogglePolicy.isSelfToggleAllowed(policy, node);
    }

    public static boolean checkPlayer(CommandSourceStack source, PermissionNode<Boolean> node) {
        if (source.getEntity() instanceof ServerPlayer player) {
            if (node == TOGGLE) return canSelfToggle(player);
            if (node == SELF_SET) return canSelfSet(player);
            return safeGetPermission(player, node, true);
        }
        return source.hasPermission(0);
    }

    public static boolean checkAdmin(CommandSourceStack source, PermissionNode<Boolean> node) {
        int level = CTConfig.server().adminPermissionLevel();
        if (source.getEntity() instanceof ServerPlayer player) {
            return safeGetPermission(player, node, player.hasPermissions(level));
        }
        return source.hasPermission(level);
    }

    /** True if {@code source} holds at least one administrative Combat Toggle permission. */
    public static boolean hasAnyAdminPermission(CommandSourceStack source) {
        return checkAdmin(source, ADMIN_GET)
                || checkAdmin(source, ADMIN_SET)
                || checkAdmin(source, ADMIN_TAG)
                || checkAdmin(source, ADMIN_UNTAG)
                || checkAdmin(source, ADMIN_RESET_COOLDOWN)
                || checkAdmin(source, ADMIN_LIST)
                || checkAdmin(source, ADMIN_RESYNC)
                || checkAdmin(source, ADMIN_RELOAD)
                || checkAdmin(source, ADMIN_DEBUG)
                || checkAdmin(source, ADMIN_REGION)
                || checkAdmin(source, ADMIN_GROUP)
                || checkAdmin(source, ADMIN_OFFLINE);
    }

    private static boolean safeGetPermission(ServerPlayer player, PermissionNode<Boolean> node, boolean fallback) {
        try {
            return Boolean.TRUE.equals(PermissionAPI.getPermission(player, node));
        } catch (Throwable t) {
            // Uninitialized PermissionAPI in isolated test harnesses falls back cleanly.
            return fallback;
        }
    }
}
