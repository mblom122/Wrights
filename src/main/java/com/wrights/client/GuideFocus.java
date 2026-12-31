package com.wrights.client;

import com.wrights.platform.client.Draw;
import net.minecraft.resources.ResourceLocation;

/** A reference frame taken from the mod's GUI, with a target in half-resolution capture coordinates. */
record GuideFocus(String image, int x, int y, int start, int end, String text, String held) {
    private static final int AMBER = 0xffffd358;
    private static final int INK = 0xff141824;
    private static final float SCALE = 180F / 427;
    private static final int WIDTH = 110, HEIGHT = 98;

    private int left() { return Math.clamp(x - WIDTH/2, 0, 427 - WIDTH); }
    private int top() { return Math.clamp(y - HEIGHT/2, 0, 240 - HEIGHT); }

    boolean hit(double mx, double my) {
        return Math.hypot(mx - (28 + x*SCALE), my - (46 + y*SCALE)) <= 12
                || Math.hypot(mx - (211 + x-left()), my - (47 + y-top())) <= 17;
    }

    void draw(HoloDraw d, int time, java.util.function.Function<String, net.minecraft.world.item.ItemStack> models) {
        ResourceLocation texture = ResourceLocation.fromNamespaceAndPath("wrights","textures/gui/guide/" + image + ".png");
        region(d, texture, 28, 46, 0, 0, 427, 240, SCALE);
        d.rect(210, 46, WIDTH+2, HEIGHT+2, HoloStyle.CYAN);
        region(d, texture, 211, 47, left(), top(), WIDTH, HEIGHT, 1);
        float pulse = (float) Math.sin(time * 0.21);
        mark(d, 28+x*SCALE, 46+y*SCALE, 7 + pulse, 1.3F);
        float tx = 211 + x-left(), ty = 47 + y-top();
        mark(d, tx, ty, 12 + pulse, 1.9F);
        if (held != null) {
            float f = Math.clamp((time-start)*1.4F/(end-start), 0F, 1F);
            float px = tx + (tx > 265 ? -34 : 34)*(1-f);
            float py = ty + (ty > 94 ? -33 : 33)*(1-f);
            d.item(models.apply(held), px, py, 15);
        }
    }

    private static void region(HoloDraw d, ResourceLocation image, int x, int y,
                               int u, int v, int width, int height, float scale) {
        var g = d.graphics;
        var pose = g.pose();
        Draw.flush(g);
        pose.pushPose();
        pose.translate(x, y, 0);
        pose.scale(scale/2, scale/2, 1);
        g.blit(image, 0, 0, 2F*u, 2F*v, 2*width, 2*height, 854, 480);
        pose.popPose();
    }

    private static void mark(HoloDraw d, float x, float y, float r, float weight) {
        float dir = y < 94 ? 1 : -1;
        for (int color : new int[]{INK, AMBER}) {
            float w = color == INK ? weight + 1.4F : weight;
            float px = x+r, py = y;
            for (int i = 1; i <= 32; i++) {
                float nx = x+r*(float)Math.cos(i*Math.PI/16);
                float ny = y+r*(float)Math.sin(i*Math.PI/16);
                d.line(px, py, nx, ny, w, color);
                px = nx;
                py = ny;
            }
            float point = y + dir*(r+2);
            d.line(x, point, x, point+dir*13, w, color);
            for (int side : new int[]{-1,1}) d.line(x, point, x+side*4, point+dir*5, w, color);
        }
    }
}
