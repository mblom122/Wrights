package com.wrights.client;

import com.wrights.research.ResearchSet;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.wrights.TestConfigs;
import com.wrights.client.QuickEditLayout.Area;
import com.wrights.research.Ages;
import com.wrights.research.Research;
import com.wrights.research.ResearchNode;
import com.wrights.research.ResearchNode.Branch;

import static com.wrights.client.ToolPageTest.part;
import static com.wrights.client.ToolPageTest.parts;
import static org.junit.jupiter.api.Assertions.*;

class ResearchPageTest {
    private final ResearchPage page = new ResearchPage(() -> new ResearchMapRules(ResearchSet.EMPTY, 1, null, List.of(), true, com.wrights.research.LabTeam.Wait.NOTHING, Ages.LAST));

    @BeforeEach
    void fresh() {
        TestConfigs.fresh();
    }

    private void click(double x, double y) {
        part(parts(page), "map").drag().to(x, y, true);
        page.released(x, y);
        page.map().tick(100);
    }

    @Test
    void everythingFits() {
        MenuChecks.page(parts(page).all());
        for (ResearchNode node : ResearchNode.values()) {
            page.show(node);
            page.map().tick(100);
            MenuChecks.page(parts(page).all());
            assertTrue(ResearchPage.MAP.has(page.map().sx(node), page.map().sy(node)) && !ResearchPage.CARD.has(page.map().sx(node), page.map().sy(node)), node + " is hidden");
        }
    }

    /** Text on the map is left out where something lies over it, so the map has to know of every button. */
    @Test
    void theMapKnowsWhatLiesOverIt() {
        for (boolean whole : new boolean[] {true, false}) {
            page.map().showAll(true);
            if (!whole) {
                parts(page);
                page.show(ResearchNode.MINING);
                page.map().tick(100);
            }
            List<Area> over = ResearchPage.overMap(whole, !whole);
            for (MenuParts.Part part : parts(page).all()) {
                Area at = part.area();
                boolean onMap = at.x() < ResearchPage.MAP.x() + ResearchPage.MAP.w() && at.x() + at.w() > ResearchPage.MAP.x() && at.y() < ResearchPage.MAP.y() + ResearchPage.MAP.h() && at.y() + at.h() > ResearchPage.MAP.y();
                boolean onCard = !whole && at.x() >= ResearchPage.CARD.x() && at.y() >= ResearchPage.CARD.y();
                assertTrue(part.id().equals("map") || !onMap || onCard || over.contains(at), part.id() + " lies over the map");
            }
        }
    }

    @Test
    void textIsCoveredWhenAnyOfItIs() {
        List<Area> over = List.of(new Area(24, 200, 76, 17));
        assertTrue(ResearchMap.covered(over, new ResearchMapLayout.Box(90, 210, 40, 9)));
        assertTrue(ResearchMap.covered(over, new ResearchMapLayout.Box(30, 192, 40, 9)));
        assertFalse(ResearchMap.covered(over, new ResearchMapLayout.Box(100, 200, 40, 9)), "beside it");
        assertFalse(ResearchMap.covered(over, new ResearchMapLayout.Box(30, 191, 40, 9)), "over it");
        assertFalse(ResearchMap.covered(List.of(), new ResearchMapLayout.Box(30, 200, 40, 9)));
    }

    @Test
    void aSliceOpensAndClosesFromItsName() {
        for (Branch branch : ResearchNode.slices()) {
            part(parts(page), "slice/" + branch).click().run();
            assertEquals(branch, page.map().slice());
            part(parts(page), "slice/" + branch).click().run();
            assertTrue(page.map().whole());
        }
    }

    @Test
    void aClickPicksAProjectAndADragDoesNot() {
        parts(page);
        page.map().open(ResearchNode.MINING, 0, true);
        double x = page.map().sx(ResearchNode.MINING);
        double y = page.map().sy(ResearchNode.MINING);
        click(x, y);
        assertEquals(ResearchNode.MINING, page.selected());
        part(parts(page), "close").click().run();
        assertNull(page.selected());
        x = page.map().sx(ResearchNode.MINING);
        y = page.map().sy(ResearchNode.MINING);
        MenuParts.Drag drag = part(parts(page), "map").drag();
        drag.to(x, y, true);
        drag.to(x + 20, y, false);
        page.released(x + 20, y);
        assertNull(page.selected(), "that was a drag");
    }

    @Test
    void theWheelBelongsToTheMapButNotOverTheCard() {
        parts(page);
        Area card = ResearchPage.CARD;
        page.show(ResearchNode.MINING);
        assertFalse(page.wheel(card.x() + 5, card.y() + 5, 1));
        assertTrue(page.wheel(60, 100, 1));
        assertFalse(page.wheel(5, 5, 1), "outside the map");
    }

    @Test
    void whatTheServerToldIsShown() {
        try {
            Research.acceptClient(ResearchSet.of(ResearchNode.MINING), 2);
            ResearchMapRules rules = ResearchPage.found();
            assertEquals(ResearchSet.of(ResearchNode.MINING), rules.mask());
            assertEquals(2, rules.age());
        } finally {
            Research.acceptClient(ResearchSet.EMPTY, 1);
        }
    }

    /** Whether a project and its longest name are in the part of the map that nothing covers. */
    private boolean read(ResearchNode node) {
        double x = page.map().sx(node);
        double y = page.map().sy(node);
        var name = MapMarks.name(x, y, 1.08, 1, 500);
        Area map = ResearchPage.MAP;
        return name.left() >= map.x() && name.right() <= map.x() + map.w() && y - 32 >= map.y() - 2 && name.bottom() <= map.y() + map.h() - 20;
    }

    /**
     * The second pass of {@code ResearchMap.open}: the map keeps more room for a name than the name takes on the screen, so two
     * projects can be read at once that {@code ResearchMapLayout.part} finds no window for. Here with places of its own, so it
     * holds however the map is laid out.
     */
    @Test
    void oneMoreProjectIsShownWhenItsNameReallyFits() {
        Area map = ResearchPage.MAP;
        double zoom = 1.0086;
        // A slice at the lower left, as Ports: two projects 105 apart in height need 167 with the room of their names, and 161 as drawn.
        var upper = new ResearchMapLayout.Spot(-470, 48);
        var lower = new ResearchMapLayout.Spot(-407, 153);
        var far = new ResearchMapLayout.Spot(-124, 285);
        double[] middle = ResearchMap.readable(List.of(lower, far, upper), zoom, map, 1);
        assertNotNull(middle, "Two fit and only one was shown");
        int read = 0;
        for (var spot : List.of(upper, lower, far)) {
            double x = map.x() + map.w() / 2.0 + (spot.x() - middle[0]) * zoom;
            double y = map.y() + map.h() / 2.0 + (spot.y() - middle[1]) * zoom;
            var name = MapMarks.name(x, y, zoom, 1, 500);
            if (name.left() >= map.x() && name.right() <= map.x() + map.w() && y - 32 >= map.y() - 2 && name.bottom() <= map.y() + map.h() - 20) {
                read++;
            }
        }
        assertEquals(2, read);
        assertNull(ResearchMap.readable(List.of(lower, far, upper), zoom, map, 2), "No view shows all three");
        // Too far apart for one window: nothing better than what was there.
        assertNull(ResearchMap.readable(List.of(upper, far), zoom, map, 1));
    }

    @Test
    void aSliceOpensWhereNamesCanBeRead() {
        for (Branch branch : ResearchNode.slices()) {
            for (int age = 1; age <= Ages.LAST; age++) {
                int now = age;
                var mask = ResearchSet.of(java.util.Arrays.stream(ResearchNode.values()).filter(node -> node.age() < now).toArray(ResearchNode[]::new));
                var rules = new ResearchMapRules(mask, age, null, List.of(), true, com.wrights.research.LabTeam.Wait.NOTHING, Ages.LAST);
                parts(page);
                page.map().open(branch, rules, true);
                assertEquals(1F, page.map().names(), branch + " in age " + age);
                List<ResearchNode> ready = java.util.Arrays.stream(ResearchNode.values()).filter(node -> node.branch() == branch && rules.ready(node)).toList();
                if (!ready.isEmpty()) {
                    long seen = ready.stream().filter(this::read).count();
                    long most = 0;
                    for (int x = -444; x < 444; x += 12) {
                        for (int y = -188; y < 188; y += 12) {
                            page.map().open(branch, rules, true);
                            page.map().drag(x, y);
                            most = Math.max(most, ready.stream().filter(this::read).count());
                        }
                    }
                    assertTrue(seen >= 1 && seen >= most, branch + " in age " + age + " shows " + seen + " and could show " + most + " of " + ready);
                }
            }
        }
    }

    @Test
    void theHintToDragGoesWhenTheMapIsMoved() {
        parts(page);
        page.map().showAll(true);
        page.map().drag(5, 5);
        assertFalse(com.wrights.WrightsClientConfig.mapMoved(), "all of it was seen");
        page.map().open(Branch.WRIGHTS, ResearchPage.found(), true);
        page.map().drag(5, 5);
        assertTrue(com.wrights.WrightsClientConfig.mapMoved());
    }

    @Test
    void zoomingFreelyChoosesNoSlice() {
        parts(page);
        page.map().open(Branch.WRIGHTS, ResearchPage.found(), true);
        assertTrue(page.wheel(60, 100, 1));
        assertNull(page.map().slice());
        assertFalse(page.map().whole());
        page.wheel(60, 100, -50);
        assertTrue(page.map().whole(), "all the way out is the whole map");
    }

    @Test
    void theWheelGoesInFromTheWholeMapWithoutChoosing() {
        parts(page);
        page.wheel(200, 100, 1);
        page.map().tick(100);
        assertFalse(page.map().whole());
        assertNull(page.map().slice());
    }

    @Test
    void namesDependOnTheZoomAlone() {
        parts(page);
        float before = -1;
        for (int i = 0; i < 30; i++) {
            float names = page.map().names();
            for (int k = 0; k < 5; k++) {
                page.map().drag(k * 31 - 60, 40 - k * 17);
                assertEquals(names, page.map().names());
            }
            assertTrue(names >= before);
            before = names;
            page.wheel(200, 100, 1);
            page.map().tick(100);
        }
        assertEquals(1F, before);
    }

    @Test
    void everySliceTellsWhatItIsFor() {
        for (Branch branch : Branch.values()) {
            var tip = ResearchMap.tip(branch, ResearchPage.found(), false);
            assertEquals(4, tip.size());
            assertEquals(ResearchMap.color(branch) & 0xFFFFFF, tip.get(0).getStyle().getColor().getValue());
        }
    }
}
