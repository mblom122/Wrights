package com.wrights.recipe;

import java.util.List;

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
import com.wrights.item.ControllerModules;
import com.wrights.item.CreativeControllerItem;
import com.wrights.item.ModItems;

/**
 * A controller alone in a crafting grid takes its last fitted module out: the result is the
 * controller without that module, and the module stays in the grid (crafting remainder).
 */
public class ControllerModuleExtractRecipe implements CraftingRecipe {
    private final CraftingBookCategory category;

    public ControllerModuleExtractRecipe(CraftingBookCategory category) {
        this.category = category;
    }

    @Override
    public CraftingBookCategory category() {
        return category;
    }

    @Override
    public boolean matches(CraftingInput input, net.minecraft.world.level.Level level) {
        ItemStack controller = ItemStack.EMPTY;
        for (int i = 0; i < input.size(); i++) {
            ItemStack stack = input.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }
            if (!(stack.getItem() instanceof ControllerItem) || stack.getItem() instanceof CreativeControllerItem) {
                return false;
            }
            if (!controller.isEmpty()) {
                return false;
            }
            controller = stack;
        }
        return !controller.isEmpty() && !ControllerModules.of(controller).isEmpty();
    }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        for (int i = 0; i < input.size(); i++) {
            ItemStack stack = input.getItem(i);
            if (stack.getItem() instanceof ControllerItem && !(stack.getItem() instanceof CreativeControllerItem)) {
                ItemStack out = stack.copyWithCount(1);
                ControllerModules.takeLast(out);
                return out;
            }
        }
        return ItemStack.EMPTY;
    }

    @Override
    public NonNullList<ItemStack> getRemainingItems(CraftingInput input) {
        NonNullList<ItemStack> remaining = NonNullList.withSize(input.size(), ItemStack.EMPTY);
        for (int i = 0; i < input.size(); i++) {
            ItemStack stack = input.getItem(i);
            if (stack.getItem() instanceof ControllerItem && !(stack.getItem() instanceof CreativeControllerItem)) {
                List<ItemStack> modules = ControllerModules.of(stack);
                if (!modules.isEmpty()) {
                    remaining.set(i, modules.get(modules.size() - 1).copy());
                }
                break;
            }
        }
        return remaining;
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return width * height >= 1;
    }

    @Override
    public ItemStack getResultItem(HolderLookup.Provider registries) {
        return new ItemStack(ModItems.CONTROLLER.get());
    }

    @Override
    public NonNullList<Ingredient> getIngredients() {
        ItemStack demo = new ItemStack(ModItems.CONTROLLER.get());
        ControllerModules.fit(demo, new ItemStack(ModItems.SCANNING_MODULE.get()));
        NonNullList<Ingredient> list = NonNullList.create();
        list.add(Ingredient.of(demo.getItem()));
        return list;
    }

    @Override
    public boolean isSpecial() {
        return false;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return ModRecipes.CONTROLLER_MODULE_EXTRACT.get();
    }

    public static class Serializer implements RecipeSerializer<ControllerModuleExtractRecipe> {
        public static final MapCodec<ControllerModuleExtractRecipe> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                CraftingBookCategory.CODEC.fieldOf("category").orElse(CraftingBookCategory.MISC).forGetter(ControllerModuleExtractRecipe::category)
        ).apply(instance, ControllerModuleExtractRecipe::new));

        public static final StreamCodec<RegistryFriendlyByteBuf, ControllerModuleExtractRecipe> STREAM_CODEC = StreamCodec.composite(
                CraftingBookCategory.STREAM_CODEC, ControllerModuleExtractRecipe::category,
                ControllerModuleExtractRecipe::new);

        @Override
        public MapCodec<ControllerModuleExtractRecipe> codec() {
            return CODEC;
        }

        @Override
        public StreamCodec<RegistryFriendlyByteBuf, ControllerModuleExtractRecipe> streamCodec() {
            return STREAM_CODEC;
        }
    }
}
