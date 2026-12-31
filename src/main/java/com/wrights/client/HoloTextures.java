package com.wrights.client;

import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;

import com.mojang.blaze3d.platform.NativeImage;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

import com.wrights.WrightsMod;
import com.wrights.platform.client.Pixels;

/**
 * Hologram copies of drone textures for the Research Lab projector: a faint white fill that follows the original's
 * brightness, with the edge of every face the drone draws from it traced in bright white, so the tinted hologram reads
 * as a see-through wireframe of the wright. Made on the render thread the first time each is needed, dropped when
 * resources reload.
 */
final class HoloTextures {
    /** Fill alpha: this much everywhere the original is solid, plus its brightness times {@link #FILL_LUMA}. */
    private static final int FILL_BASE = 34;
    private static final float FILL_LUMA = 0.26F;
    /** Fill grey: darker than the edges, so the tinted faces stay behind their outlines. */
    private static final int FILL_GREY = 190;
    private static final int EDGE = 0xFFFFFFFF;
    /** A second, softer line inside the edge of faces big enough to have room for it. */
    private static final int EDGE_INNER = 0xA8FFFFFF;

    private static final class Holo {
        final ResourceLocation id;
        final DynamicTexture texture;
        final int frames;
        final int width;
        final int height;
        /** Where the original texture is painted (not see-through), row by row. */
        final boolean[] painted;
        /** Quad arrays already traced, by identity: each mesh batch is traced once. */
        final Set<float[]> traced = Collections.newSetFromMap(new IdentityHashMap<>());
        boolean dirty;

        Holo(ResourceLocation id, DynamicTexture texture, int frames, int width, int height, boolean[] painted) {
            this.id = id;
            this.texture = texture;
            this.frames = frames;
            this.width = width;
            this.height = height;
            this.painted = painted;
        }

        boolean solid(int x, int y) {
            return x >= 0 && y >= 0 && x < this.width && y < this.height && this.painted[y * this.width + x];
        }
    }

    private static final Map<ResourceLocation, Holo> HOLO = new HashMap<>();
    private static final Set<ResourceLocation> UNREADABLE = new HashSet<>();

    private HoloTextures() {
    }

    /**
     * Traces the faces of {@code quads} (a mesh batch drawn from {@code source}, UVs within one of its {@code frames}
     * animation frames) on the hologram copy of {@code source}.
     */
    static void trace(ResourceLocation source, int frames, float[] quads) {
        Holo holo = holo(source, frames);
        if (holo == null || !holo.traced.add(quads)) {
            return;
        }
        NativeImage image = holo.texture.getPixels();
        if (image == null) {
            return;
        }
        int w = image.getWidth();
        float frameHeight = (float) image.getHeight() / holo.frames;
        for (int at = 0; at < quads.length; at += DroneMesh.QUAD) {
            float u0 = Float.MAX_VALUE, u1 = -Float.MAX_VALUE, v0 = Float.MAX_VALUE, v1 = -Float.MAX_VALUE;
            for (int corner = 0; corner < 4; corner++) {
                int v = at + 3 + corner * 5;
                u0 = Math.min(u0, quads[v + 3]);
                u1 = Math.max(u1, quads[v + 3]);
                v0 = Math.min(v0, quads[v + 4]);
                v1 = Math.max(v1, quads[v + 4]);
            }
            int x0 = (int) Math.floor(u0 * w + 0.01F);
            int x1 = Math.max(x0, (int) Math.ceil(u1 * w - 0.01F) - 1);
            boolean inner = x1 - x0 >= 5;
            for (int frame = 0; frame < holo.frames; frame++) {
                int y0 = (int) Math.floor((frame + v0) * frameHeight + 0.01F);
                int y1 = Math.max(y0, (int) Math.ceil((frame + v1) * frameHeight - 0.01F) - 1);
                trace(image, holo, x0, y0, x1, y1, inner && y1 - y0 >= 5);
            }
        }
        holo.dirty = true;
    }

    /**
     * Lines along the edge of what is painted inside one face's texture rectangle: its border where the paint reaches
     * it, and the outline of a cut-out shape such as a rotor disc.
     */
    private static void trace(NativeImage image, Holo holo, int x0, int y0, int x1, int y1, boolean inner) {
        for (int y = y0; y <= y1; y++) {
            for (int x = x0; x <= x1; x++) {
                if (!holo.solid(x, y)) {
                    continue;
                }
                if (x == x0 || x == x1 || y == y0 || y == y1
                        || !holo.solid(x - 1, y) || !holo.solid(x + 1, y) || !holo.solid(x, y - 1) || !holo.solid(x, y + 1)) {
                    set(image, x, y, EDGE);
                } else if (inner && (x == x0 + 1 || x == x1 - 1 || y == y0 + 1 || y == y1 - 1
                        || !holo.solid(x - 2, y) || !holo.solid(x + 2, y) || !holo.solid(x, y - 2) || !holo.solid(x, y + 2))) {
                    set(image, x, y, EDGE_INNER);
                }
            }
        }
    }

    /** The hologram copy of {@code source}, as traced so far, or {@code source} itself if it could not be made. */
    static ResourceLocation texture(ResourceLocation source) {
        Holo holo = HOLO.get(source);
        if (holo == null) {
            return source;
        }
        if (holo.dirty) {
            holo.texture.upload();
            holo.dirty = false;
        }
        return holo.id;
    }

    static void clear() {
        Minecraft minecraft = Minecraft.getInstance();
        minecraft.execute(() -> {
            for (Holo holo : HOLO.values()) {
                minecraft.getTextureManager().release(holo.id);
            }
            HOLO.clear();
            UNREADABLE.clear();
        });
    }

    private static void set(NativeImage image, int x, int y, int abgr) {
        if (x < 0 || y < 0 || x >= image.getWidth() || y >= image.getHeight()) {
            return;
        }
        // Keep the brighter line where a face's inner line meets a neighbour's edge.
        if (((Pixels.get(image, x, y) >>> 24) & 0xFF) < ((abgr >>> 24) & 0xFF)) {
            Pixels.set(image, x, y, abgr);
        }
    }

    private static Holo holo(ResourceLocation source, int frames) {
        Holo holo = HOLO.get(source);
        if (holo != null || UNREADABLE.contains(source)) {
            return holo;
        }
        Minecraft minecraft = Minecraft.getInstance();
        var resource = minecraft.getResourceManager().getResource(source);
        if (resource.isEmpty()) {
            UNREADABLE.add(source);
            return null;
        }
        try (InputStream in = resource.get().open()) {
            NativeImage image = NativeImage.read(in);
            boolean[] painted = new boolean[image.getWidth() * image.getHeight()];
            for (int y = 0; y < image.getHeight(); y++) {
                for (int x = 0; x < image.getWidth(); x++) {
                    int abgr = Pixels.get(image, x, y);
                    int a = (abgr >>> 24) & 0xFF;
                    int b = (abgr >> 16) & 0xFF;
                    int g = (abgr >> 8) & 0xFF;
                    int r = abgr & 0xFF;
                    painted[y * image.getWidth() + x] = a > 8;
                    float lum = 0.3F * r + 0.59F * g + 0.11F * b;
                    int alpha = a == 0 ? 0 : Math.min(255, Math.round((FILL_BASE + lum * FILL_LUMA) * a / 255.0F));
                    Pixels.set(image, x, y, (alpha << 24) | (FILL_GREY << 16) | (FILL_GREY << 8) | FILL_GREY);
                }
            }
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID,
                    "holo/" + source.getNamespace() + "/" + source.getPath());
            DynamicTexture texture = Pixels.texture(id.toString(), image);
            minecraft.getTextureManager().register(id, texture);
            holo = new Holo(id, texture, Math.max(1, frames), image.getWidth(), image.getHeight(), painted);
            HOLO.put(source, holo);
            return holo;
        } catch (IOException e) {
            WrightsMod.LOGGER.warn("Could not make a hologram copy of {}", source, e);
            UNREADABLE.add(source);
            return null;
        }
    }
}
