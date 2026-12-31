package com.wrights.client;

import com.mojang.math.Quadrant;
import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;

import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockModelRotation;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.SimpleModelWrapper;
import net.minecraft.client.resources.model.cuboid.CuboidFace;
import net.minecraft.client.resources.model.cuboid.FaceBakery;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.DelegateBlockStateModel;

import org.joml.Vector3f;
import org.joml.Vector3fc;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.UnaryOperator;

/** Makes what {@link JointModels} says part of the models of the cables and the Beam Link. */
final class JointBaking {
    private static final ModelBaker.Interner AS_IT_IS = new ModelBaker.Interner() {
        @Override
        public Vector3fc vector(Vector3fc vector) {
            return vector;
        }

        @Override
        public BakedQuad.MaterialInfo materialInfo(BakedQuad.MaterialInfo material) {
            return material;
        }
    };

    private JointBaking() {
    }

    static void wrap(ModelEvent.ModifyBakingResult event) {
        Pictures pictures = pictures(event, "energy_cable", JointModels.Look.ENERGY);
        Pictures resonance = pictures(event, "resonance_cable", JointModels.Look.RESONANCE);
        Map<BlockState, BlockStateModel> models = event.getBakingResult().blockStateModels();
        wrap(models, ModBlocks.ENERGY_CABLE.get(), model -> new Cable(model, pictures));
        wrap(models, ModBlocks.RESONANCE_CABLE.get(), model -> new Cable(model, resonance));
        wrap(models, ModBlocks.BEAM_LINK.get(), model -> new Link(model, pictures));
    }

    private static void wrap(Map<BlockState, BlockStateModel> models, Block block, UnaryOperator<BlockStateModel> with) {
        block.getStateDefinition().getPossibleStates().forEach(state -> models.computeIfPresent(state, (at, model) -> with.apply(model)));
    }

    private static Pictures pictures(ModelEvent.ModifyBakingResult event, String cable, JointModels.Look look) {
        return new Pictures(picture(event, cable + "/cable"), picture(event, cable + "/line"), look);
    }

    private static TextureAtlasSprite picture(ModelEvent.ModifyBakingResult event, String name) {
        return event.getTextureGetter().apply(Identifier.fromNamespaceAndPath(WrightsMod.MOD_ID, "block/" + name));
    }

    /** A cable's own picture, the one of its lit line, and how it is built. */
    private record Pictures(TextureAtlasSprite cable, TextureAtlasSprite line, JointModels.Look look) {
        QuadCollection bake(List<JointModels.Face> faces) {
            QuadCollection.Builder quads = new QuadCollection.Builder();
            for (JointModels.Face face : faces) {
                float[] uv = face.uv();
                BakedQuad.MaterialInfo material = new BakedQuad.MaterialInfo(face.line() ? line : cable, ChunkSectionLayer.CUTOUT, Sheets.cutoutBlockItemSheet(), -1, true, face.bright() ? 15 : 0, true);
                quads.addUnculledFace(FaceBakery.bakeQuad(AS_IT_IS, face.from(), face.to(), new CuboidFace.UVs(uv[0], uv[1], uv[2], uv[3]), Quadrant.parseJson(face.turn()), material, face.side(),
                        BlockModelRotation.IDENTITY, null));
            }
            return quads.build();
        }
    }

    private static final class Cable extends DelegateBlockStateModel {
        private final Pictures pictures;
        private final Map<JointModels.Arm, BlockStateModelPart> made = new ConcurrentHashMap<>();

        Cable(BlockStateModel model, Pictures pictures) {
            super(model);
            this.pictures = pictures;
        }

        @Override
        public void collectParts(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random, List<BlockStateModelPart> parts) {
            super.collectParts(level, pos, state, random, parts);
            for (JointModels.Arm arm : JointModels.arms(level, pos, state)) {
                parts.add(made.computeIfAbsent(arm, key -> new SimpleModelWrapper(pictures.bake(key.faces(pictures.look)), true, new Material.Baked(pictures.cable, false))));
            }
        }
    }

    private static final class Link extends DelegateBlockStateModel {
        private final Pictures pictures;
        private final Map<JointModels.Neck, BlockStateModelPart> made = new ConcurrentHashMap<>();

        Link(BlockStateModel model, Pictures pictures) {
            super(model);
            this.pictures = pictures;
        }

        @Override
        public void collectParts(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random, List<BlockStateModelPart> parts) {
            JointModels.Neck neck = JointModels.neck(level, pos, state);
            if (neck == null) {
                super.collectParts(level, pos, state, random, parts);
                return;
            }
            List<BlockStateModelPart> own = new ArrayList<>();
            super.collectParts(level, pos, state, random, own);
            Vector3f by = neck.sunk();
            own.forEach(part -> parts.add(neck.joint().sink() > 0.0F ? moved(part, by) : part));
            parts.add(made.computeIfAbsent(neck, key -> new SimpleModelWrapper(pictures.bake(key.faces(pictures.look)), true, new Material.Baked(pictures.cable, false))));
        }

        private static BlockStateModelPart moved(BlockStateModelPart part, Vector3f by) {
            QuadCollection.Builder quads = new QuadCollection.Builder();
            part.getQuads(null).forEach(quad -> quads.addUnculledFace(moved(quad, by)));
            for (Direction side : Direction.values()) {
                part.getQuads(side).forEach(quad -> quads.addCulledFace(side, moved(quad, by)));
            }
            return new SimpleModelWrapper(quads.build(), part.useAmbientOcclusion(), part.particleMaterial());
        }

        private static BakedQuad moved(BakedQuad quad, Vector3f by) {
            return new BakedQuad(new Vector3f(quad.position0()).add(by), new Vector3f(quad.position1()).add(by), new Vector3f(quad.position2()).add(by), new Vector3f(quad.position3()).add(by),
                    quad.packedUV0(), quad.packedUV1(), quad.packedUV2(), quad.packedUV3(), quad.direction(), quad.materialInfo(), quad.bakedNormals(), quad.bakedColors());
        }
    }
}
