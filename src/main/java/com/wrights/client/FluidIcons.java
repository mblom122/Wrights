package com.wrights.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import com.wrights.platform.client.Paint;
import com.wrights.platform.client.Draw;

/** The still-fluid picture JEI uses, instead of the bucket item. */
public final class FluidIcons {
    private FluidIcons() {
    }

    public static void draw(GuiGraphics graphics, BlockState state, int x, int y, int size) {
        if (state == null || size <= 0) {
            return;
        }
        FluidState fluid = state.getFluidState();
        if (fluid.isEmpty()) {
            return;
        }
        Paint.Fluid look = Paint.fluid(fluid);
        if (look == null) {
            return;
        }
        int tint = look.tint();
        float alpha = ((tint >>> 24) & 255) / 255.0F;
        if (alpha <= 0.0F) {
            alpha = 1.0F;
        }
        float red = ((tint >> 16) & 255) / 255.0F;
        float green = ((tint >> 8) & 255) / 255.0F;
        float blue = (tint & 255) / 255.0F;
        Draw.sprite(graphics, look.picture(), x, y, size, size, red, green, blue, alpha);
    }
}
