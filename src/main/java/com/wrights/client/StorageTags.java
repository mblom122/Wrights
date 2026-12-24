package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

import com.wrights.network.StoragePayloads;

/**
 * The small tag over each of the player's tagged chests while the controller is held: the name the player gave
 * the chest when it has one, the role in its colour, and under it what the chest is for. A chest without a tag shows nothing.
 */
final class StorageTags {
    /** Tags further away than this are not drawn. */
    private static final double RANGE = 64.0D;
    private static final float SCALE = 0.02F;
    /** From here on a tag grows with the distance, so it can still be read. */
    private static final double NEAR = 8.0D;
    private static final float MOST = 3.0F;
    private static final int LINE = 10;
    private static final int BACK = 0xD0040810;

    private StorageTags() {
    }

    static void draw(PoseStack pose, MultiBufferSource.BufferSource buffers, Vec3 camera, Minecraft minecraft) {
        if (minecraft.level == null || StorageTool.tags().isEmpty() || !StorageTool.allowed()) {
            return;
        }
        boolean any = false;
        for (StoragePayloads.TagView tag : StorageTool.tags()) {
            BlockPos pos = tag.pos();
            Vec3 top = Vec3.atBottomCenterOf(pos).add(0.0D, 1.0D, 0.0D);
            if (tag.other().isPresent()) {
                top = top.add(Vec3.atBottomCenterOf(tag.other().get()).add(0.0D, 1.0D, 0.0D)).scale(0.5D);
            }
            double distance = top.distanceTo(camera);
            if (distance > RANGE || !minecraft.level.isLoaded(pos) || !StorageTool.holdsItems(minecraft.level, pos)) {
                continue;
            }
            float scale = SCALE * (float) Math.min(MOST, Math.max(1.0D, distance / NEAR));
            List<Line> lines = lines(tag, StorageTool.summary(tag), ChestPlateRenderer.shows(pos, camera));
            pose.pushPose();
            pose.translate(top.x - camera.x, top.y - camera.y + 0.3D + LINE * scale * lines.size(), top.z - camera.z);
            pose.mulPose(minecraft.getEntityRenderDispatcher().cameraOrientation());
            pose.scale(scale, -scale, scale);
            for (int i = 0; i < lines.size(); i++) {
                line(minecraft.font, lines.get(i).text(), i * LINE, lines.get(i).color(), pose, buffers);
            }
            pose.popPose();
            any = true;
        }
        if (any) {
            buffers.endBatch();
        }
    }

    record Line(Component text, int color) {
    }

    /**
     * The lines of one tag from the top: the chest's own name when it has one, its role, and what it is for when that says something.
     *
     * @param plated the name already shows on the plate on the chest's front, and is not said twice
     */
    static List<Line> lines(StoragePayloads.TagView tag, @Nullable Component summary, boolean plated) {
        List<Line> lines = new ArrayList<>();
        if (!tag.name().isBlank() && !plated) {
            lines.add(new Line(Component.literal(tag.name()), HoloStyle.TEXT));
        }
        lines.add(new Line(Component.literal(StorageTool.mark(tag.role()) + " ").append(Component.translatable(StorageTool.nameKey(tag.role()))), StorageTool.color(tag.role())));
        if (summary != null) {
            lines.add(new Line(summary, HoloStyle.LIGHT_CYAN));
        }
        return lines;
    }

    private static void line(Font font, Component text, float y, int color, PoseStack pose, MultiBufferSource buffers) {
        float left = -font.width(text) / 2.0F;
        pose.pushPose();
        // First the dark strip with nearly clear letters, then the letters a little nearer the eye, or the strip hides them.
        font.drawInBatch(text, left, y, 0x08FFFFFF, false, pose.last().pose(), buffers, Font.DisplayMode.NORMAL, BACK, LightTexture.FULL_BRIGHT);
        pose.translate(0.0F, 0.0F, 0.5F);
        font.drawInBatch(text, left, y, color, false, pose.last().pose(), buffers, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
        pose.popPose();
    }
}
