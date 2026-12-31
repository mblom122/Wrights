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
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.ByIdMap;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;

import com.wrights.drone.WrightTier;
import com.wrights.item.PartMaterialItem;
import com.wrights.item.WrightPartItem;
import com.wrights.platform.Levels;

/**
 * A component that is made in an assembler, of up to {@link #MOST} different ingredients. The result can be any item: in an Advanced
 * Assembler a wright part goes to the parts stock, and everything else to the output slots.
 *
 * @param tier the tier of wright it is for, which sets the energy and its place in the list
 * @param maker the simplest assembler that can make it
 */
public record AssemblerRecipe(int tier, Maker maker, List<ItemStack> takes, ItemStack makes) implements Recipe<RecipeInput> {
    public static final int MOST = 8;

    public enum Maker implements StringRepresentable {
        /** Either assembler. */
        BASIC,
        /** Only the Advanced Assembler. */
        ADVANCED;

        /** All that this assembler can make, in the order the screens list them. */
        public List<AssemblerRecipe> makes(@Nullable Level level) {
            return this == BASIC ? basic(level) : all(level);
        }

        private static final Codec<Maker> CODEC = StringRepresentable.fromEnum(Maker::values);
        private static final StreamCodec<io.netty.buffer.ByteBuf, Maker> STREAM_CODEC =
                ByteBufCodecs.idMapper(ByIdMap.continuous(Maker::ordinal, values(), ByIdMap.OutOfBoundsStrategy.CLAMP), Maker::ordinal);

        @Override
        public String getSerializedName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    public AssemblerRecipe(int tier, List<ItemStack> takes, ItemStack makes) {
        this(tier, Maker.ADVANCED, takes, makes);
    }

    public static final MapCodec<AssemblerRecipe> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.intRange(WrightTier.SCOUT, WrightTier.APEX).fieldOf("tier").forGetter(AssemblerRecipe::tier),
            Maker.CODEC.optionalFieldOf("assembler", Maker.ADVANCED).forGetter(AssemblerRecipe::maker),
            ItemStack.STRICT_CODEC.listOf(1, MOST).fieldOf("ingredients").forGetter(AssemblerRecipe::takes),
            ItemStack.STRICT_CODEC.fieldOf("result").forGetter(AssemblerRecipe::makes)).apply(instance, AssemblerRecipe::new));

    /** All of them, in the order the screen lists them. */
    public static List<AssemblerRecipe> all(@Nullable Level level) {
        return level == null ? List.of() : Levels.recipes(level).getAllRecipesFor(ModRecipes.ASSEMBLER.get()).stream()
                .sorted(Comparator.comparingInt((RecipeHolder<AssemblerRecipe> each) -> each.value().tier()).thenComparing(RecipeHolder::id))
                .map(RecipeHolder::value).toList();
    }

    /** Those a Basic Assembler can make, in the same order. */
    public static List<AssemblerRecipe> basic(@Nullable Level level) {
        return all(level).stream().filter(each -> each.maker == Maker.BASIC).toList();
    }

    /** Whether two lists have the same recipes in the same places. */
    public static boolean same(List<AssemblerRecipe> one, List<AssemblerRecipe> other) {
        boolean same = one.size() == other.size();
        for (int i = 0; same && i < one.size(); i++) {
            same = one.get(i) == other.get(i);
        }
        return same;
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

    /** Whether a crafting grid makes it too. Our crafting recipes are named after what they make. */
    public static boolean craftable(Level level, Item item) {
        return Levels.recipes(level).byKey(BuiltInRegistries.ITEM.getKey(item))
                .filter(found -> found.value() instanceof CraftingRecipe recipe && recipe.getResultItem(level.registryAccess()).is(item)).isPresent();
    }

    /** Says on an item which assembler makes it: the only place, one of two, or the one that gives more. */
    public static void hint(Item item, @Nullable Level level, List<Component> tooltip) {
        AssemblerRecipe recipe = making(all(level), item);
        if (recipe != null) {
            String how = !craftable(level, item) ? "made_in_" : item instanceof WrightPartItem ? "can_be_made_in_" : "more_in_";
            tooltip.add(Component.translatable("item.wrights." + how + recipe.maker.getSerializedName()).withStyle(ChatFormatting.GOLD));
        }
    }

    /** Whether it makes something that parts are made of. That is quicker than a part or a module. */
    public boolean material() {
        return makes.getItem() instanceof PartMaterialItem;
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
                Maker.STREAM_CODEC, AssemblerRecipe::maker,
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
