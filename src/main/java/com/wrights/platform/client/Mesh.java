package com.wrights.platform.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
//? if <26.1 {
import com.mojang.blaze3d.vertex.VertexBuffer;

import net.minecraft.client.renderer.ShaderInstance;
//?}

import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** Something drawn once and kept on the graphics card, so it is cheap to show again and to turn. */
public final class Mesh implements AutoCloseable {
    private final List<Layer> layers;

    private Mesh(List<Layer> layers) {
        this.layers = layers;
    }

    /** What can be seen through comes last. */
    public static Mesh of(Consumer<MultiBufferSource> drawing) {
        Map<RenderType, ByteBufferBuilder> memory = new LinkedHashMap<>();
        Map<RenderType, BufferBuilder> builders = new LinkedHashMap<>();
        List<Layer> solid = new ArrayList<>();
        List<Layer> clear = new ArrayList<>();
        try {
            drawing.accept(type -> builders.computeIfAbsent(type, of -> {
                ByteBufferBuilder bytes = new ByteBufferBuilder(Math.max(256, of.bufferSize()));
                memory.put(of, bytes);
                return new BufferBuilder(bytes, of.mode(), of.format());
            }));
            for (Map.Entry<RenderType, BufferBuilder> entry : builders.entrySet()) {
                MeshData mesh = entry.getValue().build();
                if (mesh != null) {
                    (entry.getKey().sortOnUpload() ? clear : solid).add(new Layer(entry.getKey(), mesh));
                }
            }
        } catch (RuntimeException broken) {
            solid.forEach(Layer::close);
            clear.forEach(Layer::close);
            throw broken;
        } finally {
            memory.values().forEach(ByteBufferBuilder::close);
        }
        solid.addAll(clear);
        return new Mesh(solid);
    }

    //? if >=26.1 {
    /*public void draw(PoseStack pose) {
        Matrix4f place = new Matrix4f(RenderSystem.getModelViewMatrix()).mul(pose.last().pose());
        layers.forEach(layer -> layer.draw(place));
    }

    private static final class Layer extends KeptLayer {
        Layer(RenderType type, MeshData mesh) { super(type, mesh); }
    }
    *///?} else {
    /** Shows it at once, before anything that waits in a buffer. */
    public void draw(PoseStack pose) {
        Matrix4f place = new Matrix4f(RenderSystem.getModelViewMatrix()).mul(pose.last().pose());
        Matrix4f projection = new Matrix4f(RenderSystem.getProjectionMatrix());
        RenderSystem.enableDepthTest();
        for (Layer layer : layers) {
            layer.type.setupRenderState();
            ShaderInstance shader = RenderSystem.getShader();
            if (shader != null) {
                layer.buffer.bind();
                layer.buffer.drawWithShader(place, projection, shader);
                VertexBuffer.unbind();
            }
            layer.type.clearRenderState();
        }
        RenderSystem.disableDepthTest();
    }

    private static final class Layer {
        private final RenderType type;
        private final VertexBuffer buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);

        Layer(RenderType type, MeshData mesh) {
            this.type = type;
            buffer.bind();
            try {
                buffer.upload(mesh);
            } finally {
                VertexBuffer.unbind();
            }
        }

        void close() { buffer.close(); }
    }
    //?}

    @Override
    public void close() {
        layers.forEach(Layer::close);
    }
}
