package com.wrights.client;

import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import org.joml.Quaternionf;
import org.joml.Vector3f;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.vertex.PoseStack;
import com.wrights.WrightsMod;

import net.minecraft.resources.ResourceLocation;

/**
 * One drone part exported from Blockbench by art/tools/export_drone_models.py: bones with their quads, and the
 * part's animations. Coordinates are model pixels. Bones turn like Blockbench groups: about their pivot, Euler
 * order ZYX, with animation rotation added to the rest rotation, position added and scale multiplied.
 */
public final class DroneMesh {
    /** Quad layer flags, from the exporter. */
    public static final int TRANSLUCENT = 1;
    public static final int GLOW = 2;
    public static final int UNSHADED = 4;
    /** Added on top of what is behind it (light), with alpha already multiplied into the texture. */
    public static final int ADDITIVE = 8;
    /** Soft light: drawn after everything else, full bright, and never hides what is behind it. */
    public static final int LIGHT = 16;
    /** Floats per quad: the normal, then four corners of x, y, z, u, v. */
    static final int QUAD = 23;

    private static final int ROTATION = 0;
    private static final int POSITION = 1;
    private static final int SCALE = 2;
    private static final byte LINEAR = 0;
    private static final byte STEP = 1;
    private static final byte CATMULLROM = 2;

    final ResourceLocation[] textures;
    final int[] frames;
    private final Bone[] bones;
    private final int[] roots;
    private final Map<String, Integer> boneIndex = new HashMap<>();
    private final Map<String, Animation> animations = new HashMap<>();

    record Batch(int texture, int layer, float[] quads) {
    }

    private record Bone(String name, int parent, float px, float py, float pz, float rx, float ry, float rz,
            int[] children, Batch[] batches) {
    }

    private record Channel(int bone, int type, float[] times, float[][] values, byte[] interpolation) {
    }

    private record Animation(float length, boolean loop, Channel[] channels) {
    }

    /** Per-draw bone offsets on top of the rest pose: rotation in degrees, position in pixels, scale as a factor. */
    public static final class Pose {
        final float[] rotation;
        final float[] position;
        final float[] scale;
        final boolean[] hidden;
        final int[] tint;

        private Pose(int bones) {
            this.rotation = new float[bones * 3];
            this.position = new float[bones * 3];
            this.scale = new float[bones * 3];
            this.hidden = new boolean[bones];
            this.tint = new int[bones];
            java.util.Arrays.fill(this.tint, -1);
            java.util.Arrays.fill(this.scale, 1.0F);
        }

        public void rotate(int bone, float x, float y, float z) {
            if (bone < 0) {
                return;
            }
            this.rotation[bone * 3] += x;
            this.rotation[bone * 3 + 1] += y;
            this.rotation[bone * 3 + 2] += z;
        }

        public void scale(int bone, float factor) {
            if (bone < 0) {
                return;
            }
            for (int i = 0; i < 3; i++) {
                this.scale[bone * 3 + i] *= factor;
            }
        }

        /** Takes back what turned the bone so far. */
        void unturn(int bone) {
            if (bone >= 0) {
                Arrays.fill(this.rotation, bone * 3, bone * 3 + 3, 0.0F);
            }
        }

        /** Moves the bone and its children, in pixels. */
        public void move(int bone, float x, float y, float z) {
            if (bone < 0) {
                return;
            }
            this.position[bone * 3] += x;
            this.position[bone * 3 + 1] += y;
            this.position[bone * 3 + 2] += z;
        }

        /** Multiplies the bone's own quads, not its children's, by an ARGB colour. */
        public void tint(int bone, int color) {
            if (bone >= 0) {
                this.tint[bone] = color;
            }
        }

        public void hide(int bone) {
            if (bone >= 0) {
                this.hidden[bone] = true;
            }
        }
    }

    private DroneMesh(JsonObject json) {
        JsonArray texs = json.getAsJsonArray("textures");
        this.textures = new ResourceLocation[texs.size()];
        this.frames = new int[texs.size()];
        for (int i = 0; i < texs.size(); i++) {
            JsonObject t = texs.get(i).getAsJsonObject();
            this.textures[i] = texture(t.get("name").getAsString());
            this.frames[i] = Math.max(1, t.get("frames").getAsInt());
        }

        JsonArray list = json.getAsJsonArray("bones");
        this.bones = new Bone[list.size()];
        int[] childCount = new int[list.size()];
        int rootCount = 0;
        for (int i = 0; i < list.size(); i++) {
            int parent = list.get(i).getAsJsonObject().get("parent").getAsInt();
            if (parent < -1 || parent >= list.size()) {
                throw new IllegalArgumentException("Invalid parent " + parent + " for bone " + i);
            }
            if (parent < 0) {
                rootCount++;
            } else {
                childCount[parent]++;
            }
        }
        this.roots = new int[rootCount];
        int[][] children = new int[list.size()][];
        for (int i = 0; i < list.size(); i++) {
            children[i] = new int[childCount[i]];
        }
        int[] filled = new int[list.size()];
        int rootFill = 0;
        for (int i = 0; i < list.size(); i++) {
            JsonObject b = list.get(i).getAsJsonObject();
            int parent = b.get("parent").getAsInt();
            if (parent < 0) {
                this.roots[rootFill++] = i;
            } else {
                children[parent][filled[parent]++] = i;
            }
            float[] pivot = floats(b.getAsJsonArray("pivot"));
            float[] rotation = floats(b.getAsJsonArray("rotation"));
            this.bones[i] = new Bone(b.get("name").getAsString(), parent, pivot[0], pivot[1], pivot[2],
                    rotation[0], rotation[1], rotation[2], children[i], batches(b.getAsJsonArray("quads")));
            this.boneIndex.putIfAbsent(this.bones[i].name(), i);
        }

        // Each bone has one parent at most. Only cycles and their descendants are unreachable.
        int[] reachable = Arrays.copyOf(this.roots, list.size());
        int count = this.roots.length;
        for (int i = 0; i < count; i++) {
            for (int child : children[reachable[i]]) {
                reachable[count++] = child;
            }
        }
        if (count != list.size()) {
            throw new IllegalArgumentException("Cycle in drone bone hierarchy");
        }

        JsonObject anims = json.getAsJsonObject("animations");
        for (Map.Entry<String, JsonElement> entry : anims.entrySet()) {
            JsonObject a = entry.getValue().getAsJsonObject();
            JsonArray chans = a.getAsJsonArray("channels");
            Channel[] channels = new Channel[chans.size()];
            for (int c = 0; c < chans.size(); c++) {
                JsonObject ch = chans.get(c).getAsJsonObject();
                JsonArray keys = ch.getAsJsonArray("keys");
                int bone = ch.get("bone").getAsInt();
                if (bone < 0 || bone >= bones.length || keys.isEmpty()) {
                    throw new IllegalArgumentException("Invalid animation channel in " + entry.getKey() + " for bone " + bone);
                }
                float[] times = new float[keys.size()];
                float[][] values = new float[keys.size()][];
                byte[] interpolation = new byte[keys.size()];
                for (int k = 0; k < keys.size(); k++) {
                    JsonArray key = keys.get(k).getAsJsonArray();
                    times[k] = key.get(0).getAsFloat();
                    values[k] = new float[] {key.get(1).getAsFloat(), key.get(2).getAsFloat(), key.get(3).getAsFloat()};
                    interpolation[k] = switch (key.get(4).getAsString()) {
                        case "step" -> STEP;
                        case "catmullrom" -> CATMULLROM;
                        default -> LINEAR;
                    };
                }
                int type = switch (ch.get("channel").getAsString()) {
                    case "position" -> POSITION;
                    case "scale" -> SCALE;
                    default -> ROTATION;
                };
                channels[c] = new Channel(bone, type, times, values, interpolation);
            }
            this.animations.put(entry.getKey(), new Animation(a.get("length").getAsFloat(), a.get("loop").getAsBoolean(), channels));
        }
    }

    private DroneMesh(DroneMesh from, Bone[] bones) {
        this.textures = from.textures;
        this.frames = from.frames;
        this.bones = bones;
        this.roots = from.roots;
        this.boneIndex.putAll(from.boneIndex);
        this.animations.putAll(from.animations);
    }

    /** A copy with every corner of the bones called {@code names} moved by {@code bend}, which changes the point it is given. */
    DroneMesh bent(Set<String> names, Consumer<Vector3f> bend) {
        Bone[] out = this.bones.clone();
        Vector3f point = new Vector3f();
        for (int i = 0; i < out.length; i++) {
            Bone bone = out[i];
            if (!names.contains(bone.name())) {
                continue;
            }
            Batch[] batches = new Batch[bone.batches().length];
            for (int b = 0; b < batches.length; b++) {
                float[] quads = bone.batches()[b].quads().clone();
                for (int at = 0; at < quads.length; at += QUAD) {
                    for (int corner = at + 3; corner < at + QUAD; corner += 5) {
                        bend.accept(point.set(quads[corner], quads[corner + 1], quads[corner + 2]));
                        quads[corner] = point.x;
                        quads[corner + 1] = point.y;
                        quads[corner + 2] = point.z;
                    }
                }
                batches[b] = new Batch(bone.batches()[b].texture(), bone.batches()[b].layer(), quads);
            }
            out[i] = new Bone(bone.name(), bone.parent(), bone.px(), bone.py(), bone.pz(), bone.rx(), bone.ry(), bone.rz(), bone.children(), batches);
        }
        return new DroneMesh(this, out);
    }

    /** A name with a folder in it is another model's texture, as "block/research_lab/body". */
    private static ResourceLocation texture(String name) {
        return ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "textures/" + (name.indexOf('/') < 0 ? "drone/" : "") + name + ".png");
    }

    public static DroneMesh parse(JsonObject json) {
        return new DroneMesh(json);
    }

    private static float[] floats(JsonArray array) {
        float[] out = new float[array.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = array.get(i).getAsFloat();
        }
        return out;
    }

    /** Groups a bone's quads by texture and layer, so each group is one render type. */
    private Batch[] batches(JsonArray quads) {
        Map<Long, List<float[]>> groups = new LinkedHashMap<>();
        for (JsonElement element : quads) {
            JsonArray q = element.getAsJsonArray();
            int texture = q.get(0).getAsInt();
            if (texture < 0 || texture >= textures.length) {
                throw new IllegalArgumentException("Missing drone texture at index " + texture);
            }
            long key = ((long) texture << 32) | q.get(1).getAsInt();
            float[] data = new float[QUAD];
            for (int i = 0; i < QUAD; i++) {
                data[i] = q.get(i + 2).getAsFloat();
            }
            groups.computeIfAbsent(key, k -> new java.util.ArrayList<>()).add(data);
        }
        Batch[] out = new Batch[groups.size()];
        int i = 0;
        for (Map.Entry<Long, List<float[]>> group : groups.entrySet()) {
            float[] packed = new float[group.getValue().size() * QUAD];
            int at = 0;
            for (float[] q : group.getValue()) {
                System.arraycopy(q, 0, packed, at, QUAD);
                at += QUAD;
            }
            out[i++] = new Batch((int) (group.getKey() >> 32), (int) (group.getKey() & 0xFFFFFFFFL), packed);
        }
        return out;
    }

    public Pose pose() {
        return new Pose(this.bones.length);
    }

    /** Index of the first bone with this name, or -1. */
    public int bone(String name) {
        return this.boneIndex.getOrDefault(name, -1);
    }

    public boolean hasAnimation(String name) {
        return this.animations.containsKey(name);
    }

    /** Length in seconds of an animation, or 0 if the part has none by that name. */
    public float animationLength(String name) {
        Animation animation = this.animations.get(name);
        return animation == null ? 0.0F : animation.length();
    }

    /**
     * Adds animation {@code name} at {@code seconds} to the pose, scaled by {@code weight} (0 leaves the pose, 1 is
     * the full animation). Looping animations wrap; the others hold their last frame.
     */
    public void animate(Pose pose, String name, double seconds, float weight) {
        Animation animation = this.animations.get(name);
        if (animation == null || weight == 0.0F) {
            return;
        }
        float time;
        if (animation.loop() && animation.length() > 0.0F) {
            time = (float) (seconds - Math.floor(seconds / animation.length()) * animation.length());
        } else {
            time = (float) Math.min(seconds, animation.length());
        }
        float[] value = new float[3];
        for (Channel channel : animation.channels()) {
            sample(channel, time, value);
            int at = channel.bone() * 3;
            for (int i = 0; i < 3; i++) {
                switch (channel.type()) {
                    case ROTATION -> pose.rotation[at + i] += value[i] * weight;
                    case POSITION -> pose.position[at + i] += value[i] * weight;
                    default -> pose.scale[at + i] *= 1.0F + (value[i] - 1.0F) * weight;
                }
            }
        }
    }

    private static void sample(Channel channel, float time, float[] out) {
        float[] times = channel.times();
        float[][] values = channel.values();
        int last = times.length - 1;
        if (time <= times[0] || last == 0) {
            System.arraycopy(values[0], 0, out, 0, 3);
            return;
        }
        if (time >= times[last]) {
            System.arraycopy(values[last], 0, out, 0, 3);
            return;
        }
        int i = 0;
        while (i < last - 1 && time >= times[i + 1]) {
            i++;
        }
        float span = times[i + 1] - times[i];
        float alpha = span <= 0.0F ? 1.0F : (time - times[i]) / span;
        byte mode = channel.interpolation()[i];
        if (mode == CATMULLROM || channel.interpolation()[i + 1] == CATMULLROM) {
            float[] p0 = values[Math.max(i - 1, 0)];
            float[] p1 = values[i];
            float[] p2 = values[i + 1];
            float[] p3 = values[Math.min(i + 2, last)];
            for (int a = 0; a < 3; a++) {
                out[a] = catmullRom(alpha, p0[a], p1[a], p2[a], p3[a]);
            }
        } else if (mode == STEP) {
            System.arraycopy(values[i], 0, out, 0, 3);
        } else {
            for (int a = 0; a < 3; a++) {
                out[a] = values[i][a] + (values[i + 1][a] - values[i][a]) * alpha;
            }
        }
    }

    /** Same curve as three.js Interpolations.CatmullRom, which Blockbench's catmullrom keyframes use. */
    private static float catmullRom(float t, float p0, float p1, float p2, float p3) {
        float v0 = (p2 - p0) * 0.5F;
        float v1 = (p3 - p1) * 0.5F;
        float t2 = t * t;
        float t3 = t * t2;
        return (2.0F * p1 - 2.0F * p2 + v0 + v1) * t3 + (-3.0F * p1 + 3.0F * p2 - 2.0F * v0 - v1) * t2 + v0 * t + p1;
    }

    /** Draws the part in model pixels at the pose origin. Quads are queued in {@code out} until it is flushed. */
    public void draw(DroneDraw out, PoseStack stack, Pose pose, int light) {
        for (int root : this.roots) {
            drawBone(out, stack, pose, root, light);
        }
    }

    /** Draws only the bone called {@code name} and its children. */
    public void drawBone(DroneDraw out, PoseStack stack, Pose pose, String name, int light) {
        int index = bone(name);
        if (index >= 0) {
            drawBone(out, stack, pose, index, light);
        }
    }

    private void drawBone(DroneDraw out, PoseStack stack, Pose pose, int index, int light) {
        if (pose.hidden[index]) {
            return;
        }
        int at = index * 3;
        float sx = pose.scale[at];
        float sy = pose.scale[at + 1];
        float sz = pose.scale[at + 2];
        if (Math.abs(sx) < 1.0E-4F || Math.abs(sy) < 1.0E-4F || Math.abs(sz) < 1.0E-4F) {
            return;
        }
        Bone bone = this.bones[index];
        stack.pushPose();
        stack.translate(bone.px() + pose.position[at], bone.py() + pose.position[at + 1], bone.pz() + pose.position[at + 2]);
        float rx = bone.rx() + pose.rotation[at];
        float ry = bone.ry() + pose.rotation[at + 1];
        float rz = bone.rz() + pose.rotation[at + 2];
        if (rx != 0.0F || ry != 0.0F || rz != 0.0F) {
            stack.mulPose(new Quaternionf().rotationZYX(rz * DEG, ry * DEG, rx * DEG));
        }
        if (sx != 1.0F || sy != 1.0F || sz != 1.0F) {
            stack.scale(sx, sy, sz);
        }
        stack.translate(-bone.px(), -bone.py(), -bone.pz());
        for (Batch batch : bone.batches()) {
            out.add(this, batch, stack.last(), light, pose.tint[index]);
        }
        for (int child : bone.children()) {
            drawBone(out, stack, pose, child, light);
        }
        stack.popPose();
    }

    /**
     * Box around everything this pose draws, in model pixels: {minX, minY, minZ, maxX, maxY, maxZ}, or null if
     * nothing is drawn. Walks the bones the same way {@link #draw} does.
     */
    public float[] bounds(Pose pose) {
        float[] box = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        PoseStack stack = new PoseStack();
        for (int root : this.roots) {
            boundBone(box, stack, pose, root);
        }
        return box[0] > box[3] ? null : box;
    }

    private void boundBone(float[] box, PoseStack stack, Pose pose, int index) {
        if (pose.hidden[index]) {
            return;
        }
        int at = index * 3;
        float sx = pose.scale[at];
        float sy = pose.scale[at + 1];
        float sz = pose.scale[at + 2];
        if (Math.abs(sx) < 1.0E-4F || Math.abs(sy) < 1.0E-4F || Math.abs(sz) < 1.0E-4F) {
            return;
        }
        Bone bone = this.bones[index];
        stack.pushPose();
        stack.translate(bone.px() + pose.position[at], bone.py() + pose.position[at + 1], bone.pz() + pose.position[at + 2]);
        float rx = bone.rx() + pose.rotation[at];
        float ry = bone.ry() + pose.rotation[at + 1];
        float rz = bone.rz() + pose.rotation[at + 2];
        if (rx != 0.0F || ry != 0.0F || rz != 0.0F) {
            stack.mulPose(new Quaternionf().rotationZYX(rz * DEG, ry * DEG, rx * DEG));
        }
        stack.scale(sx, sy, sz);
        stack.translate(-bone.px(), -bone.py(), -bone.pz());
        org.joml.Matrix4f matrix = stack.last().pose();
        org.joml.Vector3f v = new org.joml.Vector3f();
        for (Batch batch : bone.batches()) {
            float[] q = batch.quads();
            for (int quad = 0; quad < q.length; quad += QUAD) {
                for (int corner = 0; corner < 4; corner++) {
                    int c = quad + 3 + corner * 5;
                    matrix.transformPosition(q[c], q[c + 1], q[c + 2], v);
                    box[0] = Math.min(box[0], v.x);
                    box[1] = Math.min(box[1], v.y);
                    box[2] = Math.min(box[2], v.z);
                    box[3] = Math.max(box[3], v.x);
                    box[4] = Math.max(box[4], v.y);
                    box[5] = Math.max(box[5], v.z);
                }
            }
        }
        for (int child : bone.children()) {
            boundBone(box, stack, pose, child);
        }
        stack.popPose();
    }

    private static final float DEG = (float) (Math.PI / 180.0);
}
