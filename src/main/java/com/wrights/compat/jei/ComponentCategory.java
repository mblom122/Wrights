package com.wrights.compat.jei;

import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.widgets.IRecipeExtrasBuilder;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import com.wrights.WrightsMod;
import com.wrights.block.AdvancedAssemblerBlockEntity;
import com.wrights.block.ModBlocks;
import com.wrights.recipe.AssemblerRecipe;

/** JEI's page for the components that only an Advanced Assembler makes. */
final class ComponentCategory implements IRecipeCategory<AssemblerRecipe> {
    static final RecipeType<AssemblerRecipe> TYPE = RecipeType.create(WrightsMod.MOD_ID, "component", AssemblerRecipe.class);
    private static final int STEP = 20;
    private static final int IN_ROW = 4;
    private static final int ARROW_X = 86;
    private static final int RESULT_X = 120;

    private final IDrawable icon;
    /** Of ingredients, in the longest recipe. */
    private final int rows;

    ComponentCategory(IGuiHelper gui) {
        rows = 1 + AssemblerRecipe.all(net.minecraft.client.Minecraft.getInstance().level).stream().mapToInt(each -> (each.takes().size() - 1) / IN_ROW).max().orElse(0);
        icon = gui.createDrawableItemStack(new ItemStack(ModBlocks.ADVANCED_ASSEMBLER_ITEM.get()));
    }

    @Override
    public RecipeType<AssemblerRecipe> getRecipeType() {
        return TYPE;
    }

    @Override
    public Component getTitle() {
        return Component.translatable("block.wrights.advanced_assembler");
    }

    @Override
    public IDrawable getIcon() {
        return icon;
    }

    @Override
    public int getWidth() {
        return 144;
    }

    @Override
    public int getHeight() {
        return 20 + rows * STEP;
    }

    @Override
    public ResourceLocation getRegistryName(AssemblerRecipe recipe) {
        return BuiltInRegistries.ITEM.getKey(recipe.makes().getItem()).withPrefix("component/");
    }

    private int middle() {
        return 5 + (rows - 1) * STEP / 2;
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, AssemblerRecipe recipe, IFocusGroup focuses) {
        for (int i = 0; i < recipe.takes().size(); i++) {
            builder.addInputSlot(1 + i % IN_ROW * STEP, 5 + i / IN_ROW * STEP).setStandardSlotBackground().addItemStack(recipe.takes().get(i));
        }
        builder.addOutputSlot(RESULT_X, middle()).setOutputSlotBackground().addItemStack(recipe.makes());
    }

    @Override
    public void createRecipeExtras(IRecipeExtrasBuilder builder, AssemblerRecipe recipe, IFocusGroup focuses) {
        builder.addAnimatedRecipeArrow(100).setPosition(ARROW_X, middle());
        builder.addText(Component.translatable("jei.wrights.component_energy", String.format(java.util.Locale.ROOT, "%,d", AdvancedAssemblerBlockEntity.energy(recipe))), getWidth(), 10)
                .setPosition(0, 10 + rows * STEP).setColor(0xFF404040);
    }
}
