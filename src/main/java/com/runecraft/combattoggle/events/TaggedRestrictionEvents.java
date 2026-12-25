package com.runecraft.combattoggle.events;

import com.mojang.brigadier.context.CommandContextBuilder;
import com.mojang.brigadier.context.ParsedCommandNode;
import com.runecraft.combattoggle.config.CTConfig;
import com.runecraft.combattoggle.config.ServerSettings;
import com.runecraft.combattoggle.data.CombatToggleData;
import com.runecraft.combattoggle.server.Permissions;
import com.runecraft.combattoggle.server.ServerFeedback;
import com.runecraft.combattoggle.util.GameClock;
import com.runecraft.combattoggle.util.TextUtil;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraftforge.event.CommandEvent;
import net.minecraftforge.event.entity.EntityTeleportEvent;
import net.minecraftforge.event.entity.EntityTravelToDimensionEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import static com.runecraft.combattoggle.CombatToggle.MODID;

/**
 * Configurable escape-vector restrictions applied only while combat-tagged.
 *
 * <p>Exempts players with {@code combattoggle.admin.bypass} permission and early-outs immediately
 * when a feature is disabled or the player is untagged.
 */
@Mod.EventBusSubscriber(modid = MODID)
public final class TaggedRestrictionEvents {

    private static final long DENIAL_THROTTLE_TICKS = 60L;
    private static final Map<UUID, Long> LAST_DENIAL_TICK = new HashMap<>();

    private TaggedRestrictionEvents() {}

    public static void clearPlayer(UUID playerId) {
        LAST_DENIAL_TICK.remove(playerId);
    }

    public static void clearAll() {
        LAST_DENIAL_TICK.clear();
    }

    @SubscribeEvent
    public static void onCommand(CommandEvent event) {
        ServerSettings settings = CTConfig.server();
        if (settings.taggedBlockedCommands().isEmpty()) return;

        CommandContextBuilder<CommandSourceStack> context = event.getParseResults().getContext();
        if (!(context.getSource().getEntity() instanceof ServerPlayer player)) return;
        if (!isRestrictedTagged(player)) return;

        List<ParsedCommandNode<CommandSourceStack>> nodes = context.getNodes();
        if (nodes.isEmpty()) return;
        String root = nodes.get(0).getNode().getName().toLowerCase(Locale.ROOT);
        if (!settings.taggedBlockedCommands().contains(root)) return;

        event.setCanceled(true);
        deny(player, "combattoggle.msg.tagged_blocked_command", root);
    }

    @SubscribeEvent
    public static void onEnderPearl(EntityTeleportEvent.EnderPearl event) {
        if (!CTConfig.server().taggedBlockEnderTeleport()) return;
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (!isRestrictedTagged(player)) return;
        event.setCanceled(true);
        deny(player, "combattoggle.msg.tagged_blocked_teleport");
    }

    @SubscribeEvent
    public static void onChorusFruit(EntityTeleportEvent.ChorusFruit event) {
        if (!CTConfig.server().taggedBlockEnderTeleport()) return;
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (!isRestrictedTagged(player)) return;
        event.setCanceled(true);
        deny(player, "combattoggle.msg.tagged_blocked_teleport");
    }

    @SubscribeEvent
    public static void onTravelToDimension(EntityTravelToDimensionEvent event) {
        if (!CTConfig.server().taggedBlockPortals()) return;
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (!isRestrictedTagged(player)) return;
        event.setCanceled(true);
        deny(player, "combattoggle.msg.tagged_blocked_portal");
    }

    @SubscribeEvent
    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        if (!CTConfig.server().taggedBlockRiptide()) return;
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        ItemStack stack = event.getItemStack();
        if (!(stack.getItem() instanceof TridentItem)) return;
        if (EnchantmentHelper.getRiptide(stack) <= 0) return;
        if (!isRestrictedTagged(player)) return;
        event.setCanceled(true);
        deny(player, "combattoggle.msg.tagged_blocked_riptide");
    }

    private static boolean isRestrictedTagged(ServerPlayer player) {
        if (!CTConfig.server().isDimensionActive(player.serverLevel().dimension().location().toString())) {
            return false;
        }
        CombatToggleData data = CombatToggleData.find(player).orElse(null);
        if (data == null || !data.isTagged(GameClock.now(player))) return false;
        return !Permissions.checkAdmin(player.createCommandSourceStack(), Permissions.ADMIN_BYPASS);
    }

    private static void deny(ServerPlayer player, String key, Object... args) {
        long nowTick = GameClock.now(player);
        Long prev = LAST_DENIAL_TICK.get(player.getUUID());
        if (prev != null && (nowTick - prev) < DENIAL_THROTTLE_TICKS) return;
        LAST_DENIAL_TICK.put(player.getUUID(), nowTick);

        CombatToggleData data = CombatToggleData.get(player);
        String remaining = TextUtil.formatRemaining(data.getCombatTagRemainingMs(nowTick));
        Object[] full = new Object[args.length + 1];
        System.arraycopy(args, 0, full, 0, args.length);
        full[args.length] = remaining;
        ServerFeedback.tell(player, Component.translatable(key, full));
    }
}
