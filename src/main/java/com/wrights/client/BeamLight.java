package com.wrights.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;

import net.minecraft.client.renderer.RenderType;

/**
 * How the light of a Beam Link is drawn. The game's own types for plain colour sort their faces by the middle of each and leave
 * depth where they are clear. A clear bar as long as the beam then came before what runs inside it on the half nearest the player, and
 * hid it. These keep the order they are given, and what is clear leaves no depth. Extends {@link RenderType} only to reach the render
 * state pieces; it is never instantiated.
 */
final class BeamLight extends RenderType {
    /** What is seen as solid: the bright bar, the blocks that run along it and up the arms, and the thin line at rest. */
    static final RenderType BODY = create("wrights_beam_body", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 4096, false, false,
            CompositeState.builder()
                    .setShaderState(POSITION_COLOR_SHADER)
                    .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                    .setCullState(NO_CULL)
                    .createCompositeState(false));

    /** The clear bar round a beam. Drawn after its {@link #BODY}. */
    static final RenderType SHELL = create("wrights_beam_shell", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 1536, false, false,
            CompositeState.builder()
                    .setShaderState(POSITION_COLOR_SHADER)
                    .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                    .setWriteMaskState(COLOR_WRITE)
                    .createCompositeState(false));

    /** Light added to what is there: the glow, the rings and the shells round a crystal. */
    static final RenderType GLOW = create("wrights_beam_glow", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 4096, false, false,
            CompositeState.builder()
                    .setShaderState(RENDERTYPE_LIGHTNING_SHADER)
                    .setTransparencyState(LIGHTNING_TRANSPARENCY)
                    .setWriteMaskState(COLOR_WRITE)
                    .createCompositeState(false));

    private BeamLight(String name, VertexFormat format, VertexFormat.Mode mode, int bufferSize, boolean affectsCrumbling, boolean sortOnUpload, Runnable setup, Runnable clear) {
        super(name, format, mode, bufferSize, affectsCrumbling, sortOnUpload, setup, clear);
    }
}
