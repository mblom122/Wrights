package com.wrights.release;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.wrights.client.HelpTopics;
import com.wrights.drone.Loadout;
import com.wrights.drone.PartSlot;
import com.wrights.drone.WrightTier;
import com.wrights.research.ResearchNode;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import static org.junit.jupiter.api.Assertions.*;

class PlayerGuideTest {
    private static JsonObject resource(String path) throws IOException {
        try (var stream = PlayerGuideTest.class.getResourceAsStream(path)) {
            assertNotNull(stream, path);
            return JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    private final JsonObject lang = resource("/assets/wrights/lang/en_us.json");

    PlayerGuideTest() throws IOException {}

    private String text(String key) {
        assertTrue(lang.has(key), key);
        String value = lang.get(key).getAsString();
        assertFalse(value.isBlank(), key);
        return value;
    }

    @TestFactory
    Stream<DynamicTest> helpPages() {
        return Stream.of(HelpTopics.TOPICS).map(topic -> DynamicTest.dynamicTest(topic.id(), () -> {
            text(topic.navKey());
            String prefix = "help.wrights." + topic.id() + ".";
            text(prefix + "lead");
            var lines = HelpTopics.lines(topic.id());
            assertTrue(lines.length > 1);
            for (var line : lines) {
                if (line.kind().equals("K")) {
                    assertFalse(line.text().isBlank());
                } else {
                    assertTrue(line.text().startsWith(prefix), line.text());
                    text(line.text());
                }
            }
        }));
    }

    @Test
    void researchNamesAndDescriptions() {
        for (var node : ResearchNode.values()) {
            text(node.group().nameKey());
            text(node.nameKey());
            text(node.textKey());
        }
    }

    @Test
    void onlyScoutIsCraftedAndEveryPartHasARecipe() throws IOException {
        var recipe = resource("/data/wrights/recipe/wright.json");
        assertEquals("wrights:wright_assembly", recipe.get("type").getAsString());
        assertEquals("wrights:wright", recipe.getAsJsonObject("result").get("id").getAsString());
        var slots = Map.of("R", PartSlot.ROTOR, "F", PartSlot.FABRICATOR, "K", PartSlot.CORE, "C", PartSlot.CHASSIS);
        StringBuilder pattern = new StringBuilder();
        recipe.getAsJsonArray("pattern").forEach(row -> pattern.append(row.getAsString()));
        for (var entry : slots.entrySet()) {
            PartSlot slot = entry.getValue();
            text(slot.nameKey());
            assertEquals(slot == PartSlot.ROTOR ? Loadout.ROTORS : 1,
                    pattern.chars().filter(c -> c == entry.getKey().charAt(0)).count());
            Set<String> options = new HashSet<>();
            recipe.getAsJsonObject("key").getAsJsonArray(entry.getKey()).forEach(
                    e -> options.add(e.getAsJsonObject().get("item").getAsString()));
            for (int tier = WrightTier.SCOUT; tier <= WrightTier.APEX; tier++) {
                text(WrightTier.nameKey(tier));
                String key = slot.fittedKey(tier);
                text(key);
                String id = key.substring("item.wrights.".length());
                text(slot.onWrightKey(tier));
                assertEquals(tier == WrightTier.SCOUT, options.remove("wrights:" + id), id);
                assertEquals("wrights:" + id, resource("/data/wrights/recipe/" + id + ".json")
                        .getAsJsonObject("result").get("id").getAsString());
                resource("/assets/wrights/models/item/" + id + ".json");
            }
            assertTrue(options.isEmpty(), options::toString);
        }
    }

    @Test
    void chassisAboveScoutAreCalledUpgradeKits() {
        assertEquals("Scout Chassis", text(PartSlot.CHASSIS.fittedKey(WrightTier.SCOUT)));
        for (int tier = WrightTier.RANGER; tier <= WrightTier.APEX; tier++) {
            String name = text(WrightTier.nameKey(tier));
            assertEquals(name + " Upgrade Kit", text(PartSlot.CHASSIS.fittedKey(tier)));
            assertEquals(name + " Chassis", text(PartSlot.CHASSIS.onWrightKey(tier)));
        }
        assertEquals("Needs a finished %s", text(com.wrights.drone.AssemblyText.NEED_WRIGHT));
    }

    @Test
    void theGuideSaysWhatACrystalTakes() {
        String paragraph = text("help.wrights.research.p_grower");
        assertEquals(2, com.wrights.block.CrystalGrowth.INGREDIENTS.size());
        String[] names = {"Amethyst Shards", "Swarm Thread"};
        for (int i = 0; i < names.length; i++) {
            assertTrue(paragraph.contains("%s " + names[i]), names[i]);
        }
        String price = text("help.wrights.research.p_grower_price");
        assertEquals(2, price.split("%s", -1).length - 1, "the time and the power");
        assertTrue(paragraph.contains(text("research.wrights.core_tempest")));
    }

    @Test
    void defaultCostsInGuideAgreeWithGameplay() {
        String paragraph = text("help.wrights.energy.p4");
        for (int tier : new int[] {WrightTier.SCOUT, WrightTier.APEX}) {
            assertTrue(paragraph.contains(WrightTier.energyCost(75, tier, tier, tier) + " FE"));
        }
    }
}
