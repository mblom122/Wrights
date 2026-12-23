package com.wrights.release;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.stream.Stream;

import javax.imageio.ImageIO;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

import static org.junit.jupiter.api.Assertions.*;

/** The platings, Lift Coil, Swarm Thread and Resonance Crystal have a name, a tooltip, a model and a texture. */
class PartMaterialsTest {
    private static JsonObject json(String path) throws IOException {
        try (var stream = PartMaterialsTest.class.getResourceAsStream(path)) {
            assertNotNull(stream, path);
            return JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    @TestFactory
    Stream<DynamicTest> looks() {
        return Stream.of("copper_plating", "iron_plating", "gold_plating", "obsidian_plating", "netherite_plating",
                "lift_coil", "swarm_thread", "resonance_crystal").map(id -> DynamicTest.dynamicTest(id, () -> {
            JsonObject lang = json("/assets/wrights/lang/en_us.json");
            for (String key : new String[] {"item.wrights." + id, "item.wrights." + id + ".use"}) {
                assertTrue(lang.has(key) && !lang.get(key).getAsString().isBlank(), key);
            }
            JsonObject model = json("/assets/wrights/models/item/" + id + ".json");
            assertFalse(model.getAsJsonArray("elements").isEmpty());
            for (var texture : model.getAsJsonObject("textures").entrySet()) {
                String name = texture.getValue().getAsString();
                assertEquals("wrights:item/part/" + id, name);
                String path = "/assets/wrights/textures/item/part/" + id + ".png";
                try (var stream = getClass().getResourceAsStream(path)) {
                    assertNotNull(stream, path);
                    assertNotNull(ImageIO.read(stream), path);
                }
            }
        }));
    }
}
