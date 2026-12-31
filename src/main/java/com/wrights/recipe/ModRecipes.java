package com.wrights.recipe;

import com.wrights.WrightsMod;
import com.wrights.platform.Recipes;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModRecipes {
    public static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS =
            DeferredRegister.create(Registries.RECIPE_SERIALIZER, WrightsMod.MOD_ID);

    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<ControllerModuleExtractRecipe>> CONTROLLER_MODULE_EXTRACT =
            SERIALIZERS.register("controller_module_extract", () -> Recipes.serializer(ControllerModuleExtractRecipe.CODEC, ControllerModuleExtractRecipe.STREAM_CODEC));

    public static final DeferredRegister<RecipeType<?>> TYPES = DeferredRegister.create(Registries.RECIPE_TYPE, WrightsMod.MOD_ID);

    /** What the assemblers make. */
    public static final DeferredHolder<RecipeType<?>, RecipeType<AssemblerRecipe>> ASSEMBLER =
            TYPES.register("advanced_assembler", id -> RecipeType.simple(id));

    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<AssemblerRecipe>> ASSEMBLER_SERIALIZER =
            SERIALIZERS.register("advanced_assembler", () -> Recipes.serializer(AssemblerRecipe.CODEC, AssemblerRecipe.STREAM_CODEC));

    private ModRecipes() {
    }
}
