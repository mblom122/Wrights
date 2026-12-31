package com.wrights.client;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import net.minecraft.Util;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.world.item.ItemStack;

import com.wrights.drone.Loadout;
import com.wrights.drone.Swarm;
import com.wrights.item.WrightItem;
import com.wrights.platform.client.Draw;

/** A wright with the parts it really has, as the two port screens show it. */
final class WrightPicture {
    /** Higher than the nearest rotor of the biggest picture. */
    static final float OVER = 190F;
    private static final float ROTOR_SPIN = 900F;

    private WrightPicture() {
    }

    static ItemStack item(Loadout parts) {
        return WrightItem.stack(new Swarm.Unit(net.minecraft.Util.NIL_UUID, parts, ""));
    }

    /** It hovers with its rotors turning. {@code size} is how wide one block is. */
    static void live(HoloDraw draw, Loadout parts, float x, float y, float size) {
        draw(draw, parts, x, y, size, 0);
    }

    /** Only the light of it, for one that is not here. */
    static void ghost(HoloDraw draw, Loadout parts, float x, float y, float size, int argb) {
        draw(draw, parts, x, y, size, argb);
    }

    private static void draw(HoloDraw draw, Loadout parts, float x, float y, float size, int hologram) {
        var graphics = draw.graphics;
        Draw.flush(graphics);
        double seconds = Util.getMillis() / 1000.0;
        PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate(x, y + Math.sin(seconds * 2) * 1.5, 80F);
        // Half as deep as it is wide, so it stays below what lies on top.
        pose.scale(size, -size, size * 0.5F);
        pose.mulPose(Axis.XP.rotationDegrees(26F));
        pose.mulPose(Axis.YP.rotationDegrees(-32F + (float) Math.sin(seconds * 0.5) * 8F));
        pose.translate(-0.5F, -0.35F, -0.5F);
        Lighting.setupFor3DItems();
        WrightModel.State state = WrightModel.State.idle((float) (seconds * ROTOR_SPIN % 360));
        if (hologram == 0) {
            WrightModel.render(pose, graphics.bufferSource(), parts, state, LightTexture.FULL_BRIGHT);
        } else {
            WrightModel.renderHologram(pose, graphics.bufferSource(), parts, state, hologram);
        }
        Draw.flush(graphics);
        pose.popPose();
    }
}
