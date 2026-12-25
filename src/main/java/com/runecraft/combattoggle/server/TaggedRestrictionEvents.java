package com.runecraft.combattoggle.server;

import com.mojang.brigadier.context.CommandContextBuilder;
import com.mojang.brigadier.context.ParsedCommandNode;
import com.runecraft.combattoggle.common.PerPlayerThrottle;
import com.runecraft.combattoggle.common.ServerRules;
import com.runecraft.combattoggle.common.TextHelper;
import com.runecraft.combattoggle.common.data.CombatToggleData;
import com.runecraft.combattoggle.util.GameClock;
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

import java.util.List;
import java.util.Locale;

import static com.runecraft.combattoggle.CombatToggle.MODID;

/**
 * Escape-vector restrictions while a player is combat-tagged.
 */
@Mod.EventBusSubscriber(modid = MODID)
public final class TaggedRestrictionEvents {

    private TaggedRestrictionEvents() {}

    private static final PerPlayerThrottle DENIAL_MSG = new PerPlayerThrottle(3000L);

    @SubscribeEvent
    public static void onCommand(CommandEvent event) {
        ServerRules.Rules rules = ServerRules.get();
        if (rules.blockedCommands.isEmpty()) return;

        CommandContextBuilder<CommandSourceStack> context = event.getParseResults().getContext();
        if (!(context.getSource().getEntity() instanceof ServerPlayer player)) return;
        if (!isTagged(player)) return;

        List<ParsedCommandNode<CommandSourceStack>> nodes = context.getNodes();
        if (nodes.isEmpty()) return;
        String root = nodes.get(0).getNode().getName().toLowerCase(Locale.ROOT);
        if (!rules.blockedCommands.contains(root)) return;

        event.setCanceled(true);
        deny(player, "combattoggle.msg.tagged_blocked_command", root);
    }

    @SubscribeEvent
    public static void onEnderPearl(EntityTeleportEvent.EnderPearl event) {
        if (!ServerRules.get().taggedBlockEnderTeleport) return;
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (!isTagged(player)) return;
        event.setCanceled(true);
        deny(player, "combattoggle.msg.tagged_blocked_teleport");
    }

    @SubscribeEvent
    public static void onChorusFruit(EntityTeleportEvent.ChorusFruit event) {
        if (!ServerRules.get().taggedBlockEnderTeleport) return;
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (!isTagged(player)) return;
        event.setCanceled(true);
        deny(player, "combattoggle.msg.tagged_blocked_teleport");
    }

    @SubscribeEvent
    public static void onTravelToDimension(EntityTravelToDimensionEvent event) {
        if (!ServerRules.get().taggedBlockPortals) return;
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (!isTagged(player)) return;
        event.setCanceled(true);
        deny(player, "combattoggle.msg.tagged_blocked_portal");
    }

    @SubscribeEvent
    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        if (!ServerRules.get().taggedBlockRiptide) return;
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        ItemStack stack = event.getItemStack();
        if (!(stack.getItem() instanceof TridentItem)) return;
        if (EnchantmentHelper.getRiptide(stack) <= 0) return;
        if (!isTagged(player)) return;
        event.setCanceled(true);
        deny(player, "combattoggle.msg.tagged_blocked_riptide");
    }

    private static boolean isTagged(ServerPlayer player) {
        if (!CombatPolicyService.isDimensionActive(player.getLevel())) return false;
        CombatToggleData d = CombatToggleData.getOrNull(player);
        return d != null && d.isTagged(GameClock.now(player.server));
    }

    private static void deny(ServerPlayer player, String key, Object... args) {
        if (!DENIAL_MSG.tryAcquire(player.getUUID())) return;
        CombatToggleData d = CombatToggleData.get(player);
        String remaining = TextHelper.formatRemaining(d.getCombatTagRemainingMs(GameClock.now(player.server)));
        Object[] full = new Object[args.length + 1];
        System.arraycopy(args, 0, full, 0, args.length);
        full[args.length] = remaining;
        ServerFeedback.tell(player, Component.translatable(key, full));
    }
}
