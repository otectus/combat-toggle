package com.runecraft.combattoggle.common;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ClientRulesColorTest {

    private static final int FALLBACK = 0xFFFF5555;

    private static int parse(String raw) {
        return ClientRules.parseColor(raw, FALLBACK, "test");
    }

    @Test
    @DisplayName("6-digit hex is treated as fully opaque")
    void sixDigitHexIsOpaque() {
        assertEquals(0xFFFF5555, parse("FF5555"));
        assertEquals(0xFF00FF00, parse("00FF00"));
        assertEquals(0xFF000000, parse("000000"));
    }

    @Test
    @DisplayName("8-digit hex carries its own alpha")
    void eightDigitHexKeepsAlpha() {
        assertEquals(0x80FF5555, parse("80FF5555"));
        assertEquals(0x00FFFFFF, parse("00FFFFFF"));
    }

    @Test
    @DisplayName("a leading # and surrounding whitespace are accepted")
    void acceptsHashAndWhitespace() {
        assertEquals(0xFFFF5555, parse("#FF5555"));
        assertEquals(0xFFFF5555, parse("  #FF5555  "));
    }

    @Test
    @DisplayName("lower case hex works")
    void acceptsLowerCase() {
        assertEquals(0xFFFFAA00, parse("ffaa00"));
    }

    @Test
    @DisplayName("malformed values fall back instead of rendering an invisible timer")
    void malformedFallsBack() {
        assertEquals(FALLBACK, parse(null));
        assertEquals(FALLBACK, parse(""));
        assertEquals(FALLBACK, parse("red"));
        assertEquals(FALLBACK, parse("FFF"));
        assertEquals(FALLBACK, parse("FF55555"));
        assertEquals(FALLBACK, parse("GGGGGG"));
    }
}
