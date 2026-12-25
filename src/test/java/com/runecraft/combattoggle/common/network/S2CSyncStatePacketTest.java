package com.runecraft.combattoggle.common.network;

import com.runecraft.combattoggle.policy.EffectiveModeResult;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class S2CSyncStatePacketTest {

    private static S2CSyncStatePacket roundTrip(S2CSyncStatePacket msg) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        S2CSyncStatePacket.encode(msg, buf);
        return S2CSyncStatePacket.decode(buf);
    }

    @Test
    @DisplayName("state survives a wire round trip at second granularity")
    void roundTripPreservesState() {
        S2CSyncStatePacket out = roundTrip(new S2CSyncStatePacket(true, 30_000L, 600_000L, 3_000L, false));
        assertTrue(out.enabled);
        assertTrue(out.effectiveCombat);
        assertEquals(30_000L, out.combatTagRemainingMs);
        assertEquals(600_000L, out.cooldownRemainingMs);
        assertEquals(3_000L, out.warmupRemainingMs);
        assertFalse(out.pendingCombat);
        assertTrue(out.selfToggleAllowed);
        assertEquals(0, out.overrideKind);
        assertEquals("", out.overrideLabel);
    }

    @Test
    @DisplayName("v3 extended effective mode, region label, lock, and grace round-trip intact")
    void roundTripPreservesV3Fields() {
        byte arenaKind = EffectiveModeResult.OverrideKind.COMBAT_ARENA.wireId();
        S2CSyncStatePacket out = roundTrip(new S2CSyncStatePacket(
                false, true, 12_000L, 45_000L, 0L, false, 4_000L, false, arenaKind, "Main Arena"));
        assertFalse(out.enabled);
        assertTrue(out.effectiveCombat);
        assertEquals(12_000L, out.combatTagRemainingMs);
        assertEquals(45_000L, out.cooldownRemainingMs);
        assertEquals(4_000L, out.arenaGraceRemainingMs);
        assertFalse(out.selfToggleAllowed);
        assertEquals(arenaKind, out.overrideKind);
        assertEquals("Main Arena", out.overrideLabel);
    }

    @Test
    @DisplayName("sub-second remainders round up so the HUD never reads early")
    void roundsUpPartialSeconds() {
        assertEquals(0, S2CSyncStatePacket.msToSecondsCeil(0L));
        assertEquals(1, S2CSyncStatePacket.msToSecondsCeil(1L));
        assertEquals(2, S2CSyncStatePacket.msToSecondsCeil(1_500L));
        assertEquals(2, S2CSyncStatePacket.msToSecondsCeil(2_000L));
        assertEquals(3, S2CSyncStatePacket.msToSecondsCeil(2_001L));
    }

    @Test
    @DisplayName("negative remainders encode as zero, not as a huge varint")
    void negativeEncodesAsZero() {
        assertEquals(0, S2CSyncStatePacket.msToSecondsCeil(-5_000L));
        S2CSyncStatePacket out = roundTrip(new S2CSyncStatePacket(false, -1L, -1L, -1L, false));
        assertEquals(0L, out.combatTagRemainingMs);
        assertEquals(0L, out.cooldownRemainingMs);
    }

    @Test
    @DisplayName("absurd durations are clamped on both encode and decode")
    void clampsAbsurdValues() {
        assertEquals(S2CSyncStatePacket.MAX_SECONDS, S2CSyncStatePacket.clampSeconds(Integer.MAX_VALUE));
        assertEquals(0, S2CSyncStatePacket.clampSeconds(-1));
        assertEquals(S2CSyncStatePacket.MAX_SECONDS, S2CSyncStatePacket.msToSecondsCeil(Long.MAX_VALUE / 2));

        S2CSyncStatePacket out = roundTrip(new S2CSyncStatePacket(true, Long.MAX_VALUE / 2, Long.MAX_VALUE / 2));
        assertEquals(S2CSyncStatePacket.MAX_SECONDS * 1000L, out.combatTagRemainingMs);
    }

    @Test
    @DisplayName("a decoder fed an out-of-range varint clamps rather than trusting it")
    void decodeClampsHostileInput() {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        buf.writeByte(0b0010_0111); // preferred + effective + pending + hasGrace
        buf.writeVarInt(Integer.MAX_VALUE);
        buf.writeVarInt(Integer.MAX_VALUE);
        buf.writeVarInt(Integer.MAX_VALUE);
        buf.writeVarInt(Integer.MAX_VALUE);

        S2CSyncStatePacket out = S2CSyncStatePacket.decode(buf);
        assertEquals(S2CSyncStatePacket.MAX_SECONDS * 1000L, out.combatTagRemainingMs);
        assertEquals(S2CSyncStatePacket.MAX_SECONDS * 1000L, out.cooldownRemainingMs);
        assertEquals(S2CSyncStatePacket.MAX_SECONDS * 1000L, out.warmupRemainingMs);
        assertEquals(S2CSyncStatePacket.MAX_SECONDS * 1000L, out.arenaGraceRemainingMs);
    }

    @Test
    @DisplayName("the packet stays tiny -- it is sent once per second to every tagged player")
    void packetIsSmall() {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        S2CSyncStatePacket.encode(new S2CSyncStatePacket(true, 30_000L, 600_000L, 0L, false), buf);
        assertTrue(buf.readableBytes() <= 8, "expected <= 8 bytes, got " + buf.readableBytes());
    }
}
