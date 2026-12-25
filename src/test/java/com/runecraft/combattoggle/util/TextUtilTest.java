package com.runecraft.combattoggle.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TextUtilTest {

    @Test
    @DisplayName("zero and negative remainders render as 00:00")
    void nonPositiveIsZero() {
        assertEquals("00:00", TextUtil.formatRemaining(0L));
        assertEquals("00:00", TextUtil.formatRemaining(-1L));
        assertEquals("00:00", TextUtil.formatRemaining(Long.MIN_VALUE));
    }

    /**
     * Truncating showed {@code 00:00} for the last 999 ms of a restriction that was still in force,
     * so a player saw zero and was still refused. Rounding up also matches the sync packet, which
     * rounds up, keeping client and server on the same displayed second.
     */
    @Test
    @DisplayName("sub-second remainders round up, never down to zero")
    void subSecondRoundsUp() {
        assertEquals("00:01", TextUtil.formatRemaining(1L));
        assertEquals("00:01", TextUtil.formatRemaining(500L));
        assertEquals("00:01", TextUtil.formatRemaining(999L));
        assertEquals("00:01", TextUtil.formatRemaining(1_000L));
        assertEquals("00:02", TextUtil.formatRemaining(1_001L));
    }

    @Test
    @DisplayName("minutes and seconds are zero-padded to two digits")
    void padsToTwoDigits() {
        assertEquals("00:09", TextUtil.formatRemaining(9_000L));
        assertEquals("00:59", TextUtil.formatRemaining(59_000L));
        assertEquals("01:00", TextUtil.formatRemaining(60_000L));
        assertEquals("10:00", TextUtil.formatRemaining(600_000L));
        assertEquals("59:59", TextUtil.formatRemaining(3_599_000L));
    }

    /** The configured cooldown maximum is 24 hours, which is unreadable as four-digit minutes. */
    @Test
    @DisplayName("an hour or more gains an hours field")
    void addsHoursWhenNeeded() {
        assertEquals("1:00:00", TextUtil.formatRemaining(3_600_000L));
        assertEquals("1:01:05", TextUtil.formatRemaining(3_665_000L));
        assertEquals("24:00:00", TextUtil.formatRemaining(86_400_000L));
    }

    @Test
    @DisplayName("tick-based formatting matches millisecond formatting")
    void ticksMatchMillis() {
        assertEquals("00:30", TextUtil.formatRemainingTicks(600L));
        assertEquals("00:00", TextUtil.formatRemainingTicks(0L));
        assertEquals("00:00", TextUtil.formatRemainingTicks(-40L));
        assertEquals("00:01", TextUtil.formatRemainingTicks(1L));
    }

    /**
     * {@code String.format} uses the default locale, and locales with non-ASCII digits would render
     * a timer Minecraft's font cannot draw. The digits are assembled by hand for that reason.
     */
    @Test
    @DisplayName("output is ASCII digits regardless of the default locale")
    void isLocaleIndependent() {
        Locale original = Locale.getDefault();
        try {
            Locale.setDefault(new Locale("ar", "SA", "u-nu-arab"));
            assertEquals("05:07", TextUtil.formatRemaining(307_000L));

            Locale.setDefault(new Locale("hi", "IN"));
            assertEquals("05:07", TextUtil.formatRemaining(307_000L));
        } finally {
            Locale.setDefault(original);
        }
    }
}
