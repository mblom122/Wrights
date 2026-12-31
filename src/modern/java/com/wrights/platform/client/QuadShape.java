package com.wrights.platform.client;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;

import org.joml.Matrix3x2f;
import org.jspecify.annotations.Nullable;

/** A flat shape with four corners, each in its own colour. The game itself only has upright boxes. */
record QuadShape(Matrix3x2f pose, float x1, float y1, float x2, float y2, float x3, float y3, float x4, float y4, int c1, int c2, int c3, int c4,
        @Nullable ScreenRectangle scissorArea, @Nullable ScreenRectangle bounds) implements GuiElementRenderState {
    static QuadShape of(Matrix3x2f pose, float x1, float y1, float x2, float y2, float x3, float y3, float x4, float y4, int c1, int c2, int c3, int c4, @Nullable ScreenRectangle clip) {
        int left = (int) Math.floor(Math.min(Math.min(x1, x2), Math.min(x3, x4)));
        int top = (int) Math.floor(Math.min(Math.min(y1, y2), Math.min(y3, y4)));
        int right = (int) Math.ceil(Math.max(Math.max(x1, x2), Math.max(x3, x4)));
        int bottom = (int) Math.ceil(Math.max(Math.max(y1, y2), Math.max(y3, y4)));
        ScreenRectangle around = new ScreenRectangle(left, top, right - left, bottom - top).transformMaxBounds(pose);
        return new QuadShape(pose, x1, y1, x2, y2, x3, y3, x4, y4, c1, c2, c3, c4, clip, clip == null ? around : clip.intersection(around));
    }

    @Override
    public void buildVertices(VertexConsumer out) {
        out.addVertexWith2DPose(pose, x1, y1).setColor(c1);
        out.addVertexWith2DPose(pose, x2, y2).setColor(c2);
        out.addVertexWith2DPose(pose, x3, y3).setColor(c3);
        out.addVertexWith2DPose(pose, x4, y4).setColor(c4);
    }

    @Override
    public RenderPipeline pipeline() {
        return RenderPipelines.GUI;
    }

    @Override
    public TextureSetup textureSetup() {
        return TextureSetup.noTexture();
    }
}
