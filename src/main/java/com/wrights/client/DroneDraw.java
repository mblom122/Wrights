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
import net.minecraft.util.FastColor;

/**
 * Collects the quads of one drone draw and sends them grouped by texture: first all solid and cut-out quads,
 * then the translucent ones, the additive light and last the soft light, so glow and beams blend over the finished hull. Animated textures (vertical strips
 * of square frames) play at 20 frames a second, as in Blockbench. A {@link #hologram} draw sends every quad see-through and full bright
 * in one colour instead, on {@link HoloTextures} copies that outline every face, for the Research Lab's projector.
 */
public final class DroneDraw {
    private static final int FRAMES_PER_SECOND = 20;

    private static final int SOLID_PASS = 0;
    private static final int TRANSLUCENT_PASS = 1;
    private static final int ADDITIVE_PASS = 2;
    private static final int LIGHT_PASS = 3;
    private static final int HOLOGRAM_PASS = 4;
    /** What is left of a glowing part that is switched off. */
    private static final int UNLIT = 0xFF56616B;

    private record Key(ResourceLocation texture, int pass) {
        RenderType type() {
            return switch (this.pass) {
                case TRANSLUCENT_PASS -> RenderType.entityTranslucent(this.texture);
                case ADDITIVE_PASS -> RenderType.eyes(this.texture);
                // Writes no depth, so what lies behind the light still shows.
                case LIGHT_PASS -> RenderType.entityTranslucentEmissive(this.texture);
                case HOLOGRAM_PASS -> RenderType.entityTranslucentEmissive(HoloTextures.texture(this.texture));
                default -> RenderType.entityCutoutNoCull(this.texture);
            };
        }
    }

    private record Entry(Matrix4f pose, Matrix3f normal, float[] quads, int light, boolean unshaded, float vOffset, float vScale,
            int color) {
    }

    private final Map<Key, List<Entry>> buckets = new LinkedHashMap<>();
    private final double seconds;
    /** Multiplies each bone's own tint: -1 (white) for a normal draw, the glow colour for a hologram. */
    private final int color;
    private final boolean hologram;
    private boolean unlit;

    /** @param seconds clock for animated textures */
    public DroneDraw(double seconds) {
        this(seconds, -1, false);
    }

    private DroneDraw(double seconds, int color, boolean hologram) {
        this.seconds = seconds;
        this.color = color;
        this.hologram = hologram;
    }

    /** A draw of the wright as a see-through wireframe in {@code argb}: bright face edges over a faint fill. */
    public static DroneDraw hologram(double seconds, int argb) {
        return new DroneDraw(seconds, argb, true);
    }

    /** Draws the glowing parts dark, in the light of the place, like a lamp that is off. */
    public DroneDraw unlit() {
        this.unlit = true;
        return this;
    }

    void add(DroneMesh mesh, DroneMesh.Batch batch, PoseStack.Pose pose, int light, int color) {
        int layer = batch.layer();
        int frames = mesh.frames[batch.texture()];
        int frame = frames > 1 ? (int) Math.floorMod((long) Math.floor(this.seconds * FRAMES_PER_SECOND), (long) frames) : 0;
        int pass = this.hologram ? HOLOGRAM_PASS
                : (layer & DroneMesh.LIGHT) != 0 ? LIGHT_PASS : (layer & DroneMesh.ADDITIVE) != 0 ? ADDITIVE_PASS : (layer & DroneMesh.TRANSLUCENT) != 0 ? TRANSLUCENT_PASS : SOLID_PASS;
        if (this.hologram) {
            HoloTextures.trace(mesh.textures[batch.texture()], frames, batch.quads());
        }
        boolean glow = (layer & DroneMesh.GLOW) != 0;
        boolean dark = this.unlit && glow;
        Key key = new Key(mesh.textures[batch.texture()], pass);
        this.buckets.computeIfAbsent(key, k -> new ArrayList<>()).add(new Entry(new Matrix4f(pose.pose()), new Matrix3f(pose.normal()),
                batch.quads(), glow && !dark ? PartModels.FULL_BRIGHT : light,
                (layer & DroneMesh.UNSHADED) != 0, (float) frame / frames, 1.0F / frames,
                dark ? FastColor.ARGB32.multiply(color, UNLIT) : color));
    }

    /** Sends everything queued so far and empties the queue. */
    public void flush(MultiBufferSource buffers) {
        for (int pass = SOLID_PASS; pass <= HOLOGRAM_PASS; pass++) {
            send(buffers, pass);
        }
        this.buckets.clear();
    }

    /**
     * Sends only the solid and cut-out quads and takes them off the queue; {@link #flush} sends the rest. For light that
     * must lie over the hull but under the see-through parts, which write depth and would cut it off.
     */
    void flushSolid(MultiBufferSource buffers) {
        send(buffers, SOLID_PASS);
        this.buckets.keySet().removeIf(key -> key.pass() == SOLID_PASS);
    }

    private void send(MultiBufferSource buffers, int pass) {
        for (Map.Entry<Key, List<Entry>> bucket : this.buckets.entrySet()) {
            if (bucket.getKey().pass() != pass) {
                continue;
            }
            VertexConsumer out = buffers.getBuffer(bucket.getKey().type());
            for (Entry entry : bucket.getValue()) {
                emit(out, entry, this.color);
            }
        }
    }

    private static void emit(VertexConsumer out, Entry entry, int color) {
        float[] q = entry.quads();
        int tint = color == -1 ? entry.color() : FastColor.ARGB32.multiply(color, entry.color());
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
                        .setColor(tint)
                        .setUv(q[v + 3], entry.vOffset() + q[v + 4] * entry.vScale())
                        .setOverlay(OverlayTexture.NO_OVERLAY)
                        .setLight(entry.light())
                        .setNormal(normal.x, normal.y, normal.z);
            }
        }
    }
}
