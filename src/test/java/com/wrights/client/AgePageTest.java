package com.wrights.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.network.chat.contents.TranslatableContents;

import org.junit.jupiter.api.Test;

import com.wrights.research.Ages;
import com.wrights.research.Breakthrough.Status;

class AgePageTest {
    private static Status status(int age, int blocks, boolean flown, int found, int cores, int metal, int levels, boolean free) {
        return new Status(age, new Ages.Goals(blocks, 500, flown, found, 12, true), cores, metal, 8, levels, 15, free);
    }

    private static void check(String key, boolean on, Status status) {
        var button = AgePage.button(status, true);
        assertEquals("screen.wrights.age_" + key, ((TranslatableContents) button.text().getContents()).getKey());
        assertEquals(on, button.on());
    }

    @Test
    void theButtonSaysTheFirstThingMissing() {
        check("need_blocks", false, status(2, 499, false, 0, 0, 0, 0, false));
        check("need_wright", false, status(2, 500, false, 0, 0, 0, 0, false));
        check("need_projects", false, status(2, 500, true, 11, 0, 0, 0, false));
        check("need_lab", false, new Status(2, new Ages.Goals(500, 500, true, 12, 12, false), 1, 8, 8, 15, 15, false));
        check("need_core", false, status(2, 500, true, 12, 0, 0, 0, false));
        check("need_metal", false, status(2, 500, true, 12, 1, 7, 0, false));
        check("need_levels", false, status(2, 500, true, 12, 1, 8, 14, false));
        check("open", true, status(2, 500, true, 12, 1, 8, 15, false));
    }

    @Test
    void creativePaysNothingButHasGoals() {
        check("open", true, status(2, 500, true, 12, 0, 0, 0, true));
        check("need_blocks", false, status(2, 0, true, 12, 0, 0, 0, true));
    }

    @Test
    void thereIsNoButtonInTheLastAgeOrInSomeoneElsesLab() {
        assertNull(AgePage.button(status(5, 500, true, 12, 1, 8, 15, false), true));
        assertNull(AgePage.button(status(2, 500, true, 12, 1, 8, 15, false), false));
    }

    @Test
    void theLevelLineTellsWhatIsKeptOrMissing() {
        var enough = AgePage.levels(status(2, 0, false, 0, 0, 0, 22, false));
        assertTrue(enough.on());
        assertEquals("screen.wrights.age_keep", ((TranslatableContents) enough.text().getContents()).getKey());
        assertEquals(java.util.List.of(15, 7), java.util.List.of(((TranslatableContents) enough.text().getContents()).getArgs()));
        var few = AgePage.levels(status(2, 0, false, 0, 0, 0, 9, false));
        assertFalse(few.on());
        assertEquals(java.util.List.of(6), java.util.List.of(((TranslatableContents) few.text().getContents()).getArgs()));
        assertEquals("screen.wrights.age_free", ((TranslatableContents) AgePage.levels(status(2, 0, false, 0, 0, 0, 0, true)).text().getContents()).getKey());
    }

    @Test
    void theBarCountsGoalsAndNeverMoreThanThereAre() {
        assertEquals(java.util.List.of(true, false, true), AgePage.goalsMet(status(1, 700, false, 14, 0, 0, 0, false)));
        assertEquals(java.util.List.of(true, true, true, false),
                AgePage.goalsMet(new Status(2, new Ages.Goals(500, 500, true, 12, 12, false), 1, 8, 8, 15, 15, false)), "The Ranger age asks for the lab too");
        assertTrue(AgePage.goalsMet(status(5, 0, false, 0, 0, 0, 0, false)).isEmpty(), "Nothing comes after the last age");
    }

    @Test
    void theBarNamesTheNextAge() {
        assertEquals("screen.wrights.lab_next_age", key(AgePage.bar(status(1, 0, false, 0, 0, 0, 0, false))));
        assertEquals("screen.wrights.lab_age_ready", key(AgePage.bar(status(1, 500, true, 12, 0, 0, 0, false))));
        assertEquals("research.wrights.age.apex", key(AgePage.bar(status(5, 0, false, 0, 0, 0, 0, false))));
    }

    private static String key(net.minecraft.network.chat.Component text) {
        return ((TranslatableContents) text.getContents()).getKey();
    }
}
