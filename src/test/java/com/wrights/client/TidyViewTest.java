package com.wrights.client;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.item.ItemStack;

import org.junit.jupiter.api.Test;

import com.wrights.client.QuickEditLayout.Area;
import com.wrights.tidy.InventoryTidy.Result;
import com.wrights.tidy.InventoryTidy.Trouble;
import com.wrights.tidy.TidyRules;
import com.wrights.tidy.TidyRules.Mode;
import com.wrights.tidy.TidyRules.Place;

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
    }

    private final Kept kept = new Kept();
    private final TidyView view = new TidyView(kept);
    private final MenuParts parts = new MenuParts();

    /** As it is for a player who opens the page with nothing on them. */
    private static TidyRules rules() {
        return TidyRules.first(java.util.Collections.nCopies(TidyRules.PLACES, ItemStack.EMPTY));
    }

    static TidyView.Look look(Result done) {
        return look(rules(), done);
    }

    private static TidyView.Look look(TidyRules rules, Result done) {
        return new TidyView.Look(rules, slot -> ItemStack.EMPTY, 0, done, FINE);
    }

    private void list() {
        parts.clear();
        view.parts(parts, look(kept.rules, null), () -> kept.did.add("close"));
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
        assertFalse(rules.auto());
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
        click("tidy_auto");
        click("tidy_tools");
        assertEquals(List.of("now", "INVENTORY false", "HOTBAR false", "AUTO true", "TOOLS false"), kept.did);
    }

    @Test
    void theLineTellsWhatHappened() {
        assertEquals("screen.wrights.tidy_ready", key(look(null)));
        assertEquals("screen.wrights.tidy_nothing", key(look(FINE)));
        assertEquals("screen.wrights.tidy_moved", key(look(new Result(3, 0, Trouble.NONE, ItemStack.EMPTY))));
        assertEquals("screen.wrights.tidy_moved_but", key(look(new Result(3, 0, Trouble.OFF, ItemStack.EMPTY))));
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

    private static String key(TidyView.Look look) {
        return ((TranslatableContents) TidyView.line(look).getContents()).getKey();
    }
}
