package com.wrights.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import net.minecraft.client.StringSplitter;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.contents.TranslatableContents;

import com.wrights.TestConfigs;
import com.wrights.TestLang;
import com.wrights.client.QuickEditLayout.Area;
import com.wrights.client.ResearchMapRules.Look;
import com.wrights.research.Ages;
import com.wrights.research.LabTeam.Wait;
import com.wrights.research.Research;
import com.wrights.research.ResearchNode;
import com.wrights.research.ResearchSet;

/** No card may cut what it says about a project: every one, at every level, laid out with the letters of the game. */
class ProjectCardTest {
    /** 1920 x 1080 at GUI scale 2, 3 and 4. */
    private static final int[][] SCREENS = {{960, 540}, {640, 360}, {480, 270}};
    /** How far each letter of the game moves the next one, from the space to "~". The game's own picture of them is not here in a unit test. */
    private static final String WIDTHS = "42466662444626266666666666225656766666666466666666666666666464663666665662653666666646666664247";
    private static final StringSplitter LETTERS = letters();

    @BeforeEach
    @AfterEach
    void standard() {
        TestConfigs.fresh();
    }

    private static StringSplitter letters() {
        return new StringSplitter((c, style) -> {
            assertTrue(c >= ' ' && c < ' ' + WIDTHS.length(), "No width for " + Character.toString(c));
            return WIDTHS.charAt(c - ' ') - '0';
        });
    }

    private static int lines(Component text, float room, float scale) {
        return LETTERS.splitLines(TestLang.text(text), (int) (room / scale), Style.EMPTY).size();
    }

    /** What the owner can have when a project is looked at: nothing it needs, one of those, or all, and each of its own levels. */
    private static Set<ResearchSet> found(ResearchNode node) {
        Set<ResearchSet> sets = new LinkedHashSet<>();
        for (int level = 0; level <= node.levels(); level++) {
            ResearchSet own = level == 0 ? ResearchSet.EMPTY : ResearchSet.EMPTY.with(node, level);
            sets.add(own);
            ResearchSet all = own;
            for (ResearchNode need : node.needs()) {
                sets.add(own.with(need));
                all = all.with(need);
            }
            sets.add(all);
        }
        return sets;
    }

    private interface Check {
        void of(ResearchMapRules rules, ResearchNode node, Look look, Component about, String what);
    }

    private static void each(Check check) {
        for (ResearchNode node : ResearchNode.values()) {
            for (ResearchSet mask : found(node)) {
                for (ResearchNode on : new ResearchNode[] {null, node}) {
                    var rules = new ResearchMapRules(mask, Ages.LAST, on, List.of(), true, Wait.NOTHING, Ages.LAST);
                    Look look = rules.look(node);
                    Component about = look == Look.UNKNOWN ? ResearchPage.needsFirst(rules, node) : Research.about(node, mask);
                    check.of(rules, node, look, about, node.id() + " " + rules.level(node) + "/" + node.levels() + " " + look + ": " + TestLang.text(about));
                }
            }
        }
    }

    @Test
    void theLabTellsAllAboutAProject() {
        Set<String> cut = new LinkedHashSet<>();
        for (int[] screen : SCREENS) {
            Area card = ResearchLabLayout.of(screen[0], screen[1]).card();
            for (boolean power : new boolean[] {true, false}) {
                each((rules, node, look, about, what) -> {
                    int lines = lines(about, card.w() - 16, ProjectCard.SMALL);
                    var at = ProjectCard.lab(card, node.leveled(), look == Look.FOUND, power, lines, node.opens().size());
                    if (lines > at.lines()) {
                        cut.add(screen[0] + " wide, " + (power ? "with" : "without") + " power, " + lines + " lines, room for " + at.lines() + ", " + what);
                    }
                    if (look == Look.FOUND && at.shown() < node.opens().size()) {
                        cut.add(screen[0] + " wide, tells " + at.shown() + " of " + node.opens().size() + " it unlocks, " + what);
                    }
                });
            }
        }
        assertEquals("", String.join("\n", cut));
    }

    @Test
    void theMenuTellsAllAboutAProject() {
        Set<String> cut = new LinkedHashSet<>();
        each((rules, node, look, about, what) -> {
            Component price = look == Look.FOUND ? null : LabPowerText.price(node);
            assertEquals(look != Look.FOUND, price != null);
            int lines = lines(about, ResearchPage.CARD.w() - 16, ProjectCard.SMALL);
            int room = ProjectCard.menuLines(node.leveled(), price != null);
            if (lines > room) {
                cut.add(lines + " lines, room for " + room + ", " + what);
            }
        });
        assertEquals("", String.join("\n", cut));
    }

    @Test
    void everyNameFits() {
        List<String> cut = new ArrayList<>();
        for (ResearchNode node : ResearchNode.values()) {
            Component name = Research.name(node);
            assertTrue(name.getContents() instanceof TranslatableContents words && TestLang.has(words.getKey()), node.id());
            for (int[] screen : SCREENS) {
                if (lines(name, ResearchLabLayout.of(screen[0], screen[1]).card().w() - 56, ProjectCard.TITLE) > ProjectCard.NAME_LINES) {
                    cut.add("lab, " + screen[0] + " wide: " + TestLang.text(name));
                }
            }
            if (lines(name, ResearchPage.CARD.w() - 68, ProjectCard.SMALL) > ProjectCard.NAME_LINES) {
                cut.add("menu: " + TestLang.text(name));
            }
        }
        assertEquals(List.of(), cut);
    }

    /** The rows on a card, from the top: the words, what it opens, the samples, the power, the button. */
    @Test
    void theRowsDoNotMeet() {
        for (int[] screen : SCREENS) {
            Area card = ResearchLabLayout.of(screen[0], screen[1]).card();
            for (int lines = 1; lines < 9; lines++) {
                for (int opening = 0; opening < 6; opening++) {
                    for (int kind = 0; kind < 8; kind++) {
                        boolean found = (kind & 1) != 0;
                        boolean power = (kind & 2) != 0;
                        var at = ProjectCard.lab(card, (kind & 4) != 0, found, power, lines, opening);
                        float end = at.top() + Math.min(lines, at.lines()) * ProjectCard.LINE;
                        float next = at.opens() != ProjectCard.Opens.NONE ? at.opensAt() : found ? card.y() + card.h() - 27 : at.samples();
                        assertTrue(end <= next, at + " with " + lines);
                        assertTrue(found || at.samples() + 10 <= (power ? at.price() : card.y() + card.h() - 27), at.toString());
                        assertTrue(!power || found || at.price() + 10 <= card.y() + card.h() - 27, at.toString());
                    }
                }
            }
        }
    }
}
