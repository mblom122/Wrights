package com.wrights.platform.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Keeps what is drawn into it, to be handed to the game afterwards. The game wants to know what something looks like before it draws
 * anything, and sorts the drawing itself. What can be seen through is drawn in the order it was recorded in.
 */
public final class Recording implements MultiBufferSource {
    private final List<Run> runs = new ArrayList<>();
    private int order;

    public void clear() {
        runs.clear();
        order = 0;
    }

    @Override
    public VertexConsumer getBuffer(RenderType type) {
        boolean clear = type.hasBlending();
        for (int i = runs.size() - 1; i >= 0; i--) {
            Run run = runs.get(i);
            if (run.type == type && type.canConsolidateConsecutiveGeometry()) {
                return run;
            }
            if (clear && run.type.hasBlending()) {
                // Something else came in between, so this one has to be drawn after that.
                order++;
                break;
            }
        }
        Run run = new Run(type, clear ? order : 0);
        runs.add(run);
        return run;
    }

    public void submit(PoseStack pose, SubmitNodeCollector out) {
        for (Run run : runs) {
            if (run.count > 0) {
                (run.order == 0 ? out : out.order(run.order)).submitCustomGeometry(pose, run.type, run::play);
            }
        }
    }

    private static final class Run implements VertexConsumer {
        private static final int SIZE = 14;
        private final RenderType type;
        private final int order;
        private int[] kept = new int[SIZE * 64];
        private int count;
        private int at;

        Run(RenderType type, int order) {
            this.type = type;
            this.order = order;
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            at = count++ * SIZE;
            if (at + SIZE > kept.length) {
                kept = Arrays.copyOf(kept, kept.length * 2);
            }
            put(0, x);
            put(1, y);
            put(2, z);
            kept[at + 3] = -1;
            return this;
        }

        private void put(int where, float value) { kept[at + where] = Float.floatToRawIntBits(value); }
        private float get(int from, int where) { return Float.intBitsToFloat(kept[from + where]); }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) { return setColor((alpha & 255) << 24 | (red & 255) << 16 | (green & 255) << 8 | blue & 255); }

        @Override
        public VertexConsumer setColor(int argb) {
            kept[at + 3] = argb;
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            put(4, u);
            put(5, v);
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            kept[at + 6] = u;
            kept[at + 7] = v;
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            kept[at + 8] = u;
            kept[at + 9] = v;
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            put(10, x);
            put(11, y);
            put(12, z);
            return this;
        }

        @Override
        public VertexConsumer setLineWidth(float width) {
            put(13, width);
            return this;
        }

        void play(PoseStack.Pose pose, VertexConsumer out) {
            for (int i = 0; i < count; i++) {
                int from = i * SIZE;
                out.addVertex(pose, get(from, 0), get(from, 1), get(from, 2)).setColor(kept[from + 3]).setUv(get(from, 4), get(from, 5)).setUv1(kept[from + 6], kept[from + 7])
                        .setUv2(kept[from + 8], kept[from + 9]).setNormal(pose, get(from, 10), get(from, 11), get(from, 12)).setLineWidth(get(from, 13));
            }
        }
    }
}
