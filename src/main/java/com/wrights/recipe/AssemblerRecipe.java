package com.wrights.recipe;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import org.jetbrains.annotations.Nullable;

import net.minecraft.ChatFormatting;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;

import com.wrights.drone.WrightTier;
import com.wrights.item.WrightPartItem;

/**
 * A component that only an Advanced Assembler makes. The result can be any item: a wright part goes to the parts stock, everything else
 * to the output slots. Its screen has room for {@link #SHOWN} of them, with up to {@link #MOST} ingredients each.
 *
 * @param tier the tier of wright it is for, which sets the energy and its place in the list
 */
public record AssemblerRecipe(int tier, List<ItemStack> takes, ItemStack makes) implements Recipe<RecipeInput> {
    public static final int SHOWN = 5;
    public static final int MOST = 8;

    public static final MapCodec<AssemblerRecipe> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.intRange(WrightTier.SCOUT, WrightTier.APEX).fieldOf("tier").forGetter(AssemblerRecipe::tier),
            ItemStack.STRICT_CODEC.listOf(1, MOST).fieldOf("ingredients").forGetter(AssemblerRecipe::takes),
            ItemStack.STRICT_CODEC.fieldOf("result").forGetter(AssemblerRecipe::makes)).apply(instance, AssemblerRecipe::new));

    /** All of them, in the order the screen lists them. */
    public static List<AssemblerRecipe> all(@Nullable Level level) {
        return level == null ? List.of() : level.getRecipeManager().getAllRecipesFor(ModRecipes.ASSEMBLER.get()).stream()
                .sorted(Comparator.comparingInt((RecipeHolder<AssemblerRecipe> each) -> each.value().tier()).thenComparing(RecipeHolder::id))
                .map(RecipeHolder::value).toList();
    }

    /** The one that makes that item, or null. */
    @Nullable
    public static AssemblerRecipe making(List<AssemblerRecipe> all, Item item) {
        return all.stream().filter(each -> each.makes.is(item)).findFirst().orElse(null);
    }

    /** What an assembler keeps for them beside the parts of wrights: each item once. */
    public static List<Item> materials(@Nullable Level level) {
        return all(level).stream().flatMap(each -> each.takes.stream()).map(ItemStack::getItem).filter(item -> !(item instanceof WrightPartItem)).distinct().toList();
    }

    /** Says on an item that nothing else makes it. */
    public static void hint(Item item, @Nullable Level level, List<Component> tooltip) {
        if (making(all(level), item) != null) {
            tooltip.add(Component.translatable("item.wrights.made_in_advanced").withStyle(ChatFormatting.GOLD));
        }
    }

    public Map<Item, Integer> needs() {
        Map<Item, Integer> out = new LinkedHashMap<>();
        takes.forEach(each -> out.merge(each.getItem(), each.getCount(), Integer::sum));
        return out;
    }

    // Nothing but the assembler looks for these, and it never asks with a grid.

    @Override
    public boolean matches(RecipeInput input, Level level) {
        return false;
    }

    @Override
    public ItemStack assemble(RecipeInput input, HolderLookup.Provider registries) {
        return makes.copy();
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return false;
    }

    @Override
    public ItemStack getResultItem(HolderLookup.Provider registries) {
        return makes;
    }

    /** Keeps it out of the recipe book. */
    @Override
    public boolean isSpecial() {
        return true;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return ModRecipes.ASSEMBLER_SERIALIZER.get();
    }

    @Override
    public RecipeType<?> getType() {
        return ModRecipes.ASSEMBLER.get();
    }

    public static final class Serializer implements RecipeSerializer<AssemblerRecipe> {
        private static final StreamCodec<RegistryFriendlyByteBuf, AssemblerRecipe> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, AssemblerRecipe::tier,
                ItemStack.STREAM_CODEC.apply(ByteBufCodecs.collection(ArrayList::new)), recipe -> new ArrayList<>(recipe.takes()),
                ItemStack.STREAM_CODEC, AssemblerRecipe::makes, AssemblerRecipe::new);

        @Override
        public MapCodec<AssemblerRecipe> codec() {
            return CODEC;
        }

        @Override
        public StreamCodec<RegistryFriendlyByteBuf, AssemblerRecipe> streamCodec() {
            return STREAM_CODEC;
        }
    }
}
