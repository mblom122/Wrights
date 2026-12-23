package com.wrights.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStreamReader;

import javax.imageio.ImageIO;

import com.google.gson.JsonParser;

import org.junit.jupiter.api.Test;

import com.wrights.block.LabLook;
import com.wrights.research.Ages;
import com.wrights.research.ResearchNode;

class BasicLabRendererTest {
    @Test
    void everyProjectOfTheFirstTwoAgesHasAChalkDrawing() throws Exception {
        for (var node : ResearchNode.values()) {
            if (node.age() > Ages.BASIC_LAB) {
                continue;
            }
            String file = "/assets/wrights/" + BasicLabRenderer.chalk(node).getPath();
            try (var stream = getClass().getResourceAsStream(file)) {
                assertNotNull(stream, file);
                var image = ImageIO.read(stream);
                assertEquals(116, image.getWidth(), file);
                assertEquals(68 * BasicLabRenderer.FRAMES, image.getHeight(), file);
            }
        }
    }

    @Test
    void theDrawingFollowsTheProgress() {
        assertEquals(0, BasicLabRenderer.frame(0));
        assertEquals(0, BasicLabRenderer.frame(0.05));
        assertEquals(9, BasicLabRenderer.frame(0.99));
        assertEquals(10, BasicLabRenderer.frame(1));
    }

    @Test
    void theModelHasTheBonesTheGameMoves() throws Exception {
        DroneMesh mesh;
        try (var in = new InputStreamReader(getClass().getResourceAsStream("/assets/wrights/drone/basic_research_lab.json"))) {
            mesh = DroneMesh.parse(JsonParser.parseReader(in).getAsJsonObject());
        }
        for (String bone : new String[] {"board", "light_lit", "light_unlit", "microscope"}) {
            assertTrue(mesh.bone(BasicLabRenderer.BONE + bone) >= 0, bone);
        }
        assertTrue(mesh.hasAnimation("work"));
        float[] box = mesh.bounds(mesh.pose());
        assertTrue(box[0] >= 0 && box[2] >= 0 && box[3] <= 16 && box[5] <= 16 && box[4] <= 24, "It is bigger than what is drawn of it");
        assertEquals(2, LabLook.BASIC.samples().size());
    }
}
