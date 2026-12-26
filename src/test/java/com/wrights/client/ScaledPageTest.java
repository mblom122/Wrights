package com.wrights.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ScaledPageTest {
    private static final int[][] WINDOWS = {{320, 240}, {427, 240}, {480, 270}, {640, 360}, {960, 540}, {1920, 1080}};
    /** The largest pages, and the smallest. */
    private static final int[][] PAGES = {{460, 400}, {406, 318}, {560, 260}, {520, 320}, {420, 340}, {290, 300}, {412, 306}, {186, 92}};

    /** A page with nothing to scroll is shown whole in every window, with room round it. */
    @Test
    void everyPageIsInsideTheWindow() {
        for (int[] window : WINDOWS) {
            for (int[] page : PAGES) {
                float scale = WrightsScaledScreen.shrink(window[0], window[1], page[0], page[1], 1F, 0F);
                String what = page[0] + " x " + page[1] + " in " + window[0] + " x " + window[1];
                assertTrue(page[0] * scale <= window[0] - WrightsScaledScreen.MARGIN * 2 + 0.01F, what);
                assertTrue(page[1] * scale <= window[1] - WrightsScaledScreen.MARGIN * 2 + 0.01F, what);
                assertTrue(scale >= 0.5F, what + " is too small to read: " + scale);
            }
        }
    }

    @Test
    void aPageIsNeverMadeLarger() {
        assertEquals(1F, WrightsScaledScreen.shrink(1920, 1080, 290, 300, 1F, 0F));
        assertEquals(0.9F, WrightsScaledScreen.shrink(1920, 1080, 290, 300, 0.9F, 0F));
    }

    /** A page that can be scrolled stops shrinking for its height, but never for its width. */
    @Test
    void aPageThatScrollsStaysReadable() {
        assertEquals(0.6F, WrightsScaledScreen.shrink(960, 200, 460, 400, 1F, 0.6F));
        assertEquals(200 / 460F, WrightsScaledScreen.shrink(200 + WrightsScaledScreen.MARGIN * 2, 200, 460, 400, 1F, 0.6F));
    }

    @Test
    void onlyOurOwnPagesFrameTheirTooltips() {
        assertTrue(ApexTips.ours(PlacementScreen.class));
        assertTrue(ApexTips.ours(MenuFrame.class));
        assertTrue(ApexTips.ours(AdvancedAssemblerScreen.class));
        assertFalse(ApexTips.ours(RoleChestScreen.class));
        assertFalse(ApexTips.ours(net.minecraft.client.gui.screens.inventory.InventoryScreen.class));
    }
}
