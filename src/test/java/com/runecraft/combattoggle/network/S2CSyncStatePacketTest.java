package com.runecraft.combattoggle.network;

import com.runecraft.combattoggle.api.CooldownSource;
import com.runecraft.combattoggle.policy.EffectiveModeResult;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class S2CSyncStatePacketTest {

    @Test
    void roundTripsAllFieldsAndClampsBounds() {
        S2CSyncStatePacket in = new S2CSyncStatePacket(
                false, true, 15_000L, 60_000L, true, CooldownSource.PVP,
                false, 3_000L, true, 4_000L,
                EffectiveModeResult.OverrideKind.COMBAT_ARENA, "Arena Alpha");

        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        S2CSyncStatePacket.STREAM_CODEC.encode(buf, in);
        S2CSyncStatePacket out = S2CSyncStatePacket.STREAM_CODEC.decode(buf);

        assertFalse(out.enabled);
        assertTrue(out.effectiveCombat);
        assertEquals(15_000L, out.combatTagRemainingMs);
        assertEquals(60_000L, out.cooldownRemainingMs);
        assertTrue(out.cooldownBlocksNextToggle);
        assertEquals(CooldownSource.PVP, out.cooldownSource);
        assertFalse(out.canSelfToggle);
        assertEquals(3_000L, out.warmupRemainingMs);
        assertTrue(out.pendingCombat);
        assertEquals(4_000L, out.graceRemainingMs);
        assertEquals(EffectiveModeResult.OverrideKind.COMBAT_ARENA, out.overrideKind);
        assertEquals("Arena Alpha", out.overrideLabel);
    }

    @Test
    void clampsNegativeAndOversizedDurations() {
        S2CSyncStatePacket in = new S2CSyncStatePacket(
                true, true, -500L, Long.MAX_VALUE, false, CooldownSource.NONE,
                true, -1L, false, Long.MAX_VALUE,
                EffectiveModeResult.OverrideKind.NONE, "");

        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        S2CSyncStatePacket.STREAM_CODEC.encode(buf, in);
        S2CSyncStatePacket out = S2CSyncStatePacket.STREAM_CODEC.decode(buf);

        assertEquals(0L, out.combatTagRemainingMs);
        assertEquals(S2CSyncStatePacket.MAX_REMAINING_MS, out.cooldownRemainingMs);
        assertEquals(0L, out.warmupRemainingMs);
        assertEquals(S2CSyncStatePacket.MAX_REMAINING_MS, out.graceRemainingMs);
    }
}
