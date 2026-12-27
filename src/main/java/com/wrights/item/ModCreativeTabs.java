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
                output.accept(ModItems.BLUEPRINT.get());
                output.accept(ModItems.BLUEPRINT_FOLDER.get());
                for (int tier = WrightTier.SCOUT; tier <= WrightTier.APEX; tier++) {
                    output.accept(WrightItem.tierStack(tier));
                }
                ModItems.CHASSIS.forEach(part -> output.accept(part.get()));
                ModItems.ROTORS.forEach(part -> output.accept(part.get()));
                ModItems.FABRICATORS.forEach(part -> output.accept(part.get()));
                ModItems.CORES.forEach(part -> output.accept(part.get()));
                ModItems.PLATINGS.forEach(plating -> output.accept(plating.get()));
                output.accept(ModItems.LIFT_COIL.get());
                output.accept(ModItems.SWARM_THREAD.get());
                output.accept(ModItems.RESONANCE_CRYSTAL.get());
                output.accept(ModItems.CARRY_MODULE.get());
                output.accept(ModItems.FORTUNE_MODULE_1.get());
                output.accept(ModItems.FORTUNE_MODULE_2.get());
                output.accept(ModItems.FORTUNE_MODULE_3.get());
                output.accept(ModItems.SILK_TOUCH_MODULE.get());
                output.accept(ModItems.SURVEY_MODULE.get());
                output.accept(ModItems.SOLAR_MODULE.get());
                output.accept(ModItems.FUEL_MODULE.get());
                output.accept(ModItems.KINETIC_MODULE.get());
                output.accept(ModItems.FUSION_CORE_MODULE.get());
                // Old worlds have a few left. It stands with the other modules.
                output.accept(ModItems.SCANNING_MODULE.get());
                output.accept(ModItems.PERSONAL_WRIGHTPORT.get());
                output.accept(ModItems.ENERGY_UPGRADE.get());
                output.accept(ModItems.BAY_UPGRADE.get());
                ModItems.ORE_LENSES.forEach(lens -> output.accept(lens.get()));
                output.accept(ModBlocks.WRIGHTPORT_ITEM.get());
                output.accept(ModBlocks.BASIC_RESEARCH_LAB_ITEM.get());
                output.accept(ModBlocks.RESEARCH_LAB_ITEM.get());
                output.accept(ModBlocks.BASIC_ASSEMBLER_ITEM.get());
                output.accept(ModBlocks.ADVANCED_ASSEMBLER_ITEM.get());
                output.accept(ModBlocks.CRYSTAL_GROWER_ITEM.get());
                output.accept(ModBlocks.COAL_GENERATOR_ITEM.get());
                output.accept(ModBlocks.CRYSTAL_GENERATOR_ITEM.get());
                output.accept(ModItems.OVERDRIVE_CORE.get());
                output.accept(ModBlocks.ENERGY_CABLE_ITEM.get());
                output.accept(ModBlocks.RESONANCE_CABLE_ITEM.get());
                output.accept(ModBlocks.BEAM_LINK_ITEM.get());
                ModBlocks.SOLAR_PANEL_ITEMS.forEach(panel -> output.accept(panel.get()));
                ModBlocks.ROLE_CHEST_ITEMS.forEach(chest -> output.accept(chest.get()));
                ModItems.STACK_UPGRADES.forEach(upgrade -> output.accept(upgrade.get()));
                ModItems.SAMPLES.forEach(sample -> output.accept(sample.get()));
            })
            .build());

    private ModCreativeTabs() {
    }
}
