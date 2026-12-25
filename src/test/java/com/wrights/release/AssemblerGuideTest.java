package com.wrights.release;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** What the help says about building parts and materials is what the recipe files say. */
class AssemblerGuideTest {
    private static final Set<String> MORE = Set.of("copper_plating", "iron_plating", "gold_plating", "lift_coil", "swarm_thread");

    /** @param takes what goes in, by item id */
    private record Way(Map<String, Integer> takes, int gives, boolean basic) {
    }

    private final JsonObject lang = json(file("/assets/wrights/lang/en_us.json"));
    private final Map<String, Way> assembler = new TreeMap<>();
    private final Map<String, Way> table = new TreeMap<>();

    AssemblerGuideTest() throws IOException, URISyntaxException {
        List<Path> files;
        try (var walk = Files.walk(file("/data/wrights/recipe"))) {
            files = walk.filter(path -> path.toString().endsWith(".json")).toList();
        }
        for (Path path : files) {
            JsonObject recipe = json(path);
            String type = recipe.get("type").getAsString();
            Map<String, Integer> takes = new HashMap<>();
            if (type.equals("wrights:advanced_assembler")) {
                for (JsonElement each : recipe.getAsJsonArray("ingredients")) {
                    JsonObject stack = each.getAsJsonObject();
                    takes.merge(stack.get("id").getAsString(), stack.has("count") ? stack.get("count").getAsInt() : 1, Integer::sum);
                }
                put(assembler, recipe, takes, recipe.has("assembler") && recipe.get("assembler").getAsString().equals("basic"));
            } else if (type.equals("minecraft:crafting_shaped")) {
                for (JsonElement row : recipe.getAsJsonArray("pattern")) {
                    for (char c : row.getAsString().replace(" ", "").toCharArray()) {
                        JsonObject key = recipe.getAsJsonObject("key").getAsJsonObject(String.valueOf(c));
                        takes.merge(key.has("item") ? key.get("item").getAsString() : "#" + key.get("tag").getAsString(), 1, Integer::sum);
                    }
                }
                put(table, recipe, takes, false);
            }
        }
    }

    private static void put(Map<String, Way> into, JsonObject recipe, Map<String, Integer> takes, boolean basic) {
        JsonObject result = recipe.getAsJsonObject("result");
        String id = result.get("id").getAsString().replace("wrights:", "");
        assertNull(into.put(id, new Way(takes, result.has("count") ? result.get("count").getAsInt() : 1, basic)), id + " is made twice");
    }

    private static Path file(String path) throws URISyntaxException {
        var url = AssemblerGuideTest.class.getResource(path);
        assertNotNull(url, path);
        return Path.of(url.toURI());
    }

    private static JsonObject json(Path path) throws IOException {
        return JsonParser.parseString(Files.readString(path)).getAsJsonObject();
    }

    private String help(String key) {
        return lang.get("help.wrights.parts." + key).getAsString();
    }

    private String name(String id) {
        return lang.get((lang.has("item.wrights." + id) ? "item.wrights." : "block.wrights.") + id).getAsString();
    }

    private static boolean part(String id) {
        return id.contains("_mk");
    }

    /** "Ranger" for a part and "Copper" for a plating. */
    private String firstWord(String id) {
        return name(id).split(" ")[0];
    }

    @Test
    void theHelpNamesWhatEachAssemblerMakes() {
        String text = help("p_make");
        String basic = text.substring(text.indexOf("The Basic Assembler"), text.indexOf("The Advanced Assembler"));
        String advanced = text.substring(text.indexOf("The Advanced Assembler"));
        String only = help("p_advanced");
        assembler.forEach((id, way) -> {
            String in = way.basic() ? basic : part(id) ? advanced : only;
            assertTrue(in.contains(part(id) || id.endsWith("_plating") ? firstWord(id) : name(id)), id + " is not in: " + in);
            if (part(id) && !way.basic()) {
                assertFalse(basic.contains(firstWord(id)), id + " is said to be made in a Basic Assembler");
            }
        });
        assertTrue(assembler.keySet().stream().noneMatch(id -> id.endsWith("_mk1")), "A Scout part is made in an assembler");
        assertTrue(help("p_make_more").contains("Scout parts are made in a Crafting Table"));
    }

    @Test
    void theHelpNamesWhatOnlyAnAssemblerMakes() {
        Set<String> only = new TreeSet<>(assembler.keySet());
        only.removeAll(table.keySet());
        Set<String> expected = new TreeSet<>(Set.of("obsidian_plating", "netherite_plating", "fusion_core_module", "carry_module", "crystal_generator", "overdrive_core"));
        for (String part : List.of("chassis", "rotor", "fabricator", "core")) {
            for (int tier = 2; tier <= 5; tier++) {
                expected.add(part + "_mk" + tier);
            }
        }
        assertEquals(expected, only, "The Crafting Table recipes changed: see the texts that name it");
        assertTrue(help("p_make_more").contains("Parts from Ranger and up are made only in an assembler"));
        String text = help("p_advanced");
        String sentence = text.substring(text.indexOf("Only this assembler"));
        sentence = sentence.substring(0, sentence.indexOf('.'));
        for (String id : only) {
            assertEquals(!assembler.get(id).basic(), sentence.contains(firstWord(id)), id);
        }
    }

    @Test
    void anAssemblerGivesHalfAsMuchMoreOfTheMaterials() {
        Set<String> more = new TreeSet<>();
        assembler.forEach((id, way) -> {
            Way crafted = table.get(id);
            if (part(id)) {
                assertEquals(id.startsWith("rotor") ? 4 : 1, way.gives(), id);
            }
            if (crafted == null) {
                return;
            }
            // How many times the crafting grid is used for the same ingredients.
            int crafts = way.takes().values().iterator().next() / crafted.takes().get(way.takes().keySet().iterator().next());
            Map<String, Integer> same = new HashMap<>();
            crafted.takes().forEach((item, count) -> same.put(item, crafts * count));
            assertEquals(same, way.takes(), id);
            more.add(id);
            assertTrue(help("p_make_more").contains(id.equals("swarm_thread") ? way.gives() + " " + name(id) + " for what " + crafts * crafted.gives() + " cost"
                    : way.gives() + " Copper, Iron or Gold Plating or Lift Coils for what " + crafts * crafted.gives() + " cost"), id);
        });
        assertEquals(MORE, more);
        assertTrue(help("p_make_more").contains("Four rotors are one job"));
    }

    @Test
    void theTabsHaveOneNameEverywhere() {
        String tab = lang.get("screen.wrights.make_tab_make").getAsString();
        assertTrue(help("p_make").contains("The Basic Assembler has a " + tab + " tab"));
        for (String name : List.of("build", "storage")) {
            String advanced = lang.get("screen.wrights.advanced_" + name).getAsString();
            assertTrue(help("p_advanced").contains(advanced + " tab"), name);
        }
        for (String how : new ArrayList<>(List.of("made_in_", "can_be_made_in_", "more_in_"))) {
            assertTrue(lang.has("item.wrights." + how + "basic") && lang.has("item.wrights." + how + "advanced"), how);
        }
    }
}
