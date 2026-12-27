package com.wrights.compat.jei;

import java.util.ArrayList;
import java.util.List;

import com.wrights.client.GhostSpot;
import com.wrights.client.MenuFrame;

import mezz.jei.api.gui.handlers.IGhostIngredientHandler;
import mezz.jei.api.ingredients.ITypedIngredient;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.world.item.ItemStack;

/** An item dragged from JEI onto a page of the menu that names items, such as the settings of a tagged block. */
public final class MenuGhostHandler implements IGhostIngredientHandler<MenuFrame> {
    @Override
    public <I> List<Target<I>> getTargetsTyped(MenuFrame screen, ITypedIngredient<I> ingredient, boolean doStart) {
        ItemStack stack = ingredient.getItemStack().orElse(ItemStack.EMPTY);
        if (stack.isEmpty()) {
            return List.of();
        }
        List<Target<I>> targets = new ArrayList<>();
        for (GhostSpot spot : screen.ghostSpots()) {
            targets.add(new Target<I>() {
                @Override
                public Rect2i getArea() {
                    return spot.area();
                }

                @Override
                public void accept(I dropped) {
                    spot.put().accept(stack);
                }
            });
        }
        return targets;
    }

    @Override
    public void onComplete() {
    }
}
