package com.wrights.recipe;

import com.wrights.WrightsMod;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModRecipes {
    public static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS =
            DeferredRegister.create(Registries.RECIPE_SERIALIZER, WrightsMod.MOD_ID);

    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<ControllerModuleFitRecipe>> CONTROLLER_MODULE_FIT =
            SERIALIZERS.register("controller_module_fit", ControllerModuleFitRecipe.Serializer::new);

    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<ControllerModuleExtractRecipe>> CONTROLLER_MODULE_EXTRACT =
            SERIALIZERS.register("controller_module_extract", ControllerModuleExtractRecipe.Serializer::new);

    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<WrightAssemblyRecipe>> WRIGHT_ASSEMBLY =
            SERIALIZERS.register("wright_assembly", WrightAssemblyRecipe.Serializer::new);

    public static final DeferredRegister<RecipeType<?>> TYPES = DeferredRegister.create(Registries.RECIPE_TYPE, WrightsMod.MOD_ID);

    /** Components that only the Advanced Assembler makes. */
    public static final DeferredHolder<RecipeType<?>, RecipeType<AssemblerRecipe>> ASSEMBLER =
            TYPES.register("advanced_assembler", id -> RecipeType.simple(id));

    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<AssemblerRecipe>> ASSEMBLER_SERIALIZER =
            SERIALIZERS.register("advanced_assembler", AssemblerRecipe.Serializer::new);

    private ModRecipes() {
    }
}
