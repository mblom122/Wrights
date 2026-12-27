package com.wrights.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

class RecentModesTest {
    private final RecentModes modes = new RecentModes();
    private final Set<String> gone = new HashSet<>();

    private boolean usable(String path) {
        return !gone.contains(path);
    }

    private void used(String... paths) {
        for (String path : paths) {
            modes.use(path);
        }
    }

    private List<String> list() {
        return modes.list("", this::usable);
    }

    /** That many presses and then Shift let go, as the game does it. */
    private String press(int times) {
        for (int i = 0; i < times; i++) {
            modes.step(1, "", this::usable);
        }
        String path = modes.take(this::usable);
        if (path != null) {
            modes.use(path);
        }
        return path;
    }

    @Test
    void onePressIsTheOneBeforeAndTheOneThatWasLeftComesSecond() {
        used("a", "b", "c", "d");
        assertEquals("c", press(1));
        assertEquals(List.of("c", "d", "b", "a"), list());
        assertEquals("d", press(1));
        assertEquals(List.of("d", "c", "b", "a"), list());
    }

    @Test
    void theSameFourGoRoundForEver() {
        used("a", "b", "c", "d");
        for (String next : List.of("a", "b", "c", "d", "a", "b", "c", "d", "a")) {
            assertEquals(next, press(3));
            assertEquals(4, list().size());
        }
    }

    @Test
    void pressingPastTheLastOneComesBackToTheToolInUse() {
        used("a", "b", "c");
        assertEquals("c", press(3));
        assertEquals("b", press(4));
        assertEquals(List.of("b", "c", "a"), list());
    }

    @Test
    void theScrollWheelGoesBothWays() {
        used("a", "b", "c");
        assertTrue(modes.step(1, "", this::usable));
        assertTrue(modes.step(1, "", this::usable));
        assertEquals("a", modes.marked());
        modes.step(-1, "", this::usable);
        assertEquals("b", modes.marked());
        modes.step(-1, "", this::usable);
        modes.step(-1, "", this::usable);
        assertEquals("a", modes.marked());
    }

    /** Scrolled to in the menu and then the key: back to the tool from before, and what was scrolled to does not count. */
    @Test
    void afterTheScrollWheelTheKeyGoesBackToWhereItStarted() {
        used("a", "b");
        assertEquals(List.of("x", "b", "a"), modes.list("x", this::usable));
        assertEquals(List.of("a", "b"), modes.list("a", this::usable));
        modes.step(1, "x", this::usable);
        assertEquals("b", modes.take(this::usable));
        modes.use("b");
        assertEquals(List.of("b", "a"), list());
    }

    @Test
    void shiftAloneNeverSwitches() {
        used("a", "b");
        assertNull(press(0));
        modes.step(1, "", this::usable);
        modes.cancel();
        assertNull(press(0));
        assertEquals(List.of("b", "a"), list());
    }

    @Test
    void withNoOtherToolThereIsNothingToMark() {
        assertFalse(modes.step(1, "", this::usable));
        used("a", "");
        assertFalse(modes.step(1, "", this::usable));
        assertNull(modes.marked());
        used("b");
        gone.add("a");
        assertFalse(modes.step(1, "", this::usable));
    }

    @Test
    void whatIsLockedOrGoneIsSkippedAndComesBack() {
        used("a", "b", "c", "d");
        gone.add("c");
        assertEquals(List.of("d", "b", "a"), list());
        assertEquals("b", press(1));
        gone.clear();
        assertEquals(List.of("b", "d", "c", "a"), list());
    }

    /** It can be locked between the press and the moment Shift is let go. */
    @Test
    void aToolThatWentAwayMeanwhileIsNotTaken() {
        used("a", "b");
        modes.step(1, "", this::usable);
        gone.add("a");
        assertNull(modes.take(this::usable));
        assertNull(modes.marked());
    }

    @Test
    void theToolInUseAndTheFourBeforeItAreShown() {
        used("a", "b", "c", "d", "e", "f", "g");
        assertEquals(List.of("g", "f", "e", "d", "c"), list());
        gone.addAll(List.of("f", "e"));
        assertEquals(List.of("g", "d", "c", "b", "a"), list());
    }

    @Test
    void aToolThatIsOnlyPassedOverDoesNotCount() {
        used("a");
        for (String passed : List.of("b", "b", "c", "c", "c", "d")) {
            modes.watch(passed);
        }
        assertEquals(List.of("a"), list());
        for (int i = 0; i < RecentModes.SETTLED; i++) {
            modes.watch("d");
        }
        assertEquals(List.of("d", "a"), list());
        // Looked at on and on it stays where it is.
        for (int i = 0; i < 100; i++) {
            modes.watch("d");
        }
        assertEquals(List.of("d", "a"), list());
    }
}
