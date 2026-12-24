package com.wrights.compat.jei;

import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.widgets.IRecipeExtrasBuilder;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;
import com.wrights.block.CrystalGrowth;
import com.wrights.block.GrowerPrice;
import com.wrights.block.ModBlocks;
import com.wrights.item.ModItems;

/** JEI's page for the Resonance Crystal: three ingredients, the time it takes, and the crystal. */
final class CrystalCategory implements IRecipeCategory<CrystalCategory.Growing> {
    /** The one thing on the page. Time and power are read when it is opened, because the server may tell them after JEI has started. */
    record Growing() {
    }

    static final RecipeType<Growing> TYPE = RecipeType.create(WrightsMod.MOD_ID, "crystal", Growing.class);
    private static final int STEP = 20;
    private static final int ARROW_X = CrystalGrowth.INGREDIENTS.size() * STEP + 16;
    private static final int RESULT_X = ARROW_X + 34;

    private final IDrawable icon;

    CrystalCategory(IGuiHelper gui) {
        icon = gui.createDrawableItemStack(new ItemStack(ModBlocks.CRYSTAL_GROWER_ITEM.get()));
    }

    @Override
    public RecipeType<Growing> getRecipeType() {
        return TYPE;
    }

    @Override
    public Component getTitle() {
        return Component.translatable("jei.wrights.crystal");
    }

    @Override
    public IDrawable getIcon() {
        return icon;
    }

    @Override
    public int getWidth() {
        return 124;
    }

    @Override
    public int getHeight() {
        return 52;
    }

    @Override
    public ResourceLocation getRegistryName(Growing recipe) {
        return ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "resonance_crystal");
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, Growing recipe, IFocusGroup focuses) {
        for (int i = 0; i < CrystalGrowth.INGREDIENTS.size(); i++) {
            var part = CrystalGrowth.INGREDIENTS.get(i);
            builder.addInputSlot(1 + i * STEP, 5).setStandardSlotBackground().addItemStack(new ItemStack(part.item().get(), part.count()));
        }
        builder.addOutputSlot(RESULT_X, 5).setOutputSlotBackground().addItemStack(new ItemStack(ModItems.RESONANCE_CRYSTAL.get()));
    }

    @Override
    public void createRecipeExtras(IRecipeExtrasBuilder builder, Growing recipe, IFocusGroup focuses) {
        builder.addAnimatedRecipeArrow(200).setPosition(ARROW_X, 5);
        int seconds = WrightsConfig.crystalGrowTicks() / 20;
        Component time = seconds % 60 == 0 ? Component.translatable("jei.wrights.crystal_minutes", seconds / 60)
                : Component.translatable("jei.wrights.crystal_seconds", seconds);
        builder.addText(time, getWidth(), 10).setPosition(0, 30).setColor(0xFF404040);
        if (GrowerPrice.shown() > 0) {
            builder.addText(Component.translatable("jei.wrights.crystal_power", String.format(java.util.Locale.ROOT, "%,d", GrowerPrice.shownForOne())), getWidth(), 10)
                    .setPosition(0, 41).setColor(0xFF404040);
        }
    }
}
