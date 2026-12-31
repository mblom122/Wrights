package com.wrights.platform.client;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;

import org.jspecify.annotations.Nullable;

/** A {@link Scene}: the game draws it on a picture of its own first, and puts that on the page. The area is in the window. {@code cornerX, cornerY} is where the page's own corner is there. */
public record ScenePicture(int x0, int y0, int x1, int y1, float cornerX, float cornerY, float shrink, Scene.Light light, Scene.Painter painter, @Nullable ScreenRectangle scissorArea)
        implements PictureInPictureRenderState {
    @Override
    public float scale() {
        return 1F;
    }

    @Override
    public @Nullable ScreenRectangle bounds() {
        return PictureInPictureRenderState.getBounds(x0, y0, x1, y1, scissorArea);
    }

    public static final class Renderer extends PictureInPictureRenderer<ScenePicture> {
        public Renderer(MultiBufferSource.BufferSource buffers) {
            super(buffers);
        }

        @Override
        public Class<ScenePicture> getRenderStateClass() {
            return ScenePicture.class;
        }

        @Override
        protected void renderToTexture(ScenePicture scene, PoseStack middle) {
            Minecraft.getInstance().gameRenderer.getLighting().setupFor(Scene.entry(scene.light));
            // The game's own pose is in the middle of the picture. Ours is where the page's is.
            float dots = Minecraft.getInstance().getWindow().getGuiScale();
            PoseStack pose = new PoseStack();
            pose.scale(dots, dots, dots);
            pose.translate(scene.cornerX - scene.x0, scene.cornerY - scene.y0, 0F);
            pose.scale(scene.shrink, scene.shrink, scene.shrink);
            scene.painter.paint(pose, bufferSource);
        }

        @Override
        protected String getTextureLabel() {
            return "wrights scene";
        }
    }
}
