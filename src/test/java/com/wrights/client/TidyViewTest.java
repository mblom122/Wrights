package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.item.ItemStack;

import org.junit.jupiter.api.Test;

import com.wrights.client.QuickEditLayout.Area;
import com.wrights.logistics.OwnStorage.Kind;
import com.wrights.logistics.OwnStorage.Use;
import com.wrights.logistics.PortStorage.Problem;
import com.wrights.tidy.InventoryTidy.Result;
import com.wrights.tidy.InventoryTidy.Trouble;
import com.wrights.tidy.InventoryTidy.Went;
import com.wrights.tidy.TidyRules;
import com.wrights.tidy.TidyRules.Mode;
import com.wrights.tidy.TidyRules.Place;
import com.wrights.tidy.TidyWait;

import static org.junit.jupiter.api.Assertions.*;

class TidyViewTest {
    static {
        // The rules hold items, and those need the game's lists. The mod loader does not run in unit tests, so the last part of this may fail.
        net.minecraft.SharedConstants.tryDetectVersion();
        try {
            net.minecraft.server.Bootstrap.bootStrap();
        } catch (RuntimeException | LinkageError e) {
            System.out.println("Items without the mod loader: " + e);
        }
    }

    private static final Result FINE = new Result(0, 0, Trouble.NONE, ItemStack.EMPTY);

    /** Remembers what was clicked, as the server would. */
    static final class Kept implements TidyView.Does {
        final List<String> did = new ArrayList<>();
        int cleared;
        TidyRules rules = rules();

        @Override
        public void opened() {
            did.add("opened");
        }

        @Override
        public void place(int slot, Place place) {
            did.add(slot + " " + place.mode());
            rules = rules.with(slot, place);
        }

        @Override
        public void turn(TidyRules.Switch which, boolean on) {
            did.add(which + " " + on);
            rules = rules.with(which, on);
        }

        @Override
        public void now() {
            did.add("now");
        }

        @Override
        public void show(net.minecraft.core.BlockPos block) {
            did.add("show " + block.toShortString());
        }

        @Override
        public void field(HoloDraw draw, Area at, boolean hover) {
        }

        @Override
        public void type() {
            did.add("type");
        }

        @Override
        public void clear() {
            cleared++;
        }
    }

    private final Kept kept = new Kept();
    private final TidyView view = new TidyView(kept);
    private final MenuParts parts = new MenuParts();
    private Result last;
    private List<Use> uses = List.of();
    /** How many items fit what is typed. There are no real items in a unit test. */
    private static int fits = 100;
    private static TidyView.Going going = TidyView.Going.NONE;

    @org.junit.jupiter.api.AfterEach
    void nothingIsOnItsWay() {
        going = TidyView.Going.NONE;
    }

    /** As it is for a player who opens the page with nothing on them. */
    private static TidyRules rules() {
        return TidyRules.first(java.util.Collections.nCopies(TidyRules.PLACES, ItemStack.EMPTY));
    }

    static TidyView.Look look(Result done) {
        return look(rules(), done);
    }

    private static TidyView.Look look(TidyRules rules, Result done) {
        return look(rules, done, done, List.of());
    }

    private static TidyView.Look look(TidyRules rules, Result done, Result last, List<Use> uses) {
        return new TidyView.Look(rules, slot -> ItemStack.EMPTY, 0, done, FINE, last, uses, going, net.minecraft.world.level.Level.OVERWORLD,
                () -> java.util.Collections.nCopies(fits, new TidyView.Offer(ItemStack.EMPTY, Component.literal("Item"), 0)), true);
    }

    private void list() {
        parts.clear();
        view.parts(parts, look(kept.rules, null, last, uses), () -> kept.did.add("close"));
        MenuChecks.page(parts.all(), TidyView.AREA);
    }

    private MenuParts.Part part(String id) {
        list();
        return parts.all().stream().filter(one -> one.id().equals(id)).findFirst().orElseThrow(() -> new AssertionError("no " + id));
    }

    private void click(String id) {
        part(id).click().run();
        list();
    }

    @Test
    void theHotbarStartsLockedAndNothingIsTidiedByItself() {
        TidyRules rules = rules();
        for (int slot = 0; slot < TidyRules.PLACES; slot++) {
            assertEquals(slot < TidyRules.HOTBAR ? Mode.LOCKED : Mode.FREE, rules.place(slot).mode());
        }
        assertTrue(rules.inventory() && rules.hotbar() && rules.tools());
        assertFalse(rules.autoTidy() || rules.autoFill());
    }

    @Test
    void eachPlaceIsPickedAndSet() {
        for (int slot = 0; slot < TidyRules.PLACES; slot++) {
            click("place_" + slot);
            click("mode/" + Mode.LOCKED.ordinal());
            click("mode/" + Mode.FREE.ordinal());
            assertEquals(slot + " FREE", kept.did.getLast());
        }
        // An empty place has no item to keep yet: one must be clicked first.
        int before = kept.did.size();
        click("mode/" + Mode.KEEP.ordinal());
        assertEquals(before, kept.did.size());
        click("place_12");
        click("mode/" + Mode.LOCKED.ordinal());
        assertEquals("12 LOCKED", kept.did.getLast(), "An empty place was picked as the item");
    }

    @Test
    void aRightClickLocksAndFrees() {
        Area at = TidyView.place(20);
        assertTrue(view.rightClicked(at.x() + 9, at.y() + 9, look(kept.rules, null)));
        assertEquals("20 LOCKED", kept.did.getLast());
        assertTrue(view.rightClicked(at.x() + 9, at.y() + 9, look(kept.rules, null)));
        assertEquals("20 FREE", kept.did.getLast());
        assertFalse(view.rightClicked(TidyView.AREA.x() + 1, TidyView.AREA.y() + 1, look(kept.rules, null)));
    }

    @Test
    void theButtonNeedsAPartToTidy() {
        click("tidy_now");
        click("tidy_inventory");
        assertFalse(part("tidy_now").locked());
        click("tidy_hotbar");
        assertTrue(part("tidy_now").locked());
        click("tidy_auto_tidy");
        click("tidy_auto_fill");
        click("tidy_auto_tidy");
        click("tidy_tools");
        assertEquals(List.of("now", "INVENTORY false", "HOTBAR false", "AUTO_TIDY true", "AUTO_FILL true", "AUTO_TIDY false", "TOOLS false"), kept.did);
    }

    private boolean shows(String id) {
        list();
        return parts.all().stream().anyMatch(one -> one.id().equals(id));
    }

    /** Keep on an empty place opens the list under the places. Every page of it fits, and what is clicked goes to the picked place. */
    @Test
    void anItemIsPickedFromTheList() {
        fits = 2 * TidyView.PICKS + 1;
        click("place_12");
        assertFalse(shows("pick_all"));
        click("mode/" + Mode.KEEP.ordinal());
        assertEquals(1, kept.cleared, "The word of the last search stays");
        // With nothing in the inventory all items show at once.
        assertTrue(part("pick_carried").locked() && shows("pick_search") && !shows("tidy_now"), "The list does not show");
        assertTrue(part("pick_back").locked() && shows("pick_" + (TidyView.PICKS - 1)));
        click("pick_next");
        click("pick_next");
        assertTrue(part("pick_next").locked() && shows("pick_0") && !shows("pick_1"));
        Area at = part("pick_0").area();
        assertTrue(view.wheel(at.x() + 2, at.y() + 2, 1) && shows("pick_1"), "The wheel does not turn the page");
        view.searched();
        assertTrue(part("pick_back").locked(), "Another search does not start at the first page");
        click("pick_search");
        assertEquals("type", kept.did.getLast());
        click("pick_3");
        // An empty item keeps nothing, and the place is locked: enough to see which place was set.
        assertEquals("12 LOCKED", kept.did.getLast());
        assertFalse(shows("pick_all"), "The list stays open");
        assertFalse(view.wheel(at.x() + 2, at.y() + 2, 1));
        fits = 0;
        click("place_13");
        click("mode/" + Mode.KEEP.ordinal());
        assertFalse(shows("pick_next") || shows("pick_0"));
    }

    /** Another place, Cancel, and going back each close the list and set nothing. */
    @Test
    void theListClosesWithoutSettingAnything() {
        click("place_12");
        for (String close : List.of("place_13", "cancel", "back")) {
            click("mode/" + Mode.KEEP.ordinal());
            assertTrue(shows("pick_all"), close);
            if (close.equals("back")) {
                assertTrue(view.back());
                assertFalse(view.back(), "Back only closes the list the first time");
            } else {
                click(close);
            }
            assertFalse(shows("pick_all"), close);
        }
        assertTrue(kept.did.stream().allMatch(did -> did.equals("type")), kept.did.toString());
    }

    /** From JEI an item can be dropped on every place, and on the open list for the picked place. */
    @Test
    void anItemIsDroppedOnAPlace() {
        var spots = view.ghosts(look(kept.rules, null));
        assertEquals(TidyRules.PLACES, spots.size());
        spots.get(TidyView.place(7)).accept(ItemStack.EMPTY);
        assertEquals("7 LOCKED", kept.did.getLast());
        click("mode/" + Mode.KEEP.ordinal());
        var open = view.ghosts(look(kept.rules, null));
        assertEquals(TidyRules.PLACES + 1, open.size());
        open.keySet().stream().filter(at -> !spots.containsKey(at)).forEach(at -> open.get(at).accept(ItemStack.EMPTY));
        assertEquals(List.of("7 LOCKED", "7 LOCKED"), kept.did);
        assertTrue(view.ghosts(look(null, null)).isEmpty());
    }

    @Test
    void theTextsOfTheListAndTheSwitchesAreThere() {
        for (String key : List.of("choose", "choose_jei", "choose_goes", "cancel", "pick_carried", "pick_all", "pick_none", "pick_tip", "other", "other_tip", "held", "held_keep")) {
            assertTrue(com.wrights.TestLang.has("screen.wrights.tidy_" + key), key);
        }
        for (TidyRules.Switch each : TidyRules.Switch.values()) {
            String key = "screen.wrights.tidy_switch_" + each.name().toLowerCase();
            assertTrue(com.wrights.TestLang.has(key) && com.wrights.TestLang.has(key + "_tip"), key);
        }
    }

    @Test
    void theLineTellsWhatHappened() {
        assertEquals("screen.wrights.tidy_ready", key(look(null)));
        assertEquals("screen.wrights.tidy_nothing", key(look(FINE)));
        assertEquals("screen.wrights.tidy_moved", key(look(new Result(3, 2, Trouble.NONE, ItemStack.EMPTY))));
        assertEquals("screen.wrights.tidy_moved_out", key(look(new Result(3, 0, Trouble.NONE, ItemStack.EMPTY))));
        assertEquals("screen.wrights.tidy_moved_in", key(look(new Result(0, 2, Trouble.NONE, ItemStack.EMPTY))));
        assertEquals("screen.wrights.tidy_moved_but", key(look(new Result(3, 2, Trouble.OFF, ItemStack.EMPTY))));
        assertEquals("screen.wrights.tidy_moved_but_out", key(look(new Result(3, 0, Trouble.OFF, ItemStack.EMPTY))));
        assertEquals("screen.wrights.tidy_moved_but_in", key(look(new Result(0, 2, Trouble.OFF, ItemStack.EMPTY))));
        for (Trouble trouble : Trouble.values()) {
            if (trouble != Trouble.NONE) {
                String key = "screen.wrights.tidy_trouble_" + trouble.id();
                if (!trouble.names()) {
                    // The others say the name of an item, and there are no items in a unit test.
                    assertEquals(key, key(look(new Result(0, 0, trouble, ItemStack.EMPTY))));
                }
                assertTrue(com.wrights.TestLang.has(key), key);
            }
        }
    }

    /** What a wright is out with, and what keeps them all home, is said before what came of the last time. */
    @Test
    void theLineTellsWhatTheWrightsDo() {
        var out = new com.wrights.tidy.TidyPort.Way(12, ItemStack.EMPTY, true);
        var in = new com.wrights.tidy.TidyPort.Way(13, ItemStack.EMPTY, false);
        going = new TidyView.Going(List.of(out), TidyWait.NONE, 0);
        assertEquals("screen.wrights.tidy_way_out", key(look(FINE)));
        assertFalse(TidyView.warns(look(FINE)));
        going = new TidyView.Going(List.of(in), TidyWait.NONE, 5);
        assertEquals("screen.wrights.tidy_way_in", key(look(null)));
        going = new TidyView.Going(List.of(in, out), TidyWait.NONE, 0);
        assertEquals("screen.wrights.tidy_way_both", key(look(null)));
        going = new TidyView.Going(List.of(), TidyWait.NONE, 5);
        assertEquals("screen.wrights.tidy_pile", key(look(null)));
        assertTrue(TidyView.warns(look(null)));
        for (TidyWait wait : TidyWait.values()) {
            going = new TidyView.Going(List.of(in), wait, 5);
            if (wait != TidyWait.NONE) {
                assertEquals("screen.wrights.tidy_wait_" + wait.id(), key(look(FINE)));
                assertTrue(com.wrights.TestLang.has("screen.wrights.tidy_wait_" + wait.id()) && TidyView.warns(look(FINE)), wait.id());
                list();
            }
        }
        for (String key : List.of("way_out", "way_in", "way_both", "row_out", "row_in", "pile")) {
            assertTrue(com.wrights.TestLang.has("screen.wrights.tidy_" + key), key);
        }
    }

    /** In the game's inventory: clear of the crafting squares, the button of the recipe book and the 27 places. */
    @Test
    void theButtonInTheInventoryCoversNothing() {
        Area button = new Area(TidyButton.X, TidyButton.Y, TidyButton.SIZE, TidyButton.SIZE);
        for (Area other : List.of(new Area(97, 17, 36, 36), new Area(149, 23, 26, 26), new Area(104, 61, 20, 18), new Area(76, 61, 18, 18), new Area(7, 83, 162, 76))) {
            assertFalse(button.x() < other.x() + other.w() && other.x() < button.x() + button.w() && button.y() < other.y() + other.h() && other.y() < button.y() + button.h(), other.toString());
        }
        assertTrue(button.x() + button.w() <= 172 && TidyButton.CREATIVE_X + TidyButton.SIZE <= 172 && TidyButton.CREATIVE_Y + TidyButton.SIZE <= 53);
    }

    private static Optional<GlobalPos> at(boolean here, int x) {
        return Optional.of(GlobalPos.of(here ? net.minecraft.world.level.Level.OVERWORLD : net.minecraft.world.level.Level.NETHER, new BlockPos(x, 64, 3)));
    }

    /** Each port, chest and digital storage has a line, and a click on one that is in this dimension shows it. */
    @Test
    void theStorageThatIsUsedIsListedAndShown() {
        uses = List.of(new Use(Kind.BOUND, Component.empty(), at(false, 1), 1, Problem.AWAY), new Use(Kind.CHESTS, Component.empty(), Optional.empty(), 3, Problem.OK),
                new Use(Kind.PORT, Component.literal("Base"), at(true, 7), 5, Problem.OK), new Use(Kind.DIGITAL, Component.empty(), Optional.empty(), 0, Problem.NET_OFF));
        assertEquals("screen.wrights.tidy_ready_ports", key(look(rules(), null, null, uses)));
        click("tidy_uses");
        assertNull(part("row_0").click(), "A chest in another dimension is shown");
        assertNull(part("row_1").click());
        assertNull(part("row_3").click());
        click("row_2");
        assertEquals("show 7, 64, 3", kept.did.getLast());
        List<TidyView.Row> rows = TidyView.uses(look(rules(), null, null, uses));
        assertEquals(List.of(true, false, false, true), rows.stream().map(TidyView.Row::warns).toList());
        click("tidy_uses");
        assertTrue(parts.all().stream().noneMatch(one -> one.id().startsWith("row_")), "It does not close");
        for (Kind kind : Kind.values()) {
            assertTrue(kind == Kind.PORT || com.wrights.TestLang.has("screen.wrights.tidy_use_" + kind.name().toLowerCase()), kind.name());
        }
        for (Problem problem : List.of(Problem.NO_CHEST, Problem.AWAY, Problem.CHEST_GONE, Problem.CHEST_SHUT, Problem.NET_OFF)) {
            assertTrue(com.wrights.TestLang.has("screen.wrights.tidy_use_" + problem.name().toLowerCase()), problem.name());
        }
        for (Trouble trouble : Trouble.values()) {
            assertTrue(trouble == Trouble.NONE || com.wrights.TestLang.has(((TranslatableContents) TidyView.why(trouble).getContents()).getKey()), trouble.name());
        }
    }

    /** After Tidy now each chest has a line. More than fit are on more pages, and every one is on one of them. */
    @Test
    void whereThingsWentIsListedOverSeveralPages() {
        List<Went> went = new ArrayList<>();
        for (int i = 0; i < 11; i++) {
            went.add(new Went(i == 3 ? Optional.empty() : at(true, i), Component.literal("Chest " + i), i % 2 == 0 ? 5 : 0, i % 3 == 0 || i % 2 == 1 ? 2 : 0, i < 5 ? Component.empty() : Component.literal("Dirt")));
        }
        click("place_4");
        click("tidy_now");
        last = new Result(30, 14, Trouble.NONE, ItemStack.EMPTY, went, List.of());
        java.util.Set<String> shown = new java.util.HashSet<>();
        for (int page = 0; page < 3; page++) {
            list();
            for (MenuParts.Part part : parts.all().stream().filter(one -> one.id().startsWith("row_")).toList()) {
                shown.add(part.tip().getString().split("\n")[0]);
            }
            click("tidy_more");
        }
        assertEquals(11, shown.size(), shown.toString());
        last = new Result(5, 0, Trouble.NONE, ItemStack.EMPTY, went.subList(0, TidyView.ROWS), List.of());
        list();
        assertEquals(TidyView.ROWS, parts.all().stream().filter(one -> one.id().startsWith("row_")).count());
        assertTrue(parts.all().stream().noneMatch(one -> one.id().equals("tidy_more")));
        click("place_4");
        assertTrue(parts.all().stream().noneMatch(one -> one.id().startsWith("row_")), "The list lies on the picked place");
    }

    private static String key(TidyView.Look look) {
        return ((TranslatableContents) TidyView.line(look).getContents()).getKey();
    }
}
