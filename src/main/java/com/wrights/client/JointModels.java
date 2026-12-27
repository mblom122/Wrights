package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import com.mojang.math.Transformation;

import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.BlockElementFace;
import net.minecraft.client.renderer.block.model.BlockFaceUV;
import net.minecraft.client.renderer.block.model.FaceBakery;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.BlockModelRotation;
import net.minecraft.client.resources.model.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.QuadTransformers;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;

import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.power.BeamLinkBlock;
import com.wrights.power.EnergyCableBlock;
import com.wrights.power.PowerJoint;

/**
 * Draws the Energy Cable and the Resonance Cable on into the machine beside it, and the Beam Link down into the one it sits on, as {@link PowerJoint} says.
 * What is drawn follows the block next to it, so there is no block state for it, and nothing to save or send.
 */
final class JointModels {
    private static final ModelProperty<PowerJoint[]> JOINTS = new ModelProperty<>();
    private static final Direction[] SIDES = Direction.values();
    private static final FaceBakery BAKERY = new FaceBakery();

    private JointModels() {
    }

    static void wrap(ModelEvent.ModifyBakingResult event) {
        ResourceLocation cable = ModBlocks.ENERGY_CABLE.getId();
        ResourceLocation strong = ModBlocks.RESONANCE_CABLE.getId();
        ResourceLocation link = ModBlocks.BEAM_LINK.getId();
        Pictures pictures = pictures(event, "energy_cable", Look.ENERGY);
        Pictures resonance = pictures(event, "resonance_cable", Look.RESONANCE);
        event.getModels().replaceAll((at, model) -> {
            // The model in the hand and in a slot stays as it is.
            if (at.variant().equals("inventory") || at.variant().equals("standalone")) {
                return model;
            }
            return at.id().equals(cable) ? new Cable(model, pictures) : at.id().equals(strong) ? new Cable(model, resonance) : at.id().equals(link) ? new Link(model, pictures) : model;
        });
    }

    private static Pictures pictures(ModelEvent.ModifyBakingResult event, String cable, Look look) {
        return new Pictures(event.getTextureGetter().apply(picture(cable + "/cable")), event.getTextureGetter().apply(picture(cable + "/line")), look);
    }

    private static Material picture(String name) {
        return new Material(TextureAtlas.LOCATION_BLOCKS, ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "block/" + name));
    }

    /** A cable's own picture, the one of its lit line, and how it is built. */
    private record Pictures(TextureAtlasSprite cable, TextureAtlasSprite line, Look look) {
    }

    /**
     * What a cable's model looks like, so what is drawn on goes on from it: half the width of its rod and of its bands, whether its
     * line is on all four sides, and where in its picture each part is.
     */
    private record Look(float rod, float band, boolean around, float[] along, float[] tall, float[] end, float[] ring, float[] line, float[] lit) {
        static final Look ENERGY = new Look(1.0F, 1.2F, false, new float[] {1.0F, 0.0625F, 2.25F, 0.4375F}, new float[] {2.3125F, 0.0625F, 2.6875F, 1.3125F},
                new float[] {0.5625F, 0.0625F, 0.9375F, 0.4375F}, new float[] {0.0625F, 0.0625F, 0.5F, 0.5F}, new float[] {3.6875F, 0.0625F, 4.9375F, 0.1875F},
                new float[] {0.0F, 0.0F, 16.0F, 2.0F});
        /** The light of this one goes from violet to blue on its way out. What is drawn on goes on in the blue it ends with. */
        static final Look RESONANCE = new Look(1.1F, 1.4F, true, new float[] {0.0625F, 2.0F, 2.1875F, 2.6875F}, new float[] {2.5F, 2.0F, 3.1875F, 4.125F},
                new float[] {3.5F, 2.0F, 4.1875F, 2.6875F}, new float[] {6.0F, 2.0F, 6.875F, 2.875F}, new float[] {2.125F, 5.75F, 2.1875F, 5.9375F},
                new float[] {15.0F, 0.0F, 16.0F, 3.0F});
    }

    private static boolean ours(@Nullable Direction side, @Nullable RenderType type) {
        return side == null && (type == null || type == RenderType.cutout());
    }

    private static final class Cable extends BakedModelWrapper<BakedModel> {
        private record Key(Direction side, PowerJoint joint, boolean lit) {
        }

        private final Pictures pictures;
        private final Map<Key, List<BakedQuad>> made = new ConcurrentHashMap<>();

        Cable(BakedModel model, Pictures pictures) {
            super(model);
            this.pictures = pictures;
        }

        @Override
        public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
            ModelData own = super.getModelData(level, pos, state, data);
            PowerJoint[] joints = null;
            for (Direction side : SIDES) {
                if (state.getValue(EnergyCableBlock.ARMS.get(side))) {
                    PowerJoint joint = PowerJoint.at(level, pos, side);
                    if (joint != PowerJoint.NONE) {
                        joints = joints == null ? new PowerJoint[SIDES.length] : joints;
                        joints[side.ordinal()] = joint;
                    }
                }
            }
            return joints == null ? own : own.derive().with(JOINTS, joints).build();
        }

        @Override
        public @NotNull List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, @NotNull RandomSource random, @NotNull ModelData data, @Nullable RenderType type) {
            List<BakedQuad> quads = super.getQuads(state, side, random, data, type);
            PowerJoint[] joints = data.get(JOINTS);
            if (joints == null || state == null || !ours(side, type)) {
                return quads;
            }
            List<BakedQuad> all = new ArrayList<>(quads);
            for (Direction to : SIDES) {
                if (joints[to.ordinal()] != null) {
                    all.addAll(made.computeIfAbsent(new Key(to, joints[to.ordinal()], state.getValue(EnergyCableBlock.POWERED)), this::make));
                }
            }
            return all;
        }

        private List<BakedQuad> make(Key key) {
            Boxes boxes = new Boxes(pictures, key.side);
            PowerJoint joint = key.joint;
            boxes.rod(0.0F, joint.in(), pictures.look.rod);
            boxes.line(0.0F, joint.in(), key.lit);
            boxes.band(-0.7F, Math.min(0.7F, joint.in()));
            if (joint.down() >= 0.0F) {
                boxes.drop(joint.in() - 2.0F, joint.in(), joint.down(), 8.0F - pictures.look.rod, pictures.look.rod);
                boxes.lineDown(joint.in() - 1.0F, joint.down(), 7.7F, key.lit);
            }
            return List.copyOf(boxes.quads);
        }
    }

    private static final class Link extends BakedModelWrapper<BakedModel> {
        private record Key(Direction side, PowerJoint joint) {
        }

        private final Pictures pictures;
        private final Map<Key, List<BakedQuad>> made = new ConcurrentHashMap<>();

        Link(BakedModel model, Pictures pictures) {
            super(model);
            this.pictures = pictures;
        }

        @Override
        public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
            ModelData own = super.getModelData(level, pos, state, data);
            PowerJoint joint = PowerJoint.at(level, pos, state.getValue(BeamLinkBlock.FACING).getOpposite());
            return joint == PowerJoint.NONE ? own : own.derive().with(JOINTS, new PowerJoint[] {joint}).build();
        }

        @Override
        public @NotNull List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, @NotNull RandomSource random, @NotNull ModelData data, @Nullable RenderType type) {
            List<BakedQuad> quads = super.getQuads(state, side, random, data, type);
            PowerJoint[] joints = data.get(JOINTS);
            if (joints == null || state == null) {
                return quads;
            }
            PowerJoint joint = joints[0];
            Direction to = state.getValue(BeamLinkBlock.FACING).getOpposite();
            if (joint.sink() > 0.0F && !quads.isEmpty()) {
                float far = joint.sink() / 16.0F;
                quads = QuadTransformers.applying(new Transformation(new Matrix4f().translation(to.getStepX() * far, to.getStepY() * far, to.getStepZ() * far))).process(quads);
            }
            if (!ours(side, type)) {
                return quads;
            }
            List<BakedQuad> neck = made.computeIfAbsent(new Key(to, joint), this::make);
            if (neck.isEmpty()) {
                return quads;
            }
            List<BakedQuad> all = new ArrayList<>(quads);
            all.addAll(neck);
            return all;
        }

        private List<BakedQuad> make(Key key) {
            PowerJoint joint = key.joint;
            Boxes boxes = new Boxes(pictures, key.side);
            float half = joint.neck() / 2.0F;
            if (joint.in() > joint.sink()) {
                boxes.rod(joint.sink(), joint.in(), half);
            }
            if (joint.down() >= 0.0F) {
                boxes.drop(joint.in() - joint.neck(), joint.in(), joint.down(), 8.0F - half, half);
            }
            return List.copyOf(boxes.quads);
        }
    }

    /** Builds boxes that go from the middle of one side of a block out of it. Far is counted from that side, away from the block. */
    private static final class Boxes {
        final List<BakedQuad> quads = new ArrayList<>();
        private final Pictures pictures;
        private final Direction to;
        /** The way across the cable that its lines are on. */
        private final Direction.Axis across;

        Boxes(Pictures pictures, Direction to) {
            this.pictures = pictures;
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
            Vector3f a = at(near, 8.0F - pictures.look.band, 8.0F - pictures.look.band);
            Vector3f b = at(far, 8.0F + pictures.look.band, 8.0F + pictures.look.band);
            for (Direction face : SIDES) {
                quad(a, b, face, pictures.look.ring, 0, pictures.cable, false);
            }
        }

        void line(float near, float far, boolean lit) {
            lines(at(near, 7.7F, 6.85F), at(far, 8.3F, 9.15F), to.getAxis(), across, false);
            if (lit) {
                lines(at(near, 7.68F, 6.83F), at(far, 8.32F, 9.17F), to.getAxis(), across, true);
            }
            if (pictures.look.around) {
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
                quad(a, b, face, face.getAxis() == along ? pictures.look.end : upright(face, along) ? pictures.look.tall : pictures.look.along, 0, pictures.cable, false);
            }
        }

        private void lines(Vector3f a, Vector3f b, Direction.Axis along, Direction.Axis on, boolean lit) {
            for (Direction.AxisDirection way : Direction.AxisDirection.values()) {
                Direction face = Direction.fromAxisAndDirection(on, way);
                quad(a, b, face, lit ? pictures.look.lit : pictures.look.line, upright(face, along) ? 90 : 0, lit ? pictures.line : pictures.cable, true);
            }
        }

        /** Whether that way is up and down in the picture of that face. */
        private static boolean upright(Direction face, Direction.Axis along) {
            return along == (face.getAxis() == Direction.Axis.Y ? Direction.Axis.Z : Direction.Axis.Y);
        }

        private void quad(Vector3f a, Vector3f b, Direction face, float[] uv, int turn, TextureAtlasSprite sprite, boolean bright) {
            Vector3f from = new Vector3f(a).min(b);
            Vector3f to = new Vector3f(a).max(b);
            BlockElementFace drawn = new BlockElementFace(null, -1, "", new BlockFaceUV(uv.clone(), turn));
            // Shaded by its side also where it is lit, as the cable is, or the line would change where the two meet.
            BakedQuad quad = BAKERY.bakeQuad(from, to, drawn, sprite, face, BlockModelRotation.X0_Y0, null, true);
            if (bright) {
                QuadTransformers.settingMaxEmissivity().processInPlace(quad);
            }
            quads.add(quad);
        }
    }
}
