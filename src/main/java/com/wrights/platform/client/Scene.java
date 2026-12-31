package com.wrights.platform.client;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
//? if >=26.1 {
/*import org.joml.Vector2f;
*///?}

/** Something with depth on a page: a block, a wright, a small world. */
public final class Scene {
    private Scene() {}

    /** How it is lit: as items that are models, or evenly. */
    public enum Light { MODEL, FLAT }

    @FunctionalInterface
    public interface Painter {
        /** {@code pose} is the page's own, where one unit is one dot and down is down. */
        void paint(PoseStack pose, MultiBufferSource.BufferSource buffers);
    }

    //? if >=26.1 {
    /*public static float near(float z) { return 0F; }

    public static void draw(GuiGraphics graphics, float x, float y, float width, float height, Light light, Painter painter) {
        Vector2f from = graphics.pose().transformPosition(x, y, new Vector2f());
        Vector2f to = graphics.pose().transformPosition(x + width, y + height, new Vector2f());
        int left = Math.max(0, (int) Math.floor(from.x));
        int top = Math.max(0, (int) Math.floor(from.y));
        int right = Math.min(graphics.guiWidth(), (int) Math.ceil(to.x));
        int bottom = Math.min(graphics.guiHeight(), (int) Math.ceil(to.y));
        if (right <= left || bottom <= top) {
            return;
        }
        Vector2f corner = graphics.pose().transformPosition(0F, 0F, new Vector2f());
        float shrink = (to.x - from.x) / width;
        graphics.submitPictureInPictureRenderState(new ScenePicture(left, top, right, bottom, corner.x, corner.y, shrink, light, painter, graphics.peekScissorStack()));
    }

    static Lighting.Entry entry(Light light) { return light == Light.FLAT ? Lighting.Entry.ITEMS_FLAT : Lighting.Entry.ITEMS_3D; }
    *///?} else {
    /** How far in front of the page something is to stand. Newer versions draw it by itself, and there it stands on the page. */
    public static float near(float z) { return z; }

    /** The area is where on the page it can be seen: newer versions show nothing outside it. */
    public static void draw(GuiGraphics graphics, float x, float y, float width, float height, Light light, Painter painter) {
        graphics.flush();
        if (light == Light.FLAT) {
            Lighting.setupForFlatItems();
        } else {
            Lighting.setupFor3DItems();
        }
        PoseStack pose = graphics.pose();
        pose.pushPose();
        try {
            painter.paint(pose, graphics.bufferSource());
        } finally {
            graphics.flush();
            pose.popPose();
            Lighting.setupFor3DItems();
        }
    }
    //?}
}
