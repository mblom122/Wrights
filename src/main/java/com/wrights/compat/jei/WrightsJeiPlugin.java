package com.wrights.compat.jei;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.client.AdvancedAssemblerScreen;
import com.wrights.client.BlockPickerScreen;
import com.wrights.client.BlueprintEditScreen;
import com.wrights.client.BlueprintMapScreen;
import com.wrights.client.CrystalGrowerScreen;
import com.wrights.client.PersonalHangarScreen;
import com.wrights.client.PlacementScreen;
import com.wrights.client.WrightportScreen;
import com.wrights.client.MenuFrame;
import com.wrights.item.ModItems;

import com.wrights.drone.Loadout;
import com.wrights.drone.WrightTier;
import com.wrights.item.WrightItem;
import com.wrights.recipe.AssemblerRecipe;

import mezz.jei.api.IModPlugin;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.gui.handlers.IGuiClickableArea;
import mezz.jei.api.gui.handlers.IGuiContainerHandler;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.ingredients.subtypes.ISubtypeInterpreter;
import mezz.jei.api.ingredients.subtypes.UidContext;
import mezz.jei.api.registration.IExtraIngredientRegistration;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import mezz.jei.api.registration.ISubtypeRegistration;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

@JeiPlugin
public class WrightsJeiPlugin implements IModPlugin {
    private static final ResourceLocation UID = ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "jei");

    @Override
    public ResourceLocation getPluginUid() {
        return UID;
    }

    @Override
    public void registerItemSubtypes(ISubtypeRegistration registration) {
        // One JEI entry per fitted loadout, so each tier of wright shows with its own icon.
        registration.registerSubtypeInterpreter(ModItems.WRIGHT.get(), new ISubtypeInterpreter<ItemStack>() {
            @Override
            public Loadout getSubtypeData(ItemStack stack, UidContext context) {
                return WrightItem.parts(stack);
            }

            //? if <26.1 {
            @Override
            @SuppressWarnings("deprecation")
            public String getLegacyStringSubtypeInfo(ItemStack stack, UidContext context) {
                Loadout parts = getSubtypeData(stack, context);
                String id = parts.chassis() + ":" + parts.rotor() + ":" + parts.fabricator() + ":" + parts.core();
                return parts.rotors() == Loadout.ROTORS ? id : id + ":" + parts.rotors();
            }
            //?}
        });
    }

    @Override
    public void registerCategories(IRecipeCategoryRegistration registration) {
        registration.addRecipeCategories(new CrystalCategory(registration.getJeiHelpers().getGuiHelper()));
        for (AssemblerRecipe.Maker maker : AssemblerRecipe.Maker.values()) {
            registration.addRecipeCategories(new ComponentCategory(registration.getJeiHelpers().getGuiHelper(), maker));
        }
    }

    @Override
    public void registerRecipeCatalysts(IRecipeCatalystRegistration registration) {
        registration.addRecipeCatalyst(new ItemStack(ModBlocks.CRYSTAL_GROWER_ITEM.get()), CrystalCategory.TYPE);
        for (AssemblerRecipe.Maker maker : AssemblerRecipe.Maker.values()) {
            registration.addRecipeCatalyst(ComponentCategory.block(maker), ComponentCategory.type(maker));
        }
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        var level = net.minecraft.client.Minecraft.getInstance().level;
        registration.addRecipes(CrystalCategory.TYPE, List.of(new CrystalCategory.Growing()));
        for (AssemblerRecipe.Maker maker : AssemblerRecipe.Maker.values()) {
            registration.addRecipes(ComponentCategory.type(maker), WrightBuilds.of(maker));
            registration.addRecipes(ComponentCategory.type(maker), maker.makes(level));
        }
        for (JeiTexts.Info info : level == null ? List.<JeiTexts.Info>of() : JeiTexts.all(level)) {
            registration.addIngredientInfo(info.items(), VanillaTypes.ITEM_STACK, info.text());
        }
    }

    @Override
    public void registerExtraIngredients(IExtraIngredientRegistration registration) {
        List<ItemStack> stacks = new ArrayList<>();
        ModItems.ITEMS.getEntries().forEach(entry -> stacks.add(entry.get().getDefaultInstance()));
        for (int tier = WrightTier.RANGER; tier <= WrightTier.APEX; tier++) {
            stacks.add(WrightItem.tierStack(tier));
        }
        registration.addExtraItemStacks(stacks);
    }

    @Override
    public void registerGuiHandlers(IGuiHandlerRegistration registration) {
        registration.addGuiContainerHandler(CrystalGrowerScreen.class, new IGuiContainerHandler<CrystalGrowerScreen>() {
            @Override
            public Collection<IGuiClickableArea> getGuiClickableAreas(CrystalGrowerScreen screen, double mouseX, double mouseY) {
                var at = screen.recipeArea();
                return List.of(IGuiClickableArea.createBasic(at.getX() - screen.getGuiLeft(), at.getY() - screen.getGuiTop(), at.getWidth(), at.getHeight(), CrystalCategory.TYPE));
            }
        });
        // The tab of the upgrade slot sticks out to the right of the mod's chests.
        registration.addGuiContainerHandler(com.wrights.client.RoleChestScreen.class, new IGuiContainerHandler<com.wrights.client.RoleChestScreen>() {
            @Override
            public List<net.minecraft.client.renderer.Rect2i> getGuiExtraAreas(com.wrights.client.RoleChestScreen screen) {
                return List.of(screen.upgradeTab());
            }
        });
        registration.addGuiScreenHandler(BlueprintEditScreen.class, WrightsJeiScreens::area);
        registration.addGuiScreenHandler(PlacementScreen.class, WrightsJeiScreens::area);
        registration.addGuiScreenHandler(BlueprintMapScreen.class, WrightsJeiScreens::area);
        registration.addGuiScreenHandler(BlockPickerScreen.class, WrightsJeiScreens::area);
        // Plain Screen + hangars (custom render / GUI scale) need explicit handlers so JEI
        // keeps the ingredient list open in the right-hand lane.
        registration.addGuiScreenHandler(MenuFrame.class, WrightsJeiScreens::area);
        registration.addGuiScreenHandler(WrightportScreen.class, WrightsJeiScreens::area);
        registration.addGuiScreenHandler(PersonalHangarScreen.class, WrightsJeiScreens::area);
        registration.addGuiScreenHandler(AdvancedAssemblerScreen.class, WrightsJeiScreens::area);
        registration.addGhostIngredientHandler(BlueprintEditScreen.class, new PreviewGhostHandler<>());
        registration.addGhostIngredientHandler(PlacementScreen.class, new PreviewGhostHandler<>());
        registration.addGhostIngredientHandler(BlueprintMapScreen.class, new PreviewGhostHandler<>());
        registration.addGhostIngredientHandler(BlockPickerScreen.class, new PickerGhostHandler());
        registration.addGhostIngredientHandler(MenuFrame.class, new MenuGhostHandler<>(MenuFrame::ghostSpots));
        registration.addGhostIngredientHandler(PersonalHangarScreen.class, new MenuGhostHandler<>(PersonalHangarScreen::ghostSpots));
    }
}
