//? if <26.1 {
package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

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

/** Makes what {@link JointModels} says part of the models of the cables and the Beam Link. Newer versions have their own. */
final class JointBaking {
    private static final ModelProperty<List<JointModels.Arm>> ARMS = new ModelProperty<>();
    private static final ModelProperty<JointModels.Neck> NECK = new ModelProperty<>();
    private static final FaceBakery BAKERY = new FaceBakery();

    private JointBaking() {
    }

    static void wrap(ModelEvent.ModifyBakingResult event) {
        ResourceLocation cable = ModBlocks.ENERGY_CABLE.getId();
        ResourceLocation strong = ModBlocks.RESONANCE_CABLE.getId();
        ResourceLocation link = ModBlocks.BEAM_LINK.getId();
        Pictures pictures = pictures(event, "energy_cable", JointModels.Look.ENERGY);
        Pictures resonance = pictures(event, "resonance_cable", JointModels.Look.RESONANCE);
        event.getModels().replaceAll((at, model) -> {
            // The model in the hand and in a slot stays as it is.
            if (at.variant().equals("inventory") || at.variant().equals("standalone")) {
                return model;
            }
            return at.id().equals(cable) ? new Cable(model, pictures) : at.id().equals(strong) ? new Cable(model, resonance) : at.id().equals(link) ? new Link(model, pictures) : model;
        });
    }

    private static Pictures pictures(ModelEvent.ModifyBakingResult event, String cable, JointModels.Look look) {
        return new Pictures(picture(event, cable + "/cable"), picture(event, cable + "/line"), look);
    }

    private static TextureAtlasSprite picture(ModelEvent.ModifyBakingResult event, String name) {
        return event.getTextureGetter().apply(new Material(TextureAtlas.LOCATION_BLOCKS, ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "block/" + name)));
    }

    /** A cable's own picture, the one of its lit line, and how it is built. */
    private record Pictures(TextureAtlasSprite cable, TextureAtlasSprite line, JointModels.Look look) {
        List<BakedQuad> bake(List<JointModels.Face> faces) {
            List<BakedQuad> quads = new ArrayList<>();
            for (JointModels.Face face : faces) {
                BlockElementFace drawn = new BlockElementFace(null, -1, "", new BlockFaceUV(face.uv().clone(), face.turn()));
                BakedQuad quad = BAKERY.bakeQuad(face.from(), face.to(), drawn, face.line() ? line : cable, face.side(), BlockModelRotation.X0_Y0, null, true);
                if (face.bright()) {
                    QuadTransformers.settingMaxEmissivity().processInPlace(quad);
                }
                quads.add(quad);
            }
            return List.copyOf(quads);
        }
    }

    private static boolean ours(@Nullable Direction side, @Nullable RenderType type) {
        return side == null && (type == null || type == RenderType.cutout());
    }

    private static final class Cable extends BakedModelWrapper<BakedModel> {
        private final Map<JointModels.Arm, List<BakedQuad>> made = new ConcurrentHashMap<>();
        private final Function<JointModels.Arm, List<BakedQuad>> make;

        Cable(BakedModel model, Pictures pictures) {
            super(model);
            make = arm -> pictures.bake(arm.faces(pictures.look));
        }

        @Override
        public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
            ModelData own = super.getModelData(level, pos, state, data);
            List<JointModels.Arm> arms = JointModels.arms(level, pos, state);
            return arms.isEmpty() ? own : own.derive().with(ARMS, arms).build();
        }

        @Override
        public @NotNull List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, @NotNull RandomSource random, @NotNull ModelData data, @Nullable RenderType type) {
            List<BakedQuad> quads = super.getQuads(state, side, random, data, type);
            List<JointModels.Arm> arms = data.get(ARMS);
            if (arms == null || state == null || !ours(side, type)) {
                return quads;
            }
            List<BakedQuad> all = new ArrayList<>(quads);
            arms.forEach(arm -> all.addAll(made.computeIfAbsent(arm, make)));
            return all;
        }
    }

    private static final class Link extends BakedModelWrapper<BakedModel> {
        private final Map<JointModels.Neck, List<BakedQuad>> made = new ConcurrentHashMap<>();
        private final Function<JointModels.Neck, List<BakedQuad>> make;

        Link(BakedModel model, Pictures pictures) {
            super(model);
            make = neck -> pictures.bake(neck.faces(pictures.look));
        }

        @Override
        public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
            ModelData own = super.getModelData(level, pos, state, data);
            JointModels.Neck neck = JointModels.neck(level, pos, state);
            return neck == null ? own : own.derive().with(NECK, neck).build();
        }

        @Override
        public @NotNull List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, @NotNull RandomSource random, @NotNull ModelData data, @Nullable RenderType type) {
            List<BakedQuad> quads = super.getQuads(state, side, random, data, type);
            JointModels.Neck neck = data.get(NECK);
            if (neck == null || state == null) {
                return quads;
            }
            if (neck.joint().sink() > 0.0F && !quads.isEmpty()) {
                quads = QuadTransformers.applying(new Transformation(new Matrix4f().translation(neck.sunk()))).process(quads);
            }
            if (!ours(side, type)) {
                return quads;
            }
            List<BakedQuad> all = new ArrayList<>(quads);
            all.addAll(made.computeIfAbsent(neck, make));
            return all;
        }
    }
}
//?}
