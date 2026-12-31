package com.wrights.platform;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.level.Level;
//? if >=26.1 {
/*import net.minecraft.world.item.crafting.PlacementInfo;
import net.minecraft.world.item.crafting.RecipeBookCategories;
import net.minecraft.world.item.crafting.RecipeBookCategory;
*///?} else {
import net.minecraft.core.HolderLookup;
//?}

/** A recipe that only a machine of ours looks for. No crafting grid makes it, and the recipe book leaves it out. */
public interface MachineRecipe extends Recipe<RecipeInput> {
    /** What comes out. Not to be changed. */
    ItemStack makes();

    @Override
    default boolean matches(RecipeInput input, Level level) {
        return false;
    }

    @Override
    default boolean isSpecial() {
        return true;
    }

    //? if >=26.1 {
    /*@Override
    default ItemStack assemble(RecipeInput input) { return makes().copy(); }
    @Override
    default boolean showNotification() { return false; }
    @Override
    default String group() { return ""; }
    @Override
    default PlacementInfo placementInfo() { return PlacementInfo.NOT_PLACEABLE; }
    @Override
    default RecipeBookCategory recipeBookCategory() { return RecipeBookCategories.CRAFTING_MISC; }
    *///?} else {
    @Override
    default ItemStack assemble(RecipeInput input, HolderLookup.Provider registries) { return makes().copy(); }
    @Override
    default boolean canCraftInDimensions(int width, int height) { return false; }
    @Override
    default ItemStack getResultItem(HolderLookup.Provider registries) { return makes(); }
    //?}
}
