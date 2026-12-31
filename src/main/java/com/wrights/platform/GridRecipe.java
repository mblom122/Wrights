package com.wrights.platform;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
//? if >=26.1 {
/*import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.PlacementInfo;
import net.minecraft.world.item.crafting.display.RecipeDisplay;
import net.minecraft.world.item.crafting.display.ShapelessCraftingRecipeDisplay;
import net.minecraft.world.item.crafting.display.SlotDisplay;

import java.util.List;
*///?} else {
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
//?}

/** A recipe for a crafting grid that takes one item and makes another of it. */
public interface GridRecipe extends CraftingRecipe {
    ItemStack make(CraftingInput input);

    /** The item it takes, as it is shown. */
    Item takes();

    /** The item it makes, as it is shown. */
    Item makes();

    //? if >=26.1 {
    /*@Override
    default ItemStack assemble(CraftingInput input) { return make(input); }
    @Override
    default boolean showNotification() { return true; }
    @Override
    default String group() { return ""; }
    @Override
    default PlacementInfo placementInfo() { return PlacementInfo.create(Ingredient.of(takes())); }

    @Override
    default List<RecipeDisplay> display() {
        return List.of(new ShapelessCraftingRecipeDisplay(List.of(Ingredient.of(takes()).display()), new SlotDisplay.ItemSlotDisplay(makes()),
                new SlotDisplay.ItemSlotDisplay(Items.CRAFTING_TABLE)));
    }
    *///?} else {
    @Override
    default ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) { return make(input); }
    @Override
    default boolean canCraftInDimensions(int width, int height) { return width * height >= 1; }
    @Override
    default ItemStack getResultItem(HolderLookup.Provider registries) { return new ItemStack(makes()); }
    @Override
    default NonNullList<Ingredient> getIngredients() { return NonNullList.of(Ingredient.EMPTY, Ingredient.of(takes())); }
    //?}
}
