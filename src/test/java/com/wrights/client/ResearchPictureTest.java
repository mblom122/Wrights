package com.wrights.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.wrights.research.ResearchNode;

class ResearchPictureTest {
    @Test
    void everyProjectHasOnePictureThatExists() {
        for (var node : ResearchNode.values()) {
            var picture = ResearchPicture.of(node);
            assertNotNull(picture, node.id());
            assertTrue((picture.tool() == null) != (picture.item() == null), node + " needs a tool picture or an item, not both");
            String file = picture.tool() != null ? "textures/gui/holdmenu/" + picture.tool() + "_c.png" : "models/item/" + picture.item() + ".json";
            assertNotNull(getClass().getResource("/assets/wrights/" + file), node + ": " + file);
            if (picture.tool() != null) {
                assertNotNull(getClass().getResource("/assets/wrights/textures/gui/holdmenu/" + picture.tool() + "_g.png"), node.id());
            } else {
                assertTrue(DroneMeshes.names().contains(picture.mesh()), node + " has no hologram: " + picture.mesh());
            }
        }
    }

    @Test
    void aPartIsShownAsThatPartInItsTier() {
        assertEquals("rotor_mk3", ResearchPicture.of(ResearchNode.ROTOR_VECTOR).item());
        assertEquals("vector_rotor", ResearchPicture.of(ResearchNode.ROTOR_VECTOR).mesh());
        assertEquals("apex_kit", ResearchPicture.of(ResearchNode.CHASSIS_APEX).mesh());
    }

    @Test
    void everyHologramFillsTheSameSpaceAndStaysOffTheLab() {
        // A wide flat one, a tall one and a tiny one.
        for (float[] box : new float[][] {{0, 0, 0, 20, 2, 20}, {0, 0, 0, 3, 30, 3}, {7, 7, 7, 8, 8, 8}}) {
            float scale = ResearchHologram.fit(box);
            float wide = (float) Math.hypot(box[3] - box[0], box[5] - box[2]) * scale;
            float high = (box[4] - box[1]) * scale;
            assertTrue(wide <= ResearchHologram.WIDTH + 0.01F && high <= ResearchHologram.HEIGHT + 0.01F, wide + " x " + high);
            assertTrue(Math.abs(wide - ResearchHologram.WIDTH) < 0.01F || Math.abs(high - ResearchHologram.HEIGHT) < 0.01F, "It could be bigger");
        }
        assertTrue(ResearchHologram.WIDTH <= 15F, "It reaches outside the block");
    }
}
