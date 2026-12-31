package com.wrights.platform.client;

import com.mojang.blaze3d.vertex.VertexConsumer;

import org.jetbrains.annotations.Nullable;

/** Hands the corners of faces on to {@code out}. Extend it to change some of what is said about them. Without an {@code out} they go nowhere. */
public class Passing implements VertexConsumer {
    @Nullable
    protected final VertexConsumer out;

    public Passing(@Nullable VertexConsumer out) {
        this.out = out;
    }

    @Override
    public VertexConsumer addVertex(float x, float y, float z) {
        if (out != null) {
            out.addVertex(x, y, z);
        }
        return this;
    }

    @Override
    public VertexConsumer setColor(int red, int green, int blue, int alpha) {
        if (out != null) {
            out.setColor(red, green, blue, alpha);
        }
        return this;
    }

    @Override
    public VertexConsumer setUv(float u, float v) {
        if (out != null) {
            out.setUv(u, v);
        }
        return this;
    }

    @Override
    public VertexConsumer setUv1(int u, int v) {
        if (out != null) {
            out.setUv1(u, v);
        }
        return this;
    }

    @Override
    public VertexConsumer setUv2(int u, int v) {
        if (out != null) {
            out.setUv2(u, v);
        }
        return this;
    }

    @Override
    public VertexConsumer setNormal(float x, float y, float z) {
        if (out != null) {
            out.setNormal(x, y, z);
        }
        return this;
    }

    //? if >=26.1 {
    /*@Override
    public VertexConsumer setColor(int argb) { return setColor(argb >> 16 & 255, argb >> 8 & 255, argb & 255, argb >>> 24); }

    @Override
    public VertexConsumer setLineWidth(float width) {
        if (out != null) {
            out.setLineWidth(width);
        }
        return this;
    }
    *///?}
}
