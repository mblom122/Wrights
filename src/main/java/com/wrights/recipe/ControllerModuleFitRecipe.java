package com.wrights.recipe;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeSerializer;

import com.wrights.item.ControllerItem;
import com.wrights.item.ControllerModuleItem;
import com.wrights.item.ControllerModules;
import com.wrights.item.CreativeControllerItem;
import com.wrights.item.ModItems;

/**
 * Controller plus a module in a crafting grid fits the module, the same as right-clicking it
 * onto the controller in the inventory. JEI shows the shapeless craft.
 */
public class ControllerModuleFitRecipe implements CraftingRecipe {
    private final CraftingBookCategory category;

    public ControllerModuleFitRecipe(CraftingBookCategory category) {
        this.category = category;
    }

    @Override
    public CraftingBookCategory category() {
        return category;
    }

    @Override
    public boolean matches(CraftingInput input, net.minecraft.world.level.Level level) {
        ItemStack controller = ItemStack.EMPTY;
        ItemStack module = ItemStack.EMPTY;
        for (int i = 0; i < input.size(); i++) {
            ItemStack stack = input.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }
            if (stack.getItem() instanceof ControllerItem && !(stack.getItem() instanceof CreativeControllerItem)) {
                if (!controller.isEmpty()) {
                    return false;
                }
                controller = stack;
                continue;
            }
            if (stack.getItem() instanceof ControllerModuleItem) {
                if (!module.isEmpty()) {
                    return false;
                }
                module = stack;
                continue;
            }
            return false;
        }
        if (controller.isEmpty() || module.isEmpty()) {
            return false;
        }
        return ControllerModules.fit(controller.copy(), module) == ControllerModules.Fit.FITTED;
    }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        ItemStack controller = ItemStack.EMPTY;
        ItemStack module = ItemStack.EMPTY;
        for (int i = 0; i < input.size(); i++) {
            ItemStack stack = input.getItem(i);
            if (stack.getItem() instanceof ControllerItem && !(stack.getItem() instanceof CreativeControllerItem)) {
                controller = stack;
            } else if (stack.getItem() instanceof ControllerModuleItem) {
                module = stack;
            }
        }
        if (controller.isEmpty() || module.isEmpty()) {
            return ItemStack.EMPTY;
        }
        ItemStack out = controller.copyWithCount(1);
        if (ControllerModules.fit(out, module) != ControllerModules.Fit.FITTED) {
            return ItemStack.EMPTY;
        }
        return out;
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return width * height >= 2;
    }

    @Override
    public ItemStack getResultItem(HolderLookup.Provider registries) {
        ItemStack out = new ItemStack(ModItems.CONTROLLER.get());
        ControllerModules.fit(out, new ItemStack(ModItems.SCANNING_MODULE.get()));
        return out;
    }

    @Override
    public NonNullList<Ingredient> getIngredients() {
        NonNullList<Ingredient> list = NonNullList.create();
        list.add(Ingredient.of(ModItems.CONTROLLER.get()));
        list.add(Ingredient.of(ModItems.SCANNING_MODULE.get()));
        return list;
    }

    @Override
    public boolean isSpecial() {
        return false;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return ModRecipes.CONTROLLER_MODULE_FIT.get();
    }

    public static class Serializer implements RecipeSerializer<ControllerModuleFitRecipe> {
        public static final MapCodec<ControllerModuleFitRecipe> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                CraftingBookCategory.CODEC.fieldOf("category").orElse(CraftingBookCategory.MISC).forGetter(ControllerModuleFitRecipe::category)
        ).apply(instance, ControllerModuleFitRecipe::new));

        public static final StreamCodec<RegistryFriendlyByteBuf, ControllerModuleFitRecipe> STREAM_CODEC = StreamCodec.composite(
                CraftingBookCategory.STREAM_CODEC, ControllerModuleFitRecipe::category,
                ControllerModuleFitRecipe::new);

        @Override
        public MapCodec<ControllerModuleFitRecipe> codec() {
            return CODEC;
        }

        @Override
        public StreamCodec<RegistryFriendlyByteBuf, ControllerModuleFitRecipe> streamCodec() {
            return STREAM_CODEC;
        }
    }
}
