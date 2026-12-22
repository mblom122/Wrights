package com.wrights.client;

import java.util.UUID;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;

import com.wrights.drone.Swarm;

/** A wrightport screen that shows {@link WrightManagePanel} on its art. */
interface ManageHost {
    int screenWidth();

    int screenHeight();

    Font font();

    Minecraft minecraft();

    Swarm swarm();

    boolean away(UUID id);

    void edit(int action, int index);

    void batch(int action, int value, int[] units);

    /** Where the panel's parts sit on this screen's art. */
    HangarSpec spec();

    /** Top-left of the panel art. */
    int areaX();

    int areaY();

    /** Help text for the screen's own parts (modules, energy, port tools) under the mouse, or null. */
    default Component helpAt(int mouseX, int mouseY) {
        return null;
    }

    /** True when swarm edits are allowed (controller held, or this UI does not require one). */
    boolean toolHeld();

    /** Like {@link #toolHeld()}, but may flash a “need controller” hint when false. */
    boolean requireTool();
}
