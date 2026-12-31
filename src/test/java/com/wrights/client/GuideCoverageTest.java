package com.wrights.client;

import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class GuideCoverageTest {
    @Test
    void eachNamedItemHasItsOwnSetupShowingThatItem() throws Exception {
        var linked = new HashSet<String>();
        try (var reader = new InputStreamReader(Objects.requireNonNull(getClass()
                .getResourceAsStream("/assets/wrights/lang/en_us.json")), StandardCharsets.UTF_8)) {
            for (var key : JsonParser.parseReader(reader).getAsJsonObject().keySet()) {
                if (!key.matches("(item|block)\\.wrights\\.[a-z0-9_]+")) continue;
                String item = key.substring(key.lastIndexOf('.') + 1);
                if (item.matches("(can_be_made|made|more)_in_(advanced|basic)")) continue;
                var scene = GuideScene.get(GuideIndex.related(item));
                assertTrue(linked.add(scene.id()), item);
                assertTrue(List.of(scene.first(), scene.middle(), scene.last(), scene.cargo()).contains(item), item);
            }
        }
        assertEquals(81, linked.size());
    }

    @Test
    void eachBuildHasUniqueCellsAndRewindsToZero() {
        for (var scene : GuideScene.ALL) {
            var cells = GuideForms.cells(scene);
            if (cells == null) continue;
            assertFalse(cells.isEmpty(), scene.id());
            assertEquals(cells.size(), new HashSet<>(cells).size());
            assertEquals(cells.size(), GuideForms.changed(scene, GuideRun.END));
            assertEquals(0, GuideForms.changed(scene, 240));
        }
        assertEquals(125, GuideForms.cells(GuideScene.get("form_cube")).size());
        assertFalse(GuideForms.cells(GuideScene.get("form_ring")).contains(new GuideRun.Cell(0, 0, 0)));
    }

    @Test
    void stacksMatchTheChestLimitAtEveryTier() {
        for (int tier = 1; tier <= 4; tier++) {
            var scene = GuideScene.get("item_stack_upgrade_" + tier);
            var run = new GuideRun(scene.id());
            run.scrub(360);
            assertEquals(1 << tier, run.stacks(scene.tier()));
            run.scrub(240);
            assertEquals(0, run.stacks(scene.tier()));
        }
    }
}
