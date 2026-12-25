package com.wrights.power;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.wrights.TestLang;

/** No status text in the window of a generator may need more lines than it has room for: the next line down is another text. */
class StatusRoomTest {
    /** How wide the game's own letters are, with the gap after each. Every one that is not listed is 6. */
    private static final Map<Character, Integer> NARROW = Map.ofEntries(Map.entry(' ', 4), Map.entry('!', 2), Map.entry('"', 4), Map.entry('\'', 2),
            Map.entry('(', 4), Map.entry(')', 4), Map.entry('*', 4), Map.entry(',', 2), Map.entry('.', 2), Map.entry(':', 2), Map.entry(';', 2),
            Map.entry('<', 5), Map.entry('>', 5), Map.entry('@', 7), Map.entry('I', 4), Map.entry('[', 4), Map.entry(']', 4), Map.entry('`', 3),
            Map.entry('f', 5), Map.entry('i', 2), Map.entry('k', 5), Map.entry('l', 3), Map.entry('t', 4), Map.entry('{', 4), Map.entry('|', 2),
            Map.entry('}', 4), Map.entry('~', 7));
    /** The largest number a setting lets a generator show, written as the window writes it. */
    private static final String MOST = "1,000,000,000";

    private static int width(String text) {
        return text.chars().map(letter -> {
            assertTrue(letter >= ' ' && letter <= '~', "a letter this test cannot measure: " + (char) letter);
            return NARROW.getOrDefault((char) letter, 6);
        }).sum();
    }

    /** Breaks a text between words as the game does. */
    private static List<String> wrap(String text, int room) {
        List<String> lines = new ArrayList<>();
        String line = "";
        for (String word : text.split(" ")) {
            String longer = line.isEmpty() ? word : line + " " + word;
            if (line.isEmpty() || width(longer) <= room) {
                line = longer;
            } else {
                lines.add(line);
                line = word;
            }
        }
        lines.add(line);
        return lines;
    }

    @Test
    void thereIsRoomForTwoLines() {
        assertEquals(2, StatusRoom.LINES);
        assertEquals(200, StatusRoom.WIDTH);
        // The last line ends above the line that says what the generator holds.
        assertTrue(StatusRoom.FIRST_LINE + StatusRoom.LINES * StatusRoom.LINE_HEIGHT
                <= com.wrights.menu.CoalGeneratorMenu.POWER_Y - com.wrights.menu.CoalGeneratorMenu.FUEL_Y);
    }

    @Test
    void theMeasureAgreesWithTheGameOnTheTextThatOnceLayOverTheNextLine() {
        assertEquals(List.of("Waiting: nothing takes its power. Place it", "beside a Wrightport or use an Energy", "Cable"),
                wrap("Waiting: nothing takes its power. Place it beside a Wrightport or use an Energy Cable", StatusRoom.WIDTH));
    }

    @Test
    void everyStatusOfBothGeneratorsFits() {
        for (String generator : List.of("coal_generator", "crystal_generator")) {
            for (String status : List.of("burning", "no_fuel", "full", "off")) {
                String key = "screen.wrights." + generator + "_" + status;
                assertTrue(TestLang.has(key), key);
                // The Crystal Generator names its fuel and the time left; the longest of both.
                String text = TestLang.text(generator.startsWith("crystal") ? net.minecraft.network.chat.Component.translatable(key, "Resonance Crystal", "59:59")
                        : net.minecraft.network.chat.Component.translatable(key, MOST));
                List<String> lines = wrap(text, StatusRoom.WIDTH);
                assertTrue(lines.size() <= StatusRoom.LINES, key + " needs " + lines.size() + " lines: " + lines);
                lines.forEach(line -> assertTrue(width(line) <= StatusRoom.WIDTH, key + " has a word too long for a line: " + line));
            }
        }
    }

    @Test
    void aTextThatIsTooLongIsCutAndNeverDrawnOverTheNextLine() {
        assertEquals(List.of("one", "two"), StatusRoom.held(List.of("one", "two", "three")));
        assertEquals(List.of("one"), StatusRoom.held(List.of("one")));
        assertEquals(List.of(), StatusRoom.held(List.of()));
    }
}
