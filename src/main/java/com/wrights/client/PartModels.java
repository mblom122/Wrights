package com.wrights.client;

import java.util.List;

import com.wrights.WrightsMod;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import net.minecraft.client.Minecraft;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.client.model.data.ModelData;

/**
 * Standalone JSON models under {@code models/part}, drawn by the block entity and curio renderers.
 * They come from tools/gen_wright_models.py and can be edited in Blockbench as Java block models.
 */
public final class PartModels {
    public static final ModelResourceLocation PACK = id("pack");
    public static final ModelResourceLocation PACK_BLADE = id("pack_blade");
    public static final ModelResourceLocation PACK_LAMP = id("pack_lamp");
    public static final ModelResourceLocation PORT_LAMPS = id("wrightport_lamps");
    /** Wrightport roof iris, closed (0) to open (last), one model per animation frame. */
    public static final List<ModelResourceLocation> PORT_IRIS = frames("wrightport_iris_", 14);
    /** Index is the number of lit charge bars, 0..6. */
    public static final List<ModelResourceLocation> PACK_CELLS = gauge("pack_cells_");
    public static final List<ModelResourceLocation> PORT_BARS = gauge("wrightport_bars_");
    /** Research Lab light cone from the projector lens up to the hologram. */
    public static final ModelResourceLocation LAB_BEAM = id("research_lab_beam");
    /** Research Lab scan ring around the hologram, centred on the projector. */
    public static final ModelResourceLocation LAB_SCAN = id("research_lab_scan");
    /** The three small hologram blocks in the Research Lab's side window, front to back. */
    public static final List<ModelResourceLocation> LAB_CELLS = frames("research_lab_cell_", 3);

    /** The Resonance Crystal on a Crystal Grower, one model for each stage, where it stands on the block. */
    public static final List<ModelResourceLocation> GROWER_CRYSTAL = frames("crystal_grower_stage_", com.wrights.block.CrystalDisplay.STAGES);
    /** The four lit lamps on its front, from left to right. */
    public static final List<ModelResourceLocation> GROWER_LAMPS = frames("crystal_grower_lamp_", com.wrights.block.CrystalDisplay.FINISHED);

    /** The crystal that floats in a Crystal Generator's ring, where it stands over the block. */
    public static final ModelResourceLocation CRYSTAL_GENERATOR_CRYSTAL = id("crystal_generator_crystal");
    /** What stands there instead while it burns amethyst: a cluster of shards, and a small Amethyst Block. */
    public static final ModelResourceLocation CRYSTAL_GENERATOR_SHARDS = id("crystal_generator_shards");
    public static final ModelResourceLocation CRYSTAL_GENERATOR_AMETHYST_BLOCK = id("crystal_generator_amethyst_block");
    /** The ring that turns round it, and the lit faces of that ring while it burns and under Resonance Overdrive. */
    public static final ModelResourceLocation CRYSTAL_GENERATOR_RING = id("crystal_generator_ring");
    public static final ModelResourceLocation CRYSTAL_GENERATOR_RING_ON = id("crystal_generator_ring_on");
    public static final ModelResourceLocation CRYSTAL_GENERATOR_RING_OVER = id("crystal_generator_ring_over");

    /** One arm of a Beam Link, straight up, to the east of the crystal. */
    public static final ModelResourceLocation BEAM_LINK_ARM = id("beam_link_arm");

    public static final List<ModelResourceLocation> ALL = all();

    /** Full bright, for lamps and glowing parts drawn outside the chunk mesh. */
    public static final int FULL_BRIGHT = 0xF000F0;

    private static final int BLADES = 8;
    /** Each blade starts this much later than the one before, so the hatch opens in a spiral. */
    private static final float BLADE_DELAY = 0.07F;
    /** Matches Iris.SLIDE and Iris.SKEW in the generator. */
    private static final float SLIDE = 4.85F;
    private static final float TWIST = 22.5F;

    private PartModels() {
    }

    private static List<ModelResourceLocation> gauge(String prefix) {
        List<ModelResourceLocation> ids = new java.util.ArrayList<>();
        for (int lit = 0; lit <= com.wrights.energy.EnergyBars.BARS; lit++) {
            ids.add(id(prefix + lit));
        }
        return List.copyOf(ids);
    }

    private static List<ModelResourceLocation> frames(String prefix, int count) {
        List<ModelResourceLocation> ids = new java.util.ArrayList<>();
        for (int i = 0; i < count; i++) {
            ids.add(id(prefix + i));
        }
        return List.copyOf(ids);
    }

    /** The frame of {@code frames} for {@code open} in 0..1. */
    public static ModelResourceLocation frame(List<ModelResourceLocation> frames, float open) {
        return frames.get(Mth.clamp(Math.round(Mth.clamp(open, 0.0F, 1.0F) * (frames.size() - 1)), 0, frames.size() - 1));
    }

    /** The charge gauge for {@code lit} bars, from {@link #PACK_CELLS} or {@link #PORT_BARS}. */
    public static void renderGauge(PoseStack pose, MultiBufferSource buffers, List<ModelResourceLocation> gauge, int lit) {
        render(pose, buffers, gauge.get(Mth.clamp(lit, 0, gauge.size() - 1)), FULL_BRIGHT, 0xFFFFFFFF);
    }

    private static List<ModelResourceLocation> all() {
        List<ModelResourceLocation> ids = new java.util.ArrayList<>(List.of(PACK, PACK_BLADE, PACK_LAMP, PORT_LAMPS, LAB_BEAM, LAB_SCAN, CRYSTAL_GENERATOR_CRYSTAL, CRYSTAL_GENERATOR_SHARDS, CRYSTAL_GENERATOR_AMETHYST_BLOCK,
                CRYSTAL_GENERATOR_RING, CRYSTAL_GENERATOR_RING_ON, CRYSTAL_GENERATOR_RING_OVER, BEAM_LINK_ARM));
        ids.addAll(PACK_CELLS);
        ids.addAll(PORT_BARS);
        ids.addAll(PORT_IRIS);
        ids.addAll(LAB_CELLS);
        ids.addAll(GROWER_CRYSTAL);
        ids.addAll(GROWER_LAMPS);
        return List.copyOf(ids);
    }

    private static ModelResourceLocation id(String name) {
        return ModelResourceLocation.standalone(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "part/" + name));
    }

    /** Draws a part in block units with its own 0..16 model space at the pose origin. Tinted faces take {@code color}. */
    public static void render(PoseStack pose, MultiBufferSource buffers, ModelResourceLocation id, int light, int color) {
        BakedModel model = Minecraft.getInstance().getModelManager().getModel(id);
        float r = ((color >> 16) & 0xFF) / 255.0F;
        float g = ((color >> 8) & 0xFF) / 255.0F;
        float b = (color & 0xFF) / 255.0F;
        var type = Sheets.cutoutBlockSheet();
        Minecraft.getInstance().getBlockRenderer().getModelRenderer().renderModel(
                pose.last(), buffers.getBuffer(type), null, model, r, g, b, light, OverlayTexture.NO_OVERLAY,
                ModelData.EMPTY, type);
    }

    /** As {@link #render}, but lit as the blocks round it are: for a part that must look the same as the still model it sits on. */
    public static void renderAsBlock(PoseStack pose, MultiBufferSource buffers, ModelResourceLocation id, int light) {
        BakedModel model = Minecraft.getInstance().getModelManager().getModel(id);
        var type = RenderType.cutout();
        Minecraft.getInstance().getBlockRenderer().getModelRenderer().renderModel(
                pose.last(), buffers.getBuffer(type), null, model, 1.0F, 1.0F, 1.0F, light, OverlayTexture.NO_OVERLAY,
                ModelData.EMPTY, type);
    }

    /**
     * Draws a see-through part that gives its own light, such as a light cone: the texture's alpha is how strong
     * it shines, {@code argb} tints it and its alpha fades the whole part. It does not hide what is behind it.
     */
    public static void renderGlow(PoseStack pose, MultiBufferSource buffers, ModelResourceLocation id, int argb) {
        BakedModel model = Minecraft.getInstance().getModelManager().getModel(id);
        var type = RenderType.entityTranslucentEmissive(InventoryMenu.BLOCK_ATLAS);
        VertexConsumer out = buffers.getBuffer(type);
        float a = ((argb >>> 24) & 0xFF) / 255.0F;
        float r = ((argb >> 16) & 0xFF) / 255.0F;
        float g = ((argb >> 8) & 0xFF) / 255.0F;
        float b = (argb & 0xFF) / 255.0F;
        RandomSource random = RandomSource.create(42L);
        for (Direction side : SIDES) {
            random.setSeed(42L);
            for (BakedQuad quad : model.getQuads(null, side, random, ModelData.EMPTY, null)) {
                out.putBulkData(pose.last(), quad, r, g, b, a, FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
            }
        }
    }

    private static final Direction[] SIDES = {Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST, null};

    /** How far blade {@code index} has opened when the hatch as a whole is at {@code open}. */
    public static float bladeOpen(float open, int index) {
        float span = 1.0F - BLADE_DELAY * (BLADES - 1);
        float t = Mth.clamp((Mth.clamp(open, 0.0F, 1.0F) - BLADE_DELAY * index) / span, 0.0F, 1.0F);
        return t * t * (3.0F - 2.0F * t);
    }

    /**
     * Draws the eight iris blades. Each copy is turned 45° about the hatch center, then slides out
     * along its own length while twisting, staggered by index.
     *
     * @param flat true for a hatch lying in the XZ plane (tower roof), false for one standing in XY (worn dock)
     * @param center hatch center in model pixels; for a flat hatch the second value is Z
     * @param scale blade scale from the generator (1 for the tower, 0.6 for the dock)
     * @param step pixel offset between stacked blades, toward the outside of the hatch
     */
    public static void renderIris(PoseStack pose, MultiBufferSource buffers, ModelResourceLocation blade, float open,
            boolean flat, float centerA, float centerB, float scale, float step, int light) {
        float cx = centerA / 16.0F;
        float cb = centerB / 16.0F;
        for (int i = 0; i < BLADES; i++) {
            float p = bladeOpen(open, i);
            pose.pushPose();
            if (flat) {
                pose.translate(cx, step * i / 16.0F, cb);
                pose.mulPose(Axis.YP.rotationDegrees(45.0F * i + TWIST * p));
                pose.translate(SLIDE * scale * p / 16.0F, 0.0F, 0.0F);
                pose.translate(-cx, 0.0F, -cb);
            } else {
                pose.translate(cx, cb, -step * i / 16.0F);
                pose.mulPose(Axis.ZP.rotationDegrees(45.0F * i + TWIST * p));
                pose.translate(SLIDE * scale * p / 16.0F, 0.0F, 0.0F);
                pose.translate(-cx, -cb, 0.0F);
            }
            render(pose, buffers, blade, light, 0xFFFFFFFF);
            pose.popPose();
        }
    }
}
