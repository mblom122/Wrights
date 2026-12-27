package com.wrights.client;

import org.joml.Matrix4f;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import com.wrights.WrightsMod;
import com.wrights.client.QuickEditLayout.Area;

/** Draws the parts the hologram menus share: platforms, light, holograms, panels and the controller. */
final class HoloDraw {
    /** Hologram size at icon scale 1. The textures are 112 x 92. */
    private static final float ICON_W = 64F;
    private static final float ICON_H = ICON_W * 92F / 112F;
    /** Corners of a platform, as parts of its radius and of its flattened height. */
    private static final float[] HEX_X = {-1F, -0.55F, 0.55F, 1F, 0.55F, -0.55F};
    private static final float[] HEX_Y = {0F, -1F, -1F, 0F, 1F, 1F};

    final GuiGraphics graphics;
    final Font font = Minecraft.getInstance().font;
    /** Everything drawn is this visible, 0 to 1. */
    float fade = 1F;

    HoloDraw(GuiGraphics graphics) {
        this.graphics = graphics;
    }

    /** A hologram on its platform, back to front. */
    void platform(float x, float y, float r, boolean selected, boolean locked) {
        float half = r * HoldMenuLayout.SQUASH;
        if (!locked) {
            int cone = selected ? HoloStyle.SELECTED_CONE : HoloStyle.PLATE_CONE;
            quad(x - r * 1.05F, y - r * 1.7F, x - r * 0.85F, y, x + r * 0.85F, y, x + r * 1.05F, y - r * 1.7F,
                    alpha(cone, 0F), alpha(cone, selected ? 0.45F : 0.28F), alpha(cone, selected ? 0.45F : 0.28F), alpha(cone, 0F));
        }
        if (selected) {
            float pulse = 0.4F + 0.15F * wave(1600);
            ring(x, y + 1, r, half, 1F, 1.22F, alpha(HoloStyle.SELECTED_GLOW, pulse), alpha(HoloStyle.SELECTED_GLOW, 0F));
        }
        hex(x, y + 4, r, half, HoloStyle.PLATE_UNDER);
        hex(x, y, r, half, HoloStyle.PLATE_UNDER);
        hex(x, y, r - 2.5F, half - 1.4F, locked ? HoloStyle.PANEL_BOTTOM : selected ? HoloStyle.SELECTED_PLATE : HoloStyle.PLATE);
        ring(x, y, r, half, 1F - 1.2F / r, 1F, selected ? HoloStyle.SELECTED_EDGE : HoloStyle.PLATE_EDGE);
        ring(x, y, r, half, 0.84F - 1.2F / r, 0.84F,
                locked ? HoloStyle.INNER_EDGE : selected ? HoloStyle.SELECTED_RING : HoloStyle.PLATE_RING);
        graphics.flush();
    }

    /** The hologram floating over a platform at {@code x, y}. {@code phase} keeps neighbours from moving as one. */
    void hologram(String icon, float x, float y, float scale, boolean selected, boolean locked, int phase) {
        float w = ICON_W * scale;
        float h = ICON_H * scale;
        float up = locked ? 0F : 1.5F * wave(2000, phase * 260);
        float bright = 1F;
        if (selected) {
            up += HoloStyle.SELECTED_LIFT;
            bright = HoloStyle.SELECTED_BRIGHT + 0.1F * wave(1600);
        }
        icon(icon + (locked ? "_g" : selected ? HoloStyle.SELECTED_HOLOGRAM : "_c"), x - w / 2, y + 4 - h - up, w, h, bright);
    }

    /** One of the hologram pictures in any size. */
    void icon(String name, float x, float y, float w, float h, float bright) {
        texture(name, x, y, w, h, 112, 92, bright);
    }

    void controller(HoldMenuLayout.Box at) {
        texture("controller", at.x(), at.y(), at.w(), at.h(), 440, 342, 1F);
    }

    private void texture(String name, float x, float y, float w, float h, int texW, int texH, float bright) {
        graphics.flush();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        // Above 1 the shader keeps multiplying and the screen cuts off at white, so the lines light up.
        graphics.setColor(bright, bright, bright, fade);
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0F);
        graphics.pose().scale(w / texW, h / texH, 1F);
        graphics.blit(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "textures/gui/holdmenu/" + name + ".png"),
                0, 0, 0F, 0F, texW, texH, texW, texH);
        graphics.pose().popPose();
        graphics.setColor(1F, 1F, 1F, 1F);
        RenderSystem.disableBlend();
    }

    /** A picture of a side of a block. */
    void sprite(net.minecraft.client.renderer.texture.TextureAtlasSprite sprite, int x, int y, int size) {
        graphics.flush();
        graphics.setColor(1F, 1F, 1F, fade);
        graphics.blit(x, y, 0, size, size, sprite);
        graphics.setColor(1F, 1F, 1F, 1F);
    }

    /** A green experience orb, as it lies in the world. */
    void experience(float x, float y, float size) {
        graphics.flush();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        graphics.setColor(0.55F, 1F, 0.2F, fade);
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0F);
        graphics.pose().scale(size / 16F, size / 16F, 1F);
        graphics.blit(ResourceLocation.withDefaultNamespace("textures/entity/experience_orb.png"), 0, 0, 0F, 16F, 16, 16, 64, 64);
        graphics.pose().popPose();
        graphics.setColor(1F, 1F, 1F, 1F);
        RenderSystem.disableBlend();
    }

    /** Light from the controller's screen, {@code bottom} up to {@code top}. */
    void beam(float x, float bottomHalf, float bottom, float topHalf, float top) {
        int none = alpha(HoloStyle.CYAN, 0F);
        int lit = alpha(HoloStyle.CYAN, 0.38F);
        quad(x - topHalf, top, x - bottomHalf, bottom, x + bottomHalf, bottom, x + topHalf, top, none, lit, lit, none);
        graphics.flush();
    }

    /** A box with cut corners. */
    void box(float x, float y, float w, float h, float cut, int top, int bottom) {
        quad(x + cut, y, x, y + cut, x + w, y + cut, x + w - cut, y, top, top, top, top);
        quad(x, y + cut, x, y + h - cut, x + w, y + h - cut, x + w, y + cut, top, bottom, bottom, top);
        quad(x, y + h - cut, x + cut, y + h, x + w - cut, y + h, x + w, y + h - cut, bottom, bottom, bottom, bottom);
    }

    /** A dark box with cut corners and an edge around it. */
    void framed(float x, float y, float w, float h, float cut, int top, int bottom, int edge) {
        box(x, y, w, h, cut, edge, edge);
        box(x + 1, y + 1, w - 2, h - 2, cut, top, bottom);
    }

    /** The same for a fill the world is seen through, which the edge must not colour. */
    void outlined(float x, float y, float w, float h, float cut, int top, int bottom, int edge) {
        box(x + 1, y + 1, w - 2, h - 2, cut, top, bottom);
        float right = x + w;
        float low = y + h;
        rect(x + cut, y, w - cut * 2, 1, edge);
        rect(x + cut, low - 1, w - cut * 2, 1, edge);
        rect(x, y + cut, 1, h - cut * 2, edge);
        rect(right - 1, y + cut, 1, h - cut * 2, edge);
        quad(x + cut, y, x, y + cut, x + 1, y + 1 + cut, x + 1 + cut, y + 1, edge, edge, edge, edge);
        quad(right - 1 - cut, y + 1, right - 1, y + 1 + cut, right, y + cut, right - cut, y, edge, edge, edge, edge);
        quad(x, low - cut, x + cut, low, x + 1 + cut, low - 1, x + 1, low - 1 - cut, edge, edge, edge, edge);
        quad(right - 1, low - 1 - cut, right - 1 - cut, low - 1, right - cut, low, right, low - cut, edge, edge, edge, edge);
    }

    /** Soft light around a box. */
    void glow(float x, float y, float w, float h, float cut, int color) {
        for (int i = 3; i > 0; i--) {
            box(x - i, y - i, w + i * 2, h + i * 2, cut + i, alpha(color, 0.12F), alpha(color, 0.12F));
        }
    }

    /** A small dark button; {@code on} lights it cyan. */
    void button(float x, float y, float w, float h, boolean on, boolean hover) {
        if (on) {
            glow(x, y, w, h, 3, HoloStyle.CYAN);
        }
        framed(x, y, w, h, 3, on ? HoloStyle.ON_FILL : HoloStyle.PANEL_TOP, on ? HoloStyle.ON_FILL : HoloStyle.PANEL_BOTTOM,
                on ? HoloStyle.CYAN : hover ? HoloStyle.LIGHT_CYAN : HoloStyle.EDGE);
        graphics.flush();
    }

    /** The text, cut so that it need not shrink below three quarters to fit. */
    Component cut(String text, float room, float scale) {
        int most = (int) (room / (scale * 0.75F));
        return Component.literal(font.width(text) <= most ? text : font.plainSubstrByWidth(text, most - font.width("...")).stripTrailing() + "...");
    }

    /** The whole of a wright's name: on one line, or on two when it would get too small. */
    void name(String name, Area at, float scale, boolean middle, int color) {
        boolean one = font.width(name) * Math.min(1F, scale) <= at.w();
        String[] lines = one ? new String[] {name} : halves(name);
        float size = one ? scale : Math.min(scale, at.h() / 18F);
        float y = one ? at.y() + 2 : at.y();
        for (String line : lines) {
            Component text = Component.literal(line);
            text(text, middle ? at.x() + (at.w() - Math.min(at.w(), font.width(text) * size)) / 2F : at.x(), y, at.w(), size, color);
            y += 9 * size;
        }
    }

    /** Two parts of about the same length, between words if there is a space. */
    static String[] halves(String name) {
        int middle = name.length() / 2;
        int before = name.lastIndexOf(' ', middle);
        int after = name.indexOf(' ', middle);
        int space = before < 0 || after >= 0 && after - middle < middle - before ? after : before;
        // One word far longer than the other would not get a line of its own size.
        if (space < 0 || Math.max(space, name.length() - space) > name.length() * 3 / 4) {
            return new String[] {name.substring(0, middle), name.substring(middle)};
        }
        return new String[] {name.substring(0, space), name.substring(space + 1)};
    }

    /** Text with its middle at {@code x}, made smaller when it is wider than {@code room}. */
    void centered(Component text, float x, float y, float room, float scale, int color) {
        text(text, x - Math.min(room, font.width(text) * scale) / 2, y, room, scale, color);
    }

    /** Text starting at {@code x}, made smaller when it is wider than {@code room}. Returns the width used. */
    float text(Component text, float x, float y, float room, float scale, int color) {
        int width = font.width(text);
        if (width == 0 || room <= 0) {
            return 0;
        }
        float fit = Math.min(scale, room / width);
        graphics.pose().pushPose();
        // A smaller line stays on the middle of the full-size one.
        graphics.pose().translate(x, y + (scale - fit) * 4F, 0F);
        graphics.pose().scale(fit, fit, 1F);
        // The font draws nearly clear text as solid.
        int shown = Math.max(8, Math.round((color >>> 24) * fade)) << 24 | color & 0xFFFFFF;
        graphics.drawString(font, text, 0, 0, shown, false);
        graphics.pose().popPose();
        return width * fit;
    }

    /** A padlock, 7 wide and 8 high. */
    void lock(float x, float y) {
        lock(x, y, HoloStyle.MUTED);
    }

    void lock(float x, float y, int color) {
        rect(x + 1, y, 1, 4, color);
        rect(x + 5, y, 1, 4, color);
        rect(x + 2, y - 1, 3, 1, color);
        rect(x, y + 3, 7, 5, color);
        rect(x + 3, y + 5, 1, 2, HoloStyle.PANEL_BOTTOM);
        graphics.flush();
    }

    /** A bright button: the one thing to do on a page. */
    void bright(float x, float y, float w, float h, boolean hover) {
        glow(x, y, w, h, 3, HoloStyle.CYAN);
        int fill = hover ? HoloStyle.LIGHT_CYAN : HoloStyle.CYAN;
        framed(x, y, w, h, 3, fill, fill, HoloStyle.LIGHT_CYAN);
        graphics.flush();
    }

    /** One line of text that is already split. */
    void line(net.minecraft.util.FormattedCharSequence text, float x, float y, float scale, int color) {
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0F);
        graphics.pose().scale(scale, scale, 1F);
        graphics.drawString(font, text, 0, 0, color, false);
        graphics.pose().popPose();
    }

    /** An item with its middle at {@code x, y}, {@code size} wide. It stays near the flat drawing around it, below windows on top. */
    void item(net.minecraft.world.item.ItemStack stack, float x, float y, float size) {
        float scale = size / 16F;
        graphics.flush();
        graphics.pose().pushPose();
        // Items are drawn 150 up.
        graphics.pose().translate(x - size / 2, y - size / 2, 30F - 150F * scale);
        graphics.pose().scale(scale, scale, scale);
        graphics.renderFakeItem(stack, 0, 0);
        graphics.pose().popPose();
    }

    void line(float x1, float y1, float x2, float y2, float width, int color) {
        float length = (float) Math.hypot(x2 - x1, y2 - y1);
        if (length < 0.01F) {
            return;
        }
        float nx = -(y2 - y1) / length * width / 2;
        float ny = (x2 - x1) / length * width / 2;
        quad(x1 + nx, y1 + ny, x1 - nx, y1 - ny, x2 - nx, y2 - ny, x2 + nx, y2 + ny, color, color, color, color);
    }

    /** A dashed line. {@code shift} moves the dashes along it. */
    void dashes(float x1, float y1, float x2, float y2, float width, float dash, float shift, int color) {
        float length = (float) Math.hypot(x2 - x1, y2 - y1);
        if (length < 0.01F) {
            return;
        }
        float dx = (x2 - x1) / length;
        float dy = (y2 - y1) / length;
        for (float at = shift % (dash * 2) - dash * 2; at < length; at += dash * 2) {
            float from = Math.max(0, at);
            float to = Math.min(length, at + dash);
            if (to > from) {
                line(x1 + dx * from, y1 + dy * from, x1 + dx * to, y1 + dy * to, width, color);
            }
        }
    }

    /** The edge of an ellipse, whole or dashed. */
    void ellipse(float x, float y, float rx, float ry, float width, boolean dashed, int color) {
        int parts = Math.clamp(Math.round(rx / 4F) * 2, 48, 240);
        for (int i = 0; i < parts; i += dashed ? 2 : 1) {
            double a = Math.PI * 2 * i / parts;
            double b = Math.PI * 2 * (i + 1) / parts;
            line(x + (float) Math.cos(a) * rx, y + (float) Math.sin(a) * ry, x + (float) Math.cos(b) * rx, y + (float) Math.sin(b) * ry, width, color);
        }
    }

    /** The band between two ellipses with the same middle. */
    void band(float x, float y, float rx, float ry, float innerX, float innerY, int color) {
        int parts = 72;
        for (int i = 0; i < parts; i++) {
            double a = Math.PI * 2 * i / parts;
            double b = Math.PI * 2 * (i + 1) / parts;
            float ax = (float) Math.cos(a);
            float ay = (float) Math.sin(a);
            float bx = (float) Math.cos(b);
            float by = (float) Math.sin(b);
            quad(x + ax * rx, y + ay * ry, x + ax * innerX, y + ay * innerY, x + bx * innerX, y + by * innerY, x + bx * rx, y + by * ry,
                    color, color, color, color);
        }
    }

    /** A part of the band between two ellipses, between those turns clockwise from the right. The inner edge has turns of its own. */
    void band(float x, float y, float rx, float ry, float innerX, float innerY, double from, double to, double innerFrom, double innerTo, int color) {
        int parts = Math.max(4, (int) Math.round(24 * (to - from) / (Math.PI / 2)));
        for (int i = 0; i < parts; i++) {
            double a = from + (to - from) * i / parts;
            double b = from + (to - from) * (i + 1) / parts;
            float ax = (float) Math.cos(a);
            float ay = (float) Math.sin(a);
            float bx = (float) Math.cos(b);
            float by = (float) Math.sin(b);
            double innerA = innerFrom + (innerTo - innerFrom) * i / parts;
            double innerB = innerFrom + (innerTo - innerFrom) * (i + 1) / parts;
            quad(x + ax * rx, y + ay * ry, x + (float) Math.cos(innerA) * innerX, y + (float) Math.sin(innerA) * innerY,
                    x + (float) Math.cos(innerB) * innerX, y + (float) Math.sin(innerB) * innerY, x + bx * rx, y + by * ry, color, color, color, color);
        }
    }

    /** The outer edge of such a part, whole or dashed. */
    void arc(float x, float y, float rx, float ry, float width, boolean dashed, double from, double to, int color) {
        int parts = Math.max(4, (int) Math.round(Math.clamp(Math.round(Math.abs(rx) / 8F) * 2, 20, 90) * (to - from) / (Math.PI / 2)));
        for (int i = 0; i < parts; i += dashed ? 2 : 1) {
            double a = from + (to - from) * i / parts;
            double b = from + (to - from) * (i + 1) / parts;
            line(x + (float) Math.cos(a) * rx, y + (float) Math.sin(a) * ry, x + (float) Math.cos(b) * rx, y + (float) Math.sin(b) * ry, width, color);
        }
    }

    /** A small hexagon seen from straight above. */
    void hexagon(float x, float y, float r, int color, int edge) {
        hex(x, y, r, r * 0.87F, edge);
        hex(x, y, r - 1F, (r - 1F) * 0.87F, color);
    }

    /** Light around a platform, to point it out. */
    void halo(float x, float y, float r, int color, float strength) {
        ring(x, y + 1, r, r * HoldMenuLayout.SQUASH, 1F, 1.5F, alpha(color, strength), alpha(color, 0F));
    }

    /** The edge of a platform in another colour. */
    void rim(float x, float y, float r, int color) {
        ring(x, y, r, r * HoldMenuLayout.SQUASH, 0.84F - 1.2F / r, 0.84F, color);
        ring(x, y, r, r * HoldMenuLayout.SQUASH, 1F - 1.2F / r, 1F, color);
    }

    /** A bar of separate parts, lit up to {@code value} (0 to 1). */
    void bar(float x, float y, float w, float h, int segments, float value, int color) {
        float step = (w + 1) / segments;
        float gap = step > 3 ? 1 : 0;
        float lit = Math.clamp(value, 0F, 1F) * segments;
        for (int i = 0; i < segments; i++) {
            float wide = step - gap;
            rect(x + i * step, y, wide, h, HoloStyle.BAR_OFF);
            float part = Math.clamp(lit - i, 0F, 1F);
            if (part > 0) {
                rect(x + i * step, y, wide * part, h, color);
            }
        }
    }

    /** A tick mark, 9 wide and 7 high. */
    void tick(float x, float y, int color) {
        line(x, y + 3.5F, x + 3.4F, y + 6.8F, 2F, color);
        line(x + 2.7F, y + 6.8F, x + 9, y + 0.5F, 2F, color);
    }

    /** A small house, 12 wide and 11 high, with that place in its middle. */
    void house(float x, float y, int color) {
        for (int i = 0; i < 6; i++) {
            rect(x - 1 - i, y - 5.5F + i, 2 + 2 * i, 1, color);
        }
        rect(x - 4, y + 0.5F, 3, 5, color);
        rect(x + 1, y + 0.5F, 3, 5, color);
        rect(x - 1, y + 0.5F, 2, 1.5F, color);
    }

    void rect(float x, float y, float w, float h, int color) {
        quad(x, y, x, y + h, x + w, y + h, x + w, y, color, color, color, color);
    }

    /** A flat shape with four corners, in order around it. */
    void face(float x1, float y1, float x2, float y2, float x3, float y3, float x4, float y4, int color) {
        quad(x1, y1, x2, y2, x3, y3, x4, y4, color, color, color, color);
    }

    private void hex(float x, float y, float r, float half, int color) {
        for (int i = 0; i < 6; i += 3) {
            quad(x + HEX_X[i] * r, y + HEX_Y[i] * half, x + HEX_X[i + 1] * r, y + HEX_Y[i + 1] * half,
                    x + HEX_X[i + 2] * r, y + HEX_Y[i + 2] * half, x + HEX_X[(i + 3) % 6] * r, y + HEX_Y[(i + 3) % 6] * half,
                    color, color, color, color);
        }
    }

    private void ring(float x, float y, float r, float half, float inner, float outer, int color) {
        ring(x, y, r, half, inner, outer, color, color);
    }

    private void ring(float x, float y, float r, float half, float inner, float outer, int in, int out) {
        for (int i = 0; i < 6; i++) {
            int j = (i + 1) % 6;
            quad(x + HEX_X[i] * r * outer, y + HEX_Y[i] * half * outer, x + HEX_X[i] * r * inner, y + HEX_Y[i] * half * inner,
                    x + HEX_X[j] * r * inner, y + HEX_Y[j] * half * inner, x + HEX_X[j] * r * outer, y + HEX_Y[j] * half * outer,
                    out, in, in, out);
        }
    }

    /** Four corners in order around the shape. The game hides quads that run clockwise, so those are turned around. */
    private void quad(float x1, float y1, float x2, float y2, float x3, float y3, float x4, float y4, int c1, int c2, int c3, int c4) {
        Matrix4f pose = graphics.pose().last().pose();
        VertexConsumer out = graphics.bufferSource().getBuffer(RenderType.gui());
        float turn = (x3 - x1) * (y4 - y2) - (y3 - y1) * (x4 - x2);
        out.addVertex(pose, x1, y1, 0F).setColor(faded(c1));
        if (turn > 0) {
            out.addVertex(pose, x4, y4, 0F).setColor(faded(c4));
            out.addVertex(pose, x3, y3, 0F).setColor(faded(c3));
            out.addVertex(pose, x2, y2, 0F).setColor(faded(c2));
        } else {
            out.addVertex(pose, x2, y2, 0F).setColor(faded(c2));
            out.addVertex(pose, x3, y3, 0F).setColor(faded(c3));
            out.addVertex(pose, x4, y4, 0F).setColor(faded(c4));
        }
    }

    private int faded(int color) {
        return Math.round((color >>> 24) * fade) << 24 | color & 0xFFFFFF;
    }

    static int alpha(int color, float alpha) {
        return Math.round(255 * alpha) << 24 | color & 0xFFFFFF;
    }

    private static float wave(int millis) {
        return wave(millis, 0);
    }

    /** Swings between -1 and 1 once every {@code millis}. */
    private static float wave(int millis, int offset) {
        return (float) Math.sin((Util.getMillis() + offset) % millis * 2 * Math.PI / millis);
    }
}
