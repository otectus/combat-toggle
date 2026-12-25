package com.runecraft.combattoggle;

import com.runecraft.combattoggle.common.HudAnchor;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

class HudAnchorTest {

    private static final int SCREEN_W = 854;
    private static final int SCREEN_H = 480;
    private static final int HUD_W = 51;
    private static final int HUD_H = 19;

    private static int[] xy(HudAnchor anchor, int offX, int offY) {
        return HudAnchor.computeXY(anchor, offX, offY, SCREEN_W, SCREEN_H, HUD_W, HUD_H);
    }

    @Test
    @DisplayName("corner anchors offset inward from their own corner")
    void cornersOffsetInward() {
        assertArrayEquals(new int[]{10, 10}, xy(HudAnchor.TOP_LEFT, 10, 10));
        assertArrayEquals(new int[]{SCREEN_W - HUD_W - 10, 10}, xy(HudAnchor.TOP_RIGHT, 10, 10));
        assertArrayEquals(new int[]{10, SCREEN_H - HUD_H - 10}, xy(HudAnchor.BOTTOM_LEFT, 10, 10));
        assertArrayEquals(new int[]{SCREEN_W - HUD_W - 10, SCREEN_H - HUD_H - 10},
                xy(HudAnchor.BOTTOM_RIGHT, 10, 10));
    }

    @Test
    @DisplayName("centered anchors center the HUD, not its left edge")
    void centeredAnchorsCenterTheHud() {
        assertArrayEquals(new int[]{(SCREEN_W - HUD_W) / 2, 6}, xy(HudAnchor.TOP_CENTER, 0, 6));
        assertArrayEquals(new int[]{(SCREEN_W - HUD_W) / 2, (SCREEN_H - HUD_H) / 2}, xy(HudAnchor.CENTER, 0, 0));
        assertArrayEquals(new int[]{0, (SCREEN_H - HUD_H) / 2}, xy(HudAnchor.CENTER_LEFT, 0, 0));
        assertArrayEquals(new int[]{SCREEN_W - HUD_W, (SCREEN_H - HUD_H) / 2}, xy(HudAnchor.CENTER_RIGHT, 0, 0));
    }

    @Test
    @DisplayName("CUSTOM treats the offsets as absolute screen coordinates")
    void customIsAbsolute() {
        assertArrayEquals(new int[]{123, 456}, xy(HudAnchor.CUSTOM, 123, 456));
    }

    @Test
    @DisplayName("the shipped default lands top-center, 6px down")
    void defaultPlacement() {
        assertArrayEquals(new int[]{401, 6}, xy(HudAnchor.TOP_CENTER, 0, 6));
    }

    @ParameterizedTest
    @EnumSource(HudAnchor.class)
    @DisplayName("computeOffsets is the exact inverse of computeXY for every anchor")
    void offsetsRoundTrip(HudAnchor anchor) {
        // This is what makes drag-to-position in the config screen correct: the screen back-solves
        // anchor-relative offsets from an absolute drag position, and the result must reproduce it.
        for (int x : new int[]{0, 37, 400, SCREEN_W - HUD_W}) {
            for (int y : new int[]{0, 6, 240, SCREEN_H - HUD_H}) {
                int[] offs = HudAnchor.computeOffsets(anchor, x, y, SCREEN_W, SCREEN_H, HUD_W, HUD_H);
                int[] back = HudAnchor.computeXY(anchor, offs[0], offs[1], SCREEN_W, SCREEN_H, HUD_W, HUD_H);
                assertArrayEquals(new int[]{x, y}, back,
                        anchor + " failed to round-trip position (" + x + "," + y + ")");
            }
        }
    }

    @Test
    @DisplayName("next() cycles through every anchor and wraps")
    void nextCyclesAndWraps() {
        HudAnchor a = HudAnchor.TOP_LEFT;
        for (int i = 0; i < HudAnchor.values().length; i++) {
            a = a.next();
        }
        assertEquals(HudAnchor.TOP_LEFT, a);
    }
}
