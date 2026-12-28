package com.wrights.compat.jei;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import com.wrights.client.GhostSpot;

import mezz.jei.api.gui.handlers.IGhostIngredientHandler;
import mezz.jei.api.ingredients.ITypedIngredient;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.world.item.ItemStack;

/** An item dragged from JEI onto a screen that names items, such as the settings of a tagged block or the Tidy page. */
public final class MenuGhostHandler<T extends Screen> implements IGhostIngredientHandler<T> {
    private final Function<T, List<GhostSpot>> spots;

    /** @param spots where an item can be dropped now */
    public MenuGhostHandler(Function<T, List<GhostSpot>> spots) {
        this.spots = spots;
    }

    @Override
    public <I> List<Target<I>> getTargetsTyped(T screen, ITypedIngredient<I> ingredient, boolean doStart) {
        ItemStack stack = ingredient.getItemStack().orElse(ItemStack.EMPTY);
        if (stack.isEmpty()) {
            return List.of();
        }
        List<Target<I>> targets = new ArrayList<>();
        for (GhostSpot spot : spots.apply(screen)) {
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
