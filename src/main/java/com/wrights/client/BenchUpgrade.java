package com.wrights.client;

import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;

import com.wrights.drone.AssemblyPlan;
import com.wrights.drone.PartSlot;
import com.wrights.drone.UpgradePlan;
import com.wrights.drone.UpgradePlan.Step;

/**
 * A wright being taken up a tier on the Basic Assembler: the old body, core and head that the arm takes off and puts away
 * into the bench, the inner frame, and the new body in its pieces, unpacked from the kit. In the bench model's pixels.
 */
final class BenchUpgrade {
    /** The middle of the kit where it lies on the mat, between the arm and the lamp. */
    private static final float KIT_X = 9.3F;
    private static final float KIT_Z = 3.5F;
    /** Between the new rotors on the mat: there old parts sink into the bench. */
    private static final Vector3f DROP = new Vector3f(13.3F, BenchArm.MAT + 0.9F, 11.45F);
    private static final float KIT_SCALE = 0.4F;
    /** How much of the kit is left when a piece has been taken out of it. */
    private static final float[] KIT_LEFT = {1.0F, 0.85F, 0.65F, 0.0F};

    /** In chassis pixels: where the hand holds the old body and each new piece (left, right, hood), and where it solders those. */
    private static final Vector3f BODY_GRIP = new Vector3f(8.0F, 8.1F, 10.6F);
    private static final Vector3f[] GRIPS = {new Vector3f(6.05F, 7.45F, 10.2F), new Vector3f(9.95F, 7.45F, 10.2F), BODY_GRIP};
    private static final Vector3f[] SEAMS = {new Vector3f(6.0F, 7.5F, 11.6F), new Vector3f(10.0F, 7.5F, 11.6F), new Vector3f(8.0F, 7.75F, 12.0F)};
    private static final String[] PIECES = {WrightSkin.LEFT, WrightSkin.RIGHT, WrightSkin.HOOD};

    private BenchUpgrade() {
    }

    /** Where a piece of the new body goes, and where it comes out of the kit. Null until resources load. */
    @Nullable
    static BenchLayout.Place place(int part, int tier) {
        int piece = part - UpgradePlan.LEFT;
        DroneMesh skin = DroneMeshes.get(tier, DroneMeshes.SKIN);
        float[] bounds = skin == null ? null : skin.bounds(only(skin, PIECES[piece]));
        if (bounds == null) {
            return null;
        }
        Matrix4f on = BenchLayout.matrix(BenchLayout.ON_ITS_FEET, tier);
        float[] box = BenchLayout.box(bounds, on);
        Vector3f grip = on.transformPosition(new Vector3f(GRIPS[piece]));
        Vector3f lying = new Vector3f(grip).add(KIT_X - (box[0] + box[3]) / 2.0F, BenchArm.MAT - box[1], KIT_Z - (box[2] + box[5]) / 2.0F);
        return new BenchLayout.Place(box, grip, lying, on.transformPosition(new Vector3f(SEAMS[piece])));
    }

    private static DroneMesh.Pose only(DroneMesh skin, String piece) {
        DroneMesh.Pose pose = skin.pose();
        for (String other : PIECES) {
            if (!other.equals(piece)) {
                pose.hide(skin.bone(other));
            }
        }
        return pose;
    }

    /** Where the hand takes hold of what that step takes off a wright that goes from {@code old} to {@code tier}. */
    static Vector3f grip(Step step, int old, int tier) {
        AssemblyPlan.Turn turn = step == Step.HEAD_OFF ? BenchLayout.ON_ITS_BACK : BenchLayout.ON_ITS_FEET;
        Matrix4f on = BenchLayout.matrix(turn, tier);
        float[] bounds = step == Step.BODY_OFF ? null : WrightModel.partBounds(step == Step.CORE_OFF ? PartSlot.CORE : PartSlot.FABRICATOR, old, 0);
        return bounds == null ? on.transformPosition(new Vector3f(BODY_GRIP)) : BenchLayout.top(BenchLayout.box(bounds, on), step == Step.CORE_OFF);
    }

    /** The tip of the arm at any time of the job. */
    static float[] tipAt(float progress, int old, int tier) {
        Step step = UpgradePlan.step(progress);
        float done = step.done(progress);
        float[] from = step.ordinal() == 0 ? BenchArm.home() : leaves(Step.values()[step.ordinal() - 1], tier);
        if (step.takesOff()) {
            return BenchArm.offTip(done, grip(step, old, tier), DROP, from);
        }
        if (step.turns()) {
            return BenchArm.turnTip(done, BenchLayout.tail(tier, UpgradePlan.turn(progress)), from);
        }
        BenchLayout.Place place = BenchJob.place(step.part(), tier);
        return place == null ? BenchArm.home() : BenchArm.tip(step.part(), done, place.lying(), place.grip(), place.solder(), from);
    }

    /** Where the arm is when a step ends. */
    private static float[] leaves(Step step, int tier) {
        if (step.takesOff()) {
            return BenchArm.offLeaves(DROP);
        }
        BenchLayout.Place place = step.turns() ? null : BenchJob.place(step.part(), tier);
        return place == null ? BenchArm.home() : BenchArm.leaves(step.part(), place.grip(), place.solder());
    }

    static float roll(float progress) {
        Step step = UpgradePlan.step(progress);
        return step.turns() ? BenchLayout.roll(step.done(progress), UpgradePlan.turn(progress).over(), step == Step.TURN_BACK ? 1.0F : 0.0F) : 0.0F;
    }

    /** What is on the wright now, in chassis pixels. */
    static void onWright(DroneDraw draw, PoseStack pose, float progress, int old, int tier, double seconds, int light) {
        boolean bare = UpgradePlan.taken(Step.BODY_OFF, progress);
        if (!bare) {
            body(draw, pose, old, seconds, light);
        } else {
            DroneMesh skin = DroneMeshes.get(tier, DroneMeshes.SKIN);
            boolean closed = true;
            for (int i = 0; i < PIECES.length; i++) {
                boolean on = UpgradePlan.inPlace(UpgradePlan.LEFT + i, progress);
                closed &= on;
                if (on && skin != null) {
                    skin.drawBone(draw, pose, skin.pose(), PIECES[i], light);
                }
            }
            DroneMesh frame = DroneMeshes.frame();
            if (!closed && frame != null) {
                frame.draw(draw, pose, frame.pose(), light);
            }
            for (int rotor = 0; rotor < BenchArm.CORE; rotor++) {
                if (UpgradePlan.inPlace(rotor, progress)) {
                    WrightModel.part(draw, pose, PartSlot.ROTOR, tier, rotor, seconds, light);
                }
            }
        }
        swapped(draw, pose, PartSlot.CORE, Step.CORE_OFF, UpgradePlan.CORE, progress, old, tier, seconds, light);
        swapped(draw, pose, PartSlot.FABRICATOR, Step.HEAD_OFF, UpgradePlan.HEAD, progress, old, tier, seconds, light);
    }

    private static void swapped(DroneDraw draw, PoseStack pose, PartSlot slot, Step off, int part, float progress, int old, int tier,
            double seconds, int light) {
        if (!UpgradePlan.taken(off, progress)) {
            WrightModel.part(draw, pose, slot, old, 0, seconds, light);
        } else if (UpgradePlan.inPlace(part, progress)) {
            WrightModel.part(draw, pose, slot, tier, 0, seconds, light);
        }
    }

    /** A whole body with its rotors. */
    private static void body(DroneDraw draw, PoseStack pose, int tier, double seconds, int light) {
        DroneMesh body = DroneMeshes.get(tier, DroneMeshes.BODY);
        if (body != null) {
            body.draw(draw, pose, body.pose(), light);
        }
        for (int rotor = 0; rotor < BenchArm.CORE; rotor++) {
            WrightModel.part(draw, pose, PartSlot.ROTOR, tier, rotor, seconds, light);
        }
    }

    /** What is not on the wright: the old part on its way off, the kit, and the piece that comes out of it. */
    static void beside(DroneDraw draw, PoseStack pose, float progress, int old, int tier, double seconds, int light) {
        Step step = UpgradePlan.step(progress);
        float done = step.done(progress);
        int unpacked = step.ordinal() < Step.LEFT_ON.ordinal() ? 0 : Math.min(3, step.ordinal() - Step.LEFT_ON.ordinal() + 1);
        float before = KIT_LEFT[Math.max(0, unpacked - 1)];
        boolean unpacking = step.part() >= UpgradePlan.LEFT;
        float grown = unpacking ? Math.min(1.0F, done / AssemblyPlan.FETCHED) : 1.0F;
        kit(draw, pose, tier, before + (KIT_LEFT[unpacked] - before) * grown, light);

        if (step.takesOff() && done >= UpgradePlan.TAKEN && done < UpgradePlan.GONE) {
            pose.pushPose();
            pose.mulPose(held(step, progress, old, tier));
            switch (step) {
                case BODY_OFF -> body(draw, pose, old, seconds, light);
                case CORE_OFF -> WrightModel.part(draw, pose, PartSlot.CORE, old, 0, seconds, light);
                default -> WrightModel.part(draw, pose, PartSlot.FABRICATOR, old, 0, seconds, light);
            }
            pose.popPose();
        }
        DroneMesh skin = DroneMeshes.get(tier, DroneMeshes.SKIN);
        BenchLayout.Place place = unpacking && done < AssemblyPlan.CARRIED ? place(step.part(), tier) : null;
        if (place != null && skin != null) {
            Vector3f at = done < AssemblyPlan.FETCHED ? place.lying() : BenchArm.point(tipAt(progress, old, tier));
            pose.pushPose();
            pose.translate(at.x, at.y, at.z);
            pose.scale(grown, grown, grown);
            pose.translate(-place.grip().x, -place.grip().y, -place.grip().z);
            BenchLayout.stand(pose, BenchLayout.ON_ITS_FEET, tier);
            skin.drawBone(draw, pose, skin.pose(), PIECES[step.part() - UpgradePlan.LEFT], light);
            pose.popPose();
        }
    }

    /** From chassis pixels to the bench's for an old part in the hand. It swings round with the arm, and shrinks into the bench. */
    static Matrix4f held(Step step, float progress, int old, int tier) {
        float done = step.done(progress);
        Vector3f grip = grip(step, old, tier);
        Vector3f hand = BenchArm.point(tipAt(progress, old, tier));
        float size = 1.0F - Math.clamp((done - UpgradePlan.ACROSS) / (UpgradePlan.GONE - UpgradePlan.ACROSS), 0.0F, 0.98F);
        return new Matrix4f().translate(hand).rotateY(BenchArm.bearing(hand) - BenchArm.bearing(grip)).scale(size)
                .translate(-grip.x, -grip.y, -grip.z)
                .mul(BenchLayout.matrix(step == Step.HEAD_OFF ? BenchLayout.ON_ITS_BACK : BenchLayout.ON_ITS_FEET, tier));
    }

    /** The upgrade kit on the mat. */
    static void kit(DroneDraw draw, PoseStack pose, int tier, float size, int light) {
        DroneMesh kit = DroneMeshes.get(tier, DroneMeshes.KIT);
        if (kit == null || size <= 0.01F) {
            return;
        }
        pose.pushPose();
        pose.translate(KIT_X, BenchArm.MAT, KIT_Z);
        pose.scale(KIT_SCALE * size, KIT_SCALE * size, KIT_SCALE * size);
        pose.translate(-8.0F, 0.0F, -8.0F);
        kit.draw(draw, pose, kit.pose(), light);
        pose.popPose();
    }
}
