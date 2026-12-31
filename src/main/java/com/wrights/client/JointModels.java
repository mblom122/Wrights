package com.wrights.client;

import java.util.ArrayList;
import java.util.List;

import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;

import com.wrights.power.BeamLinkBlock;
import com.wrights.power.EnergyCableBlock;
import com.wrights.power.PowerJoint;

/**
 * Draws the Energy Cable and the Resonance Cable on into the machine beside it, and the Beam Link down into the one it sits on, as {@link PowerJoint} says.
 * What is drawn follows the block next to it, so there is no block state for it, and nothing to save or send.
 * This says which faces there are. {@code JointBaking} makes them part of the block's model.
 */
final class JointModels {
    private static final Direction[] SIDES = Direction.values();

    private JointModels() {
    }

    /**
     * One face of what is drawn on, in the block's sixteenths.
     *
     * @param turn   how far its picture is turned, in degrees
     * @param line   it has the picture of the cable's lit line, and not the cable's own
     * @param bright it gives its own light. It is shaded by its side also then, as the cable is, or the line would change where the two meet.
     */
    record Face(Vector3f from, Vector3f to, Direction side, float[] uv, int turn, boolean line, boolean bright) {
    }

    /** What is drawn on for a cable, on one of its sides. */
    record Arm(Direction side, PowerJoint joint, boolean lit) {
        List<Face> faces(Look look) {
            Boxes boxes = new Boxes(look, side);
            boxes.rod(0.0F, joint.in(), look.rod);
            boxes.line(0.0F, joint.in(), lit);
            boxes.band(-0.7F, Math.min(0.7F, joint.in()));
            if (joint.down() >= 0.0F) {
                boxes.drop(joint.in() - 2.0F, joint.in(), joint.down(), 8.0F - look.rod, look.rod);
                boxes.lineDown(joint.in() - 1.0F, joint.down(), 7.7F, lit);
            }
            return boxes.faces;
        }
    }

    /** What is drawn on for a Beam Link: its neck. */
    record Neck(Direction side, PowerJoint joint) {
        List<Face> faces(Look look) {
            Boxes boxes = new Boxes(look, side);
            float half = joint.neck() / 2.0F;
            if (joint.in() > joint.sink()) {
                boxes.rod(joint.sink(), joint.in(), half);
            }
            if (joint.down() >= 0.0F) {
                boxes.drop(joint.in() - joint.neck(), joint.in(), joint.down(), 8.0F - half, half);
            }
            return boxes.faces;
        }

        /** How far the whole link moves down into what it sits on, in blocks. */
        Vector3f sunk() {
            float far = joint.sink() / 16.0F;
            return new Vector3f(side.getStepX() * far, side.getStepY() * far, side.getStepZ() * far);
        }
    }

    static List<Arm> arms(BlockGetter level, BlockPos pos, BlockState state) {
        List<Arm> arms = List.of();
        for (Direction side : SIDES) {
            if (state.getValue(EnergyCableBlock.ARMS.get(side))) {
                PowerJoint joint = PowerJoint.at(level, pos, side);
                if (joint != PowerJoint.NONE) {
                    arms = arms.isEmpty() ? new ArrayList<>() : arms;
                    arms.add(new Arm(side, joint, state.getValue(EnergyCableBlock.POWERED)));
                }
            }
        }
        return arms;
    }

    @Nullable
    static Neck neck(BlockGetter level, BlockPos pos, BlockState state) {
        Direction to = state.getValue(BeamLinkBlock.FACING).getOpposite();
        PowerJoint joint = PowerJoint.at(level, pos, to);
        return joint == PowerJoint.NONE ? null : new Neck(to, joint);
    }

    /**
     * What a cable's model looks like, so what is drawn on goes on from it: half the width of its rod and of its bands, whether its
     * line is on all four sides, and where in its picture each part is.
     */
    record Look(float rod, float band, boolean around, float[] along, float[] tall, float[] end, float[] ring, float[] line, float[] lit) {
        static final Look ENERGY = new Look(1.0F, 1.2F, false, new float[] {1.0F, 0.0625F, 2.25F, 0.4375F}, new float[] {2.3125F, 0.0625F, 2.6875F, 1.3125F},
                new float[] {0.5625F, 0.0625F, 0.9375F, 0.4375F}, new float[] {0.0625F, 0.0625F, 0.5F, 0.5F}, new float[] {3.6875F, 0.0625F, 4.9375F, 0.1875F},
                new float[] {0.0F, 0.0F, 16.0F, 2.0F});
        /** The light of this one goes from violet to blue on its way out. What is drawn on goes on in the blue it ends with. */
        static final Look RESONANCE = new Look(1.1F, 1.4F, true, new float[] {0.0625F, 2.0F, 2.1875F, 2.6875F}, new float[] {2.5F, 2.0F, 3.1875F, 4.125F},
                new float[] {3.5F, 2.0F, 4.1875F, 2.6875F}, new float[] {6.0F, 2.0F, 6.875F, 2.875F}, new float[] {2.125F, 5.75F, 2.1875F, 5.9375F},
                new float[] {15.0F, 0.0F, 16.0F, 3.0F});
    }

    /** Builds boxes that go from the middle of one side of a block out of it. Far is counted from that side, away from the block. */
    private static final class Boxes {
        final List<Face> faces = new ArrayList<>();
        private final Look look;
        private final Direction to;
        /** The way across the cable that its lines are on. */
        private final Direction.Axis across;

        Boxes(Look look, Direction to) {
            this.look = look;
            this.to = to;
            across = to.getAxis() == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X;
        }

        void rod(float near, float far, float half) {
            dark(at(near, 8.0F - half, 8.0F - half), at(far, 8.0F + half, 8.0F + half), to.getAxis());
        }

        /** From there down, for a cable that comes in over a low deck. */
        void drop(float near, float far, float low, float high, float half) {
            dark(at(near, low, 8.0F - half), at(far, high, 8.0F + half), Direction.Axis.Y);
        }

        void band(float near, float far) {
            Vector3f a = at(near, 8.0F - look.band, 8.0F - look.band);
            Vector3f b = at(far, 8.0F + look.band, 8.0F + look.band);
            for (Direction face : SIDES) {
                quad(a, b, face, look.ring, 0, false, false);
            }
        }

        void line(float near, float far, boolean lit) {
            lines(at(near, 7.7F, 6.85F), at(far, 8.3F, 9.15F), to.getAxis(), across, false);
            if (lit) {
                lines(at(near, 7.68F, 6.83F), at(far, 8.32F, 9.17F), to.getAxis(), across, true);
            }
            if (look.around) {
                // The two sides that are left: above and below, or for a cable that goes up or down the other two.
                Direction.Axis other = to.getAxis() == Direction.Axis.Y ? Direction.Axis.Z : Direction.Axis.Y;
                lines(at(near, 6.85F, 7.7F), at(far, 9.15F, 8.3F), to.getAxis(), other, false);
                if (lit) {
                    lines(at(near, 6.83F, 7.68F), at(far, 9.17F, 8.32F), to.getAxis(), other, true);
                }
            }
        }

        void lineDown(float middle, float low, float high, boolean lit) {
            lines(at(middle - 0.3F, low, 6.85F), at(middle + 0.3F, high, 9.15F), Direction.Axis.Y, across, false);
            if (lit) {
                lines(at(middle - 0.32F, low, 6.83F), at(middle + 0.32F, high, 9.17F), Direction.Axis.Y, across, true);
            }
        }

        /** A corner: how far out, how high, and how far across. For a cable that goes up or down, high is the way that is left. */
        private Vector3f at(float far, float high, float over) {
            float out = to.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 16.0F + far : -far;
            return switch (to.getAxis()) {
                case X -> new Vector3f(out, high, over);
                case Y -> new Vector3f(over, out, high);
                case Z -> new Vector3f(over, high, out);
            };
        }

        private void dark(Vector3f a, Vector3f b, Direction.Axis along) {
            for (Direction face : SIDES) {
                quad(a, b, face, face.getAxis() == along ? look.end : upright(face, along) ? look.tall : look.along, 0, false, false);
            }
        }

        private void lines(Vector3f a, Vector3f b, Direction.Axis along, Direction.Axis on, boolean lit) {
            for (Direction.AxisDirection way : Direction.AxisDirection.values()) {
                Direction face = Direction.fromAxisAndDirection(on, way);
                quad(a, b, face, lit ? look.lit : look.line, upright(face, along) ? 90 : 0, lit, true);
            }
        }

        /** Whether that way is up and down in the picture of that face. */
        private static boolean upright(Direction face, Direction.Axis along) {
            return along == (face.getAxis() == Direction.Axis.Y ? Direction.Axis.Z : Direction.Axis.Y);
        }

        private void quad(Vector3f a, Vector3f b, Direction face, float[] uv, int turn, boolean line, boolean bright) {
            faces.add(new Face(new Vector3f(a).min(b), new Vector3f(a).max(b), face, uv, turn, line, bright));
        }
    }
}
