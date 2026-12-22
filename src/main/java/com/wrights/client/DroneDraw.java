package com.wrights.client;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

/**
 * Collects the quads of one drone draw and sends them grouped by texture: first all solid and cut-out quads,
 * then the translucent ones and last the additive light, so glow and beams blend over the finished hull. Animated textures (vertical strips
 * of square frames) play at 20 frames a second, as in Blockbench.
 */
public final class DroneDraw {
    private static final int FRAMES_PER_SECOND = 20;

    private static final int SOLID_PASS = 0;
    private static final int TRANSLUCENT_PASS = 1;
    private static final int ADDITIVE_PASS = 2;

    private record Key(ResourceLocation texture, int pass) {
        RenderType type() {
            return switch (this.pass) {
                case TRANSLUCENT_PASS -> RenderType.entityTranslucent(this.texture);
                case ADDITIVE_PASS -> RenderType.eyes(this.texture);
                default -> RenderType.entityCutoutNoCull(this.texture);
            };
        }
    }

    private record Entry(Matrix4f pose, Matrix3f normal, float[] quads, int light, boolean unshaded, float vOffset, float vScale,
            int color) {
    }

    private final Map<Key, List<Entry>> buckets = new LinkedHashMap<>();
    private final double seconds;

    /** @param seconds clock for animated textures */
    public DroneDraw(double seconds) {
        this.seconds = seconds;
    }

    void add(DroneMesh mesh, DroneMesh.Batch batch, PoseStack.Pose pose, int light, int color) {
        int layer = batch.layer();
        int frames = mesh.frames[batch.texture()];
        int frame = frames > 1 ? (int) Math.floorMod((long) Math.floor(this.seconds * FRAMES_PER_SECOND), (long) frames) : 0;
        int pass = (layer & DroneMesh.ADDITIVE) != 0 ? ADDITIVE_PASS : (layer & DroneMesh.TRANSLUCENT) != 0 ? TRANSLUCENT_PASS : SOLID_PASS;
        Key key = new Key(mesh.textures[batch.texture()], pass);
        this.buckets.computeIfAbsent(key, k -> new ArrayList<>()).add(new Entry(new Matrix4f(pose.pose()), new Matrix3f(pose.normal()),
                batch.quads(), (layer & DroneMesh.GLOW) != 0 ? PartModels.FULL_BRIGHT : light,
                (layer & DroneMesh.UNSHADED) != 0, (float) frame / frames, 1.0F / frames, color));
    }

    /** Sends everything queued so far and empties the queue. */
    public void flush(MultiBufferSource buffers) {
        for (int pass = SOLID_PASS; pass <= ADDITIVE_PASS; pass++) {
            for (Map.Entry<Key, List<Entry>> bucket : this.buckets.entrySet()) {
                if (bucket.getKey().pass() != pass) {
                    continue;
                }
                VertexConsumer out = buffers.getBuffer(bucket.getKey().type());
                for (Entry entry : bucket.getValue()) {
                    emit(out, entry);
                }
            }
        }
        this.buckets.clear();
    }

    private static void emit(VertexConsumer out, Entry entry) {
        float[] q = entry.quads();
        Vector3f normal = new Vector3f();
        for (int at = 0; at < q.length; at += DroneMesh.QUAD) {
            if (entry.unshaded()) {
                normal.set(0.0F, 1.0F, 0.0F);
            } else {
                normal.set(q[at], q[at + 1], q[at + 2]);
            }
            entry.normal().transform(normal);
            normal.normalize();
            for (int corner = 0; corner < 4; corner++) {
                int v = at + 3 + corner * 5;
                out.addVertex(entry.pose(), q[v], q[v + 1], q[v + 2])
                        .setColor(entry.color())
                        .setUv(q[v + 3], entry.vOffset() + q[v + 4] * entry.vScale())
                        .setOverlay(OverlayTexture.NO_OVERLAY)
                        .setLight(entry.light())
                        .setNormal(normal.x, normal.y, normal.z);
            }
        }
    }
}
