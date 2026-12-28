package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import net.minecraft.client.renderer.Rect2i;
import net.minecraft.world.item.ItemStack;

import com.wrights.client.QuickEditLayout.Area;

/** A place in the window where an item can be dropped to be named there. The item itself is not used up. */
public record GhostSpot(Rect2i area, Consumer<ItemStack> put) {
    /** Places on the canvas of that layout, where they are in the window. */
    static List<GhostSpot> of(JeiPreview screen, MenuLayout layout, Map<Area, Consumer<ItemStack>> places) {
        List<GhostSpot> spots = new ArrayList<>();
        places.forEach((at, put) -> spots.add(new GhostSpot(screen.jeiOnWindow((int) Math.round(layout.toScreenX(at.x())), (int) Math.round(layout.toScreenY(at.y())),
                Math.round(at.w() * layout.scale()), Math.round(at.h() * layout.scale())), put)));
        return spots;
    }
}
