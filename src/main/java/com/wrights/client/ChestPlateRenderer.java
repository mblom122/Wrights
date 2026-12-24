package com.wrights.client;

import java.util.List;

import javax.annotation.Nullable;

import org.joml.Matrix4f;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

import com.wrights.logistics.ChestLabel;
import com.wrights.network.StoragePayloads;

/**
 * The plate on the front of every named chest near the player: a small dark plate with an edge in the colour of the
 * chest's role, a picture of what is in it and its name. Everyone sees it, with or without a controller. A plate
 * that glows is drawn at full brightness, so it reads in the dark.
 */
public final class ChestPlateRenderer {
    /** Plates further away than this are not drawn. */
    static final double RANGE = 24.0D;
    /** How far in front of the block's face the plate lies. */
    private static final double OUT = 0.505D;
    /** The middle of the plate above the bottom of the block. */
    private static final double UP = 0.34D;
    private static final float EDGE = 0.012F;
    private static final int BACK = 0xF00A0E14;

    private static List<StoragePayloads.PlateView> plates = List.of();

    private ChestPlateRenderer() {
    }

    /** The server's list of the named chests near this player. */
    public static void hear(List<StoragePayloads.PlateView> heard) {
        plates = List.copyOf(heard);
    }

    static List<StoragePayloads.PlateView> plates() {
        return plates;
    }

    /** True when the chest at {@code pos} shows its name on a plate the player can see from {@code camera}. */
    static boolean shows(BlockPos pos, Vec3 camera) {
        for (StoragePayloads.PlateView plate : plates) {
            if (plate.pos().equals(pos)) {
                return Vec3.atCenterOf(pos).distanceTo(camera) <= RANGE;
            }
        }
        return false;
    }

    /** The side a block shows as its front, or null when it has none and the plate turns to whoever looks. */
    @Nullable
    static Direction front(BlockState state) {
        if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            return state.getValue(BlockStateProperties.HORIZONTAL_FACING);
        }
        if (state.hasProperty(BlockStateProperties.FACING) && state.getValue(BlockStateProperties.FACING).getAxis().isHorizontal()) {
            return state.getValue(BlockStateProperties.FACING);
        }
        return null;
    }

    /** The side of a block nearest to someone standing at {@code camera}. */
    static Direction toward(Vec3 middle, Vec3 camera) {
        return Direction.getNearest(camera.x - middle.x, 0.0D, camera.z - middle.z);
    }

    static void draw(PoseStack pose, MultiBufferSource.BufferSource buffers, Vec3 camera, Minecraft minecraft) {
        if (minecraft.level == null || plates.isEmpty()) {
            return;
        }
        boolean any = false;
        for (StoragePayloads.PlateView plate : plates) {
            BlockPos pos = plate.pos();
            if (!minecraft.level.isLoaded(pos) || minecraft.level.getBlockState(pos).isAir()) {
                continue;
            }
            Vec3 middle = Vec3.atBottomCenterOf(pos);
            boolean pair = plate.other().isPresent();
            if (pair) {
                middle = middle.add(Vec3.atBottomCenterOf(plate.other().get())).scale(0.5D);
            }
            if (middle.distanceTo(camera) > RANGE) {
                continue;
            }
            Direction front = front(minecraft.level.getBlockState(pos));
            if (front == null) {
                front = toward(middle, camera);
            }
            if (pair && front.getAxis() == sideAxis(pos, plate.other().get())) {
                // That side is one of the short ends of the pair. The plate goes on the long side nearest whoever looks.
                Direction turned = front.getClockWise();
                boolean near = (camera.x - middle.x) * turned.getStepX() + (camera.z - middle.z) * turned.getStepZ() >= 0.0D;
                front = near ? turned : turned.getOpposite();
            }
            Vec3 at = middle.add(front.getStepX() * OUT, UP, front.getStepZ() * OUT);
            // Only from the front: from behind the plate is hidden by its own chest.
            if ((camera.x - at.x) * front.getStepX() + (camera.z - at.z) * front.getStepZ() <= 0.0D) {
                continue;
            }
            int light = plate.glow() ? LightTexture.FULL_BRIGHT : LevelRenderer.getLightColor(minecraft.level, pos.relative(front));
            pose.pushPose();
            pose.translate(at.x - camera.x, at.y - camera.y, at.z - camera.z);
            pose.mulPose(Axis.YP.rotationDegrees(-front.toYRot()));
            plate(pose, buffers, minecraft, plate, pair, light);
            pose.popPose();
            any = true;
        }
        if (any) {
            buffers.endBatch();
        }
    }

    private static Direction.Axis sideAxis(BlockPos pos, BlockPos other) {
        return pos.getX() != other.getX() ? Direction.Axis.X : Direction.Axis.Z;
    }

    private static void plate(PoseStack pose, MultiBufferSource buffers, Minecraft minecraft, StoragePayloads.PlateView plate, boolean pair, int light) {
        Font font = minecraft.font;
        ItemStack icon = plate.icon().map(id -> new ItemStack(BuiltInRegistries.ITEM.get(id))).orElse(ItemStack.EMPTY);
        PlateLayout layout = PlateLayout.of(font.width(plate.name()), !icon.isEmpty(), pair);
        float w = layout.width() / 2.0F;
        float h = layout.height() / 2.0F;
        int edge = StorageTool.color(plate.role());
        VertexConsumer quads = buffers.getBuffer(RenderType.textBackground());
        Matrix4f matrix = pose.last().pose();
        quad(quads, matrix, -w, -h, w, h, 0.0F, BACK, light);
        quad(quads, matrix, -w, h - EDGE, w, h, 0.001F, edge, light);
        quad(quads, matrix, -w, -h, w, -h + EDGE, 0.001F, edge, light);
        quad(quads, matrix, -w, -h, -w + EDGE, h, 0.001F, edge, light);
        quad(quads, matrix, w - EDGE, -h, w, h, 0.001F, edge, light);
        if (!icon.isEmpty()) {
            pose.pushPose();
            pose.translate(layout.iconX(), 0.0F, 0.004F);
            // Flat against the plate, like the picture of an item in a menu.
            pose.scale(layout.iconSize(), layout.iconSize(), 0.002F);
            minecraft.getItemRenderer().renderStatic(icon, ItemDisplayContext.GUI, light, OverlayTexture.NO_OVERLAY, pose, buffers, minecraft.level, 0);
            pose.popPose();
        }
        pose.pushPose();
        pose.translate(layout.textX(), layout.textTop(), 0.004F);
        pose.scale(layout.textScale(), -layout.textScale(), layout.textScale());
        font.drawInBatch(plate.name(), 0.0F, 0.0F, ChestLabel.textColor(plate.color(), StorageTool.color(plate.role()) & 0xFFFFFF), false, pose.last().pose(), buffers,
                Font.DisplayMode.POLYGON_OFFSET, 0, light);
        pose.popPose();
    }

    private static void quad(VertexConsumer quads, Matrix4f matrix, float x0, float y0, float x1, float y1, float z, int color, int light) {
        quads.addVertex(matrix, x0, y0, z).setColor(color).setLight(light);
        quads.addVertex(matrix, x1, y0, z).setColor(color).setLight(light);
        quads.addVertex(matrix, x1, y1, z).setColor(color).setLight(light);
        quads.addVertex(matrix, x0, y1, z).setColor(color).setLight(light);
    }
}
