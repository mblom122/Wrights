package com.wrights.platform.client;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.systems.ScissorState;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat;

import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.lang.reflect.Field;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.OptionalInt;

/** One layer of a {@link Mesh} on the graphics card. Drawn as {@link RenderType#draw} does, but without sending the corners again. */
class KeptLayer {
    private static final Field SETUP = setup();
    private final RenderType type;
    private final GpuBuffer corners;
    private final VertexFormat.Mode mode;
    private final int count;

    KeptLayer(RenderType type, MeshData mesh) {
        this.type = type;
        this.mode = mesh.drawState().mode();
        this.count = mesh.drawState().indexCount();
        try (mesh) {
            this.corners = RenderSystem.getDevice().createBuffer(() -> "wrights " + type, GpuBuffer.USAGE_VERTEX, mesh.vertexBuffer());
        }
    }

    // The pictures a type is drawn with are only known to the type itself.
    private static Field setup() {
        try {
            Field field = RenderType.class.getDeclaredField("state");
            field.setAccessible(true);
            return field;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("The game's RenderType has changed", e);
        }
    }

    private Map<String, RenderSetup.TextureAndSampler> pictures() {
        try {
            return ((RenderSetup) SETUP.get(type)).getTextures();
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    void draw(Matrix4f place) {
        GpuBufferSlice moved = RenderSystem.getDynamicUniforms().writeTransform(place, new Vector4f(1F, 1F, 1F, 1F), new Vector3f(), new Matrix4f());
        Map<String, RenderSetup.TextureAndSampler> pictures = pictures();
        RenderSystem.AutoStorageIndexBuffer order = RenderSystem.getSequentialBuffer(mode);
        GpuBuffer indices = order.getBuffer(count);
        RenderTarget target = type.outputTarget().getRenderTarget();
        GpuTextureView color = RenderSystem.outputColorTextureOverride != null ? RenderSystem.outputColorTextureOverride : target.getColorTextureView();
        GpuTextureView depth = !target.useDepth ? null : RenderSystem.outputDepthTextureOverride != null ? RenderSystem.outputDepthTextureOverride : target.getDepthTextureView();
        try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "wrights " + type, color, OptionalInt.empty(), depth, OptionalDouble.empty())) {
            pass.setPipeline(type.pipeline());
            ScissorState clip = RenderSystem.getScissorStateForRenderTypeDraws();
            if (clip.enabled()) {
                pass.enableScissor(clip.x(), clip.y(), clip.width(), clip.height());
            }
            RenderSystem.bindDefaultUniforms(pass);
            pass.setUniform("DynamicTransforms", moved);
            pass.setVertexBuffer(0, corners);
            pictures.forEach((name, picture) -> pass.bindTexture(name, picture.textureView(), picture.sampler()));
            pass.setIndexBuffer(indices, order.type());
            pass.drawIndexed(0, 0, count, 1);
        }
    }

    void close() {
        corners.close();
    }
}
