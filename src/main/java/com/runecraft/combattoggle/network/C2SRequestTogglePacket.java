package com.runecraft.combattoggle.network;

import com.runecraft.combattoggle.CombatToggle;
import com.runecraft.combattoggle.server.CombatStateService;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client-to-server toggle request triggered by the optional client keybind.
 *
 * <p>Empty payload: sender identity is authenticated strictly from {@link IPayloadContext#player()}.
 */
public record C2SRequestTogglePacket() implements CustomPacketPayload {

    public static final Type<C2SRequestTogglePacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CombatToggle.MODID, "request_toggle"));

    public static final StreamCodec<ByteBuf, C2SRequestTogglePacket> STREAM_CODEC =
            StreamCodec.unit(new C2SRequestTogglePacket());

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(C2SRequestTogglePacket msg, IPayloadContext ctx) {
        if (!(ctx.player() instanceof ServerPlayer player)) return;
        CombatStateService.requestSelfToggle(player);
    }
}
