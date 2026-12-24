package com.wrights.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlateLayoutTest {
    private static final float TINY = 0.0001F;

    private static void fits(int textWidth, boolean icon, boolean pair) {
        PlateLayout layout = PlateLayout.of(textWidth, icon, pair);
        float left = -layout.width() / 2.0F;
        float right = layout.width() / 2.0F;
        String what = textWidth + " px, icon " + icon + ", pair " + pair;
        assertTrue(layout.textX() >= left + PlateLayout.PAD - TINY, "Text starts outside the plate: " + what);
        assertTrue(layout.textX() + layout.textWidth(textWidth) <= right - PlateLayout.PAD + TINY, "Text ends outside the plate: " + what);
        assertTrue(PlateLayout.FONT_HEIGHT * layout.textScale() <= layout.height() - 2.0F * PlateLayout.PAD + TINY, "Text is taller than the plate: " + what);
        if (icon) {
            assertTrue(layout.iconX() - layout.iconSize() / 2.0F >= left + PlateLayout.PAD - TINY, "The picture is outside the plate: " + what);
            assertTrue(layout.iconX() + layout.iconSize() / 2.0F <= layout.textX() + TINY, "The picture lies over the text: " + what);
            assertTrue(layout.iconSize() <= layout.height() - 2.0F * PlateLayout.PAD + TINY, "The picture is taller than the plate: " + what);
        } else {
            assertEquals(0.0F, layout.iconSize());
        }
    }

    @Test
    void textAndPictureStayInsideThePlateForEveryLength() {
        for (int width : new int[] {1, 6, 30, 60, 96, 140, 192, 400}) {
            for (boolean icon : new boolean[] {false, true}) {
                for (boolean pair : new boolean[] {false, true}) {
                    fits(width, icon, pair);
                }
            }
        }
    }

    @Test
    void aLongNameIsShrunkAndAShortOneIsNotBlownUp() {
        PlateLayout shortName = PlateLayout.of(12, true, false);
        PlateLayout longName = PlateLayout.of(190, true, false);
        assertEquals(PlateLayout.MOST, shortName.textScale(), TINY);
        assertTrue(longName.textScale() < shortName.textScale());
        // Twice the text, half the size.
        assertEquals(PlateLayout.of(380, true, false).textScale() * 2.0F, longName.textScale(), TINY);
    }

    @Test
    void aDoubleChestHasOneWiderPlateAndALongNameIsLargerOnIt() {
        assertTrue(PlateLayout.of(100, true, true).width() > PlateLayout.of(100, true, false).width());
        assertTrue(PlateLayout.of(190, true, true).textScale() > PlateLayout.of(190, true, false).textScale());
        // Narrower than the fronts it lies on.
        assertTrue(PlateLayout.SINGLE < 1.0F && PlateLayout.DOUBLE < 2.0F);
    }

    @Test
    void withoutAPictureTheNameHasTheWholePlateAndSitsInItsMiddle() {
        PlateLayout layout = PlateLayout.of(20, false, false);
        assertEquals(0.0F, layout.textX() + layout.textWidth(20) / 2.0F, TINY);
        assertTrue(PlateLayout.of(190, false, false).textScale() > PlateLayout.of(190, true, false).textScale());
    }
}
