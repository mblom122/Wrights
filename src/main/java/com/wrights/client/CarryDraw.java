package com.wrights.client;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import javax.annotation.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;

import com.wrights.WrightsMod;
import com.wrights.drone.carry.CarryLook;
import com.wrights.entity.DroneEntity;

/** The block a wright carries for a player, drawn as it stood in the world: its state, and what its block entity adds. */
final class CarryDraw {
    /** Block entities that cannot be drawn away from their place. Their block is drawn plain. */
    private static final Set<BlockEntityType<?>> PLAIN = new HashSet<>();
    private static final Set<BlockState> HIDDEN = new HashSet<>();
    private static final Map<DroneEntity, CarryDraw> DRAWN = new WeakHashMap<>();
    private static final MultiBufferSource NOWHERE = type -> Nothing.INSTANCE;

    private final CompoundTag look;
    @Nullable
    private final BlockState state;
    @Nullable
    private final BlockEntity entity;

    private CarryDraw(CompoundTag look, DroneEntity wright) {
        this.look = look;
        this.state = CarryLook.state(look).orElse(null);
        this.entity = this.state == null ? null : entity(this.state, CarryLook.data(look), wright);
    }

    /** What this wright carries, or null. */
    @Nullable
    static CarryDraw of(DroneEntity wright) {
        CompoundTag look = wright.carryLook();
        if (look.isEmpty()) {
            DRAWN.remove(wright);
            return null;
        }
        CarryDraw drawn = DRAWN.get(wright);
        if (drawn == null || drawn.look != look) {
            drawn = new CarryDraw(look, wright);
            DRAWN.put(wright, drawn);
        }
        return drawn;
    }

    @Nullable
    private static BlockEntity entity(BlockState state, @Nullable CompoundTag data, DroneEntity wright) {
        if (!(state.getBlock() instanceof EntityBlock block)) {
            return null;
        }
        try {
            BlockEntity entity = block.newBlockEntity(wright.blockPosition(), state);
            if (entity != null) {
                entity.setLevel(wright.level());
                if (data != null) {
                    entity.handleUpdateTag(data.copy(), wright.level().registryAccess());
                }
            }
            return entity;
        } catch (RuntimeException | LinkageError broken) {
            WrightsMod.LOGGER.warn("{} is shown without its data", state, broken);
            return null;
        }
    }

    @Nullable
    BlockState state() {
        return state;
    }

    /** Draws it one unit wide, centred on the origin and upright. */
    void draw(PoseStack pose, MultiBufferSource buffers, int light) {
        if (state == null) {
            return;
        }
        PoseStack own = new PoseStack();
        own.last().pose().set(pose.last().pose());
        own.last().normal().set(pose.last().normal());
        own.translate(-0.5F, -0.5F, -0.5F);
        boolean special = entity != null && !PLAIN.contains(entity.getType()) && special(entity, own, buffers, light);
        // A chest has no block model, only what its renderer draws.
        if (!(special && state.getRenderShape() == RenderShape.ENTITYBLOCK_ANIMATED) && !HIDDEN.contains(state)) {
            try {
                block(own, NOWHERE, light);
            } catch (RuntimeException | LinkageError broken) {
                HIDDEN.add(state);
                WrightsMod.LOGGER.warn("{} cannot be drawn while it is carried", state, broken);
                return;
            }
            block(own, buffers, light);
        }
    }

    private void block(PoseStack pose, MultiBufferSource buffers, int light) {
        Minecraft.getInstance().getBlockRenderer().renderSingleBlock(state, copy(pose), buffers, light, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null);
    }

    /** False when the block entity has no renderer, or one that fails. */
    private static <T extends BlockEntity> boolean special(T entity, PoseStack pose, MultiBufferSource buffers, int light) {
        BlockEntityRenderer<T> renderer = Minecraft.getInstance().getBlockEntityRenderDispatcher().getRenderer(entity);
        if (renderer == null) {
            return false;
        }
        float partial = Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
        try {
            // First to nowhere: one that fails halfway through a corner would break everything drawn after it.
            renderer.render(entity, partial, copy(pose), NOWHERE, light, OverlayTexture.NO_OVERLAY);
        } catch (RuntimeException | LinkageError broken) {
            PLAIN.add(entity.getType());
            WrightsMod.LOGGER.warn("{} is drawn as a plain block while it is carried", entity.getBlockState(), broken);
            return false;
        }
        renderer.render(entity, partial, copy(pose), buffers, light, OverlayTexture.NO_OVERLAY);
        return true;
    }

    /** A renderer that forgets to put the pose back changes only its own. */
    private static PoseStack copy(PoseStack pose) {
        PoseStack copy = new PoseStack();
        copy.last().pose().set(pose.last().pose());
        copy.last().normal().set(pose.last().normal());
        return copy;
    }

    private enum Nothing implements VertexConsumer {
        INSTANCE;

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            return this;
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            return this;
        }
    }
}
