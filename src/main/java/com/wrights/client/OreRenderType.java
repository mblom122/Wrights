package com.wrights.client;

import java.util.OptionalDouble;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;

import net.minecraft.client.renderer.RenderType;

/**
 * Lines that show through blocks, for scanned ore marks. Extends {@link RenderType} only to
 * reach the render state pieces it is built from; it is never instantiated.
 */
final class OreRenderType extends RenderType {
    /**
     * Turns the depth test off for the draw and back on after. Vanilla's "no depth test" shard does
     * nothing on setup and only works if something earlier in the frame already switched the test off,
     * so without this the marks hid inside the rock unless another outline happened to draw first.
     */
    private static final TexturingStateShard THROUGH_BLOCKS = new TexturingStateShard(
            "wrights_through_blocks", RenderSystem::disableDepthTest, RenderSystem::enableDepthTest);

    /** The same as the vanilla line type, without the depth test. */
    static final RenderType LINES = create(
            "wrights_ore_lines",
            DefaultVertexFormat.POSITION_COLOR_NORMAL,
            VertexFormat.Mode.LINES,
            1536,
            false,
            false,
            CompositeState.builder()
                    .setShaderState(RENDERTYPE_LINES_SHADER)
                    .setLineState(new LineStateShard(OptionalDouble.of(2.0D)))
                    .setLayeringState(VIEW_OFFSET_Z_LAYERING)
                    .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                    .setOutputState(ITEM_ENTITY_TARGET)
                    .setWriteMaskState(COLOR_WRITE)
                    .setCullState(NO_CULL)
                    .setDepthTestState(NO_DEPTH_TEST)
                    .setTexturingState(THROUGH_BLOCKS)
                    .createCompositeState(false));

    private OreRenderType(String name, VertexFormat format, VertexFormat.Mode mode, int bufferSize, boolean affectsCrumbling, boolean sortOnUpload, Runnable setup, Runnable clear) {
        super(name, format, mode, bufferSize, affectsCrumbling, sortOnUpload, setup, clear);
    }
}
