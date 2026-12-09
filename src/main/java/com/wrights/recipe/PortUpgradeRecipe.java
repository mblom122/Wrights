package com.wrights.recipe;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.neoforged.neoforge.common.crafting.DataComponentIngredient;

import com.wrights.item.ModDataComponents;
import com.wrights.item.ModItems;
import com.wrights.item.PersonalWrightportItem;
import com.wrights.item.PortKitItem;
import com.wrights.item.PortTier;

/**
 * Personal Wrightport of one tier plus the matching upgrade kit → the next tier, keeping
 * wrights, charge and modules. Shown in JEI as a normal shapeless craft.
 */
public class PortUpgradeRecipe implements CraftingRecipe {
    private final CraftingBookCategory category;
    private final int fromTier;
    private final int toTier;

    public PortUpgradeRecipe(CraftingBookCategory category, int fromTier, int toTier) {
        this.category = category;
        this.fromTier = Math.max(PortTier.MK1, Math.min(PortTier.MK3, fromTier));
        this.toTier = Math.max(PortTier.MK1, Math.min(PortTier.MK3, toTier));
    }

    public int fromTier() {
        return fromTier;
    }

    public int toTier() {
        return toTier;
    }

    @Override
    public CraftingBookCategory category() {
        return category;
    }

    @Override
    public boolean matches(CraftingInput input, net.minecraft.world.level.Level level) {
        ItemStack port = ItemStack.EMPTY;
        ItemStack kit = ItemStack.EMPTY;
        for (int i = 0; i < input.size(); i++) {
            ItemStack stack = input.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }
            if (stack.getItem() instanceof PersonalWrightportItem && PortTier.of(stack) == fromTier) {
                if (!port.isEmpty()) {
                    return false;
                }
                port = stack;
                continue;
            }
            if (stack.getItem() instanceof PortKitItem portKit && portKit.tier() == toTier) {
                if (!kit.isEmpty()) {
                    return false;
                }
                kit = stack;
                continue;
            }
            return false;
        }
        return !port.isEmpty() && !kit.isEmpty() && toTier == fromTier + 1;
    }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        for (int i = 0; i < input.size(); i++) {
            ItemStack stack = input.getItem(i);
            if (stack.getItem() instanceof PersonalWrightportItem && PortTier.of(stack) == fromTier) {
                ItemStack out = stack.copyWithCount(1);
                PortTier.set(out, toTier);
                return out;
            }
        }
        return ItemStack.EMPTY;
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return width * height >= 2;
    }

    @Override
    public ItemStack getResultItem(HolderLookup.Provider registries) {
        return PortTier.stack(toTier);
    }

    @Override
    public NonNullList<Ingredient> getIngredients() {
        NonNullList<Ingredient> list = NonNullList.create();
        list.add(DataComponentIngredient.of(true, ModDataComponents.PORT_TIER.get(), fromTier, ModItems.PERSONAL_WRIGHTPORT.get()));
        list.add(Ingredient.of(toTier >= PortTier.MK3 ? ModItems.PORT_KIT_MK3.get() : ModItems.PORT_KIT_MK2.get()));
        return list;
    }

    @Override
    public boolean isSpecial() {
        return false;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return ModRecipes.PORT_UPGRADE.get();
    }

    public static class Serializer implements RecipeSerializer<PortUpgradeRecipe> {
        public static final MapCodec<PortUpgradeRecipe> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                CraftingBookCategory.CODEC.fieldOf("category").orElse(CraftingBookCategory.MISC).forGetter(PortUpgradeRecipe::category),
                Codec.INT.fieldOf("from_tier").forGetter(PortUpgradeRecipe::fromTier),
                Codec.INT.fieldOf("to_tier").forGetter(PortUpgradeRecipe::toTier)
        ).apply(instance, PortUpgradeRecipe::new));

        public static final StreamCodec<RegistryFriendlyByteBuf, PortUpgradeRecipe> STREAM_CODEC = StreamCodec.composite(
                CraftingBookCategory.STREAM_CODEC, PortUpgradeRecipe::category,
                ByteBufCodecs.VAR_INT, PortUpgradeRecipe::fromTier,
                ByteBufCodecs.VAR_INT, PortUpgradeRecipe::toTier,
                PortUpgradeRecipe::new);

        @Override
        public MapCodec<PortUpgradeRecipe> codec() {
            return CODEC;
        }

        @Override
        public StreamCodec<RegistryFriendlyByteBuf, PortUpgradeRecipe> streamCodec() {
            return STREAM_CODEC;
        }
    }
}
