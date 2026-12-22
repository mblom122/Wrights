package com.wrights.recipe;

import com.wrights.WrightsMod;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModRecipes {
    public static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS =
            DeferredRegister.create(Registries.RECIPE_SERIALIZER, WrightsMod.MOD_ID);

    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<PortUpgradeRecipe>> PORT_UPGRADE =
            SERIALIZERS.register("port_upgrade", PortUpgradeRecipe.Serializer::new);

    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<ControllerModuleFitRecipe>> CONTROLLER_MODULE_FIT =
            SERIALIZERS.register("controller_module_fit", ControllerModuleFitRecipe.Serializer::new);

    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<ControllerModuleExtractRecipe>> CONTROLLER_MODULE_EXTRACT =
            SERIALIZERS.register("controller_module_extract", ControllerModuleExtractRecipe.Serializer::new);

    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<WrightAssemblyRecipe>> WRIGHT_ASSEMBLY =
            SERIALIZERS.register("wright_assembly", WrightAssemblyRecipe.Serializer::new);

    private ModRecipes() {
    }
}
