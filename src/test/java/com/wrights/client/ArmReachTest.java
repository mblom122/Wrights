package com.wrights.client;

import static org.junit.jupiter.api.Assertions.*;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.joml.Intersectionf;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.wrights.drone.AssemblyPlan;
import com.wrights.drone.Loadout;
import com.wrights.drone.PartSlot;

class ArmReachTest {
    /** Tiers the Basic Assembler builds. */
    private static final int TIERS = AssemblyPlan.BASIC_TOP;

    /** The clamps' feet and jaws in the model. */
    private static final float[][] CLAMPS = {{4.95F, 9.6F, 7.75F, 6.45F, 10.9F, 9.25F}, {6.15F, 10.5F, 7.45F, 6.65F, 11.7F, 9.55F},
            {9.55F, 9.6F, 7.75F, 11.05F, 10.9F, 9.25F}, {9.35F, 10.5F, 7.45F, 9.85F, 11.7F, 9.55F}};

    @BeforeAll
    static void loadMeshes() throws Exception {
        Map<String, DroneMesh> loaded = new HashMap<>();
        for (String name : DroneMeshes.names()) {
            try (var reader = new InputStreamReader(ArmReachTest.class.getResourceAsStream("/assets/wrights/drone/" + name + ".json"), StandardCharsets.UTF_8)) {
                DroneMeshes.add(loaded, name, JsonParser.parseReader(reader).getAsJsonObject());
            }
        }
        DroneMeshes.use(loaded);
    }

    @Test
    void armReachHitsItsTarget() {
        Vector3f base = new Vector3f(13.5F, 11.75F, 3.25F);
        for (float x = 1; x < 16; x += 1.3F) {
            for (float y = 9; y < 17; y += 0.9F) {
                for (float z = 1; z < 16; z += 1.3F) {
                    Vector3f target = new Vector3f(x, y, z);
                    if (target.distance(base) > 9.4F || target.distance(base) < 0.5F) {
                        continue;
                    }
                    float[] a = ArmReach.solve(base, target, 4.75F, 4.75F);
                    assertTrue(ArmReach.end(base, a, 4.75F, 4.75F).distance(target) < 0.05F, target.toString());
                }
            }
        }
    }

    @Test
    void outOfReachPointsAtTheTarget() {
        Vector3f base = new Vector3f();
        Vector3f end = ArmReach.end(base, ArmReach.solve(base, new Vector3f(30, 0, 0), 4, 5), 4, 5);
        assertEquals(9, end.x, 0.1F);
        assertEquals(0, end.y, 0.5F);
    }

    /** From the moment it is fetched until it is on, the part must be in the hand, without jumps. */
    @Test
    void armKeepsHoldOfEveryPart() {
        for (int tier = 1; tier <= TIERS; tier++) {
            Vector3f before = null;
            for (int part = 0; part < BenchArm.PARTS; part++) {
                BenchLayout.Place place = BenchLayout.place(part, tier);
                // It turns the wright over in between.
                before = part == BenchArm.FABRICATOR ? null : before;
                for (int s = 0; s <= 400; s++) {
                    float step = s / 400F;
                    String at = "tier " + tier + " part " + part + " at " + step;
                    float[] tip = BenchLayout.tip(part, tier, step, place);
                    Vector3f hand = BenchArm.point(tip);
                    assertTrue(BenchArm.reached(BenchArm.angles(tip)).distance(hand) < 0.05F, at + " is out of reach: " + hand);
                    if (step >= AssemblyPlan.FETCHED && step <= AssemblyPlan.FETCHED + 0.001F) {
                        assertTrue(hand.distance(place.lying()) < 0.05F, at + " is not picked up: " + hand);
                    }
                    if (step >= AssemblyPlan.CARRIED && step <= AssemblyPlan.CARRIED + 0.001F) {
                        assertTrue(hand.distance(place.grip()) < 0.05F, at + " is not in its place: " + hand);
                    }
                    if (step >= BenchArm.SOLDERING && step <= AssemblyPlan.SOLDERED) {
                        assertTrue(hand.distance(place.solder()) < 0.35F, at + " is not soldered where it should be: " + hand);
                    }
                    if (before != null) {
                        assertTrue(hand.distance(before) < 0.9F, at + " jumps");
                    }
                    before = hand;
                }
            }
        }
    }

    /** A part is over the wright before it comes in above it, and then goes straight down into its place. */
    @Test
    void carriedPartsNeverPassThroughTheWright() {
        for (int tier = 1; tier <= TIERS; tier++) {
            for (int part = 0; part < BenchArm.PARTS; part++) {
                BenchLayout.Place place = BenchLayout.place(part, tier);
                var turn = part == BenchArm.FABRICATOR ? BenchLayout.ON_ITS_BACK : BenchLayout.ON_ITS_FEET;
                for (int s = 0; s <= 400; s++) {
                    float step = s / 400F;
                    if (step < AssemblyPlan.FETCHED || step > AssemblyPlan.CARRIED) {
                        continue;
                    }
                    Vector3f hand = BenchArm.point(BenchLayout.tip(part, tier, step, place));
                    Vector3f moved = new Vector3f(hand).sub(place.grip());
                    if (Math.hypot(moved.x, moved.z) < 0.05) {
                        continue;
                    }
                    // Boxes along the wright's own sides, as it stands askew on the bench.
                    moved.rotateY(-BenchLayout.YAW);
                    float[] box = straight(BenchLayout.slot(part), tier, BenchLayout.rotor(part), turn);
                    for (int i = 0; i < 6; i++) {
                        box[i] += moved.get(i % 3);
                    }
                    int on = Math.min(part, Loadout.ROTORS);
                    for (int i = -1; i < on; i++) {
                        float[] other = i < 0 ? straight(PartSlot.CHASSIS, tier, 0, turn) : straight(PartSlot.ROTOR, tier, i, turn);
                        assertFalse(overlaps(box, other), "tier " + tier + " part " + part + " at " + step + " goes through " + i);
                    }
                }
            }
        }
    }

    /** The wright is lifted clear of the clamps before it turns, and lies on them on its back. */
    @Test
    void turnedWrightStaysClearOfTheBench() {
        for (int tier = 1; tier <= TIERS; tier++) {
            for (int s = 0; s <= 2000; s++) {
                var turn = AssemblyPlan.turn(s / 2000F);
                if (turn.over() <= 0F) {
                    continue;
                }
                for (int i = 0; i < Loadout.ROTORS; i++) {
                    float[] box = BenchLayout.box(PartSlot.ROTOR, tier, i, turn);
                    assertTrue(box[1] > BenchLayout.CLAMPS - 0.02F, "tier " + tier + " rotor " + i + " is in the clamps at " + s + ": " + box[1]);
                }
                float[] chassis = BenchLayout.box(PartSlot.CHASSIS, tier, 0, turn);
                assertTrue(chassis[1] > BenchLayout.CLAMPS - 0.02F, "tier " + tier + " chassis is in the clamps at " + s + ": " + chassis[1]);
            }
        }
    }

    /** On its back the core hangs down between the clamps, clear of them and of the mat. */
    @Test
    void coreIsClearOfTheClampsWhenTheWrightIsOnItsBack() {
        for (int tier = 1; tier <= TIERS; tier++) {
            for (int s = 0; s <= 1000; s++) {
                float progress = s / 1000F;
                if (!AssemblyPlan.inPlace(BenchArm.CORE, progress)) {
                    continue;
                }
                float[] core = straight(PartSlot.CORE, tier, 0, AssemblyPlan.turn(progress));
                String at = "tier " + tier + " at " + progress + ": " + java.util.Arrays.toString(core);
                assertTrue(core[1] > BenchArm.MAT, at);
                for (float[] clamp : CLAMPS) {
                    // The clamps in the directions of the wright, as they stand askew with it.
                    float[] c = {clamp[0] - 8F, clamp[1], clamp[2] - 8.5F, clamp[3] - 8F, clamp[4], clamp[5] - 8.5F};
                    assertFalse(overlaps(core, c), at);
                }
            }
        }
    }

    /** Neither the wright nor the arm touches the desk lamp. */
    @Test
    void lampIsOutOfTheWay() throws Exception {
        float[] lamp = lamp();
        for (int tier = 1; tier <= TIERS; tier++) {
            for (int s = 0; s <= 1000; s++) {
                float progress = s / 1000F;
                var turn = AssemblyPlan.turn(progress);
                Matrix4f held = BenchLayout.matrix(turn, tier);
                for (int part = -1; part < BenchArm.PARTS; part++) {
                    float[] b = part < 0 ? WrightModel.partBounds(PartSlot.CHASSIS, tier, 0)
                            : WrightModel.partBounds(BenchLayout.slot(part), tier, BenchLayout.rotor(part));
                    for (int i = 0; i < 125; i++) {
                        Vector3f p = held.transformPosition(new Vector3f(b[0] + (b[3] - b[0]) * (i % 5) / 4F, b[1] + (b[4] - b[1]) * (i / 5 % 5) / 4F,
                                b[2] + (b[5] - b[2]) * (i / 25) / 4F));
                        assertFalse(p.x < lamp[3] && p.y > lamp[1] && p.z < lamp[5], "tier " + tier + " part " + part + " at " + progress + " touches the lamp");
                    }
                }
                float[] tip = BenchLayout.tipAt(progress, tier);
                Vector3f[] joints = BenchArm.joints(BenchArm.angles(tip));
                for (int link = 0; link < 3; link++) {
                    for (float t = 0F; t <= 1F; t += 0.1F) {
                        Vector3f p = new Vector3f(joints[link]).lerp(joints[link + 1], t);
                        assertFalse(overlaps(new float[] {p.x - 0.35F, p.y - 0.35F, p.z - 0.35F, p.x + 0.35F, p.y + 0.35F, p.z + 0.35F}, lamp), "The arm touches the lamp at " + progress);
                    }
                }
            }
        }
    }

    /** The box round the lamp above the bar along the back edge. */
    static float[] lamp() throws Exception {
        float[] box = {99, 99, 99, -99, -99, -99};
        try (var reader = new InputStreamReader(ArmReachTest.class.getResourceAsStream("/assets/wrights/drone/assembler_basic.json"), StandardCharsets.UTF_8)) {
            for (var bone : JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("bones")) {
                if (!bone.getAsJsonObject().get("name").getAsString().startsWith(BasicAssemblerRenderer.BONE + "lamp")) {
                    continue;
                }
                for (var quad : bone.getAsJsonObject().getAsJsonArray("quads")) {
                    var q = quad.getAsJsonArray();
                    for (int v = 5; v < q.size(); v += 5) {
                        if (q.get(v + 1).getAsFloat() < 10.45F) {
                            continue;
                        }
                        for (int i = 0; i < 3; i++) {
                            box[i] = Math.min(box[i], q.get(v + i).getAsFloat());
                            box[i + 3] = Math.max(box[i + 3], q.get(v + i).getAsFloat());
                        }
                    }
                }
            }
        }
        // The foot and the bar are wider than what stands above them, but low and at the back edge.
        assertTrue(box[4] > 17F, "No lamp in the model: " + java.util.Arrays.toString(box));
        return box;
    }

    /** The arm turns the wright: from the grip until it lets go the hand stays on the same spot of it, and it is still at all other times. */
    @Test
    void wrightMovesOnlyInTheHand() {
        for (int tier = 1; tier <= TIERS; tier++) {
            Matrix4f before = null;
            for (int s = 0; s <= 4000; s++) {
                float progress = s / 4000F;
                var turn = AssemblyPlan.turn(progress);
                Matrix4f held = BenchLayout.matrix(turn, tier);
                float step = AssemblyPlan.turnStep(progress);
                String at = "tier " + tier + " at " + progress;
                if (step >= AssemblyPlan.GRIPPED && step <= AssemblyPlan.RELEASED) {
                    Vector3f hand = BenchArm.reached(BenchArm.angles(BenchLayout.tipAt(progress, tier)));
                    assertTrue(hand.distance(BenchLayout.tail(tier, turn)) < 0.02F, at + " slips out of the hand");
                    // The hand points along the line the wright turns about, and rolls as much as it does.
                    Vector3f nose = held.transformDirection(new Vector3f(0F, 0F, -1F)).normalize();
                    float yaw = (float) Math.toRadians(BenchArm.angles(BenchLayout.tipAt(progress, tier))[0]);
                    assertTrue(nose.distance((float) Math.sin(yaw), 0F, (float) Math.cos(yaw)) < 0.01F, at + " is not held level");
                    float began = progress > 0.8F ? 1F : 0F;
                    assertEquals(180F * (turn.over() - began), BenchLayout.roll(progress), 0.01F, at);
                } else if (before != null) {
                    assertTrue(held.equals(before, 0.002F), at + " moves by itself");
                }
                before = held;
            }
        }
    }

    /** The arm goes from one job to the next without jumps, also into and out of the turns. */
    @Test
    void armNeverJumps() {
        for (int tier = 1; tier <= TIERS; tier++) {
            Vector3f before = null;
            for (int s = 0; s <= 4000; s++) {
                Vector3f hand = BenchArm.reached(BenchArm.angles(BenchLayout.tipAt(s / 4000F, tier)));
                assertTrue(before == null || hand.distance(before) < 0.3F, "tier " + tier + " jumps at " + s / 4000F);
                before = hand;
            }
        }
    }

    /** The box round a part in the directions of the wright itself. */
    private static float[] straight(PartSlot slot, int tier, int rotor, AssemblyPlan.Turn turn) {
        float[] b = WrightModel.partBounds(slot, tier, rotor);
        Vector3f min = new Vector3f();
        Vector3f max = new Vector3f();
        new Matrix4f().rotateY(-BenchLayout.YAW).translate(-8F, 0F, -8.5F).mul(BenchLayout.matrix(turn, tier)).transformAab(b[0], b[1], b[2], b[3], b[4], b[5], min, max);
        return new float[] {min.x, min.y, min.z, max.x, max.y, max.z};
    }

    /** Every link and the hand, as thick as they are, against the real meshes of what is on the wright through the whole job. */
    @Test
    void noArmLinkCrossesTheWright() throws Exception {
        StringBuilder crossed = new StringBuilder();
        for (int tier = 1; tier <= TIERS; tier++) {
            List<Vector3f[]> body = triangles(tier, PartSlot.CHASSIS, 0);
            List<List<Vector3f[]>> parts = new ArrayList<>();
            for (int part = 0; part < BenchArm.PARTS; part++) {
                parts.add(triangles(tier, BenchLayout.slot(part), BenchLayout.rotor(part)));
            }
            for (int s = 0; s <= 300; s++) {
                float progress = s / 300F;
                var fitting = AssemblyPlan.fitting(progress, false);
                int now = fitting.isEmpty() ? -1 : BenchLayout.index(fitting.getFirst());
                float[] tip = BenchLayout.tipAt(progress, tier);
                Matrix4f held = BenchLayout.matrix(AssemblyPlan.turn(progress), tier);
                List<Vector3f[]> wright = new ArrayList<>(body);
                for (int part = 0; part < BenchArm.PARTS; part++) {
                    if (part != now && AssemblyPlan.inPlace(part, progress)) {
                        wright.addAll(parts.get(part));
                    }
                }
                List<Vector3f[]> lines = new ArrayList<>();
                Vector3f[] joints = BenchArm.joints(BenchArm.angles(tip));
                // The very tip touches what it holds.
                joints[3].lerp(joints[2], 0.1F);
                for (int link = 0; link < 3; link++) {
                    float thick = link == 2 ? 0.15F : 0.35F;
                    for (float[] by : new float[][] {{0, 0, 0}, {0, -thick, 0}, {thick, 0, 0}, {-thick, 0, 0}, {0, 0, thick}, {0, 0, -thick}}) {
                        lines.add(new Vector3f[] {new Vector3f(joints[link]).add(by[0], by[1], by[2]), new Vector3f(joints[link + 1]).add(by[0], by[1], by[2]),
                                new Vector3f(link)});
                    }
                }
                Matrix4f back = new Matrix4f(held).invert();
                lines.forEach(line -> {
                    back.transformPosition(line[0]);
                    back.transformPosition(line[1]);
                });
                for (Vector3f[] line : lines) {
                    if (wright.stream().anyMatch(t -> Intersectionf.testRayTriangle(line[0], new Vector3f(line[1]).sub(line[0]), t[0], t[1], t[2], 1.0E-7F)
                            && Intersectionf.intersectRayTriangle(line[0], new Vector3f(line[1]).sub(line[0]), t[0], t[1], t[2], 1.0E-7F) <= 1F)) {
                        crossed.append("tier ").append(tier).append(" part ").append(now).append(" step ")
                                .append(fitting.isEmpty() ? -1F : fitting.getFirst().step()).append(" link ").append((int) line[2].x).append('\n');
                        break;
                    }
                }
            }
        }
        assertEquals("", crossed.toString());
    }

    /** The triangles of a part in chassis pixels, taken from what would be drawn. */
    private static List<Vector3f[]> triangles(int tier, PartSlot slot, int rotor) throws Exception {
        DroneDraw draw = new DroneDraw(0);
        PoseStack stack = new PoseStack();
        if (slot == PartSlot.CHASSIS) {
            DroneMesh mesh = DroneMeshes.get(tier, DroneMeshes.BODY);
            mesh.draw(draw, stack, mesh.pose(), 0);
        } else {
            WrightModel.part(draw, stack, slot, tier, rotor, 0, 0);
        }
        return triangles(draw);
    }

    /** The triangles of everything queued in a draw. */
    static List<Vector3f[]> triangles(DroneDraw draw) throws Exception {
        var field = DroneDraw.class.getDeclaredField("buckets");
        field.setAccessible(true);
        List<Vector3f[]> out = new ArrayList<>();
        for (Object bucket : ((Map<?, ?>) field.get(draw)).values()) {
            for (Object entry : (List<?>) bucket) {
                var pose = entry.getClass().getDeclaredMethod("pose");
                var quads = entry.getClass().getDeclaredMethod("quads");
                pose.setAccessible(true);
                quads.setAccessible(true);
                float[] q = (float[]) quads.invoke(entry);
                for (int at = 0; at < q.length; at += DroneMesh.QUAD) {
                    Vector3f[] corner = new Vector3f[4];
                    for (int c = 0; c < 4; c++) {
                        int v = at + 3 + c * 5;
                        corner[c] = ((Matrix4f) pose.invoke(entry)).transformPosition(new Vector3f(q[v], q[v + 1], q[v + 2]));
                    }
                    out.add(new Vector3f[] {corner[0], corner[1], corner[2]});
                    out.add(new Vector3f[] {corner[0], corner[2], corner[3]});
                }
            }
        }
        assertFalse(out.isEmpty());
        return out;
    }

    static boolean overlaps(float[] a, float[] b) {
        for (int i = 0; i < 3; i++) {
            if (a[i] >= b[i + 3] || b[i] >= a[i + 3]) {
                return false;
            }
        }
        return true;
    }
}
