package com.wrights.client;

import static org.junit.jupiter.api.Assertions.*;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;

import com.google.gson.JsonParser;
import com.wrights.learn.Lesson;
import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;

class GuidePageTest {
    @Test
    void allLessonsAndTopicsHaveScenes() {
        for (var topic : HelpTopics.TOPICS) assertNotNull(GuideScene.get(topic.id()));
        for (var lesson : Lesson.values()) assertNotNull(GuideScene.lesson(lesson));
    }

    @Test
    void everySceneHasCaptionsAndModels() throws Exception {
        try (var reader = new InputStreamReader(Objects.requireNonNull(getClass()
                .getResourceAsStream("/assets/wrights/lang/en_us.json")), StandardCharsets.UTF_8)) {
            var lang = JsonParser.parseReader(reader).getAsJsonObject();
            for (var scene : GuideScene.ALL) {
                for (String part : List.of("title", "label0", "label1", "label2", "step0", "step1", "step2")) {
                    String key = "guide.wrights." + scene.id() + "." + part;
                    assertTrue(lang.has(key) && !lang.get(key).getAsString().isBlank(), key);
                }
                for (String model : List.of(scene.first(), scene.middle(), scene.last(), scene.cargo())) {
                    if (!model.contains(":")) assertNotNull(getClass().getResource(
                            "/assets/wrights/models/item/" + model + ".json"), model);
                }
            }
        }
    }

    @Test
    void setupControlsFitAndTheMiddleChestStartsTheDemo() {
        for (GuideScene scene : GuideScene.ALL) {
            MenuChecks.page(ToolPageTest.parts(new GuidePage(scene)).all());
        }
        var guide = new GuidePage(GuideScene.get("chests"));
        var parts = ToolPageTest.parts(guide);
        ToolPageTest.part(parts, "model/0").click().run();
        assertEquals(1, guide.step());
        ToolPageTest.part(parts, "model/1").click().run();
        assertEquals(0, guide.step());
        ToolPageTest.part(parts, "progress/2").drag().to(400, 184, true);
        assertEquals(2, guide.step());
    }

    @Test
    void pauseSeekFinishReplay() {
        var guide = new GuidePage(GuideScene.get("chests"));
        guide.key(GLFW.GLFW_KEY_SPACE, 0);
        for (int i = 0; i < 400; i++) guide.tick();
        assertEquals(0, guide.step());
        guide.key(GLFW.GLFW_KEY_RIGHT, 0);
        assertEquals(1, guide.step());
        guide.key(GLFW.GLFW_KEY_LEFT, 0);
        assertEquals(0, guide.step());
        guide.key(GLFW.GLFW_KEY_SPACE, 0);
        for (int i = 0; i < 600; i++) guide.tick();
        assertEquals(2, guide.step());
        guide.key(GLFW.GLFW_KEY_SPACE, 0);
        assertEquals(0, guide.step());
        assertFalse(guide.key(GLFW.GLFW_KEY_ESCAPE, 0));
    }
}
