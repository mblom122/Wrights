package com.wrights.logistics;

import java.util.List;

import net.minecraft.core.Direction;

import org.junit.jupiter.api.Test;

import com.wrights.logistics.SideClicks.Do;
import com.wrights.logistics.SideClicks.Step;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Which of a block's tags a click means. */
class SideClicksTest {
    private static final int UP = SideTag.bit(Direction.UP);
    private static final int DOWN = SideTag.bit(Direction.DOWN);
    private static final int EAST = SideTag.bit(Direction.EAST);

    private static SideTag tag(int id, int sides, ChestRole role) {
        return new SideTag(id, sides, role);
    }

    @Test
    void aClickOnAnUntaggedBlockMakesATagForThatSide() {
        assertEquals(new Step(Do.NEW, 0, UP), SideClicks.use(List.of(), ChestRole.REQUEST, Direction.UP, false, true));
        // A side where nothing goes in or out stands for the whole block, and a machine knows its sides itself.
        assertEquals(new Step(Do.NEW, 0, SideTag.ALL), SideClicks.use(List.of(), ChestRole.REQUEST, Direction.UP, false, false));
        assertEquals(new Step(Do.NEW, 0, SideTag.ALL), SideClicks.use(List.of(), ChestRole.MACHINE, Direction.EAST, true, true));
    }

    @Test
    void aNewRuleStartsOnASideThatSuitsItAndIsFree() {
        var north = Direction.NORTH;
        var first = SideClicks.start(List.of(), ChestRole.REQUEST, north, side -> true);
        assertEquals(Direction.UP, first);
        var second = SideClicks.start(List.of(tag(1, UP, ChestRole.REQUEST)), ChestRole.REQUEST, north, side -> true);
        assertTrue(second.getAxis().isHorizontal() && second != north, "Coal goes in at a side, and the front is last: " + second);
        assertEquals(Direction.DOWN, SideClicks.start(List.of(tag(1, UP, ChestRole.REQUEST), tag(2, EAST, ChestRole.REQUEST)), ChestRole.DUMP, north, side -> true));
        // A side that lets nothing through is passed over, and with every side in use the first will do.
        assertEquals(Direction.EAST, SideClicks.start(List.of(), ChestRole.REQUEST, null, side -> side == Direction.EAST));
        assertEquals(Direction.UP, SideClicks.start(List.of(tag(0, SideTag.ALL, ChestRole.MACHINE)), ChestRole.REQUEST, north, side -> true));
        assertEquals(Direction.UP, SideClicks.start(List.of(), ChestRole.REQUEST, null, side -> false));
    }

    @Test
    void anotherSideIsAddedToTheTagOfThePickedRole() {
        var tags = List.of(tag(1, UP, ChestRole.REQUEST), tag(2, DOWN, ChestRole.DUMP));
        assertEquals(new Step(Do.MORE, 1, EAST), SideClicks.use(tags, ChestRole.REQUEST, Direction.EAST, false, true));
        assertEquals(new Step(Do.HAS, 1, UP), SideClicks.use(tags, ChestRole.REQUEST, Direction.UP, false, true));
        // Another role on a side that is in use is a tag of its own, and takes nothing from the first.
        assertEquals(new Step(Do.NEW, 0, UP), SideClicks.use(tags, ChestRole.SUPPLY, Direction.UP, false, true));
        // Of two with one role: the one that has the side, else the last one made.
        var two = List.of(tag(1, UP, ChestRole.REQUEST), tag(4, EAST, ChestRole.REQUEST));
        assertEquals(new Step(Do.HAS, 1, UP), SideClicks.use(two, ChestRole.REQUEST, Direction.UP, false, true));
        assertEquals(new Step(Do.MORE, 4, DOWN), SideClicks.use(two, ChestRole.REQUEST, Direction.DOWN, false, true));
    }

    @Test
    void whatComesOutOfAFurnaceComesOutBelowWhereverItIsClicked() {
        for (Direction side : Direction.values()) {
            for (ChestRole role : new ChestRole[] {ChestRole.DUMP, ChestRole.SUPPLY}) {
                assertEquals(new Step(Do.NEW, 0, DOWN), SideClicks.use(List.of(), role, side, true, true));
                assertEquals(new Step(Do.REMOVE, 1, DOWN), SideClicks.attack(List.of(tag(1, DOWN, role)), role, side, true, true));
            }
        }
        assertEquals(EAST, SideClicks.sides(ChestRole.DUMP, Direction.EAST, false, true));
    }

    @Test
    void aLeftClickTakesTheSideAndWithTheLastOneTheTag() {
        var tags = List.of(tag(1, UP | EAST, ChestRole.REQUEST), tag(2, UP, ChestRole.SUPPLY));
        assertEquals(new Step(Do.LESS, 1, EAST), SideClicks.attack(tags, ChestRole.REQUEST, Direction.EAST, false, true));
        assertEquals(new Step(Do.LESS, 1, UP), SideClicks.attack(tags, ChestRole.REQUEST, Direction.UP, false, true));
        assertEquals(new Step(Do.REMOVE, 2, UP), SideClicks.attack(tags, ChestRole.SUPPLY, Direction.UP, false, true));
        // The picked role has no tag there: the one that is there is meant.
        assertEquals(new Step(Do.LESS, 1, EAST), SideClicks.attack(tags, ChestRole.SUPPLY, Direction.EAST, false, true));
        assertEquals(new Step(Do.LESS, 1, EAST), SideClicks.attack(tags, null, Direction.EAST, false, true));
        assertEquals(Do.NOTHING, SideClicks.attack(tags, ChestRole.REQUEST, Direction.WEST, false, true).what());
        // A tag for the whole block goes as one, not in six clicks.
        assertEquals(new Step(Do.REMOVE, 0, SideTag.ALL), SideClicks.attack(List.of(tag(0, SideTag.ALL, ChestRole.MACHINE)), ChestRole.MACHINE, Direction.EAST, true, true));
    }

    @Test
    void aBlockHasEightTagsAtMost() {
        var tags = new java.util.ArrayList<SideTag>();
        for (int i = 1; i <= SideTag.MOST; i++) {
            tags.add(tag(i, UP, ChestRole.REQUEST));
        }
        assertEquals(Do.FULL, SideClicks.use(tags, ChestRole.DUMP, Direction.UP, false, true).what());
        assertTrue(SideClicks.use(tags, ChestRole.REQUEST, Direction.EAST, false, true).what() == Do.MORE);
    }

    @Test
    void aClickInThePictureGoesFromAllSidesToOneAndThenOneMoreOrLess() {
        int top = SideTag.bit(net.minecraft.core.Direction.UP);
        int east = SideTag.bit(net.minecraft.core.Direction.EAST);
        assertEquals(top, SideClicks.pick(SideTag.ALL, net.minecraft.core.Direction.UP));
        assertEquals(top | east, SideClicks.pick(top, net.minecraft.core.Direction.EAST));
        assertEquals(east, SideClicks.pick(top | east, net.minecraft.core.Direction.UP));
        assertEquals(0, SideClicks.pick(east, net.minecraft.core.Direction.EAST));
    }
}
