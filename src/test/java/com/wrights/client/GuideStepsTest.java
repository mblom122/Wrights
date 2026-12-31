package com.wrights.client;

import java.nio.charset.StandardCharsets;
import java.io.InputStreamReader;
import java.util.HashSet;
import java.util.Objects;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class GuideStepsTest {
    @Test
    void everyFocusHasAnImageInsideTheViewportAndAnInstruction() throws Exception {
        try (var reader = new InputStreamReader(Objects.requireNonNull(getClass()
                .getResourceAsStream("/assets/wrights/lang/en_us.json")), StandardCharsets.UTF_8)) {
            var lang = JsonParser.parseReader(reader).getAsJsonObject();
            var visited = new HashSet<GuideFocus>();
            for (var scene : GuideScene.ALL) {
                for (int t = 0; t < GuideRun.END; t++) {
                    var cue = GuideSteps.at(scene.id(), t);
                    if (cue == null || !visited.add(cue)) continue;
                    assertNotNull(getClass().getResource("/assets/wrights/textures/gui/guide/" + cue.image() + ".png"), cue.image());
                    assertTrue(lang.has("guide.wrights." + cue.text()), cue.text());
                    assertTrue(cue.x() >= 0 && cue.x() < 427 && cue.y() >= 0 && cue.y() < 240);
                    assertEquals(cue.start()/120, (cue.end()-1)/120);
                    assertTrue(cue.hit(28+cue.x()*180.0/427,46+cue.y()*180.0/427));
                    assertFalse(cue.hit(0,0));
                }
            }
            assertTrue(visited.size() > 120);
        }
    }

    @Test
    void placeLabBeforeOpeningSamplesThenChooseShape() {
        assertNull(GuideSteps.at("research", 90));
        assertEquals("tuthome", GuideSteps.at("research",120).image());
        assertEquals("research_sample", GuideSteps.at("research",200).held());
        assertEquals("tutproject", GuideSteps.at("research",310).image());
        assertEquals("tutprogress", GuideSteps.at("research",359).image());
        assertEquals("tutwallsize", GuideSteps.at("build",155).image());
        assertNull(GuideSteps.at("build",232));
    }

    @Test
    void practiceWaitsAtEachRealControlAndIgnoresMisses() {
        var page = new GuidePage(GuideScene.get("research"));
        ToolPageTest.part(ToolPageTest.parts(page), "practice").click().run();
        page.seek(1);
        for (int i = 0; i < 300; i++) page.tick();
        page.released(55, 60);
        for (int i = 0; i < 300; i++) page.tick();
        assertEquals(1, page.step());
        for (int tick : new int[]{120,151,180,214}) {
            var cue = GuideSteps.at("research", tick);
            page.released(28+cue.x()*180.0/427,46+cue.y()*180.0/427);
            for (int i = 0; i < 240; i++) page.tick();
            assertEquals(tick == 214 ? 2 : 1, page.step());
        }
    }
}
