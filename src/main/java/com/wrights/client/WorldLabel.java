package com.wrights.client;

import java.util.List;

import org.jetbrains.annotations.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.phys.BlockHitResult;

/** Words over a block, turned to the player. */
final class WorldLabel {
    static final int WAITS = 0xFFFFA62B;
    private static final double REACH = 6.0;
    /** Longer lines are broken. */
    private static final int WIDEST = 170;
    private static final int LINE = 10;
    private static final int BACK = 0xC0040810;

    private WorldLabel() {
    }

    /** Whether the player looks at this block from near by. */
    static boolean lookedAt(BlockPos pos, float partialTick) {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.player != null && !minecraft.options.hideGui
                && pos.getCenter().distanceToSqr(minecraft.player.getEyePosition(partialTick)) <= (REACH + 1) * (REACH + 1)
                && minecraft.player.pick(REACH, partialTick, false) instanceof BlockHitResult hit && hit.getBlockPos().equals(pos);
    }

    /** Draws it with its last line {@code height} blocks up. The pose is the block's corner. */
    static void draw(@Nullable Component text, int color, float height, float scale, PoseStack pose, MultiBufferSource buffers) {
        if (text == null) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        pose.pushPose();
        pose.translate(0.5F, height, 0.5F);
        pose.mulPose(minecraft.getEntityRenderDispatcher().cameraOrientation());
        pose.scale(scale, -scale, scale);
        List<FormattedCharSequence> lines = minecraft.font.split(text, WIDEST);
        for (int i = 0; i < lines.size(); i++) {
            line(minecraft.font, lines.get(i), (i + 1 - lines.size()) * LINE, color, pose, buffers);
        }
        pose.popPose();
    }

    private static void line(Font font, FormattedCharSequence text, float y, int color, PoseStack pose, MultiBufferSource buffers) {
        float left = -font.width(text) / 2.0F;
        pose.pushPose();
        // First the dark strip with nearly clear letters, then the letters a little nearer the eye, or the strip hides them.
        font.drawInBatch(text, left, y, 0x08FFFFFF, false, pose.last().pose(), buffers, Font.DisplayMode.NORMAL, BACK, LightTexture.FULL_BRIGHT);
        pose.translate(0.0F, 0.0F, 0.5F);
        font.drawInBatch(text, left, y, color, false, pose.last().pose(), buffers, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
        pose.popPose();
    }
}
