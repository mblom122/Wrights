package com.wrights.platform;

import com.mojang.serialization.MapCodec;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
//? if >=26.1 {
/*import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.crafting.RecipeMap;
import net.minecraft.world.item.crafting.display.SlotDisplayContext;
*///?}

import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/** Looks up recipes, on the server and on a client. Newer game versions send a client only the kinds that a mod asks for. */
public final class Recipes {
    private Recipes() {}

    //? if >=26.1 {
    /*// What the server has sent this client.
    private static volatile RecipeMap received = RecipeMap.EMPTY;

    public static void received(RecipeMap recipes) { received = recipes; }

    private static RecipeMap map(Level level) { return level instanceof ServerLevel server ? server.recipeAccess().recipeMap() : received; }

    public static <I extends RecipeInput, T extends Recipe<I>> List<RecipeHolder<T>> of(Level level, RecipeType<T> type) { return List.copyOf(map(level).byType(type)); }
    public static Collection<RecipeHolder<?>> all(Level level) { return map(level).values(); }

    public static <I extends RecipeInput, T extends Recipe<I>> Optional<RecipeHolder<T>> find(Level level, RecipeType<T> type, I input) {
        return map(level).getRecipesFor(type, input, level).findFirst();
    }

    public static Optional<RecipeHolder<?>> named(Level level, ResourceLocation id) { return Optional.ofNullable(map(level).byKey(ResourceKey.create(Registries.RECIPE, id))); }
    public static ResourceLocation id(RecipeHolder<?> recipe) { return recipe.id().identifier(); }
    public static <T extends Recipe<?>> RecipeHolder<T> holder(ResourceLocation id, T recipe) { return new RecipeHolder<>(ResourceKey.create(Registries.RECIPE, id), recipe); }

    public static ItemStack result(Recipe<?> recipe, Level level) {
        var shown = recipe.display();
        return shown.isEmpty() ? ItemStack.EMPTY : shown.getFirst().result().resolveForFirstStack(SlotDisplayContext.fromLevel(level));
    }

    public static <I extends RecipeInput> ItemStack make(Recipe<I> recipe, I input, Level level) { return recipe.assemble(input); }
    public static List<Ingredient> ingredients(Recipe<?> recipe) { return recipe.placementInfo().ingredients(); }
    public static List<ItemStack> choices(Ingredient ingredient) { return ingredient.items().map(ItemStack::new).toList(); }

    public static <T extends Recipe<?>> RecipeSerializer<T> serializer(MapCodec<T> codec, StreamCodec<RegistryFriendlyByteBuf, T> streamCodec) {
        return new RecipeSerializer<>(codec, streamCodec);
    }
    *///?} else {
    /** All recipes of one kind, always in the same order. */
    public static <I extends RecipeInput, T extends Recipe<I>> List<RecipeHolder<T>> of(Level level, RecipeType<T> type) { return level.getRecipeManager().getAllRecipesFor(type); }
    public static Collection<RecipeHolder<?>> all(Level level) { return level.getRecipeManager().getRecipes(); }

    /** The recipe that makes something of this. */
    public static <I extends RecipeInput, T extends Recipe<I>> Optional<RecipeHolder<T>> find(Level level, RecipeType<T> type, I input) {
        return level.getRecipeManager().getRecipeFor(type, input, level);
    }

    public static Optional<RecipeHolder<?>> named(Level level, ResourceLocation id) { return level.getRecipeManager().byKey(id); }
    public static ResourceLocation id(RecipeHolder<?> recipe) { return recipe.id(); }
    public static <T extends Recipe<?>> RecipeHolder<T> holder(ResourceLocation id, T recipe) { return new RecipeHolder<>(id, recipe); }

    /** What it makes, as it is shown. Empty when that depends on what goes in. */
    public static ItemStack result(Recipe<?> recipe, Level level) { return recipe.getResultItem(level.registryAccess()); }
    public static <I extends RecipeInput> ItemStack make(Recipe<I> recipe, I input, Level level) { return recipe.assemble(input, level.registryAccess()); }
    public static List<Ingredient> ingredients(Recipe<?> recipe) { return recipe.getIngredients(); }
    public static List<ItemStack> choices(Ingredient ingredient) { return Arrays.asList(ingredient.getItems()); }

    public static <T extends Recipe<?>> RecipeSerializer<T> serializer(MapCodec<T> codec, StreamCodec<RegistryFriendlyByteBuf, T> streamCodec) {
        return new RecipeSerializer<>() {
            @Override
            public MapCodec<T> codec() {
                return codec;
            }

            @Override
            public StreamCodec<RegistryFriendlyByteBuf, T> streamCodec() {
                return streamCodec;
            }
        };
    }
    //?}
}
