package com.wrights.recipe;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.HolderLookup;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapedRecipePattern;
import net.minecraft.world.level.Level;

import org.jetbrains.annotations.Nullable;

import com.wrights.drone.Loadout;
import com.wrights.drone.PartSlot;
import com.wrights.drone.WrightTier;
import com.wrights.item.WrightItem;
import com.wrights.item.WrightPartItem;

/**
 * Builds a wright from a chassis and its parts in a shaped pattern (chassis in the middle, a rotor in each corner,
 * the Power Core above and the Fabricator Head below). The wright comes out with the tiers that went in. All four
 * rotors must be the same tier, and no part may be of a higher tier than the chassis. Only a Scout is built this way: the
 * tiers above it are upgrades of a finished wright.
 */
public class WrightAssemblyRecipe extends ShapedRecipe {
    private final ShapedRecipePattern layout;
    private final ItemStack output;

    public WrightAssemblyRecipe(String group, CraftingBookCategory category, ShapedRecipePattern layout, ItemStack output) {
        super(group, category, layout, output);
        this.layout = layout;
        this.output = output;
    }

    @Override
    public boolean matches(CraftingInput input, Level level) {
        return super.matches(input, level) && wright(input) != null;
    }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        Loadout parts = wright(input);
        return parts == null ? ItemStack.EMPTY : WrightItem.stack(parts, "", 1);
    }

    /** The Scout the grid makes, or null. */
    @Nullable
    private static Loadout wright(CraftingInput input) {
        Loadout parts = loadout(input);
        return parts == null || parts.chassis() > WrightTier.SCOUT ? null : parts;
    }

    /** The wright the parts in the grid fit together to, of any tier, or null when the rotors differ or a part outranks the chassis. */
    @Nullable
    public static Loadout loadout(CraftingInput input) {
        int[] tiers = new int[PartSlot.values().length];
        int rotors = 0;
        for (int i = 0; i < input.size(); i++) {
            ItemStack stack = input.getItem(i);
            if (!(stack.getItem() instanceof WrightPartItem part)) {
                continue;
            }
            int at = part.slot().ordinal();
            if (part.slot() == PartSlot.ROTOR) {
                if (rotors++ > 0 && tiers[at] != part.tier()) {
                    return null;
                }
            } else if (tiers[at] != 0) {
                return null;
            }
            tiers[at] = part.tier();
        }
        if (rotors != Loadout.ROTORS) {
            return null;
        }
        for (int tier : tiers) {
            if (tier == 0) {
                return null;
            }
        }
        int chassis = tiers[PartSlot.CHASSIS.ordinal()];
        Loadout parts = new Loadout(tiers[PartSlot.ROTOR.ordinal()], tiers[PartSlot.FABRICATOR.ordinal()],
                tiers[PartSlot.CORE.ordinal()], chassis);
        return parts.chassis() == chassis ? parts : null;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return ModRecipes.WRIGHT_ASSEMBLY.get();
    }

    public static class Serializer implements RecipeSerializer<WrightAssemblyRecipe> {
        public static final MapCodec<WrightAssemblyRecipe> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                Codec.STRING.optionalFieldOf("group", "").forGetter(ShapedRecipe::getGroup),
                CraftingBookCategory.CODEC.fieldOf("category").orElse(CraftingBookCategory.MISC).forGetter(ShapedRecipe::category),
                ShapedRecipePattern.MAP_CODEC.forGetter(recipe -> recipe.layout),
                ItemStack.STRICT_CODEC.fieldOf("result").forGetter(recipe -> recipe.output)
        ).apply(instance, WrightAssemblyRecipe::new));

        public static final StreamCodec<RegistryFriendlyByteBuf, WrightAssemblyRecipe> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, ShapedRecipe::getGroup,
                CraftingBookCategory.STREAM_CODEC, ShapedRecipe::category,
                ShapedRecipePattern.STREAM_CODEC, recipe -> recipe.layout,
                ItemStack.STREAM_CODEC, recipe -> recipe.output,
                WrightAssemblyRecipe::new);

        @Override
        public MapCodec<WrightAssemblyRecipe> codec() {
            return CODEC;
        }

        @Override
        public StreamCodec<RegistryFriendlyByteBuf, WrightAssemblyRecipe> streamCodec() {
            return STREAM_CODEC;
        }
    }
}
