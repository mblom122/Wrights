package com.wrights.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

import com.wrights.platform.client.Draw;

/** The player with their own skin and armour, looking at the mouse as in the inventory. */
final class PlayerPicture {
    private PlayerPicture() {
    }

    /** @param floor where the feet stand, @param size how high one block is */
    static void draw(HoloDraw draw, float x, float floor, float size, double mouseX, double mouseY) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null) {
            Draw.person(draw.graphics, player, x, floor, size, (float) Math.atan((x - mouseX) / 40), (float) Math.atan((floor - size * 1.6F - mouseY) / 40));
        }
    }
}
