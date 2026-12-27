package com.wrights.client;

import java.util.function.Consumer;

import net.minecraft.client.renderer.Rect2i;
import net.minecraft.world.item.ItemStack;

/** A place in the window where an item can be dropped to be named there. The item itself is not used up. */
public record GhostSpot(Rect2i area, Consumer<ItemStack> put) {
}
