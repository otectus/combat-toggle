package com.runecraft.combattoggle.network;

import com.runecraft.combattoggle.server.CombatStateService;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Client keybind request to toggle the sender's own mode.
 *
 * <p>Carries no payload and routes directly through {@link CombatStateService#requestSelfToggle} so
 * it enforces the exact same access policy, permissions, rate limit, warm-up, tag, and cooldown
 * checks as {@code /ct}.
 */
public final class C2SRequestTogglePacket {

    public static void encode(C2SRequestTogglePacket msg, FriendlyByteBuf buf) {
        // no payload
    }

    public static C2SRequestTogglePacket decode(FriendlyByteBuf buf) {
        return new C2SRequestTogglePacket();
    }

    public static void handle(C2SRequestTogglePacket msg, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer player = ctx.get().getSender();
        if (player == null) return;
        CombatStateService.requestSelfToggle(player);
    }
}
