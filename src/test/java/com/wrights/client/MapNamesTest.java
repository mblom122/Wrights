package com.wrights.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.junit.jupiter.api.Test;

import com.wrights.client.ResearchMapLayout.Project;
import com.wrights.research.Ages;
import com.wrights.research.ResearchNode;
import com.wrights.research.ResearchNode.Branch;

class MapNamesTest {
    private static List<Project> projects() {
        return new ArrayList<>(List.of(ResearchNode.values()).stream().map(Project::of).toList());
    }

    /** Each name's width in the game's font, rather too wide than too narrow. */
    private static Map<String, Integer> widths() throws Exception {
        JsonObject lang;
        try (var in = new InputStreamReader(MapNamesTest.class.getResourceAsStream("/assets/wrights/lang/en_us.json"), "UTF-8")) {
            lang = JsonParser.parseReader(in).getAsJsonObject();
        }
        Map<String, Integer> widths = new HashMap<>();
        for (var node : ResearchNode.values()) {
            widths.put(node.id(), 6 * lang.get(node.nameKey()).getAsString().length());
        }
        return widths;
    }

    /** All names at that zoom, with the middle of the map at 0, 0 and every project known. */
    private static Map<String, MapNames.Box> names(List<Project> projects, double zoom, List<MapNames.Box> taken) throws Exception {
        var map = ResearchMapLayout.place(projects);
        var widths = widths();
        List<MapNames.Wish<String>> wishes = new ArrayList<>();
        for (Project project : projects) {
            var at = map.at(project.id());
            wishes.add(MapNames.wish(project.id(), at.x() * zoom, at.y() * zoom, 21 * zoom, zoom, widths.getOrDefault(project.id(), 96), 11, false, 3));
        }
        return MapNames.place(wishes, taken);
    }

    private static void apart(Map<String, MapNames.Box> names) {
        for (var one : names.entrySet()) {
            for (var other : names.entrySet()) {
                assertTrue(one.getKey().equals(other.getKey()) || !one.getValue().meets(other.getValue()), one + " is over " + other);
            }
        }
    }

    @Test
    void everyProjectHasItsNameWhenTheMapOpens() throws Exception {
        var projects = projects();
        var map = ResearchMapLayout.place(projects);
        List<MapNames.Box> rings = new ArrayList<>();
        for (int age = Ages.FIRST; age <= Ages.LAST; age++) {
            rings.add(new MapNames.Box(-40, map.ring(age).ry() * MapNames.OPEN_ZOOM - 6, 80, 11));
        }
        rings.add(new MapNames.Box(-48, 14, 96, 11));
        var names = names(projects, MapNames.OPEN_ZOOM, rings);
        for (Project project : projects) {
            assertNotNull(names.get(project.id()), project.id() + " has no name");
        }
    }

    @Test
    void namesNeverLieOnEachOther() throws Exception {
        for (double zoom : new double[] {MapView.MIN_ZOOM, 0.7, 1.0}) {
            apart(names(projects(), zoom, List.of()));
            for (Branch branch : Branch.values()) {
                var more = projects();
                for (int i = 0; i < 12; i++) {
                    more.add(new Project("extra_" + i, branch, 1 + i % 5, List.of()));
                }
                apart(names(more, zoom, List.of()));
            }
        }
    }

    @Test
    void aNameIsNeverTooSmallToRead() {
        assertEquals(MapNames.SMALLEST, MapNames.scale(MapView.MIN_ZOOM));
        assertEquals(MapNames.SMALLEST, MapNames.scale(0.7));
        assertTrue(MapNames.scale(1.5) > MapNames.scale(1.0));
    }

    @Test
    void theMostImportantNameStaysWhenThereIsNoRoom() {
        var wishes = List.of(MapNames.wish("found", 0, 0, 7, 0.35, 60, 11, false, 3), MapNames.wish("selected", 1, 0, 7, 0.35, 60, 0, false, 0));
        // Room for one name only: the places above, left and right are taken.
        var taken = List.of(new MapNames.Box(-200, -60, 400, 63), new MapNames.Box(-200, 20, 400, 60));
        var names = MapNames.place(wishes, taken);
        assertNotNull(names.get("selected"));
        assertFalse(names.containsKey("found"));
    }

    @Test
    void aNameMovesAsideBeforeItIsCut() {
        var wishes = List.of(MapNames.wish("one", 0, 0, 7, 0.35, 60, 0, false, 1), MapNames.wish("two", 20, 0, 7, 0.35, 60, 0, false, 2));
        assertEquals(2, MapNames.place(wishes, List.of()).size());
    }
}
