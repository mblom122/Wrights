package com.wrights.blueprint;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.wrights.blueprint.ShapeCrew.Axis;
import com.wrights.drone.WrightTier;

class ShapeCrewTest {
    private static int useful(Shapes.Kind kind, int x, int y, int z, int tier) {
        return ShapeCrew.useful(x * y * z, x, y, z, false, kind.ordinal(), tier, WrightTier.operationReachSqr(tier));
    }

    private static int box(int x, int y, int z) {
        return useful(Shapes.Kind.BOX, x, y, z, WrightTier.APEX);
    }

    @Test
    void tallColumnHasRoomForTenWrights() {
        assertTrue(box(1, 100, 1) >= 10, "Got " + box(1, 100, 1));
        assertEquals(box(100, 1, 1), box(1, 100, 1), "A column and a line of the same length need the same crew");
        assertTrue(box(3, 60, 3) >= 10, "Got " + box(3, 60, 3));
    }

    @Test
    void oneStopIsOneWright() {
        assertEquals(1, box(3, 3, 1));
        assertEquals(1, box(1, 3, 3));
        assertEquals(1, box(3, 1, 3));
        assertEquals(1, box(1, 3, 1));
        assertEquals(1, useful(Shapes.Kind.SPHERE, 3, 3, 3, WrightTier.APEX));
        assertEquals(1, useful(Shapes.Kind.BOX, 3, 3, 1, WrightTier.RANGER));
    }

    @Test
    void smallShapeNeverGetsMoreWrightsThanStops() {
        for (int tier = WrightTier.RANGER; tier <= WrightTier.APEX; tier++) {
            int reach = WrightTier.operationReachSqr(tier);
            for (int x = 1; x <= 3; x++) {
                for (int y = 1; y <= 3; y++) {
                    for (int z = 1; z <= 3; z++) {
                        int stops = SmallBoxStands.count(x, y, z, false, Shapes.Kind.BOX.ordinal(), reach);
                        int crew = useful(Shapes.Kind.BOX, x, y, z, tier);
                        assertTrue(crew >= 1 && crew <= stops, x + "x" + y + "x" + z + ": " + crew + " for " + stops + " stops");
                    }
                }
            }
        }
    }

    @Test
    void neverMoreWrightsThanBlocksOrSlices() {
        assertEquals(0, useful(Shapes.Kind.BOX, 0, 1, 1, WrightTier.APEX));
        assertEquals(2, ShapeCrew.useful(2, 40, 40, 40, false, Shapes.Kind.BOX.ordinal(), WrightTier.APEX, 2));
        assertEquals(16, useful(Shapes.Kind.CUBE, 16, 16, 16, WrightTier.APEX));
    }

    @Test
    void wallIsCutAlongItsLength() {
        assertEquals(Axis.X, ShapeCrew.cutAxis(12, 8, 1));
        assertEquals(Axis.Z, ShapeCrew.cutAxis(1, 8, 12));
        assertEquals(Axis.Z, ShapeCrew.cutAxis(1, 10, 20));
        assertEquals(Axis.Z, ShapeCrew.cutAxis(1, 8, 8), "A square wall must not be cut through its thickness");
        assertEquals(Axis.X, ShapeCrew.cutAxis(8, 8, 1));
    }

    @Test
    void columnIsCutAcrossItsHeight() {
        assertEquals(Axis.Y, ShapeCrew.cutAxis(1, 12, 1));
        assertEquals(Axis.Y, ShapeCrew.cutAxis(1, 100, 1));
        assertEquals(Axis.X, ShapeCrew.cutAxis(16, 16, 16), "Equal sides are cut across the ground");
    }

    @Test
    void neighboursOnAColumnWorkTowardEachOther() {
        assertFalse(ShapeCrew.startsAtFarEnd(0, 1, 100, 1));
        assertTrue(ShapeCrew.startsAtFarEnd(1, 1, 100, 1));
        assertFalse(ShapeCrew.startsAtFarEnd(2, 1, 100, 1));
        assertTrue(ShapeCrew.startsAtFarEnd(1, 100, 1, 1));
        assertFalse(ShapeCrew.startsAtFarEnd(1, 20, 10, 1), "Only for shapes one wright can reach across");
    }
}
