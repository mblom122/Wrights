package com.wrights.platform.client;

import com.mojang.blaze3d.platform.NativeImage;

import net.minecraft.client.renderer.texture.DynamicTexture;

/** The dots of a picture, as alpha, blue, green and red. */
public final class Pixels {
    private Pixels() {}

    //? if >=26.1 {
    /*public static int get(NativeImage image, int x, int y) { return net.minecraft.util.ARGB.toABGR(image.getPixel(x, y)); }
    public static void set(NativeImage image, int x, int y, int abgr) { image.setPixelABGR(x, y, abgr); }
    public static DynamicTexture texture(String name, NativeImage image) { return new DynamicTexture(() -> name, image); }
    *///?} else {
    public static int get(NativeImage image, int x, int y) { return image.getPixelRGBA(x, y); }
    public static void set(NativeImage image, int x, int y, int abgr) { image.setPixelRGBA(x, y, abgr); }
    public static DynamicTexture texture(String name, NativeImage image) { return new DynamicTexture(image); }
    //?}
}
