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

import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.ingredients.subtypes.IIngredientSubtypeInterpreter;
import mezz.jei.api.ingredients.subtypes.UidContext;
import mezz.jei.api.registration.IExtraIngredientRegistration;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import mezz.jei.api.registration.ISubtypeRegistration;
import net.minecraft.network.chat.Component;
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
     * Upgrade kits are separate items, so JEI will not invent a recipe from a Mk I port alone.
     * Info pages point at the kit and how to fit it in the inventory.
     */
    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        registration.addItemStackInfo(
                PortTier.stack(PortTier.MK1),
                Component.translatable("jei.wrights.port_upgrade_mk2"));
        registration.addItemStackInfo(
                PortTier.stack(PortTier.MK2),
                Component.translatable("jei.wrights.port_upgrade_mk3"));
        registration.addIngredientInfo(
                ModItems.PORT_KIT_MK2.get(),
                Component.translatable("jei.wrights.port_kit_mk2"));
        registration.addIngredientInfo(
                ModItems.PORT_KIT_MK3.get(),
                Component.translatable("jei.wrights.port_kit_mk3"));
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
