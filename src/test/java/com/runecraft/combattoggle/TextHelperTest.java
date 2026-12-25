package com.runecraft.combattoggle;

import com.runecraft.combattoggle.common.TextHelper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TextHelperTest {

    @Test
    @DisplayName("formatRemaining floors to mm:ss")
    void formatsMinutesAndSeconds() {
        assertEquals("00:00", TextHelper.formatRemaining(0L));
        assertEquals("00:00", TextHelper.formatRemaining(999L));
        assertEquals("00:01", TextHelper.formatRemaining(1_000L));
        assertEquals("00:59", TextHelper.formatRemaining(59_999L));
        assertEquals("01:00", TextHelper.formatRemaining(60_000L));
        assertEquals("10:00", TextHelper.formatRemaining(600_000L));
    }

    @Test
    @DisplayName("negative and zero remainders clamp to 00:00 rather than going negative")
    void clampsAtZero() {
        assertEquals("00:00", TextHelper.formatRemaining(-1L));
        assertEquals("00:00", TextHelper.formatRemaining(Long.MIN_VALUE));
    }

    @Test
    @DisplayName("minutes are not capped at 60")
    void doesNotWrapAtAnHour() {
        assertEquals("60:00", TextHelper.formatRemaining(3_600_000L));
        assertEquals("90:30", TextHelper.formatRemaining(5_430_000L));
    }

    @Test
    @DisplayName("tick formatting rounds up so a partial second still shows")
    void tickFormattingRoundsUp() {
        assertEquals("00:00", TextHelper.formatRemainingTicks(0L));
        assertEquals("00:01", TextHelper.formatRemainingTicks(1L));
        assertEquals("00:01", TextHelper.formatRemainingTicks(20L));
        assertEquals("00:02", TextHelper.formatRemainingTicks(21L));
        assertEquals("00:30", TextHelper.formatRemainingTicks(600L));
    }

    @Test
    @DisplayName("secondsCeil rounds up and never returns a negative")
    void secondsCeil() {
        assertEquals(0, TextHelper.secondsCeil(0L));
        assertEquals(0, TextHelper.secondsCeil(-5L));
        assertEquals(1, TextHelper.secondsCeil(1L));
        assertEquals(1, TextHelper.secondsCeil(20L));
        assertEquals(2, TextHelper.secondsCeil(21L));
        assertEquals(30, TextHelper.secondsCeil(600L));
    }
}
