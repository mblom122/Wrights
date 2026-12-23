package com.wrights.client;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.wrights.drone.AssemblyPlan;
import com.wrights.drone.UpgradePlan;
import com.wrights.drone.UpgradePlan.Step;
import org.joml.Intersectionf;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class BenchUpgradeTest {
    @BeforeAll
    static void loadMeshes() throws Exception {
        ArmReachTest.loadMeshes();
    }

    private static BenchJob job(int tier, float progress) {
        return new BenchJob(tier - 1, tier, progress);
    }

    private static Vector3f hand(BenchJob job) {
        return BenchArm.reached(BenchArm.angles(job.tip()));
    }

    /** All 258 quads of every body land in exactly one piece, and the pieces are the same for every tier. */
    @Test
    void bodyIsCutIntoThreePiecesWithNothingLost() throws Exception {
        for (String tier : new String[] {"scout", "ranger", "vector", "tempest", "apex"}) {
            try (var stream = getClass().getResourceAsStream("/assets/wrights/drone/" + tier + "_body.json")) {
                var body = JsonParser.parseString(new String(stream.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
                List<String> before = new ArrayList<>();
                body.getAsJsonArray("bones").forEach(bone -> bone.getAsJsonObject().getAsJsonArray("quads").forEach(quad -> before.add(quad.toString())));
                List<String> after = new ArrayList<>();
                List<Integer> sizes = new ArrayList<>();
                WrightSkin.cut(body).getAsJsonArray("bones").forEach(bone -> {
                    var quads = bone.getAsJsonObject().getAsJsonArray("quads");
                    sizes.add(quads.size());
                    quads.forEach(quad -> after.add(quad.toString()));
                });
                assertEquals(258, before.size(), tier);
                assertEquals(List.of(63, 99, 96), sizes, tier);
                before.sort(null);
                after.sort(null);
                assertEquals(before, after, tier);
            }
        }
    }

    @Test
    void armReachesEverythingAndNeverJumps() {
        for (int tier = 2; tier <= AssemblyPlan.BASIC_TOP; tier++) {
            Vector3f before = null;
            for (int s = 0; s <= 8000; s++) {
                BenchJob job = job(tier, s / 8000F);
                Vector3f hand = hand(job);
                String at = "tier " + tier + " " + UpgradePlan.step(job.progress()) + " " + job.step();
                assertTrue(hand.distance(BenchArm.point(job.tip())) < 0.05F, at + " is out of reach");
                assertTrue(before == null || hand.distance(before) < 0.3F, at + " jumps " + (before == null ? 0 : hand.distance(before)));
                before = hand;
            }
        }
    }

    @Test
    void wrightAndOldPartsMoveOnlyInTheHand() {
        for (int tier = 2; tier <= AssemblyPlan.BASIC_TOP; tier++) {
            Matrix4f before = null;
            for (int s = 0; s <= 8000; s++) {
                BenchJob job = job(tier, s / 8000F);
                Step step = UpgradePlan.step(job.progress());
                Matrix4f now = BenchLayout.matrix(job.turn(), tier);
                String at = "tier " + tier + " " + step + " " + job.step();
                if (step.turns() && job.step() >= AssemblyPlan.GRIPPED && job.step() <= AssemblyPlan.RELEASED + 0.001F) {
                    assertTrue(hand(job).distance(BenchLayout.tail(tier, job.turn())) < 0.02F, at + " slips out of the hand");
                    assertEquals(180F * (job.turn().over() - (step == Step.TURN ? 0F : 1F)), job.roll(), 0.01F, at);
                } else if (before != null) {
                    assertTrue(now.equals(before, 0.002F), at + " moves by itself");
                }
                before = now;
                if (step.takesOff() && job.step() >= UpgradePlan.TAKEN && job.step() < UpgradePlan.TAKEN + 0.01F) {
                    // Where it sat, in the hand.
                    Matrix4f sat = BenchLayout.matrix(job.turn(), tier);
                    assertTrue(BenchUpgrade.held(step, job.progress(), tier - 1, tier).equals(sat, 0.05F), at + " jumps into the hand");
                }
            }
        }
    }

    /** Every link and the hand, as thick as they are, against the real meshes of what is on the wright. */
    @Test
    void noArmLinkCrossesTheWright() throws Exception {
        var crossed = new TreeSet<String>();
        for (int tier = 2; tier <= AssemblyPlan.BASIC_TOP; tier++) {
            for (int s = 0; s < 600; s++) {
                BenchJob job = job(tier, s / 600F);
                Step step = UpgradePlan.step(job.progress());
                DroneDraw draw = new DroneDraw(0);
                // All but the part it is fitting, which the hand touches.
                float without = step.part() < 0 ? job.progress() : Math.min(job.progress(), UpgradePlan.at(step.part(), AssemblyPlan.CARRIED) - 0.0005F);
                BenchUpgrade.onWright(draw, new PoseStack(), without, tier - 1, tier, 0, 0);
                List<Vector3f[]> wright = new ArrayList<>(ArmReachTest.triangles(draw));
                Matrix4f back = BenchLayout.matrix(job.turn(), tier).invert();
                Vector3f[] joints = BenchArm.joints(BenchArm.angles(job.tip()));
                // The very tip touches what it holds.
                joints[3].lerp(joints[2], 0.1F);
                for (int link = 0; link < 3; link++) {
                    float thick = link == 2 ? 0.15F : 0.35F;
                    for (float[] by : new float[][] {{0, 0, 0}, {0, -thick, 0}, {thick, 0, 0}, {-thick, 0, 0}, {0, 0, thick}, {0, 0, -thick}}) {
                        Vector3f a = back.transformPosition(new Vector3f(joints[link]).add(by[0], by[1], by[2]));
                        Vector3f d = back.transformPosition(new Vector3f(joints[link + 1]).add(by[0], by[1], by[2])).sub(a);
                        if (wright.stream().anyMatch(t -> {
                            float hit = Intersectionf.intersectRayTriangle(a, d, t[0], t[1], t[2], 1.0E-7F);
                            return hit >= 0F && hit <= 1F;
                        })) {
                            crossed.add("tier " + tier + " " + step + " " + Math.round(job.step() * 20F) / 20F + " link " + link);
                        }
                    }
                }
            }
        }
        assertEquals("", String.join("\n", crossed));
    }

    /** The old body, core and head swing clear of the lamp and of the bench until they are put down. */
    @Test
    void oldPartsAreCarriedClear() throws Exception {
        float[] lamp = ArmReachTest.lamp();
        var touched = new TreeSet<String>();
        for (int tier = 2; tier <= AssemblyPlan.BASIC_TOP; tier++) {
            DroneDraw kit = new DroneDraw(0);
            BenchUpgrade.kit(kit, new PoseStack(), tier, 1F, 0);
            int first = ArmReachTest.triangles(kit).size();
            for (Step step : new Step[] {Step.BODY_OFF, Step.CORE_OFF, Step.HEAD_OFF}) {
                for (int s = 0; s <= 40; s++) {
                    float done = UpgradePlan.TAKEN + (UpgradePlan.ACROSS - UpgradePlan.TAKEN) * s / 40F + 0.0005F;
                    BenchJob job = job(tier, step.begins() + done * (step.ends() - step.begins()));
                    DroneDraw draw = new DroneDraw(0);
                    BenchUpgrade.beside(draw, new PoseStack(), job.progress(), tier - 1, tier, 0, 0);
                    var all = ArmReachTest.triangles(draw);
                    var carried = step == Step.HEAD_OFF ? all : all.subList(first, all.size());
                    assertFalse(carried.isEmpty(), step + " carries nothing");
                    for (Vector3f[] triangle : carried) {
                        for (Vector3f p : triangle) {
                            if (p.x > lamp[0] && p.x < lamp[3] && p.y > lamp[1] && p.y < lamp[4] && p.z > lamp[2] && p.z < lamp[5]) {
                                touched.add("tier " + tier + " " + step + " " + Math.round(done * 20F) / 20F + " in the lamp's box, " + Math.round(p.z * 10) / 10F);
                            }
                            if (p.y < BenchArm.MAT) {
                                touched.add("tier " + tier + " " + step + " " + Math.round(done * 20F) / 20F + " in the bench");
                            }
                        }
                    }
                }
            }
        }
        assertEquals("", String.join("\n", touched));
    }

    /** The arm does not touch the desk lamp, and the kit lies clear of its foot. */
    @Test
    void lampAndKitAreOutOfTheWay() throws Exception {
        float[] lamp = ArmReachTest.lamp();
        for (int tier = 2; tier <= AssemblyPlan.BASIC_TOP; tier++) {
            for (int s = 0; s < 600; s++) {
                BenchJob job = job(tier, s / 600F);
                Vector3f[] joints = BenchArm.joints(BenchArm.angles(job.tip()));
                String at = UpgradePlan.step(job.progress()) + " " + job.step();
                for (int link = 0; link < 3; link++) {
                    for (float t = 0F; t <= 1F; t += 0.1F) {
                        Vector3f p = new Vector3f(joints[link]).lerp(joints[link + 1], t);
                        assertFalse(ArmReachTest.overlaps(new float[] {p.x - 0.35F, p.y - 0.35F, p.z - 0.35F, p.x + 0.35F, p.y + 0.35F, p.z + 0.35F}, lamp),
                                "The arm touches the lamp at " + at);
                    }
                }
            }
            DroneDraw draw = new DroneDraw(0);
            BenchUpgrade.kit(draw, new PoseStack(), tier, 1F, 0);
            for (Vector3f[] triangle : ArmReachTest.triangles(draw)) {
                for (Vector3f p : triangle) {
                    assertTrue(p.y >= BenchArm.MAT - 0.01F, "The kit sinks into the mat");
                    assertFalse(p.x < lamp[3] && p.z < lamp[5], "The kit lies under the lamp's foot");
                }
            }
        }
    }
}
