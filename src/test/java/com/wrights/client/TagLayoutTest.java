package com.wrights.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

/** The texts over tagged chests that stand close do not lie on top of each other. */
class TagLayoutTest {
    private static final double LINE = 0.05D;

    /** A text of three lines, 0.6 wide in full and 0.2 as its role line. */
    private static TagLayout.Ask ask(double x, double y, double depth, boolean aimed) {
        return new TagLayout.Ask(x, y, depth, 0.6D, 0.2D, LINE, 3, aimed);
    }

    /** What a placed text covers: left, bottom, right, top. */
    private static double[] covers(TagLayout.Ask ask, TagLayout.Placed placed) {
        double width = placed.brief() ? ask.brief() : ask.width();
        int lines = placed.brief() ? 1 : ask.lines();
        return new double[] {ask.x() - width / 2, ask.y() + placed.lift(), ask.x() + width / 2, ask.y() + placed.lift() + lines * ask.line()};
    }

    private static void assertNoneOverlap(List<TagLayout.Ask> asks, List<TagLayout.Placed> placed) {
        for (int a = 0; a < asks.size(); a++) {
            for (int b = a + 1; b < asks.size(); b++) {
                if (!placed.get(a).shown() || !placed.get(b).shown()) {
                    continue;
                }
                double[] one = covers(asks.get(a), placed.get(a));
                double[] two = covers(asks.get(b), placed.get(b));
                assertFalse(one[0] < two[2] && two[0] < one[2] && one[1] < two[3] && two[1] < one[3], "Texts " + a + " and " + b + " overlap");
            }
        }
    }

    @Test
    void textsWithRoomAreAllWrittenInFullWhereTheyAre() {
        List<TagLayout.Ask> asks = List.of(ask(-1.0D, 0.0D, 3, false), ask(0.0D, 0.0D, 4, false), ask(1.0D, 0.0D, 5, false));
        assertEquals(List.of(TagLayout.Placed.FULL, TagLayout.Placed.FULL, TagLayout.Placed.FULL), TagLayout.place(asks));
    }

    @Test
    void ofTwoThatOverlapTheNearerIsFullAndTheOtherOnlyItsRoleLine() {
        // Side by side, 0.45 apart: in full they overlap, a role line beside a full text does not.
        List<TagLayout.Ask> asks = List.of(ask(0.45D, 0.0D, 6, false), ask(0.0D, 0.0D, 3, false));
        List<TagLayout.Placed> placed = TagLayout.place(asks);
        assertEquals(TagLayout.Placed.FULL, placed.get(1));
        assertTrue(placed.get(0).shown() && placed.get(0).brief());
        assertEquals(0.0D, placed.get(0).lift());
        assertNoneOverlap(asks, placed);
    }

    @Test
    void aRoleLineThatStillOverlapsIsMovedUpUntilItIsFree() {
        // One straight behind the other: the same place on the screen.
        List<TagLayout.Ask> asks = List.of(ask(0.0D, 0.0D, 3, false), ask(0.0D, 0.01D, 4, false));
        List<TagLayout.Placed> placed = TagLayout.place(asks);
        assertEquals(TagLayout.Placed.FULL, placed.get(0));
        assertTrue(placed.get(1).shown() && placed.get(1).brief() && placed.get(1).lift() > 3 * LINE - 0.01D, "It is at " + placed.get(1));
        assertNoneOverlap(asks, placed);
    }

    @Test
    void theOneLookedAtIsAlwaysFullAndInItsPlaceThoughItIsFurtherAway() {
        List<TagLayout.Ask> asks = List.of(ask(0.0D, 0.0D, 3, false), ask(0.1D, 0.0D, 30, true));
        List<TagLayout.Placed> placed = TagLayout.place(asks);
        assertEquals(TagLayout.Placed.FULL, placed.get(1));
        assertTrue(placed.get(0).brief());
        assertNoneOverlap(asks, placed);
    }

    @Test
    void aRowOfChestsSeenFromItsEndIsAllReadable() {
        // Six chests in a row straight ahead: nearly the same place, each a little higher and smaller.
        List<TagLayout.Ask> asks = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            asks.add(ask(0.01D * i, 0.02D * i, 2 + i, false));
        }
        List<TagLayout.Placed> placed = TagLayout.place(asks);
        for (int i = 0; i < 6; i++) {
            assertTrue(placed.get(i).shown(), "Text " + i + " is left out");
        }
        assertEquals(TagLayout.Placed.FULL, placed.get(0));
        assertNoneOverlap(asks, placed);
    }

    @Test
    void oneThatFindsNoRoomIsLeftOutAndNeverWrittenOverAnother() {
        List<TagLayout.Ask> asks = new ArrayList<>();
        for (int i = 0; i < 14; i++) {
            asks.add(ask(0.0D, 0.0D, 2 + i, false));
        }
        List<TagLayout.Placed> placed = TagLayout.place(asks);
        assertNoneOverlap(asks, placed);
        assertFalse(placed.get(13).shown());
        assertTrue(placed.get(5).shown());
    }

    @Test
    void whatIsBehindTheEyeTakesNoRoom() {
        List<TagLayout.Ask> asks = List.of(ask(0.0D, 0.0D, -2, false), ask(0.0D, 0.0D, 3, false));
        assertEquals(TagLayout.Placed.FULL, TagLayout.place(asks).get(1));
    }
}
