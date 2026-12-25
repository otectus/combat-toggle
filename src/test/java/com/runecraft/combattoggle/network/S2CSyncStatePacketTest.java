package com.runecraft.combattoggle.network;

import com.runecraft.combattoggle.api.CooldownSource;
import com.runecraft.combattoggle.policy.EffectiveModeResult;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class S2CSyncStatePacketTest {

    @Test
    void roundTripsAllFieldsAndClampsExtremeValues() {
        String longLabel = "A".repeat(120);
        S2CSyncStatePacket original = new S2CSyncStatePacket(
                false, true,
                15_200L, 999_999_999L,
                true, CooldownSource.PVP,
                4_100L, true,
                false, EffectiveModeResult.OverrideKind.COMBAT_ARENA,
                longLabel, 3_500L);

        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        S2CSyncStatePacket.encode(original, buf);
        S2CSyncStatePacket decoded = S2CSyncStatePacket.decode(buf);

        assertFalse(decoded.enabled);
        assertTrue(decoded.effectiveCombat);
        assertEquals(16_000L, decoded.combatTagRemainingMs); // ceil(15.2s) = 16s
        assertEquals(S2CSyncStatePacket.MAX_SECONDS * 1000L, decoded.cooldownRemainingMs);
        assertTrue(decoded.cooldownBlocksNextToggle);
        assertEquals(CooldownSource.PVP, decoded.cooldownSource);
        assertEquals(5_000L, decoded.warmupRemainingMs);
        assertTrue(decoded.pendingCombat);
        assertFalse(decoded.canSelfToggle);
        assertEquals(EffectiveModeResult.OverrideKind.COMBAT_ARENA, decoded.overrideKind);
        assertEquals(S2CSyncStatePacket.MAX_LABEL_LENGTH, decoded.overrideLabel.length());
        assertEquals(4_000L, decoded.graceRemainingMs);
    }

    @Test
    void clampsNegativeWireSecondsToZero() {
        assertEquals(0, S2CSyncStatePacket.clampSeconds(-50));
        assertEquals(0, S2CSyncStatePacket.msToSecondsCeil(-100L));
        assertEquals(S2CSyncStatePacket.MAX_SECONDS, S2CSyncStatePacket.clampSeconds(Integer.MAX_VALUE));
    }
}
