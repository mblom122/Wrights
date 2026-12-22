package com.wrights.item;

import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.drone.WrightTier;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModCreativeTabs {
    public static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, WrightsMod.MOD_ID);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> WRIGHTS = TABS.register("wrights", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.wrights"))
            .withTabsBefore(CreativeModeTabs.SPAWN_EGGS)
            .icon(() -> ModItems.CONTROLLER.get().getDefaultInstance())
            .displayItems((parameters, output) -> {
                output.accept(ModItems.CONTROLLER.get());
                output.accept(ModItems.CREATIVE_CONTROLLER.get());
                output.accept(ModItems.SCANNING_MODULE.get());
                output.accept(ModItems.BLUEPRINT.get());
                output.accept(ModItems.BLUEPRINT_FOLDER.get());
                for (int tier = WrightTier.SCOUT; tier <= WrightTier.APEX; tier++) {
                    output.accept(WrightItem.tierStack(tier));
                }
                ModItems.CHASSIS.forEach(part -> output.accept(part.get()));
                ModItems.ROTORS.forEach(part -> output.accept(part.get()));
                ModItems.FABRICATORS.forEach(part -> output.accept(part.get()));
                ModItems.CORES.forEach(part -> output.accept(part.get()));
                for (int tier = PortTier.MK1; tier <= PortTier.MK3; tier++) {
                    output.accept(PortTier.stack(tier));
                }
                output.accept(ModItems.PORT_KIT_MK2.get());
                output.accept(ModItems.PORT_KIT_MK3.get());
                output.accept(ModItems.WRIGHTPORT_KIT_MK2.get());
                output.accept(ModItems.WRIGHTPORT_KIT_MK3.get());
                output.accept(ModItems.SOLAR_MODULE.get());
                output.accept(ModItems.FUEL_MODULE.get());
                output.accept(ModItems.KINETIC_MODULE.get());
                output.accept(ModBlocks.WRIGHTPORT_ITEM.get());
                output.accept(ModBlocks.RESEARCH_LAB_ITEM.get());
                output.accept(ModItems.RESEARCH_SAMPLE.get());
            })
            .build());

    private ModCreativeTabs() {
    }
}
