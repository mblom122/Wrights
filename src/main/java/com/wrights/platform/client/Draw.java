package com.wrights.platform.client;

//? if >=26.1 {
/*import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.util.ARGB;
import net.minecraft.util.LightCoordsUtil;

import org.joml.Matrix3x2f;
import org.joml.Vector2f;
import org.joml.Vector2i;
*///?} else {
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.renderer.RenderType;

import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
//?}
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Drawing on the screen. From 26.1 the screen is flat: what is drawn later is on top, and a depth above zero
 * begins a new layer. A colour without alpha is solid, as it always was in 1.21.1.
 */
public final class Draw {
    private Draw() {}

    //? if >=26.1 {
    /*public static void push(GuiGraphics graphics) { graphics.pose().pushMatrix(); }
    public static void pop(GuiGraphics graphics) { graphics.pose().popMatrix(); }

    public static void move(GuiGraphics graphics, double x, double y, double depth) {
        if (depth > 0) {
            graphics.nextStratum();
        }
        graphics.pose().translate((float) x, (float) y);
    }

    public static void scale(GuiGraphics graphics, float x, float y, float depth) { graphics.pose().scale(x, y); }
    public static void flush(GuiGraphics graphics) { }

    // Everything drawn with image is this bright until it is set back.
    private static float light = 1F;
    public static void light(GuiGraphics graphics, float bright) { light = bright; }

    public static void quad(GuiGraphics graphics, float x1, float y1, float x2, float y2, float x3, float y3, float x4, float y4, int c1, int c2, int c3, int c4) {
        graphics.submitGuiElementRenderState(QuadShape.of(new Matrix3x2f(graphics.pose()), x1, y1, x2, y2, x3, y3, x4, y4, c1, c2, c3, c4, graphics.peekScissorStack()));
    }

    public static void image(GuiGraphics graphics, ResourceLocation image, int x, int y, float u, float v, int width, int height, int imageWidth, int imageHeight, float red, float green, float blue, float seen) {
        graphics.blit(RenderPipelines.GUI_TEXTURED, image, x, y, u, v, width, height, imageWidth, imageHeight, tint(red, green, blue, seen));
        float more = Math.min(red, Math.min(green, blue)) * light - 1F;
        if (more > 0F) {
            // Nothing is drawn brighter than it is, so what shines is drawn once more, thinly.
            graphics.blit(RenderPipelines.GUI_TEXTURED, image, x, y, u, v, width, height, imageWidth, imageHeight, tint(1F, 1F, 1F, seen * Math.min(1F, more)));
        }
    }

    public static void sprite(GuiGraphics graphics, TextureAtlasSprite sprite, int x, int y, int width, int height, float seen) {
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, sprite, x, y, width, height, tint(1F, 1F, 1F, seen));
    }

    public static void sprite(GuiGraphics graphics, TextureAtlasSprite sprite, int x, int y, int width, int height, float red, float green, float blue, float seen) {
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, sprite, x, y, width, height, tint(red, green, blue, seen));
    }

    public static void sprite(GuiGraphics graphics, ResourceLocation sprite, int x, int y, int width, int height) { graphics.blitSprite(RenderPipelines.GUI_TEXTURED, sprite, x, y, width, height); }

    public static void overAll(GuiGraphics graphics) { graphics.nextStratum(); }

    public static void person(GuiGraphics graphics, LivingEntity entity, float x, float floor, float size, float turn, float nod) {
        Vector2i at = onWindow(graphics, x, floor);
        float tall = size * graphics.pose().m11();
        int middle = Math.round(at.y - tall * entity.getBbHeight() / entity.getScale() / 2F);
        int room = Math.round(tall * 1.5F);
        InventoryScreen.renderEntityInInventoryFollowsAngle(graphics, at.x - room, middle - room, at.x + room, middle + room, Math.round(tall), 0F, turn, nod, entity);
    }

    private static int tint(float red, float green, float blue, float seen) { return ARGB.colorFromFloat(Math.min(1F, seen), Math.min(1F, red * light), Math.min(1F, green * light), Math.min(1F, blue * light)); }

    public static void item(GuiGraphics graphics, ItemStack stack, int x, int y, int seed) {
        if (!large(graphics, stack, x, y, seed)) {
            graphics.item(stack, x, y, seed);
        }
    }

    public static void picture(GuiGraphics graphics, ItemStack stack, int x, int y) {
        if (!large(graphics, stack, x, y, 0)) {
            graphics.fakeItem(stack, x, y);
        }
    }

    // The game draws an item once, as small as in a slot, and would stretch that. One with depth is drawn anew as large as it is shown.
    private static boolean large(GuiGraphics graphics, ItemStack stack, int x, int y, int seed) {
        var level = Minecraft.getInstance().level;
        if (graphics.pose().m11() <= 1.01F || stack.isEmpty() || !Paint.solid(stack, level)) {
            return false;
        }
        Scene.draw(graphics, x - 4, y - 4, 24, 24, Scene.Light.MODEL, (pose, buffers) -> {
            pose.translate(x + 8F, y + 8F, 0F);
            pose.scale(16F, -16F, 16F);
            Paint.item(stack, ItemDisplayContext.GUI, LightCoordsUtil.FULL_BRIGHT, pose, buffers, level, seed);
        });
        return true;
    }

    public static void onItem(GuiGraphics graphics, Font font, ItemStack stack, int x, int y, @Nullable String count) { graphics.itemDecorations(font, stack, x, y, count); }
    public static void widget(GuiGraphics graphics, Renderable widget, int mouseX, int mouseY, float partialTick) { widget.extractRenderState(graphics, mouseX, mouseY, partialTick); }

    static Vector2i onWindow(GuiGraphics graphics, float x, float y) {
        Vector2f at = graphics.pose().transformPosition(x, y, new Vector2f());
        return new Vector2i(Math.round(at.x), Math.round(at.y));
    }

    public static void clip(GuiGraphics graphics, int left, int top, int right, int bottom) {
        graphics.pose().pushMatrix().identity();
        graphics.enableScissor(left, top, right, bottom);
        graphics.pose().popMatrix();
    }

    public static void clipHere(GuiGraphics graphics, float left, float top, float right, float bottom) {
        graphics.enableScissor((int) Math.floor(left), (int) Math.floor(top), (int) Math.ceil(right), (int) Math.ceil(bottom));
    }

    public static void tip(GuiGraphics graphics, Font font, List<Component> lines, int x, int y) {
        Vector2i at = onWindow(graphics, x, y);
        graphics.setComponentTooltipForNextFrame(font, lines, at.x, at.y);
    }

    public static void tipLines(GuiGraphics graphics, Font font, List<FormattedCharSequence> lines, int x, int y) {
        Vector2i at = onWindow(graphics, x, y);
        graphics.setTooltipForNextFrame(font, lines, at.x, at.y);
    }

    public static void tip(GuiGraphics graphics, Font font, Component text, int x, int y) { tipLines(graphics, font, List.of(text.getVisualOrderText()), x, y); }

    public static void tip(GuiGraphics graphics, Font font, ItemStack stack, int x, int y) {
        Vector2i at = onWindow(graphics, x, y);
        graphics.setTooltipForNextFrame(font, stack, at.x, at.y);
    }

    private static int solid(int colour) { return (colour & 0xFC000000) == 0 ? colour | 0xFF000000 : colour; }

    public static int text(GuiGraphics graphics, Font font, String text, int x, int y, int colour, boolean shadow) {
        graphics.text(font, text, x, y, solid(colour), shadow);
        return x + font.width(text);
    }

    public static int text(GuiGraphics graphics, Font font, Component text, int x, int y, int colour, boolean shadow) {
        graphics.text(font, text, x, y, solid(colour), shadow);
        return x + font.width(text);
    }

    public static int text(GuiGraphics graphics, Font font, FormattedCharSequence text, int x, int y, int colour, boolean shadow) {
        graphics.text(font, text, x, y, solid(colour), shadow);
        return x + font.width(text);
    }

    public static void centered(GuiGraphics graphics, Font font, String text, int x, int y, int colour) { graphics.centeredText(font, text, x, y, solid(colour)); }
    public static void centered(GuiGraphics graphics, Font font, Component text, int x, int y, int colour) { graphics.centeredText(font, text, x, y, solid(colour)); }
    public static void centered(GuiGraphics graphics, Font font, FormattedCharSequence text, int x, int y, int colour) { graphics.centeredText(font, text, x, y, solid(colour)); }
    public static void outline(GuiGraphics graphics, int x, int y, int width, int height, int colour) { graphics.outline(x, y, width, height, colour); }
    *///?} else {
    public static void push(GuiGraphics graphics) { graphics.pose().pushPose(); }
    public static void pop(GuiGraphics graphics) { graphics.pose().popPose(); }
    public static void move(GuiGraphics graphics, double x, double y, double depth) { graphics.pose().translate(x, y, depth); }
    public static void scale(GuiGraphics graphics, float x, float y, float depth) { graphics.pose().scale(x, y, depth); }
    /** Draws at once what is waiting, so that what follows lies over it. */
    public static void flush(GuiGraphics graphics) { graphics.flush(); }
    /** All pictures are this bright until it is set back to 1. */
    public static void light(GuiGraphics graphics, float bright) { graphics.setColor(bright, bright, bright, 1F); }

    /** Four corners in order around the shape, against the clock: the game hides the others. */
    public static void quad(GuiGraphics graphics, float x1, float y1, float x2, float y2, float x3, float y3, float x4, float y4, int c1, int c2, int c3, int c4) {
        Matrix4f pose = graphics.pose().last().pose();
        VertexConsumer out = graphics.bufferSource().getBuffer(RenderType.gui());
        out.addVertex(pose, x1, y1, 0F).setColor(c1);
        out.addVertex(pose, x2, y2, 0F).setColor(c2);
        out.addVertex(pose, x3, y3, 0F).setColor(c3);
        out.addVertex(pose, x4, y4, 0F).setColor(c4);
    }

    /** A part of an image file, in that colour. Above 1 it shines. */
    public static void image(GuiGraphics graphics, ResourceLocation image, int x, int y, float u, float v, int width, int height, int imageWidth, int imageHeight, float red, float green, float blue, float seen) {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        // Above 1 the shader keeps multiplying and the screen cuts off at white, so the lines light up.
        graphics.setColor(red, green, blue, seen);
        graphics.blit(image, x, y, u, v, width, height, imageWidth, imageHeight);
        graphics.setColor(1F, 1F, 1F, 1F);
        RenderSystem.disableBlend();
    }

    /** A picture from an atlas. {@code seen} is 1 when nothing shows through it. */
    public static void sprite(GuiGraphics graphics, TextureAtlasSprite sprite, int x, int y, int width, int height, float seen) {
        graphics.setColor(1F, 1F, 1F, seen);
        graphics.blit(x, y, 0, width, height, sprite);
        graphics.setColor(1F, 1F, 1F, 1F);
    }

    public static void sprite(GuiGraphics graphics, TextureAtlasSprite sprite, int x, int y, int width, int height, float red, float green, float blue, float seen) {
        graphics.blit(x, y, 0, width, height, sprite, red, green, blue, seen);
    }

    /** What is drawn from now on covers everything that is on the screen, also items. */
    public static void overAll(GuiGraphics graphics) {
        graphics.flush();
        RenderSystem.clear(256, Minecraft.ON_OSX);
    }

    /**
     * Somebody standing with their feet at {@code floor}, as in the inventory.
     *
     * @param size how high one block is
     * @param turn how far they look to the side, and {@code nod} how far up, as angles
     */
    public static void person(GuiGraphics graphics, LivingEntity entity, float x, float floor, float size, float turn, float nod) {
        float body = entity.yBodyRot;
        float yaw = entity.getYRot();
        float pitch = entity.getXRot();
        float headBefore = entity.yHeadRotO;
        float head = entity.yHeadRot;
        entity.yBodyRot = 180F + turn * 20F;
        entity.setYRot(180F + turn * 40F);
        entity.setXRot(-nod * 20F);
        entity.yHeadRot = entity.getYRot();
        entity.yHeadRotO = entity.getYRot();
        graphics.flush();
        Quaternionf tilt = new Quaternionf().rotateX(nod * 20F * (float) (Math.PI / 180));
        // The scale is about the block, whatever size they have now.
        InventoryScreen.renderEntityInInventory(graphics, x, floor, size / entity.getScale(), new Vector3f(), new Quaternionf().rotateZ((float) Math.PI).mul(tilt), tilt, entity);
        entity.yBodyRot = body;
        entity.setYRot(yaw);
        entity.setXRot(pitch);
        entity.yHeadRotO = headBefore;
        entity.yHeadRot = head;
    }

    /** One of the game's own pictures for screens. */
    public static void sprite(GuiGraphics graphics, ResourceLocation sprite, int x, int y, int width, int height) { graphics.blitSprite(sprite, x, y, width, height); }

    public static void item(GuiGraphics graphics, ItemStack stack, int x, int y, int seed) { graphics.renderItem(stack, x, y, seed); }
    /** An item as a picture only, which nobody holds. */
    public static void picture(GuiGraphics graphics, ItemStack stack, int x, int y) { graphics.renderFakeItem(stack, x, y); }
    /** The count and the bars on an item. The count is the item's own when it is null. */
    public static void onItem(GuiGraphics graphics, Font font, ItemStack stack, int x, int y, @Nullable String count) { graphics.renderItemDecorations(font, stack, x, y, count); }
    public static void widget(GuiGraphics graphics, Renderable widget, int mouseX, int mouseY, float partialTick) { widget.render(graphics, mouseX, mouseY, partialTick); }

    /** Shows only what is drawn in that area of the window, until {@code disableScissor}, whatever the page is shrunk to. */
    public static void clip(GuiGraphics graphics, int left, int top, int right, int bottom) { graphics.enableScissor(left, top, right, bottom); }

    /** The same for an area of the page. */
    public static void clipHere(GuiGraphics graphics, float left, float top, float right, float bottom) {
        Matrix4f pose = graphics.pose().last().pose();
        Vector3f from = pose.transformPosition(left, top, 0F, new Vector3f());
        Vector3f to = pose.transformPosition(right, bottom, 0F, new Vector3f());
        graphics.enableScissor((int) Math.floor(from.x), (int) Math.floor(from.y), (int) Math.ceil(to.x), (int) Math.ceil(to.y));
    }

    /** Words in a box at the mouse. Newer versions draw it last of all, and in its full size. */
    public static void tip(GuiGraphics graphics, Font font, List<Component> lines, int x, int y) { graphics.renderComponentTooltip(font, lines, x, y); }
    public static void tipLines(GuiGraphics graphics, Font font, List<FormattedCharSequence> lines, int x, int y) { graphics.renderTooltip(font, lines, x, y); }
    public static void tip(GuiGraphics graphics, Font font, Component text, int x, int y) { graphics.renderTooltip(font, text, x, y); }
    public static void tip(GuiGraphics graphics, Font font, ItemStack stack, int x, int y) { graphics.renderTooltip(font, stack, x, y); }

    /** Returns where the text ends. */
    public static int text(GuiGraphics graphics, Font font, String text, int x, int y, int colour, boolean shadow) { return graphics.drawString(font, text, x, y, colour, shadow); }
    public static int text(GuiGraphics graphics, Font font, Component text, int x, int y, int colour, boolean shadow) { return graphics.drawString(font, text, x, y, colour, shadow); }
    public static int text(GuiGraphics graphics, Font font, FormattedCharSequence text, int x, int y, int colour, boolean shadow) { return graphics.drawString(font, text, x, y, colour, shadow); }
    public static void centered(GuiGraphics graphics, Font font, String text, int x, int y, int colour) { graphics.drawCenteredString(font, text, x, y, colour); }
    public static void centered(GuiGraphics graphics, Font font, Component text, int x, int y, int colour) { graphics.drawCenteredString(font, text, x, y, colour); }
    public static void centered(GuiGraphics graphics, Font font, FormattedCharSequence text, int x, int y, int colour) { graphics.drawCenteredString(font, text, x, y, colour); }
    public static void outline(GuiGraphics graphics, int x, int y, int width, int height, int colour) { graphics.renderOutline(x, y, width, height, colour); }
    //?}

    public static void item(GuiGraphics graphics, ItemStack stack, int x, int y) { item(graphics, stack, x, y, 0); }

    public static void image(GuiGraphics graphics, ResourceLocation image, int x, int y, float u, float v, int width, int height, int imageWidth, int imageHeight) {
        image(graphics, image, x, y, u, v, width, height, imageWidth, imageHeight, 1F, 1F, 1F, 1F);
    }

    public static int text(GuiGraphics graphics, Font font, String text, int x, int y, int colour) { return text(graphics, font, text, x, y, colour, true); }
    public static int text(GuiGraphics graphics, Font font, Component text, int x, int y, int colour) { return text(graphics, font, text, x, y, colour, true); }
    public static int text(GuiGraphics graphics, Font font, FormattedCharSequence text, int x, int y, int colour) { return text(graphics, font, text, x, y, colour, true); }
}
