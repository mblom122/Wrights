package com.wrights.client;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import com.wrights.drone.WrightTier;

class HeldGlowTest {
    private record Vertex(float x, float y, float z, int alpha) {
        /** How far out of the middle, along the axis it is furthest on. */
        float out() {
            return Math.max(Math.abs(this.x), Math.max(Math.abs(this.y), Math.abs(this.z)));
        }
    }

    private static final class Drawn implements VertexConsumer {
        final List<Vertex> vertices = new ArrayList<>();
        private float x, y, z;

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            this.x = x;
            this.y = y;
            this.z = z;
            return this;
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            this.vertices.add(new Vertex(this.x, this.y, this.z, alpha));
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            return this;
        }
    }

    private static List<Vertex> draw(int tier, double seconds, float hold, float distance) {
        Drawn out = new Drawn();
        PoseStack pose = new PoseStack();
        pose.translate(0.0F, 0.0F, -distance);
        HeldGlow.draw(pose, out, tier, seconds, hold);
        return out.vertices.stream().map(v -> new Vertex(v.x, v.y, v.z + distance, v.alpha)).toList();
    }

    @Test
    void onlyTempestAndApexWrapTheirBlock() {
        for (int tier = WrightTier.SCOUT; tier < WrightTier.TEMPEST; tier++) {
            assertDrawsNothing(tier, 1);
        }
        assertDrawsNothing(WrightTier.TEMPEST, 0);
        assertDrawsNothing(WrightTier.APEX, 0);
    }

    private static void assertDrawsNothing(int tier, float hold) {
        HeldGlow.draw(new PoseStack(), type -> fail("Tier " + tier + " drew light at hold " + hold), tier, 1, hold);
    }

    @Test
    void theLightLiesRoundEverySideOfTheBlock() {
        for (int tier = WrightTier.TEMPEST; tier <= WrightTier.APEX; tier++) {
            for (int step = 0; step < 100; step++) {
                List<Vertex> drawn = draw(tier, step * 0.037, 1, 0);
                assertEquals(0, drawn.size() % 4);
                boolean[] sides = new boolean[6];
                for (Vertex v : drawn) {
                    assertTrue(v.out() >= HeldGlow.SHELL - 1.0E-4F && v.out() <= HeldGlow.HALO + 1.0E-4F, "Inside the block or too far out: " + v);
                    float[] at = {v.x, v.y, v.z};
                    for (int axis = 0; axis < 3; axis++) {
                        if (v.alpha > 0 && Math.abs(at[axis]) >= HeldGlow.SHELL - 1.0E-4F) {
                            sides[axis * 2 + (at[axis] > 0 ? 1 : 0)] = true;
                        }
                    }
                }
                for (boolean side : sides) {
                    assertTrue(side, "A side without light");
                }
            }
        }
    }

    @Test
    void itTightensAsTheFabricatorCloses() {
        for (int tier = WrightTier.TEMPEST; tier <= WrightTier.APEX; tier++) {
            Vertex open = draw(tier, 0, 0.2F, 0).get(0);
            Vertex closed = draw(tier, 0, 1, 0).get(0);
            assertTrue(open.out() > closed.out() && open.alpha < closed.alpha);
        }
    }

    @Test
    void farAwayOnlyTheFilmIsDrawn() {
        for (int tier = WrightTier.TEMPEST; tier <= WrightTier.APEX; tier++) {
            assertEquals(6 * 4, draw(tier, 1, 1, 1000).size());
            assertTrue(draw(tier, 1, 1, 10).size() > 6 * 4);
        }
    }

    @Test
    void theBlockStandsInTheLowerEndOfTheLight() throws java.io.IOException {
        assertLightEndsWithShell(WrightTier.TEMPEST, "tempest", "hologram");
        assertLightEndsWithShell(WrightTier.APEX, "apex", "beam");
    }

    /** Head pixels run down from the belly, so the far end of the light is its highest y. */
    private static void assertLightEndsWithShell(int tier, String name, String light) throws java.io.IOException {
        float end = Float.NEGATIVE_INFINITY;
        try (var in = HeldGlowTest.class.getResourceAsStream("/assets/wrights/drone/" + name + "_fabricator.json")) {
            var json = com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
            for (var bone : json.getAsJsonArray("bones")) {
                if (!bone.getAsJsonObject().get("name").getAsString().equals(light)) {
                    continue;
                }
                for (var quad : bone.getAsJsonObject().getAsJsonArray("quads")) {
                    for (int corner = 0; corner < 4; corner++) {
                        end = Math.max(end, quad.getAsJsonArray().get(5 + corner * 5 + 1).getAsFloat());
                    }
                }
            }
        }
        WrightModel.Grip grip = WrightModel.grip(tier);
        assertEquals(end, grip.height() + grip.size() * HeldGlow.SHELL, 0.1F, name);
    }

    @Test
    void theHeldBlockIsLitButNeverDarkened() {
        for (int sky = 0; sky < 16; sky++) {
            for (int block = 0; block < 16; block++) {
                int lit = WrightModel.lit(block << 4 | sky << 20);
                assertEquals(sky, lit >> 20 & 15);
                assertTrue((lit >> 4 & 15) >= Math.max(9, block));
            }
        }
        assertEquals(PartModels.FULL_BRIGHT, WrightModel.lit(PartModels.FULL_BRIGHT));
    }
}
