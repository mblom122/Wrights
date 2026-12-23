package com.wrights.client;

import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;

import com.wrights.drone.AssemblyPlan;
import com.wrights.drone.PartSlot;

/** Where a wright and its parts are on the Basic Assembler, in the bench model's pixels with its front to the south. */
final class BenchLayout {
    static final AssemblyPlan.Turn ON_ITS_FEET = new AssemblyPlan.Turn(0.0F, 0.0F);
    static final AssemblyPlan.Turn ON_ITS_BACK = new AssemblyPlan.Turn(1.0F, 0.0F);

    /** Size of a wright on the bench against its chassis model, and where its chassis' 8, 0, 8 is. */
    private static final float SCALE = 0.4F;
    private static final float CENTRE_X = 8.0F;
    private static final float CENTRE_Y = 9.5F;
    private static final float CENTRE_Z = 8.5F;
    /** The middle of the body's tail, in chassis pixels: there the arm takes hold of it, and it turns about the line on through its nose. */
    private static final Vector3f TAIL = new Vector3f(8.0F, 6.8F, 12.0F);
    private static final float AXIS_Y = CENTRE_Y + TAIL.y * SCALE;
    private static final float LIFT = 3.5F;
    /** It stands with its tail to the arm, so the hand gets in between the two rear rotors. */
    static final float YAW = (float) Math.atan2(BenchArm.SHOULDER.x - CENTRE_X, BenchArm.SHOULDER.z - CENTRE_Z);
    /** Top of the clamps: on its back it lies on its rotors there. */
    static final float CLAMPS = 11.7F;
    /** Gap between the Fabricator Head or the core and the hand that solders it on, and how high over their foot that is. */
    private static final float BESIDE = 0.35F;
    private static final float FOOT = 0.6F;
    /** The core sinks into the chassis; the hand holds it this far over its top to stay out of there. */
    private static final float CORE_HELD = 0.25F;

    /**
     * A part's points.
     *
     * @param box the part in its place on the wright, on its back for the Fabricator Head: {minX, minY, minZ, maxX, maxY, maxZ}
     * @param grip where the hand holds it there
     * @param lying the grip point while the part lies on the mat
     * @param solder where it is soldered on
     */
    record Place(float[] box, Vector3f grip, Vector3f lying, Vector3f solder) {
    }

    private BenchLayout() {
    }

    static PartSlot slot(int part) {
        return part < BenchArm.CORE ? PartSlot.ROTOR : part == BenchArm.FABRICATOR ? PartSlot.FABRICATOR : PartSlot.CORE;
    }

    /** Which rotor a part is; 0 for the others. */
    static int rotor(int part) {
        return part < BenchArm.CORE ? part : 0;
    }

    static int index(AssemblyPlan.Fitting fitting) {
        return switch (fitting.slot()) {
            case ROTOR -> fitting.rotor();
            case FABRICATOR -> BenchArm.FABRICATOR;
            default -> BenchArm.CORE;
        };
    }

    /** From a wright's chassis pixels to the bench's. */
    static Matrix4f matrix(AssemblyPlan.Turn turn, int tier) {
        float[] rotor = WrightModel.partBounds(PartSlot.ROTOR, tier, 0);
        float[] core = WrightModel.partBounds(PartSlot.CORE, tier, 0);
        float top = CENTRE_Y + (rotor == null || core == null ? 8.0F : Math.max(rotor[4], core[4])) * SCALE;
        // On its back the top of its rotors or core is lowest, and lies on the clamps.
        float settled = CLAMPS + top - 2.0F * AXIS_Y;
        return new Matrix4f()
                .translate(CENTRE_X, AXIS_Y + turn.over() * settled + turn.lift() * LIFT, CENTRE_Z)
                .rotateY(YAW)
                .rotateZ((float) Math.PI * turn.over())
                .translate(0.0F, CENTRE_Y - AXIS_Y, 0.0F)
                .scale(SCALE)
                .translate(-8.0F, 0.0F, -8.0F);
    }

    /** Lets what is drawn next in chassis pixels stand on the bench. */
    static void stand(PoseStack pose, AssemblyPlan.Turn turn, int tier) {
        pose.mulPose(matrix(turn, tier));
    }

    /** The box on the bench round a part or the chassis of a wright that is held that way. */
    @Nullable
    static float[] box(PartSlot slot, int tier, int rotor, AssemblyPlan.Turn turn) {
        float[] box = WrightModel.partBounds(slot, tier, rotor);
        return box == null ? null : box(box, matrix(turn, tier));
    }

    /** The box on the bench round a box in chassis pixels. */
    static float[] box(float[] box, Matrix4f on) {
        Vector3f min = new Vector3f();
        Vector3f max = new Vector3f();
        on.transformAab(box[0], box[1], box[2], box[3], box[4], box[5], min, max);
        return new float[] {min.x, min.y, min.z, max.x, max.y, max.z};
    }

    /** Where the hand holds what is in a box on the bench. */
    static Vector3f top(float[] box, boolean core) {
        return new Vector3f((box[0] + box[3]) / 2.0F, box[4] + (core ? CORE_HELD : 0.0F), (box[2] + box[5]) / 2.0F);
    }

    /** Null until resources load. */
    @Nullable
    static Place place(int part, int tier) {
        boolean head = part == BenchArm.FABRICATOR;
        float[] box = box(slot(part), tier, rotor(part), head ? ON_ITS_BACK : ON_ITS_FEET);
        if (box == null) {
            return null;
        }
        Vector3f grip = top(box, part == BenchArm.CORE);
        Vector3f lying = BenchArm.spot(part).add(0.0F, grip.y - box[1], 0.0F);
        // The head's and the core's seam is at their foot; it is soldered on the arm's side.
        Vector3f solder = part < BenchArm.CORE ? new Vector3f(grip) : new Vector3f(grip.x, box[1] + FOOT, grip.z).add(beside(slot(part), tier));
        return new Place(box, grip, lying, solder);
    }

    /** From the middle of a part to just outside its side towards the arm. */
    private static Vector3f beside(PartSlot slot, int tier) {
        float[] box = WrightModel.partBounds(slot, tier, 0);
        return new Vector3f(0.0F, 0.0F, (box[5] - box[2]) / 2.0F * SCALE + BESIDE).rotateY(YAW);
    }

    /** Where the arm holds a wright that is held that way. */
    static Vector3f tail(int tier, AssemblyPlan.Turn turn) {
        return matrix(turn, tier).transformPosition(new Vector3f(TAIL));
    }

    /** The tip of the arm at any time while the bench works. */
    static float[] tipAt(float progress, int tier) {
        var fitting = AssemblyPlan.fitting(progress, false);
        if (!fitting.isEmpty()) {
            int part = index(fitting.getFirst());
            Place place = place(part, tier);
            return place == null ? BenchArm.home() : tip(part, tier, fitting.getFirst().step(), place);
        }
        float step = AssemblyPlan.turnStep(progress);
        return step < 0.0F ? BenchArm.home() : BenchArm.turnTip(step, tail(tier, AssemblyPlan.turn(progress)),
                leaves(AssemblyPlan.inPlace(BenchArm.FABRICATOR, progress) ? BenchArm.FABRICATOR : BenchArm.CORE, tier));
    }

    /** Degrees the hand is rolled round its own length: with the wright it holds, and on to where it began when it has let go. */
    static float roll(float progress) {
        float step = AssemblyPlan.turnStep(progress);
        if (step < 0.0F) {
            return 0.0F;
        }
        // The second turn begins on its back.
        return roll(step, AssemblyPlan.turn(progress).over(), AssemblyPlan.inPlace(BenchArm.FABRICATOR, progress) ? 1.0F : 0.0F);
    }

    /** That for a turn that has come to {@code step} and began with the wright {@code began} of the way over. */
    static float roll(float step, float over, float began) {
        float on = Math.clamp((step - AssemblyPlan.RELEASED) / (1.0F - AssemblyPlan.RELEASED), 0.0F, 1.0F);
        return 180.0F * (over - began) * (1.0F + on);
    }

    /** The tip of the arm during a part's step. */
    static float[] tip(int part, int tier, float step, Place place) {
        // Before the first part it waited, and before the Fabricator Head it turned the wright over.
        float[] from = part == 0 || part == BenchArm.FABRICATOR ? null : leaves(part - 1, tier);
        return BenchArm.tip(part, step, place.lying(), place.grip(), place.solder(), from);
    }

    private static float[] leaves(int part, int tier) {
        Place place = place(part, tier);
        return place == null ? BenchArm.home() : BenchArm.leaves(part, place.grip(), place.solder());
    }
}
