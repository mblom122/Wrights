package com.wrights.release;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.stream.Stream;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.wrights.client.HelpTopics;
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
            text(node.nameKey());
            text(node.textKey());
            for (int level = 1; node.leveled() && level <= node.levels(); level++) {
                text(node.group() == com.wrights.research.ResearchNode.Group.WORK ? node.nameKey() + ".next" : node.textKey(level));
            }
        }
    }

    @Test
    void noWrightIsCraftedAndEveryPartHasARecipe() throws IOException {
        assertNull(PlayerGuideTest.class.getResource("/data/wrights/recipe/wright.json"), "A wright is made in an assembler");
        for (PartSlot slot : PartSlot.values()) {
            text(slot.nameKey());
            for (int tier = WrightTier.SCOUT; tier <= WrightTier.APEX; tier++) {
                text(WrightTier.nameKey(tier));
                String key = slot.fittedKey(tier);
                text(key);
                String id = key.substring("item.wrights.".length());
                text(slot.onWrightKey(tier));
                String table = "/data/wrights/recipe/" + id + ".json", assembler = "/data/wrights/recipe/assembler/" + id + ".json";
                var recipe = resource(PlayerGuideTest.class.getResource(assembler) == null ? table : assembler);
                assertEquals("wrights:" + id, recipe.getAsJsonObject("result").get("id").getAsString());
                assertEquals(tier == WrightTier.SCOUT ? "minecraft:crafting_shaped" : "wrights:advanced_assembler", recipe.get("type").getAsString(), id);
                assertTrue(PlayerGuideTest.class.getResource(assembler) == null || PlayerGuideTest.class.getResource(table) == null, id + " is made in two places");
                resource("/assets/wrights/models/item/" + id + ".json");
            }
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
