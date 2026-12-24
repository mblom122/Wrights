package com.wrights.client;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;
import java.util.function.BiConsumer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.wrights.drone.WrightTier;
import org.joml.Intersectionf;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The four arms of the Advanced Assembler, for every wright it builds or takes up a tier and at both speeds. */
class CellPlanTest {
    private static final int STEPS = 6000;

    @BeforeAll
    static void loadMeshes() throws Exception {
        ArmReachTest.loadMeshes();
    }

    private static void every(BiConsumer<String, CellPlan> test) {
        for (boolean hyper : new boolean[] {false, true}) {
            for (int tier = WrightTier.SCOUT; tier <= WrightTier.APEX; tier++) {
                test.accept((hyper ? "hyper " : "") + "tier " + tier, CellPlan.of(tier - 1, tier, hyper));
            }
        }
    }

    private static Vector3f[] joints(CellPlan plan, int arm, float progress) {
        CellArm it = CellArm.ARMS.get(arm);
        return it.joints(it.angles(plan.tip(arm, progress)));
    }

    private static void none(TreeMap<String, Float> found) {
        StringBuilder out = new StringBuilder();
        found.forEach((what, much) -> out.append(what).append(": ").append(much).append('\n'));
        assertEquals("", out.toString());
    }

    private static void everyComponent(BiConsumer<String, CellPlan> test) {
        for (int i = 1; i <= 8; i++) {
            test.accept("component of " + i, CellPlan.component(i));
        }
    }

    /** Each ingredient comes from above in a hand, lies still, and is soldered before the component is there. */
    @Test
    void ingredientsAreFittedAndSoldered() {
        everyComponent((name, plan) -> {
            assertEquals(name, "component of " + plan.pieces.size());
            assertEquals(0F, CellPlan.finished(0.5F).m11(), 0.001F, name);
            assertEquals(1F, CellPlan.finished(1F).m11(), 0.001F, name);
            for (CellPlan.Piece piece : plan.pieces) {
                Matrix4f before = null;
                for (int s = 0; s <= STEPS; s++) {
                    float progress = (float) s / STEPS;
                    Matrix4f now = plan.ingredient(piece, progress);
                    if (before != null && before.m11() > 0.05F && now.m11() > 0.05F) {
                        assertTrue(now.getTranslation(new Vector3f()).distance(before.getTranslation(new Vector3f())) < 0.25F, name + " " + piece + " jumps at " + progress);
                    }
                    before = now;
                }
                assertEquals(0F, before.m11(), 0.001F, name + " " + piece + " is left over");
            }
            assertTrue(plan.welds.stream().filter(w -> w.begins() > plan.pieces.getLast().third()).count() >= 4, name + " does not solder when all is there");
        });
    }

    @Test
    void armsReachEverythingAndNeverJump() {
        TreeMap<String, Float> wrong = new TreeMap<>();
        BiConsumer<String, CellPlan> reach = (name, plan) -> {
            for (int arm = 0; arm < 4; arm++) {
                Vector3f before = null;
                for (int s = 0; s <= STEPS; s++) {
                    float progress = (float) s / STEPS;
                    Vector3f hand = joints(plan, arm, progress)[3];
                    float off = hand.distance(CellArm.point(plan.tip(arm, progress)));
                    String at = name + " arm " + (arm + 1) + " at " + Math.round(progress * 100) / 100F;
                    if (off > 0.05F) {
                        wrong.merge(at + " is out of reach", off, Math::max);
                    }
                    if (before != null && hand.distance(before) > 0.25F) {
                        wrong.merge(at + " jumps", hand.distance(before), Math::max);
                    }
                    before = hand;
                }
                assertTrue(before.distance(CellArm.point(CellArm.ARMS.get(arm).waiting())) < 0.05F, name + " ends where it began");
            }
        };
        every(reach);
        everyComponent(reach);
        none(wrong);
    }

    /** Lifted under the ring, over and back, and moved by nothing but the two hands. */
    @Test
    void theTwoEndArmsTurnTheWright() {
        every((name, plan) -> {
            Matrix4f before = null;
            Matrix3f[] held = new Matrix3f[4];
            float high = 0F;
            for (int s = 0; s <= STEPS; s++) {
                float progress = (float) s / STEPS;
                Matrix4f now = CellPlan.matrix(plan.turn(progress));
                high = Math.max(high, plan.turn(progress).lift());
                for (int arm = 1; arm < 4; arm += 2) {
                    if (!plan.gripped(progress)) {
                        held[arm] = null;
                        continue;
                    }
                    CellArm it = CellArm.ARMS.get(arm);
                    Vector3f end = now.transformPosition(new Vector3f(arm == 1 ? CellPlan.TAIL : CellPlan.NOSE));
                    assertTrue(joints(plan, arm, progress)[3].distance(end) < 0.05F, name + " slips out of arm " + (arm + 1) + " at " + progress);
                    // The hand keeps its hold: it turns exactly as the wright does.
                    Matrix3f hold = now.get3x3(new Matrix3f()).normal().invert()
                            .mul(CellArm.held(it.angles(plan.tip(arm, progress)), plan.roll(arm, progress)));
                    assertTrue(held[arm] == null || hold.equals(held[arm], 0.02F), name + " turns in arm " + (arm + 1) + " at " + progress);
                    held[arm] = held[arm] == null ? hold : held[arm];
                }
                if (before != null && !plan.gripped(progress)) {
                    assertTrue(now.equals(before, 0.002F), name + " moves by itself at " + progress);
                }
                before = now;
            }
            assertEquals(1F, high, 0.01F);
            assertEquals(1F, plan.turn(plan.welds.getLast().begins()).over(), 0.001F, name + " gets its head from below");
            assertEquals(0F, plan.turn(1F).over(), 0.001F);
        });
    }

    @Test
    void everyPartIsFittedOnceAndLandsInItsPlace() {
        every((name, plan) -> {
            assertEquals(plan.old == 0 ? 6 : 12, plan.pieces.size(), name);
            for (CellPlan.Piece piece : plan.pieces) {
                String what = name + " " + piece;
                float edge = piece.kind().old() ? piece.first() : piece.third() - 1.0E-4F;
                assertTrue(plan.loose(piece, edge).equals(CellPlan.matrix(plan.turn(edge)), 0.05F), what + " jumps on or off the wright");
                float change = piece.second();
                assertTrue(plan.loose(piece, change - 1.0E-4F).equals(plan.loose(piece, change + 1.0E-4F), 0.05F), what + " jumps into or out of the hand");
                if (!piece.kind().old()) {
                    assertTrue(plan.welds.stream().anyMatch(w -> w.begins() >= piece.third() - 1.0E-4F && w.begins() < piece.third() + 0.045F), what + " is not soldered");
                }
            }
        });
    }

    /** Every link and hand, as thick as they are, against the real meshes of what is on the wright. */
    @Test
    void noArmCrossesTheWright() {
        TreeMap<String, Float> crossed = new TreeMap<>();
        every((name, plan) -> {
            for (int s = 0; s < 400; s++) {
                float progress = s / 400F;
                List<Vector3f[]> wright;
                try {
                    DroneDraw draw = new DroneDraw(0);
                    CellDraw.onWright(draw, new PoseStack(), plan, progress, true, 0, 0);
                    wright = new ArrayList<>(ArmReachTest.triangles(draw));
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
                Matrix4f back = CellPlan.matrix(plan.turn(progress)).invert();
                for (int arm = 0; arm < 4; arm++) {
                    Vector3f[] joints = joints(plan, arm, progress);
                    // The very tip touches what it holds.
                    joints[3].lerp(joints[2], 0.15F);
                    for (int link = 0; link < 3; link++) {
                        float thick = link == 2 ? 0.15F : 0.35F;
                        for (float[] by : new float[][] {{0, 0, 0}, {0, -thick, 0}, {thick, 0, 0}, {-thick, 0, 0}, {0, 0, thick}, {0, 0, -thick}}) {
                            Vector3f a = back.transformPosition(new Vector3f(joints[link]).add(by[0], by[1], by[2]));
                            Vector3f d = back.transformPosition(new Vector3f(joints[link + 1]).add(by[0], by[1], by[2])).sub(a);
                            for (Vector3f[] t : wright) {
                                float hit = Intersectionf.intersectRayTriangle(a, d, t[0], t[1], t[2], 1.0E-7F);
                                if (hit >= 0F && hit <= 1F) {
                                    crossed.merge(name + " arm " + (arm + 1) + " link " + link + " at " + Math.round(progress * 100) / 100F, 1F, Float::sum);
                                    break;
                                }
                            }
                        }
                    }
                }
            }
        });
        none(crossed);
    }

    /** The middles of two links never come closer than the links are thick. */
    @Test
    void armsKeepClearOfEachOther() {
        TreeMap<String, Float> close = new TreeMap<>();
        every((name, plan) -> {
            for (int s = 0; s <= 1000; s++) {
                float progress = s / 1000F;
                Vector3f[][] arms = new Vector3f[4][];
                for (int arm = 0; arm < 4; arm++) {
                    arms[arm] = joints(plan, arm, progress);
                }
                for (int a = 0; a < 4; a++) {
                    for (int b = a + 1; b < 4; b++) {
                        for (int i = 0; i < 3; i++) {
                            for (int j = 0; j < 3; j++) {
                                float thick = (i == 2 ? 0.35F : 0.5F) + (j == 2 ? 0.35F : 0.5F);
                                float gap = gap(arms[a][i], arms[a][i + 1], arms[b][j], arms[b][j + 1]);
                                if (gap < thick) {
                                    close.merge(name + " arms " + (a + 1) + "." + i + " and " + (b + 1) + "." + j + " at " + Math.round(progress * 100) / 100F, gap, Math::min);
                                }
                            }
                        }
                    }
                }
            }
        });
        none(close);
    }

    private static float gap(Vector3f a, Vector3f b, Vector3f c, Vector3f d) {
        float least = Float.MAX_VALUE;
        for (int i = 0; i <= 16; i++) {
            Vector3f p = new Vector3f(a).lerp(b, i / 16F);
            Vector3f way = new Vector3f(d).sub(c);
            float t = Math.clamp(new Vector3f(p).sub(c).dot(way) / way.lengthSquared(), 0F, 1F);
            least = Math.min(least, p.distance(way.mul(t).add(c)));
        }
        return least;
    }
}
