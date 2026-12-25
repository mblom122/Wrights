package com.wrights.client;

import java.util.function.Function;

import org.jetbrains.annotations.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.BlockHitResult;

import com.wrights.block.LabDisplay;
import com.wrights.block.ResearchLabBlockEntity;
import com.wrights.research.Ages;
import com.wrights.research.Research;
import com.wrights.research.ResearchNode;

/** The words over a lab the player looks at: what it works on and how far it is, or what it waits for. */
final class LabLabel {
    private static final double REACH = 6.0;
    private static final float SCALE = 0.011F;
    private static final int BACK = 0xC0040810;
    private static final int WAITS = 0xFFFFA62B;

    private LabLabel() {
    }

    /** Null for a lab that rests. */
    @Nullable
    static Component text(LabDisplay display, int labAge, Function<ResearchNode, Component> name) {
        if (display.project() != null) {
            return Component.translatable("screen.wrights.lab_world_working", name.apply(display.project()), display.tenths() * 10);
        }
        ResearchNode waiting = display.waiting();
        if (waiting == null) {
            return null;
        }
        if (display.dark()) {
            return LabPowerText.needs(waiting);
        }
        if (waiting.age() > labAge) {
            return Component.translatable("screen.wrights.lab_needs_lab", name.apply(ResearchNode.RESEARCH_LAB));
        }
        if (!waiting.takes(display.sampleAge())) {
            return Component.translatable("screen.wrights.lab_world_samples", name.apply(waiting));
        }
        return Component.translatable("screen.wrights.lab_waits_age", Component.translatable(Ages.nameKey(waiting.age())));
    }

    /** A line under it: how to get what is missing. Null when there is nothing to add. */
    @Nullable
    static Component more(LabDisplay display) {
        return display.dark() ? Component.translatable("screen.wrights.lab_power_how") : null;
    }

    /** Draws it {@code height} blocks up, when the player looks at this lab. The pose is the block's corner. */
    static void draw(ResearchLabBlockEntity lab, float height, float partialTick, PoseStack pose, MultiBufferSource buffers) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.options.hideGui
                || lab.getBlockPos().getCenter().distanceToSqr(minecraft.player.getEyePosition(partialTick)) > (REACH + 1) * (REACH + 1)) {
            return;
        }
        Component text = text(lab.shown(), lab.highestAge(), Research::name);
        if (text == null || !(minecraft.player.pick(REACH, partialTick, false) instanceof BlockHitResult hit) || !hit.getBlockPos().equals(lab.getBlockPos())) {
            return;
        }
        pose.pushPose();
        pose.translate(0.5F, height, 0.5F);
        pose.mulPose(minecraft.getEntityRenderDispatcher().cameraOrientation());
        pose.scale(SCALE, -SCALE, SCALE);
        Component more = more(lab.shown());
        if (more != null) {
            line(minecraft.font, text, -11.0F, WAITS, pose, buffers);
            text = more;
        }
        line(minecraft.font, text, 0.0F, lab.shown().project() == null ? WAITS : HoloStyle.LIGHT_CYAN, pose, buffers);
        pose.popPose();
    }

    private static void line(Font font, Component text, float y, int color, PoseStack pose, MultiBufferSource buffers) {
        float left = -font.width(text) / 2.0F;
        // First the dark strip with nearly clear letters, then the letters a little nearer the eye, or the strip hides them.
        pose.pushPose();
        font.drawInBatch(text, left, y, 0x08FFFFFF, false, pose.last().pose(), buffers, Font.DisplayMode.NORMAL, BACK, LightTexture.FULL_BRIGHT);
        pose.translate(0.0F, 0.0F, 0.5F);
        font.drawInBatch(text, left, y, color, false,
                pose.last().pose(), buffers, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
        pose.popPose();
    }
}
