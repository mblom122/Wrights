package com.wrights.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;

import org.junit.jupiter.api.Test;

import com.wrights.TestLang;
import com.wrights.client.StorageClicks.Aim;
import com.wrights.client.StorageClicks.Do;
import com.wrights.client.StorageClicks.Pick;
import com.wrights.client.StorageClicks.Plan;
import com.wrights.client.StorageClicks.Spot;
import com.wrights.logistics.ChestRole;
import com.wrights.logistics.SideTag;

/** What the Storage tool says a button does, and what the button then does, for every block, tag, side and picked role. */
class StorageHintsTest {
    private static final ChestRole DUMP = ChestRole.DUMP;
    private static final ChestRole STORAGE = ChestRole.STORAGE;
    private static final ChestRole SUPPLY = ChestRole.SUPPLY;
    private static final ChestRole REQUEST = ChestRole.REQUEST;
    private static final ChestRole MACHINE = ChestRole.MACHINE;
    private static final int UP = SideTag.bit(Direction.UP);
    private static final int EAST = SideTag.bit(Direction.EAST);

    private static Spot chest(ChestRole tagged) {
        return new Spot(new Aim(tagged, null, true, false), null, false, false, true);
    }

    private static Spot withoutScreen(ChestRole tagged) {
        return new Spot(new Aim(tagged, null, false, false), null, false, false, true);
    }

    private static Spot own(ChestRole tagged) {
        return new Spot(new Aim(tagged, SUPPLY, true, false), null, false, false, true);
    }

    /** A furnace, or another block with sides, as {@link StorageTool#spot} sees it. */
    private static Spot sided(boolean machine, boolean researched, Direction face, SideTag... tags) {
        ChestRole role = tags.length == 0 ? null : tags.length == 1 && tags[0].everySide() ? tags[0].role() : MACHINE;
        boolean several = tags.length > 0 && !(tags.length == 1 && tags[0].everySide());
        return new Spot(new Aim(role, null, true, false), new StorageSides.Aim(BlockPos.ZERO, face, machine, true, role == STORAGE ? List.of() : List.of(tags), several),
                machine, false, researched);
    }

    private static void row(ChestRole pick, Spot spot, Do use, Do back, String useText, String backText) {
        Pick picked = Pick.of(pick);
        Plan plan = StorageClicks.plan(picked, spot);
        String state = pick + " on " + spot;
        assertEquals(use, plan.use(), state);
        assertEquals(back, plan.back(), state);
        String said = TestLang.text(Component.translatable(StorageClicks.useKey(picked, spot, plan), "A", "B", plan.useSide() == null ? 0 : spot.side().number(plan.useSide().tag())));
        assertEquals(useText, said, state);
        String key = StorageClicks.backKey(plan);
        assertEquals(backText, key == null ? null : TestLang.text(Component.translatable(key, plan.backSide() == null ? 0 : spot.side().number(plan.backSide().tag()))), state);
    }

    private static final String TAKE = "Left-click: remove the rule";
    private static final String LESS = "Left-click: take this side off rule 1";
    private static final String SET = "Right-click: settings";
    private static final String OPEN = "Right-click: open";

    @Test
    void aChest() {
        row(STORAGE, chest(null), Do.TAG, Do.NOTHING, "Right-click: set to A", null);
        row(null, chest(null), Do.OPEN, Do.NOTHING, OPEN, null);
        row(MACHINE, chest(null), Do.NOT_MACHINE, Do.NOTHING, TestLang.text(Component.translatable("hud.wrights.storage_hint_not_machine")), null);
        row(SUPPLY, chest(STORAGE), Do.CHANGE, Do.REMOVE, "Right-click: change to A", TAKE);
        row(MACHINE, chest(STORAGE), Do.NOT_MACHINE, Do.REMOVE, TestLang.text(Component.translatable("hud.wrights.storage_hint_not_machine")), TAKE);
        // The role is set: the next click is for what the tag does.
        row(STORAGE, chest(STORAGE), Do.SETTINGS, Do.REMOVE, SET, TAKE);
        row(null, chest(DUMP), Do.SETTINGS, Do.REMOVE, SET, TAKE);
        row(STORAGE, withoutScreen(null), Do.TAG, Do.NOTHING, "Right-click: set to A", null);
        row(null, withoutScreen(null), Do.NOTHING, Do.NOTHING, "Hold Shift and scroll to a rule, then right-click", null);
        row(DUMP, withoutScreen(DUMP), Do.SETTINGS, Do.REMOVE, SET, TAKE);
    }

    @Test
    void aChestOfTheModsOwnOpensWhateverIsPicked() {
        for (ChestRole pick : new ChestRole[] {null, DUMP, STORAGE, SUPPLY, REQUEST, MACHINE}) {
            row(pick, own(SUPPLY), Do.OPEN, Do.FIXED, OPEN, null);
            // One that lost its tag gets its own role back.
            row(pick, own(null), Do.TAG, Do.NOTHING, "Right-click: set to A", null);
            assertEquals(SUPPLY, StorageClicks.sets(Pick.of(pick), own(null).aim()));
        }
    }

    @Test
    void aFurnace() {
        var request = new SideTag(1, UP | EAST, REQUEST);
        var dump = new SideTag(2, SideTag.bit(Direction.DOWN), DUMP);
        var whole = new SideTag(0, SideTag.ALL, MACHINE);
        row(REQUEST, sided(true, true, Direction.UP), Do.SIDE_NEW, Do.NOTHING, "Right-click: new rule, A (B)", null);
        row(MACHINE, sided(true, true, Direction.UP), Do.SIDE_NEW, Do.NOTHING, "Right-click: new rule, A (B)", null);
        row(MACHINE, sided(true, false, Direction.UP), Do.NEEDS_MACHINES, Do.NOTHING, "Needs research: A", null);
        row(STORAGE, sided(true, true, Direction.UP), Do.TAG, Do.NOTHING, "Right-click: set to A", null);
        row(null, sided(true, true, Direction.UP), Do.OPEN, Do.NOTHING, OPEN, null);

        row(REQUEST, sided(true, true, Direction.UP, request, dump), Do.SETTINGS, Do.SIDE_LESS, SET, LESS);
        row(REQUEST, sided(true, true, Direction.WEST, request, dump), Do.SIDE_MORE, Do.NOTHING, "Right-click: add B to rule 1 (A)", null);
        // Dump is for the bottom wherever a furnace is clicked, and that is its only side.
        row(DUMP, sided(true, true, Direction.WEST, request, dump), Do.SETTINGS, Do.REMOVE, SET, "Left-click: remove rule 2");
        row(SUPPLY, sided(true, true, Direction.EAST, request, dump), Do.SIDE_NEW, Do.SIDE_LESS, "Right-click: new rule, A (B)", LESS);
        row(STORAGE, sided(true, true, Direction.EAST, request, dump), Do.WHOLE_ONLY, Do.SIDE_LESS, "Storage is for the whole block. Remove its other rules first", LESS);
        row(null, sided(true, true, Direction.EAST, request, dump), Do.SETTINGS, Do.SIDE_LESS, SET, LESS);
        row(null, sided(true, true, Direction.WEST, request, dump), Do.SETTINGS, Do.NOTHING, SET, null);

        row(MACHINE, sided(true, true, Direction.UP, whole), Do.SETTINGS, Do.REMOVE, SET, TAKE);
        row(MACHINE, sided(true, false, Direction.UP, whole), Do.SETTINGS, Do.REMOVE, SET, TAKE);
        row(STORAGE, sided(true, true, Direction.UP, whole), Do.CHANGE, Do.REMOVE, "Right-click: change to A", TAKE);
        row(null, sided(true, true, Direction.UP, whole), Do.SETTINGS, Do.REMOVE, SET, TAKE);
        // Storage gives way to a tag for a side.
        row(REQUEST, sided(true, true, Direction.UP, new SideTag(0, SideTag.ALL, STORAGE)), Do.SIDE_NEW, Do.REMOVE, "Right-click: new rule, A (B)", TAKE);
    }

    @Test
    void aBlockWithSidesThatIsNoMachine() {
        var request = new SideTag(1, UP, REQUEST);
        String not = TestLang.text(Component.translatable("hud.wrights.storage_hint_not_machine"));
        row(MACHINE, sided(false, true, Direction.UP), Do.NOT_MACHINE, Do.NOTHING, not, null);
        row(MACHINE, sided(false, true, Direction.UP, request), Do.NOT_MACHINE, Do.REMOVE, not, "Left-click: remove rule 1");
        row(REQUEST, sided(false, true, Direction.UP, request), Do.SETTINGS, Do.REMOVE, SET, "Left-click: remove rule 1");
    }

    /** Whatever the state: a line that names the right button stands for a click that does something, and one that does not for a click that does nothing. */
    @Test
    void theHintNamesAButtonOnlyWhenItDoesSomething() {
        ChestRole[] roles = {null, DUMP, STORAGE, SUPPLY, REQUEST, MACHINE};
        for (ChestRole pick : roles) {
            for (Direction face : Direction.values()) {
                for (int sides = 0; sides <= SideTag.ALL; sides++) {
                    for (ChestRole role : roles) {
                        if (role == null || role == STORAGE && sides != SideTag.ALL) {
                            continue;
                        }
                        for (boolean machine : new boolean[] {true, false}) {
                            Spot spot = sides == 0 ? sided(machine, true, face) : sided(machine, true, face, new SideTag(1, sides, role));
                            Plan plan = StorageClicks.plan(Pick.of(pick), spot);
                            boolean does = List.of(Do.TAG, Do.CHANGE, Do.OPEN, Do.SETTINGS, Do.SIDE_NEW, Do.SIDE_MORE).contains(plan.use());
                            String said = TestLang.text(Component.translatable(StorageClicks.useKey(Pick.of(pick), spot, plan), "A", "B", 1));
                            assertEquals(does, said.startsWith("Right-click"), pick + " on " + spot + ": " + said);
                            assertTrue(plan.use() != Do.OPEN || sides == 0, "a tagged block shows its settings: " + spot);
                            assertEquals(plan.back() != Do.NOTHING, StorageClicks.backKey(plan) != null, pick + " on " + spot);
                        }
                    }
                }
            }
        }
    }
}
