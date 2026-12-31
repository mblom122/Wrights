package com.wrights.client;

import com.wrights.platform.client.Draw;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;

import org.joml.Quaternionf;
import org.joml.Vector3f;

/** The player with their own skin and armour, looking at the mouse as in the inventory. */
final class PlayerPicture {
    private PlayerPicture() {
    }

    /** @param floor where the feet stand, @param size how high one block is */
    static void draw(HoloDraw draw, float x, float floor, float size, double mouseX, double mouseY) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }
        float turn = (float) Math.atan((x - mouseX) / 40);
        float nod = (float) Math.atan((floor - size * 1.6F - mouseY) / 40);
        float body = player.yBodyRot;
        float yaw = player.getYRot();
        float pitch = player.getXRot();
        float headBefore = player.yHeadRotO;
        float head = player.yHeadRot;
        player.yBodyRot = 180F + turn * 20F;
        player.setYRot(180F + turn * 40F);
        player.setXRot(-nod * 20F);
        player.yHeadRot = player.getYRot();
        player.yHeadRotO = player.getYRot();
        Draw.flush(draw.graphics);
        Quaternionf tilt = new Quaternionf().rotateX(nod * 20F * (float) (Math.PI / 180));
        // The scale is about the block, whatever size the player has now.
        InventoryScreen.renderEntityInInventory(draw.graphics, x, floor, size / player.getScale(), new Vector3f(), new Quaternionf().rotateZ((float) Math.PI).mul(tilt), tilt, player);
        player.yBodyRot = body;
        player.setYRot(yaw);
        player.setXRot(pitch);
        player.yHeadRotO = headBefore;
        player.yHeadRot = head;
    }
}
