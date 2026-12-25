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
    private static final float DECK = 5.3F;

    @BeforeAll
    static void loadMeshes() throws Exception {
        ArmReachTest.loadMeshes();
    }

    /** So many of its rotors, and whether its kit, its core and its head come from a storage network. */
    private static final int[] ALL_MIXES = java.util.stream.IntStream.range(0, 40).toArray();

    /** Every plan from the bench alone, from the network alone and half of each. */
    private static void every(BiConsumer<String, CellPlan> test) {
        every(new int[] {0, 39, 7, 32}, test);
    }

    private static void every(int[] mixes, BiConsumer<String, CellPlan> test) {
        for (boolean hyper : new boolean[] {false, true}) {
            for (int tier = WrightTier.SCOUT; tier <= WrightTier.APEX; tier++) {
                for (int mix : mixes) {
                    CellPlan plan = CellPlan.of(tier - 1, tier, hyper, CellPlan.ring(mix % 5, (mix / 5 & 1) > 0, (mix / 10 & 1) > 0, mix / 20 > 0));
                    test.accept((hyper ? "hyper " : "") + "tier " + tier + " mix " + mix, plan);
                }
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
            for (int ring = 0; ring < 1 << i; ring += (1 << i) / 6 + 1) {
                test.accept("component of " + i + " from " + Integer.toBinaryString(ring), CellPlan.component(i, ring));
            }
        }
    }

    /** Each ingredient comes from above in a hand, lies still, and is soldered before the component is there. */
    @Test
    void ingredientsAreFittedAndSoldered() {
        everyComponent((name, plan) -> {
            assertTrue(name.startsWith("component of " + plan.pieces.size() + " "), name);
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

    private static List<Vector3f[]> wright(CellPlan plan) {
        try {
            DroneDraw draw = new DroneDraw(0);
            CellDraw.onWright(draw, new PoseStack(), plan, 1F, false, 0, 0);
            return new ArrayList<>(ArmReachTest.triangles(draw));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** {minX, minY, minZ, maxX, maxY, maxZ} of a finished wright there. */
    private static float[] box(CellPlan plan, Matrix4f at) {
        float[] box = {99F, 99F, 99F, -99F, -99F, -99F};
        for (Vector3f[] triangle : wright(plan)) {
            for (int i = 0; i < 3; i++) {
                Vector3f corner = at.transformPosition(new Vector3f(triangle[i]));
                for (int axis = 0; axis < 3; axis++) {
                    box[axis] = Math.min(box[axis], corner.get(axis));
                    box[axis + 3] = Math.max(box[axis + 3], corner.get(axis));
                }
            }
        }
        return box;
    }

    private static boolean meet(float[] a, float[] b) {
        return a[0] < b[3] && b[0] < a[3] && a[1] < b[4] && b[1] < a[4] && a[2] < b[5] && b[2] < a[5];
    }

    /** How near a link comes to a box, or 0 inside it. */
    private static float gap(Vector3f from, Vector3f to, float[] box) {
        float least = Float.MAX_VALUE;
        for (int i = 0; i <= 16; i++) {
            Vector3f p = new Vector3f(from).lerp(to, i / 16F);
            Vector3f near = new Vector3f(Math.clamp(p.x, box[0], box[3]), Math.clamp(p.y, box[1], box[4]), Math.clamp(p.z, box[2], box[5]));
            least = Math.min(least, p.distance(near));
        }
        return least;
    }

    private static float[] itemBox(Matrix4f at) {
        Vector3f middle = at.getTranslation(new Vector3f());
        // An item is five pixels wide and lies flat.
        float half = 2.5F * at.m11();
        return new float[] {middle.x - half, middle.y - 0.2F, middle.z - half, middle.x + half, middle.y + 0.2F, middle.z + half};
    }

    /** What is finished lies on the deck, inside the block, and no arm goes through it whatever it is doing. */
    @Test
    void whatRestsOnTheBenchIsClearOfTheArms() {
        TreeMap<String, Float> close = new TreeMap<>();
        float[] component = itemBox(CellPlan.laid(0F));
        List<float[]> resting = new ArrayList<>(List.of(component));
        every((name, plan) -> {
            float[] box = box(plan, CellPlan.resting(0F));
            String at = name + " rests at " + java.util.Arrays.toString(box);
            if (box[0] < 0F || box[2] < 0F || box[3] > 16F || box[5] > 16F || box[1] < DECK || box[1] > DECK + 0.5F || meet(box, component)) {
                close.put(at, box[1]);
            }
            resting.add(box);
            assertTrue(CellPlan.resting(1F).equals(CellPlan.matrix(CellPlan.ON_ITS_FEET), 0.001F), name + " jumps when it comes to work");
        });
        BiConsumer<String, CellPlan> clear = (name, plan) -> {
            for (int s = 0; s <= 400; s++) {
                for (int arm = 0; arm < 4; arm++) {
                    Vector3f[] joints = joints(plan, arm, s / 400F);
                    for (int link = 0; link < 3; link++) {
                        for (float[] box : resting) {
                            float gap = gap(joints[link], joints[link + 1], box);
                            if (gap < (link == 2 ? 0.35F : 0.5F)) {
                                close.merge(name + " arm " + (arm + 1) + "." + link + (box == component ? " and the component" : " and the wright"), gap, Math::min);
                            }
                        }
                    }
                }
            }
        };
        every(clear);
        everyComponent(clear);
        none(close);
    }

    /** On its way between the two places it goes round the arms, which wait over their feet, and over the component. */
    @Test
    void theWayAsideIsFree() {
        TreeMap<String, Float> close = new TreeMap<>();
        every((name, plan) -> {
            for (int s = 0; s <= 40; s++) {
                float share = s / 40F;
                float[] box = box(plan, CellPlan.resting(share));
                if (meet(box, itemBox(CellPlan.laid(0F)))) {
                    close.merge(name + " and the component at " + share, 0F, Math::min);
                }
                for (int arm = 0; arm < 4; arm++) {
                    Vector3f[] joints = joints(plan, arm, 1F);
                    for (int link = 0; link < 3; link++) {
                        float gap = gap(joints[link], joints[link + 1], box);
                        if (gap < 0.35F) {
                            close.merge(name + " arm " + (arm + 1) + "." + link + " at " + share, gap, Math::min);
                        }
                    }
                }
            }
        });
        none(close);
    }

    /** What lay in the assembler comes up out of the hatch beside the arm that fetches it, old parts go down there, and only the rest uses the ring. */
    @Test
    void onlyWhatCameFromTheNetworkUsesTheRing() {
        BiConsumer<String, CellPlan> ways = (name, plan) -> {
            boolean any = false;
            for (CellPlan.Piece piece : plan.pieces) {
                String what = name + " " + piece;
                any |= piece.ring();
                assertFalse(piece.ring() && piece.kind().old(), what + " is an old part in the ring");
                float out = piece.kind().old() ? piece.third() - 1.0E-4F : piece.first();
                Vector3f grip = piece.kind() == CellPlan.Kind.ITEM ? new Vector3f() : CellPlan.matrix(piece.held()).invert().transformPosition(new Vector3f(piece.grip()));
                Vector3f from = plan.loose(piece, out).transformPosition(grip);
                Vector3f hatch = CellPlan.HATCHES[piece.arm()];
                if (piece.ring()) {
                    assertTrue(from.distance(CellPlan.MIDDLE.x, CellPlan.TELEPORT, CellPlan.MIDDLE.z) < 0.05F, what + " comes from " + from);
                    assertTrue(plan.teleporting((piece.first() + piece.second()) / 2F) > 0.9F, what + " comes without light");
                } else {
                    assertTrue(from.y < CellPlan.DECK && from.distance(hatch.x, from.y, hatch.z) < 0.05F, what + " comes from " + from);
                    assertEquals(1F, plan.open(piece.arm(), piece.kind().old() ? piece.third() : piece.first()), 0.01F, what + " has a shut hatch");
                }
            }
            for (int s = 0; s <= 400; s++) {
                assertTrue(any || plan.teleporting(s / 400F) == 0F, name + " lights the ring for nothing");
            }
            for (int arm = 0; arm < 4; arm++) {
                assertEquals(0F, plan.open(arm, 1F), 0.001F, name + " leaves a hatch open");
            }
        };
        every(ALL_MIXES, ways);
        everyComponent(ways);
        for (int rotors = 0; rotors <= 4; rotors++) {
            CellPlan plan = CellPlan.of(2, 3, false, CellPlan.ring(rotors, false, false, false));
            assertEquals(rotors, plan.pieces.stream().filter(CellPlan.Piece::ring).count());
        }
    }

    /** The bare chassis of a new wright: out of the third arm's hatch, up, and to where it is worked on, with nothing in the way. */
    @Test
    void anArmLiftsTheBareChassisOut() {
        CellPlan plan = CellPlan.lifting(WrightTier.SCOUT);
        CellPlan.Piece body = plan.pieces.getFirst();
        TreeMap<String, Float> close = new TreeMap<>();
        assertTrue(plan.lifts() && plan.pieces.size() == 1 && plan.welds.isEmpty());
        Vector3f before = null;
        for (int s = 0; s <= 300; s++) {
            float progress = s / 300F;
            Vector3f[][] arms = new Vector3f[4][];
            for (int arm = 0; arm < 4; arm++) {
                arms[arm] = joints(plan, arm, progress);
                assertTrue(arms[arm][3].distance(CellArm.point(plan.tip(arm, progress))) < 0.05F, "Arm " + (arm + 1) + " is out of reach at " + progress);
            }
            // A tenth of a tick.
            assertTrue(before == null || arms[body.arm()][3].distance(before) < 0.4F, "It jumps at " + progress);
            before = arms[body.arm()][3];
            for (int arm = 0; arm < 4; arm++) {
                for (int i = 0; arm != body.arm() && i < 9; i++) {
                    float gap = gap(arms[arm][i / 3], arms[arm][i / 3 + 1], arms[body.arm()][i % 3], arms[body.arm()][i % 3 + 1]);
                    if (gap < 1F) {
                        close.merge("arm " + (arm + 1) + " at " + progress, gap, Math::min);
                    }
                }
            }
            assertEquals(0F, plan.teleporting(progress));
        }
        none(close);
        assertTrue(plan.loose(body, body.first()).transformPosition(new Vector3f(8F, 8F, 8F)).y < CellPlan.DECK, "It does not begin in the bench");
        assertTrue(plan.loose(body, body.third() - 1.0E-4F).equals(CellPlan.matrix(CellPlan.ON_ITS_FEET), 0.02F), "It jumps when it is let go");
        assertTrue(body.first() < AdvancedAssemblerRenderer.READY && body.second() > AdvancedAssemblerRenderer.READY, "The hand takes it before the arm is ready");
        for (int arm = 0; arm < 4; arm++) {
            assertTrue(joints(plan, arm, 1F)[3].distance(CellArm.point(CellArm.ARMS.get(arm).waiting())) < 0.05F, "Arm " + (arm + 1) + " is not back");
        }
    }

    /** The hatches lie in the deck, apart from each other, from the arms' feet and from what rests on the bench. */
    @Test
    void theHatchesHaveRoom() {
        List<float[]> taken = new ArrayList<>(List.of(itemBox(CellPlan.laid(0F))));
        for (int tier = WrightTier.SCOUT; tier <= WrightTier.APEX; tier++) {
            taken.add(box(CellPlan.of(tier - 1, tier, false, 0), CellPlan.resting(0F)));
        }
        // The round foot plates of the arms.
        CellArm.ARMS.forEach(arm -> taken.add(new float[] {arm.shoulder().x - 1.6F, 5F, arm.shoulder().z - 1.6F, arm.shoulder().x + 1.6F, 8F, arm.shoulder().z + 1.6F}));
        for (Vector3f hatch : CellPlan.HATCHES) {
            float half = CellPlan.HATCH / 2F;
            float[] box = {hatch.x - half, 5F, hatch.z - half, hatch.x + half, 6.5F, hatch.z + half};
            assertTrue(box[0] >= 1F && box[2] >= 2.8F && box[3] <= 15F && box[5] <= 14.8F, hatch + " is not in the deck");
            for (float[] other : taken) {
                assertFalse(meet(box, other), hatch + " is under " + java.util.Arrays.toString(other));
            }
            taken.add(box);
        }
    }

    /** The middles of two links never come closer than the links are thick. */
    @Test
    void armsKeepClearOfEachOther() {
        TreeMap<String, Float> close = new TreeMap<>();
        BiConsumer<String, CellPlan> clear = (name, plan) -> {
            for (int s = 0; s <= 500; s++) {
                float progress = s / 500F;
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
        };
        every(ALL_MIXES, clear);
        everyComponent(clear);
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
