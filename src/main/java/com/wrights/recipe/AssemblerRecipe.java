package com.wrights.recipe;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import org.jetbrains.annotations.Nullable;

import net.minecraft.ChatFormatting;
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
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;

import com.wrights.drone.WrightTier;
import com.wrights.item.PartMaterialItem;
import com.wrights.item.WrightPartItem;
import com.wrights.platform.MachineRecipe;
import com.wrights.platform.Recipes;
import com.wrights.platform.Stacks;

/**
 * A component that is made in an assembler, of up to {@link #MOST} different ingredients. The result can be any item: in an Advanced
 * Assembler a wright part goes to the parts stock, and everything else to the output slots.
 */
public final class AssemblerRecipe implements MachineRecipe {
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

    private final int tier;
    private final Maker maker;
    private final List<Supplier<ItemStack>> takes;
    private final Supplier<ItemStack> makes;

    private AssemblerRecipe(int tier, Maker maker, List<Supplier<ItemStack>> takes, Supplier<ItemStack> makes) {
        this.tier = tier;
        this.maker = maker;
        this.takes = List.copyOf(takes);
        this.makes = makes;
    }

    public static AssemblerRecipe of(int tier, Maker maker, List<ItemStack> takes, ItemStack makes) {
        return new AssemblerRecipe(tier, maker, takes.stream().<Supplier<ItemStack>>map(stack -> () -> stack).toList(), () -> makes);
    }

    /** The tier of wright it is for, which sets the energy and its place in the list. */
    public int tier() {
        return tier;
    }

    /** The simplest assembler that can make it. */
    public Maker maker() {
        return maker;
    }

    /** What it is made of. Not to be changed. */
    public List<ItemStack> takes() {
        return takes.stream().map(Supplier::get).toList();
    }

    @Override
    public ItemStack makes() {
        return makes.get();
    }

    public static final MapCodec<AssemblerRecipe> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.intRange(WrightTier.SCOUT, WrightTier.APEX).fieldOf("tier").forGetter(AssemblerRecipe::tier),
            Maker.CODEC.optionalFieldOf("assembler", Maker.ADVANCED).forGetter(AssemblerRecipe::maker),
            Stacks.IN_RECIPE.listOf(1, MOST).fieldOf("ingredients").forGetter(recipe -> recipe.takes),
            Stacks.IN_RECIPE.fieldOf("result").forGetter(recipe -> recipe.makes)).apply(instance, AssemblerRecipe::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, AssemblerRecipe> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, AssemblerRecipe::tier,
            Maker.STREAM_CODEC, AssemblerRecipe::maker,
            ItemStack.STREAM_CODEC.apply(ByteBufCodecs.collection(ArrayList::new)), recipe -> new ArrayList<>(recipe.takes()),
            ItemStack.STREAM_CODEC, AssemblerRecipe::makes, AssemblerRecipe::of);

    /** All of them, in the order the screen lists them. */
    public static List<AssemblerRecipe> all(@Nullable Level level) {
        return level == null ? List.of() : Recipes.of(level, ModRecipes.ASSEMBLER.get()).stream()
                .sorted(Comparator.comparingInt((RecipeHolder<AssemblerRecipe> each) -> each.value().tier()).thenComparing(Recipes::id))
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
        return all.stream().filter(each -> each.makes().is(item)).findFirst().orElse(null);
    }

    /** What an assembler keeps for them beside the parts of wrights: each item once. */
    public static List<Item> materials(@Nullable Level level) {
        return all(level).stream().flatMap(each -> each.takes().stream()).map(ItemStack::getItem).filter(item -> !(item instanceof WrightPartItem)).distinct().toList();
    }

    /** Whether a crafting grid makes it too. Our crafting recipes are named after what they make. */
    public static boolean craftable(Level level, Item item) {
        return Recipes.named(level, BuiltInRegistries.ITEM.getKey(item))
                .filter(found -> found.value() instanceof CraftingRecipe recipe && Recipes.result(recipe, level).is(item)).isPresent();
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
        return makes().getItem() instanceof PartMaterialItem;
    }

    public Map<Item, Integer> needs() {
        Map<Item, Integer> out = new LinkedHashMap<>();
        takes().forEach(each -> out.merge(each.getItem(), each.getCount(), Integer::sum));
        return out;
    }

    @Override
    public RecipeSerializer<AssemblerRecipe> getSerializer() {
        return ModRecipes.ASSEMBLER_SERIALIZER.get();
    }

    @Override
    public RecipeType<AssemblerRecipe> getType() {
        return ModRecipes.ASSEMBLER.get();
    }
}
