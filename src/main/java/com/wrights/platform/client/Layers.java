package com.wrights.platform.client;

import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.resources.ResourceLocation;
//? if >=26.1 {
/*import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.DepthStencilState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.CompareOp;
import com.wrights.WrightsMod;

import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.rendertype.LayeringTransform;
import net.minecraft.client.renderer.rendertype.OutputTarget;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.TextureAtlas;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
*///?} else {
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;

import net.minecraft.world.inventory.InventoryMenu;

import java.util.OptionalDouble;
//?}

/** How something in the world is drawn: solid, see-through, as light, and so on. */
public final class Layers {
    private Layers() {}

    //? if >=26.1 {
    /*// The picture all blocks have their pictures in.
    public static final ResourceLocation BLOCKS = TextureAtlas.LOCATION_BLOCKS;

    public static final RenderType LINES = RenderTypes.lines();
    public static final RenderType BOXES = RenderTypes.debugFilledBox();
    public static final RenderType QUADS = RenderTypes.debugQuads();
    public static final RenderType LIGHTNING = RenderTypes.lightning();
    public static final RenderType PLATE = RenderTypes.textBackground();
    public static final RenderType PARTS = Sheets.cutoutBlockSheet();
    public static final RenderType BLOCK_PARTS = RenderTypes.cutoutMovingBlock();
    public static final RenderType CLEAR_BLOCKS = RenderTypes.entityTranslucent(BLOCKS);
    public static final RenderType CLEAR_PARTS = Sheets.translucentBlockSheet();

    // Those of our own.
    private static final List<RenderPipeline> OURS = new ArrayList<>();
    private static final DepthStencilState NO_DEPTH = new DepthStencilState(CompareOp.LESS_THAN_OR_EQUAL, false);

    public static final RenderType THROUGH = RenderType.create("wrights_ore_lines", RenderSetup.builder(ours("ore_lines", RenderPipeline.builder(RenderPipelines.LINES_SNIPPET)
            .withDepthStencilState(new DepthStencilState(CompareOp.ALWAYS_PASS, false)))).setLayeringTransform(LayeringTransform.VIEW_OFFSET_Z_LAYERING).setOutputTarget(OutputTarget.ITEM_ENTITY_TARGET).createRenderSetup());
    public static final RenderType BEAM_BODY = plain("beam_body", colour().withCull(false).withDepthStencilState(DepthStencilState.DEFAULT));
    public static final RenderType BEAM_SHELL = plain("beam_shell", colour().withDepthStencilState(NO_DEPTH));
    public static final RenderType BEAM_GLOW = plain("beam_glow", light(BlendFunction.LIGHTNING));
    public static final RenderType LAMP = RenderType.create("wrights_bench_lamp", RenderSetup.builder(ours("bench_lamp", light(BlendFunction.LIGHTNING).withCull(false)))
            .setLayeringTransform(LayeringTransform.VIEW_OFFSET_Z_LAYERING).createRenderSetup());
    public static final RenderType SPARKS = plain("bench_sparks", colour().withColorTargetState(ColorTargetState.DEFAULT).withCull(false).withDepthStencilState(DepthStencilState.DEFAULT));
    public static final RenderType FLAT = plain("flat", colour().withDepthStencilState(DepthStencilState.DEFAULT));
    public static final RenderType HELD = plain("held_glow", light(BlendFunction.TRANSLUCENT).withCull(false));

    // The layer the game has for eyes covers what is behind it now. This adds to it, and is gone in fog.
    private static final RenderPipeline ADDED_LIGHT = ours("added_light", RenderPipelines.EYES.toBuilder().withColorTargetState(new ColorTargetState(BlendFunction.ADDITIVE))
            .withFragmentShader(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "core/added_light")));
    private static final Map<ResourceLocation, RenderType> ADDED = new ConcurrentHashMap<>();

    private static RenderType ofAdded(ResourceLocation picture) {
        return RenderType.create("wrights_added_light", RenderSetup.builder(ADDED_LIGHT).withTexture("Sampler0", picture).sortOnUpload().createRenderSetup());
    }

    private static RenderPipeline.Builder colour() { return RenderPipeline.builder(RenderPipelines.DEBUG_FILLED_SNIPPET); }

    private static RenderPipeline.Builder light(BlendFunction blend) {
        return RenderPipelines.LIGHTNING.toBuilder().withColorTargetState(new ColorTargetState(blend)).withDepthStencilState(NO_DEPTH);
    }

    private static RenderPipeline ours(String name, RenderPipeline.Builder how) {
        RenderPipeline made = how.withLocation(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "pipeline/" + name)).build();
        OURS.add(made);
        return made;
    }

    private static RenderType plain(String name, RenderPipeline.Builder how) { return RenderType.create("wrights_" + name, RenderSetup.builder(ours(name, how)).createRenderSetup()); }

    public static void register(net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent event) { OURS.forEach(event::registerPipeline); }

    public static RenderType cutout(ResourceLocation picture) { return RenderTypes.entityCutout(picture); }
    public static RenderType clear(ResourceLocation picture) { return RenderTypes.entityTranslucent(picture); }
    public static RenderType added(ResourceLocation picture) { return ADDED.computeIfAbsent(picture, Layers::ofAdded); }
    public static RenderType shining(ResourceLocation picture) { return RenderTypes.entityTranslucentEmissive(picture); }

    private static VertexConsumer wide(VertexConsumer out, float width) {
        // Each corner says how wide its line is.
        return new Passing(out) {
            @Override
            public VertexConsumer setNormal(float x, float y, float z) {
                super.setNormal(x, y, z);
                return setLineWidth(width);
            }
        };
    }

    public static VertexConsumer lines(MultiBufferSource buffers) { return wide(buffers.getBuffer(LINES), net.minecraft.client.Minecraft.getInstance().getWindow().getAppropriateLineWidth()); }
    public static VertexConsumer through(MultiBufferSource buffers) { return wide(buffers.getBuffer(THROUGH), 2F); }

    public static RenderType faded(RenderType type) {
        if (type == Sheets.cutoutBlockSheet() || type == Sheets.translucentBlockSheet() || type == Sheets.cutoutBlockItemSheet() || type == Sheets.translucentBlockItemSheet()
                || type == RenderTypes.entityCutout(BLOCKS) || type == RenderTypes.entitySolid(BLOCKS) || type == RenderTypes.entityTranslucent(BLOCKS)) {
            return CLEAR_BLOCKS;
        }
        if (type == Sheets.cutoutItemSheet() || type == Sheets.translucentItemSheet()) {
            return RenderTypes.entityTranslucent(TextureAtlas.LOCATION_ITEMS);
        }
        for (ResourceLocation sheet : SHEETS) {
            if (type == RenderTypes.entityCutout(sheet) || type == RenderTypes.entityCutoutCull(sheet) || type == RenderTypes.entitySolid(sheet)) {
                return RenderTypes.entityTranslucent(sheet);
            }
        }
        return type;
    }

    private static final List<ResourceLocation> SHEETS = List.of(Sheets.CHEST_SHEET, Sheets.SHULKER_SHEET, Sheets.SIGN_SHEET, Sheets.BED_SHEET, Sheets.BANNER_SHEET, Sheets.DECORATED_POT_SHEET);
    *///?} else {
    /** The picture all blocks have their pictures in. */
    public static final ResourceLocation BLOCKS = InventoryMenu.BLOCK_ATLAS;

    /** Lines: draw them through {@link #lines}. */
    public static final RenderType LINES = RenderType.lines();
    /** See-through boxes: draw them with {@link Paint#box}. */
    public static final RenderType BOXES = RenderType.debugFilledBox();
    /** Faces in one plain colour, seen from both sides. */
    public static final RenderType QUADS = RenderType.debugQuads();
    /** Light added to what is there. */
    public static final RenderType LIGHTNING = RenderType.lightning();
    /** What is behind words. */
    public static final RenderType PLATE = RenderType.textBackground();
    /** The parts of our blocks that move, with light and shade. */
    public static final RenderType PARTS = Sheets.cutoutBlockSheet();
    /** The same, but as the blocks round them. */
    public static final RenderType BLOCK_PARTS = RenderType.cutout();
    /** Blocks something can be seen through. */
    public static final RenderType CLEAR_BLOCKS = RenderType.translucent();
    /** Parts something can be seen through. */
    public static final RenderType CLEAR_PARTS = Sheets.translucentCullBlockSheet();

    /** Lines that show through blocks, for scanned ore marks: draw them through {@link #through}. */
    public static final RenderType THROUGH = Ours.THROUGH;
    /**
     * The light of a Beam Link that is seen as solid: the bright bar, the blocks that run along it and up the arms, and the thin line at rest.
     * The game's own types for plain colour sort their faces by the middle of each and leave depth where they are clear. A clear bar as long
     * as the beam then came before what runs inside it on the half nearest the player, and hid it. These keep the order they are given, and
     * what is clear leaves no depth.
     */
    public static final RenderType BEAM_BODY = Ours.BEAM_BODY;
    /** The clear bar round a beam. Drawn after its {@link #BEAM_BODY}. */
    public static final RenderType BEAM_SHELL = Ours.BEAM_SHELL;
    /** Light added to what is there: the glow, the rings and the shells round a crystal. */
    public static final RenderType BEAM_GLOW = Ours.BEAM_GLOW;
    /** The light from the Basic Assembler's lamp, added to what is there. */
    public static final RenderType LAMP = Ours.LAMP;
    /** Small solid things that shine by themselves. */
    public static final RenderType SPARKS = Ours.SPARKS;
    /** Plain colour on a page. What is drawn at the same depth later goes on top. */
    public static final RenderType FLAT = RenderType.gui();
    /** Plain see-through colour, always full bright. Writes no depth, so nothing behind it goes missing. */
    public static final RenderType HELD = Ours.HELD;

    /** Extends {@link RenderType} only to reach the render state pieces; it is never instantiated. */
    private static final class Ours extends RenderType {
        /**
         * Turns the depth test off for the draw and back on after. Vanilla's "no depth test" shard does
         * nothing on setup and only works if something earlier in the frame already switched the test off,
         * so without this the marks hid inside the rock unless another outline happened to draw first.
         */
        private static final TexturingStateShard THROUGH_BLOCKS = new TexturingStateShard("wrights_through_blocks", RenderSystem::disableDepthTest, RenderSystem::enableDepthTest);

        /** The same as the vanilla line type, without the depth test. */
        static final RenderType THROUGH = create("wrights_ore_lines", DefaultVertexFormat.POSITION_COLOR_NORMAL, VertexFormat.Mode.LINES, 1536, false, false,
                CompositeState.builder().setShaderState(RENDERTYPE_LINES_SHADER).setLineState(new LineStateShard(OptionalDouble.of(2.0D))).setLayeringState(VIEW_OFFSET_Z_LAYERING)
                        .setTransparencyState(TRANSLUCENT_TRANSPARENCY).setOutputState(ITEM_ENTITY_TARGET).setWriteMaskState(COLOR_WRITE).setCullState(NO_CULL)
                        .setDepthTestState(NO_DEPTH_TEST).setTexturingState(THROUGH_BLOCKS).createCompositeState(false));
        static final RenderType BEAM_BODY = quads("wrights_beam_body", 4096, CompositeState.builder().setShaderState(POSITION_COLOR_SHADER).setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                .setCullState(NO_CULL));
        static final RenderType BEAM_SHELL = quads("wrights_beam_shell", 1536, CompositeState.builder().setShaderState(POSITION_COLOR_SHADER).setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                .setWriteMaskState(COLOR_WRITE));
        static final RenderType BEAM_GLOW = quads("wrights_beam_glow", 4096, CompositeState.builder().setShaderState(RENDERTYPE_LIGHTNING_SHADER).setTransparencyState(LIGHTNING_TRANSPARENCY)
                .setWriteMaskState(COLOR_WRITE));
        static final RenderType LAMP = quads("wrights_bench_lamp", 4096, CompositeState.builder().setShaderState(RENDERTYPE_LIGHTNING_SHADER).setTransparencyState(LIGHTNING_TRANSPARENCY)
                .setWriteMaskState(COLOR_WRITE).setCullState(NO_CULL).setLayeringState(VIEW_OFFSET_Z_LAYERING));
        static final RenderType SPARKS = quads("wrights_bench_sparks", 4096, CompositeState.builder().setShaderState(POSITION_COLOR_SHADER).setCullState(NO_CULL));
        static final RenderType HELD = quads("wrights_held_glow", 1536, CompositeState.builder().setShaderState(RENDERTYPE_LIGHTNING_SHADER).setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                .setWriteMaskState(COLOR_WRITE).setCullState(NO_CULL));

        private static RenderType quads(String name, int size, CompositeState.CompositeStateBuilder how) {
            return create(name, DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, size, false, false, how.createCompositeState(false));
        }

        private Ours(String name, VertexFormat format, VertexFormat.Mode mode, int size, boolean crumbles, boolean sorted, Runnable setup, Runnable clear) {
            super(name, format, mode, size, crumbles, sorted, setup, clear);
        }
    }

    /** A picture with holes in it. */
    public static RenderType cutout(ResourceLocation picture) { return RenderType.entityCutoutNoCull(picture); }
    /** A picture something can be seen through. */
    public static RenderType clear(ResourceLocation picture) { return RenderType.entityTranslucent(picture); }
    /** A picture that is added to what is there, as light. */
    public static RenderType added(ResourceLocation picture) { return RenderType.eyes(picture); }
    /** A picture something can be seen through, with its own light. Writes no depth, so what lies behind it still shows. */
    public static RenderType shining(ResourceLocation picture) { return RenderType.entityTranslucentEmissive(picture); }

    public static VertexConsumer lines(MultiBufferSource buffers) { return buffers.getBuffer(LINES); }
    public static VertexConsumer through(MultiBufferSource buffers) { return buffers.getBuffer(THROUGH); }

    /**
     * What to draw a kind of blocks with when they are to be seen through.
     * Ordinary blocks share the block atlas, so they can fade on the translucent layer.
     * Chests, shulkers, beds, banners and pots use their own atlas; drawing those UVs on the block atlas shows a collage of item sprites.
     */
    public static RenderType faded(RenderType type) {
        if (type == RenderType.solid() || type == RenderType.cutout() || type == RenderType.cutoutMipped() || type == RenderType.translucent() || type == RenderType.tripwire()
                || type == Sheets.solidBlockSheet() || type == Sheets.cutoutBlockSheet() || type == Sheets.translucentCullBlockSheet() || type == Sheets.translucentItemSheet()
                || type == RenderType.entityCutoutNoCull(BLOCKS)) {
            return RenderType.translucent();
        }
        if (type == Sheets.chestSheet()) {
            return RenderType.entityTranslucentCull(Sheets.CHEST_SHEET);
        }
        if (type == Sheets.shulkerBoxSheet()) {
            return RenderType.entityTranslucent(Sheets.SHULKER_SHEET);
        }
        if (type == Sheets.signSheet()) {
            return RenderType.entityTranslucent(Sheets.SIGN_SHEET);
        }
        if (type == Sheets.bedSheet()) {
            return RenderType.entityTranslucentCull(Sheets.BED_SHEET);
        }
        if (type == Sheets.bannerSheet() || type == RenderType.entitySolid(Sheets.BANNER_SHEET)) {
            return RenderType.entityTranslucent(Sheets.BANNER_SHEET);
        }
        if (type == RenderType.entitySolid(Sheets.DECORATED_POT_SHEET)) {
            return RenderType.entityTranslucentCull(Sheets.DECORATED_POT_SHEET);
        }
        return type;
    }
    //?}
}
