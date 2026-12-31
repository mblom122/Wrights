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
import com.wrights.block.ModBlocks;
import com.wrights.recipe.AssemblerRecipe;

/** JEI's page for what one of the assemblers makes: wrights, parts and materials. Each assembler has its own, so that a page never names one that cannot do it. */
final class ComponentCategory implements IRecipeCategory<AssemblerRecipe> {
    // JEI orders a mod's tabs by these names: the Basic Assembler first.
    static final RecipeType<AssemblerRecipe> BASIC = RecipeType.create(WrightsMod.MOD_ID, "assembler_1_basic", AssemblerRecipe.class);
    static final RecipeType<AssemblerRecipe> ADVANCED = RecipeType.create(WrightsMod.MOD_ID, "assembler_2_advanced", AssemblerRecipe.class);
    private static final int STEP = 20;
    private static final int IN_ROW = 4;
    private static final int ARROW_X = 86;
    private static final int RESULT_X = 120;

    private final AssemblerRecipe.Maker maker;
    private final IDrawable icon;
    /** Of ingredients, in the longest recipe. */
    private final int rows;

    ComponentCategory(IGuiHelper gui, AssemblerRecipe.Maker maker) {
        this.maker = maker;
        rows = 1 + java.util.stream.Stream.concat(WrightBuilds.of(maker).stream(), maker.makes(net.minecraft.client.Minecraft.getInstance().level).stream())
                .mapToInt(each -> (each.takes().size() - 1) / IN_ROW).max().orElse(0);
        icon = gui.createDrawableItemStack(block(maker));
    }

    static ItemStack block(AssemblerRecipe.Maker maker) {
        return new ItemStack(maker == AssemblerRecipe.Maker.BASIC ? ModBlocks.BASIC_ASSEMBLER_ITEM.get() : ModBlocks.ADVANCED_ASSEMBLER_ITEM.get());
    }

    static RecipeType<AssemblerRecipe> type(AssemblerRecipe.Maker maker) {
        return maker == AssemblerRecipe.Maker.BASIC ? BASIC : ADVANCED;
    }

    @Override
    public RecipeType<AssemblerRecipe> getRecipeType() {
        return type(maker);
    }

    @Override
    public Component getTitle() {
        return block(maker).getHoverName();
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
        return 30 + rows * STEP;
    }

    @Override
    public ResourceLocation getRegistryName(AssemblerRecipe recipe) {
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(recipe.makes().getItem()).withPrefix(maker == AssemblerRecipe.Maker.BASIC ? "component_basic/" : "component/");
        // Every tier of wright is the same item.
        return WrightBuilds.is(recipe) ? id.withSuffix("_mk" + recipe.tier()) : id;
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
        Component power = maker == AssemblerRecipe.Maker.BASIC ? Component.translatable("jei.wrights.component_no_energy")
                : Component.translatable("jei.wrights.component_energy", String.format(java.util.Locale.ROOT, "%,d", WrightBuilds.energy(recipe)));
        builder.addText(power, getWidth(), 10)
                .setPosition(0, 10 + rows * STEP).setColor(0xFF404040);
        if (WrightBuilds.upgrades(recipe)) {
            builder.addText(Component.translatable(maker == AssemblerRecipe.Maker.BASIC ? "jei.wrights.old_parts_back" : "jei.wrights.old_parts_stock"), getWidth(), 10)
                    .setPosition(0, 20 + rows * STEP).setColor(0xFF404040);
        }
    }
}
