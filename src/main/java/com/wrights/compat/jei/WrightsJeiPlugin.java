package com.wrights.compat.jei;

import java.util.ArrayList;
import java.util.List;

import com.wrights.WrightsMod;
import com.wrights.client.BlockPickerScreen;
import com.wrights.client.BlueprintEditScreen;
import com.wrights.client.BlueprintMapScreen;
import com.wrights.client.PersonalHangarScreen;
import com.wrights.client.PlacementScreen;
import com.wrights.client.WrightportScreen;
import com.wrights.client.WrightsMenuScreen;
import com.wrights.item.ModDataComponents;
import com.wrights.item.ModItems;
import com.wrights.item.PortTier;

import java.util.Map;

import com.wrights.drone.Loadout;
import com.wrights.drone.PartSlot;
import com.wrights.drone.WrightTier;
import com.wrights.item.WrightItem;
import com.wrights.recipe.WrightAssemblyRecipe;

import mezz.jei.api.IModPlugin;
import mezz.jei.api.constants.RecipeTypes;
import mezz.jei.api.registration.IRecipeRegistration;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapedRecipePattern;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.ingredients.subtypes.IIngredientSubtypeInterpreter;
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

    /**
     * JEI collapses every Personal Wrightport into one row unless the tier is part of the uid.
     * Without that, the bare stack (no tier component) shows as Mk III and hides Mk I / Mk II.
     */
    @Override
    public void registerItemSubtypes(ISubtypeRegistration registration) {
        IIngredientSubtypeInterpreter<ItemStack> portTier = (stack, context) -> {
            if (!stack.has(ModDataComponents.PORT_TIER.get())) {
                return context == UidContext.Ingredient ? "legacy" : IIngredientSubtypeInterpreter.NONE;
            }
            return Integer.toString(PortTier.of(stack));
        };
        registration.registerSubtypeInterpreter(ModItems.PERSONAL_WRIGHTPORT.get(), portTier);
        // One JEI entry per fitted loadout, so each tier of wright shows with its own icon.
        IIngredientSubtypeInterpreter<ItemStack> wrightParts = (stack, context) -> {
            Loadout parts = WrightItem.parts(stack);
            return parts.chassis() + ":" + parts.rotor() + ":" + parts.fabricator() + ":" + parts.core();
        };
        registration.registerSubtypeInterpreter(ModItems.WRIGHT.get(), wrightParts);
    }

    /**
     * The wright assembly recipe takes any tier, so JEI is shown one recipe per tier instead (all parts of that
     * tier), each making the matching wright. The any-tier recipe itself is hidden in {@link #onRuntimeAvailable}.
     */
    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        List<RecipeHolder<CraftingRecipe>> tiers = new ArrayList<>();
        for (int tier = WrightTier.SCOUT; tier <= WrightTier.APEX; tier++) {
            Map<Character, Ingredient> key = Map.of(
                    'R', Ingredient.of(PartSlot.ROTOR.item(tier)),
                    'K', Ingredient.of(PartSlot.CORE.item(tier)),
                    'C', Ingredient.of(PartSlot.CHASSIS.item(tier)),
                    'F', Ingredient.of(PartSlot.FABRICATOR.item(tier)));
            ShapedRecipe recipe = new ShapedRecipe("wright", CraftingBookCategory.EQUIPMENT,
                    ShapedRecipePattern.of(key, "RKR", " C ", "RFR"), WrightItem.tierStack(tier));
            tiers.add(new RecipeHolder<>(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "jei/wright_" + tier), recipe));
        }
        registration.addRecipes(RecipeTypes.CRAFTING, tiers);
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime runtime) {
        var level = net.minecraft.client.Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        List<RecipeHolder<CraftingRecipe>> any = new ArrayList<>();
        for (RecipeHolder<CraftingRecipe> holder : level.getRecipeManager().getAllRecipesFor(RecipeType.CRAFTING)) {
            if (holder.value() instanceof WrightAssemblyRecipe) {
                any.add(holder);
            }
        }
        runtime.getRecipeManager().hideRecipes(RecipeTypes.CRAFTING, any);
    }

    @Override
    public void registerExtraIngredients(IExtraIngredientRegistration registration) {
        List<ItemStack> stacks = new ArrayList<>();
        ModItems.ITEMS.getEntries().forEach(entry -> {
            if (entry.get() == ModItems.PERSONAL_WRIGHTPORT.get()) {
                return;
            }
            stacks.add(entry.get().getDefaultInstance());
        });
        for (int tier = PortTier.MK1; tier <= PortTier.MK3; tier++) {
            stacks.add(PortTier.stack(tier));
        }
        for (int tier = WrightTier.RANGER; tier <= WrightTier.APEX; tier++) {
            stacks.add(WrightItem.tierStack(tier));
        }
        registration.addExtraItemStacks(stacks);
    }

    @Override
    public void registerGuiHandlers(IGuiHandlerRegistration registration) {
        registration.addGuiScreenHandler(BlueprintEditScreen.class, WrightsJeiScreens::area);
        registration.addGuiScreenHandler(PlacementScreen.class, WrightsJeiScreens::area);
        registration.addGuiScreenHandler(BlueprintMapScreen.class, WrightsJeiScreens::area);
        registration.addGuiScreenHandler(BlockPickerScreen.class, WrightsJeiScreens::area);
        // Plain Screen + hangars (custom render / GUI scale) need explicit handlers so JEI
        // keeps the ingredient list open in the right-hand lane.
        registration.addGuiScreenHandler(WrightsMenuScreen.class, WrightsJeiScreens::area);
        registration.addGuiScreenHandler(WrightportScreen.class, WrightsJeiScreens::area);
        registration.addGuiScreenHandler(PersonalHangarScreen.class, WrightsJeiScreens::area);
        registration.addGhostIngredientHandler(BlueprintEditScreen.class, new PreviewGhostHandler<>());
        registration.addGhostIngredientHandler(PlacementScreen.class, new PreviewGhostHandler<>());
        registration.addGhostIngredientHandler(BlueprintMapScreen.class, new PreviewGhostHandler<>());
        registration.addGhostIngredientHandler(BlockPickerScreen.class, new PickerGhostHandler());
    }
}
