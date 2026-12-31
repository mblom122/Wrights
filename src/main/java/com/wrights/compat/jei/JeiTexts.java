package com.wrights.compat.jei;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import com.wrights.block.ModBlocks;
import com.wrights.drone.AssemblyPlan;
import com.wrights.drone.PartSlot;
import com.wrights.drone.WrightTier;
import com.wrights.item.ModItems;
import com.wrights.item.PartMaterialItem;
import com.wrights.item.WrightItem;
import com.wrights.item.WrightPartItem;
import com.wrights.logistics.ChestRole;
import com.wrights.recipe.AssemblerRecipe;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.Level;

/**
 * The text on the "i" tab for the items of the mod. JEI opens that tab before a mod's own, so what only an assembler makes
 * of wrights and their parts has none: it opens on the assembler's page instead. Kept apart from the plugin, so a test can read it without JEI.
 */
public final class JeiTexts {
    /** One page of text, and the items that show it. */
    public record Info(List<ItemStack> items, Component text) {
    }

    private JeiTexts() {
    }

    /** Whether the assembler's page tells all there is to tell: a wright, or a part or material nothing else makes. */
    public static boolean onlyAssembled(ItemStack stack, Level level) {
        Item item = stack.getItem();
        return item instanceof WrightItem || (item instanceof WrightPartItem || item instanceof PartMaterialItem)
                && AssemblerRecipe.making(AssemblerRecipe.all(level), item) != null && !AssemblerRecipe.craftable(level, item);
    }

    public static List<Info> all(Level level) {
        return texts().stream().map(info -> new Info(info.items().stream().filter(stack -> !onlyAssembled(stack, level)).toList(), info.text()))
                .filter(info -> !info.items().isEmpty()).toList();
    }

    private static List<Info> texts() {
        List<Info> all = new ArrayList<>();
        one(all, ModItems.CONTROLLER.get(), "controller");
        one(all, ModItems.CREATIVE_CONTROLLER.get(), "creative_controller");
        one(all, ModItems.BLUEPRINT.get(), "blueprint");
        one(all, ModItems.BLUEPRINT_FOLDER.get(), "blueprint_folder");

        one(all, PartSlot.CHASSIS.item(WrightTier.SCOUT), "chassis");
        group(all, ModItems.ROTORS, "rotor");
        group(all, ModItems.FABRICATORS, "fabricator");
        group(all, ModItems.CORES, "core");

        for (int tier = WrightTier.SCOUT; tier <= WrightTier.APEX; tier++) {
            all.add(new Info(List.of(new ItemStack(ModItems.PLATINGS.get(tier - 1).get())),
                    text(tier > AssemblyPlan.BASIC_TOP ? "plating_advanced" : "plating", Component.translatable(WrightTier.nameKey(tier)))));
        }
        one(all, ModItems.LIFT_COIL.get(), "lift_coil");
        one(all, ModItems.SWARM_THREAD.get(), "swarm_thread");
        one(all, ModItems.RESONANCE_CRYSTAL.get(), "resonance_crystal");

        one(all, ModItems.CARRY_MODULE.get(), "carry_module");
        group(all, List.of(ModItems.FORTUNE_MODULE_1, ModItems.FORTUNE_MODULE_2, ModItems.FORTUNE_MODULE_3), "fortune_module");
        one(all, ModItems.SILK_TOUCH_MODULE.get(), "silk_touch_module");
        one(all, ModItems.SURVEY_MODULE.get(), "survey_module");
        one(all, ModItems.SOLAR_MODULE.get(), "solar_module");
        one(all, ModItems.FUEL_MODULE.get(), "fuel_module");
        one(all, ModItems.KINETIC_MODULE.get(), "kinetic_module");
        one(all, ModItems.FUSION_CORE_MODULE.get(), "fusion_core_module");
        one(all, ModItems.SCANNING_MODULE.get(), "scanning_module");

        one(all, ModItems.PERSONAL_WRIGHTPORT.get(), "personal_wrightport");
        one(all, ModItems.ENERGY_UPGRADE.get(), "energy_upgrade");
        one(all, ModItems.BAY_UPGRADE.get(), "bay_upgrade");
        for (int tier = 1; tier <= ModItems.STACK_UPGRADES.size(); tier++) {
            all.add(new Info(List.of(new ItemStack(ModItems.stackUpgrade(tier))), text("stack_upgrade", com.wrights.logistics.StackUpgrades.stacks(tier))));
        }
        for (var lens : com.wrights.ore.OreLens.values()) {
            one(all, ModItems.lens(lens), lens.id() + "_lens");
        }

        one(all, ModBlocks.WRIGHTPORT_ITEM.get(), "wrightport");
        one(all, ModBlocks.BASIC_RESEARCH_LAB_ITEM.get(), "basic_research_lab");
        one(all, ModBlocks.RESEARCH_LAB_ITEM.get(), "research_lab");
        one(all, ModBlocks.BASIC_ASSEMBLER_ITEM.get(), "basic_assembler");
        one(all, ModBlocks.ADVANCED_ASSEMBLER_ITEM.get(), "advanced_assembler");
        one(all, ModBlocks.CRYSTAL_GROWER_ITEM.get(), "crystal_grower");
        one(all, ModBlocks.COAL_GENERATOR_ITEM.get(), "coal_generator");
        one(all, ModBlocks.CRYSTAL_GENERATOR_ITEM.get(), "crystal_generator");
        one(all, ModItems.OVERDRIVE_CORE.get(), "overdrive_core");
        one(all, ModBlocks.ENERGY_CABLE_ITEM.get(), "energy_cable");
        one(all, ModBlocks.RESONANCE_CABLE_ITEM.get(), "resonance_cable");
        one(all, ModBlocks.BEAM_LINK_ITEM.get(), "beam_link");
        group(all, ModBlocks.SOLAR_PANEL_ITEMS, "solar_panel");
        for (ChestRole role : ChestRole.CHESTS) {
            one(all, ModBlocks.ROLE_CHEST_ITEMS.get(role.ordinal()).get(), role.id() + "_chest");
        }
        group(all, ModItems.SAMPLES, "research_sample");
        return all;
    }

    private static void one(List<Info> all, ItemLike item, String key) {
        all.add(new Info(List.of(new ItemStack(item)), text(key)));
    }

    private static void group(List<Info> all, List<? extends Supplier<? extends ItemLike>> items, String key) {
        all.add(new Info(items.stream().map(item -> new ItemStack(item.get())).toList(), text(key)));
    }

    private static Component text(String key, Object... values) {
        return Component.translatable("jei.wrights." + key, values);
    }
}
