package com.runecraft.combattoggle.server;

import com.runecraft.combattoggle.api.ToggleAccessPolicy;
import com.runecraft.combattoggle.common.ServerRules;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.server.permission.PermissionAPI;
import net.minecraftforge.server.permission.events.PermissionGatherEvent;
import net.minecraftforge.server.permission.nodes.PermissionNode;
import net.minecraftforge.server.permission.nodes.PermissionTypes;

import static com.runecraft.combattoggle.CombatToggle.MODID;

/**
 * Granular Forge {@code PermissionAPI} nodes with configurable vanilla OP-level fallback and
 * unified {@link ToggleAccessPolicy} enforcement across commands, keybind packets, and API calls.
 *
 * <p>Bypass authority ({@link #ADMIN_BYPASS}) is separated from ordinary admin set authority
 * ({@link #ADMIN_SET}) so delegated moderators cannot bypass tags/cooldowns unless granted.
 */
@Mod.EventBusSubscriber(modid = MODID)
public final class Permissions {

    private Permissions() {}

    // --- player nodes
    public static final PermissionNode<Boolean> TOGGLE = bool("toggle", (p, id, ctx) -> {
        ToggleAccessPolicy policy = ServerRules.get().toggleAccessPolicy;
        if (policy == ToggleAccessPolicy.SELF_SERVICE) return true;
        if (policy == ToggleAccessPolicy.PERMISSION_GATED) {
            return p != null && p.hasPermissions(adminLevel());
        }
        return false; // ADMIN_ONLY
    });
    public static final PermissionNode<Boolean> SELF_SET = bool("self.set", (p, id, ctx) ->
            p != null && PermissionAPI.getPermission(p, TOGGLE));
    public static final PermissionNode<Boolean> STATUS = bool("status", (p, id, ctx) -> true);
    public static final PermissionNode<Boolean> CLIENT = bool("client", (p, id, ctx) -> true);
    public static final PermissionNode<Boolean> HELP = bool("help", (p, id, ctx) -> true);

    // --- granular admin nodes (OP level fallback from ServerRules.adminPermissionLevel)
    public static final PermissionNode<Boolean> ADMIN_GET = admin("admin.get");
    public static final PermissionNode<Boolean> ADMIN_SET = admin("admin.set");
    public static final PermissionNode<Boolean> ADMIN_BYPASS = admin("admin.bypass");
    public static final PermissionNode<Boolean> ADMIN_TAG = admin("admin.tag");
    public static final PermissionNode<Boolean> ADMIN_UNTAG = admin("admin.untag");
    public static final PermissionNode<Boolean> ADMIN_RESET_COOLDOWN = admin("admin.resetcooldown");
    public static final PermissionNode<Boolean> ADMIN_RESYNC = admin("admin.resync");
    public static final PermissionNode<Boolean> ADMIN_RELOAD = admin("admin.reload");
    public static final PermissionNode<Boolean> ADMIN_LIST = admin("admin.list");
    public static final PermissionNode<Boolean> ADMIN_REGION = admin("admin.region");
    public static final PermissionNode<Boolean> ADMIN_GROUP = admin("admin.group");
    public static final PermissionNode<Boolean> ADMIN_OFFLINE = admin("admin.offline");
    public static final PermissionNode<Boolean> ADMIN_DEBUG = admin("admin.debug");

    public static int adminLevel() {
        return ServerRules.get().adminPermissionLevel;
    }

    private static PermissionNode<Boolean> bool(String name, PermissionNode.PermissionResolver<Boolean> resolver) {
        return new PermissionNode<>(MODID, name, PermissionTypes.BOOLEAN, resolver);
    }

    private static PermissionNode<Boolean> admin(String name) {
        return bool(name, (player, uuid, context) -> player != null && player.hasPermissions(adminLevel()));
    }

    @SubscribeEvent
    public static void onGatherNodes(PermissionGatherEvent.Nodes event) {
        event.addNodes(
                TOGGLE, SELF_SET, STATUS, CLIENT, HELP,
                ADMIN_GET, ADMIN_SET, ADMIN_BYPASS, ADMIN_TAG, ADMIN_UNTAG,
                ADMIN_RESET_COOLDOWN, ADMIN_RESYNC, ADMIN_RELOAD, ADMIN_LIST,
                ADMIN_REGION, ADMIN_GROUP, ADMIN_OFFLINE, ADMIN_DEBUG);
    }

    public static boolean check(CommandSourceStack source, PermissionNode<Boolean> node, int fallbackLevel) {
        if (source.getEntity() instanceof ServerPlayer player) {
            return PermissionAPI.getPermission(player, node);
        }
        return source.hasPermission(fallbackLevel);
    }

    public static boolean checkPlayer(CommandSourceStack source, PermissionNode<Boolean> node) {
        return check(source, node, 0);
    }

    public static boolean checkAdmin(CommandSourceStack source, PermissionNode<Boolean> node) {
        return check(source, node, adminLevel());
    }

    public static boolean hasBypass(CommandSourceStack source) {
        return checkAdmin(source, ADMIN_BYPASS);
    }

    public static boolean hasBypass(ServerPlayer player) {
        return player != null && PermissionAPI.getPermission(player, ADMIN_BYPASS);
    }

    /** Authoritative check for player self-toggle across commands, keybind, and self API. */
    public static boolean canSelfToggle(ServerPlayer player) {
        if (player == null) return false;
        ToggleAccessPolicy policy = ServerRules.get().toggleAccessPolicy;
        if (policy == ToggleAccessPolicy.ADMIN_ONLY) {
            return false;
        }
        return PermissionAPI.getPermission(player, TOGGLE);
    }

    /** Authoritative check for explicit self set ({@code /combat}, {@code /peace}, {@code /combattoggle combat|peace}). */
    public static boolean canSelfSet(ServerPlayer player) {
        if (player == null) return false;
        ToggleAccessPolicy policy = ServerRules.get().toggleAccessPolicy;
        if (policy == ToggleAccessPolicy.ADMIN_ONLY) {
            return false;
        }
        return PermissionAPI.getPermission(player, TOGGLE) && PermissionAPI.getPermission(player, SELF_SET);
    }

    public static boolean canSelfToggle(CommandSourceStack source) {
        if (source.getEntity() instanceof ServerPlayer player) {
            return canSelfToggle(player);
        }
        return false; // player-only command
    }

    public static boolean canSelfSet(CommandSourceStack source) {
        if (source.getEntity() instanceof ServerPlayer player) {
            return canSelfSet(player);
        }
        return false;
    }

    public static boolean hasAnyAdminPermission(CommandSourceStack source) {
        return checkAdmin(source, ADMIN_GET)
                || checkAdmin(source, ADMIN_SET)
                || checkAdmin(source, ADMIN_TAG)
                || checkAdmin(source, ADMIN_UNTAG)
                || checkAdmin(source, ADMIN_RESET_COOLDOWN)
                || checkAdmin(source, ADMIN_LIST)
                || checkAdmin(source, ADMIN_RESYNC)
                || checkAdmin(source, ADMIN_RELOAD)
                || checkAdmin(source, ADMIN_REGION)
                || checkAdmin(source, ADMIN_GROUP)
                || checkAdmin(source, ADMIN_OFFLINE)
                || checkAdmin(source, ADMIN_DEBUG);
    }
}
