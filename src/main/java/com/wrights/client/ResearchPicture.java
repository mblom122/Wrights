package com.wrights.client;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import com.wrights.WrightsMod;
import com.wrights.research.ResearchNode;

/**
 * What a research project looks like, on the lab's map and as the hologram over the lab. This is the only
 * place a picture is chosen: a new project does not compile until it has one here.
 *
 * @param tool name of a hologram picture from the Shift menu, for a project that unlocks a tool; else null
 * @param item id of the item it unlocks, else null
 */
record ResearchPicture(String tool, String item) {
    static ResearchPicture of(ResearchNode node) {
        return switch (node) {
            case SHAPE -> tool("sphere");
            case BLUEPRINTS -> tool("copy");
            case EXCHANGE -> tool("swap");
            case MIRROR -> tool("mirror");
            case MINING -> tool("pit");
            case SCANNING -> tool("ore");
            case ORE_PING -> tool("circle");
            case SURVEY -> item("survey_module");
            case STANDING_ORDER -> tool("drone");
            case DEEP_SCAN -> tool("stairs_down");
            case METALS_LENS, MINERALS_LENS, GEMS_LENS, DEEP_LENS -> item(node.id());
            case CARRY -> item("carry_module");
            case WORMHOLE, APEX_WORMHOLE -> tool(node.id());
            case HARVEST -> tool("crystal");
            case KEEP_BLOCKS -> tool("pit");
            case FORTUNE_1, FORTUNE_2, FORTUNE_3 -> item("fortune_module_" + node.id().charAt(node.id().length() - 1));
            case SILK_TOUCH -> item("silk_touch_module");
            case TOOL_SLOT -> tool("ore");
            case CHEST_TAGS -> tool("box");
            // In on one side and out on the other.
            case MACHINE_FEEDING -> tool("swap");
            case WRIGHTS_CHESTS, CHEST_SPACE_1, CHEST_SPACE_2, CHEST_SPACE_3, STACK_UPGRADE_1, STACK_UPGRADE_2, STACK_UPGRADE_3, STACK_UPGRADE_4 -> item("storage_chest");
            case MODULES -> item("controller");
            case ASSEMBLER_FAST_1, ASSEMBLER_FAST_2 -> item("basic_assembler");
            case RESEARCH_LAB -> item("research_lab");
            case ADVANCED_ASSEMBLER, ASSEMBLER_HYPER -> item("advanced_assembler");
            case PERSONAL_PORT -> item("personal_wrightport");
            case SOLAR -> item("solar_module");
            case KINETIC -> item("kinetic_module");
            case FUSION_CORE -> item("fusion_core_module");
            case ENERGY_UPGRADE_1, ENERGY_UPGRADE_2, ENERGY_UPGRADE_3 -> item("energy_upgrade");
            case BAY_UPGRADE_1, BAY_UPGRADE_2, BAY_UPGRADE_3 -> item("bay_upgrade");
            case HOTTER_BURN_1, HOTTER_BURN_2, HOTTER_BURN_3 -> item("coal_generator");
            case CRYSTAL_GENERATOR, RESONANCE_OVERDRIVE_1, RESONANCE_OVERDRIVE, RESONANCE_OVERDRIVE_3 -> item("crystal_generator");
            case BEAM_LINKS, BEAM_LINKS_2, BEAM_LINKS_3 -> item("beam_link");
            case RANGER_SOLAR_PANEL, VECTOR_SOLAR_PANEL, TEMPEST_SOLAR_PANEL, APEX_SOLAR_PANEL -> item(node.id());
            case CHASSIS_RANGER, CHASSIS_VECTOR, CHASSIS_TEMPEST, CHASSIS_APEX -> item("chassis_mk" + node.tier());
            case ROTOR_RANGER, ROTOR_VECTOR, ROTOR_TEMPEST, ROTOR_APEX -> item("rotor_mk" + node.tier());
            case FABRICATOR_RANGER, FABRICATOR_VECTOR, FABRICATOR_TEMPEST, FABRICATOR_APEX -> item("fabricator_mk" + node.tier());
            case WORK_SCOUT_1, WORK_RANGER_1, WORK_RANGER_2, WORK_VECTOR_1, WORK_VECTOR_2, WORK_TEMPEST_1, WORK_TEMPEST_2, WORK_APEX_1, WORK_APEX_2, WORK_APEX_3 ->
                    item("fabricator_mk" + node.tier());
            case CORE_RANGER, CORE_VECTOR, CORE_TEMPEST, CORE_APEX -> item("core_mk" + node.tier());
        };
    }

    private static ResearchPicture tool(String name) {
        return new ResearchPicture(name, null);
    }

    private static ResearchPicture item(String id) {
        return new ResearchPicture(null, id);
    }

    ItemStack stack() {
        return item == null ? ItemStack.EMPTY
                : new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, item)));
    }

    /** Name of the Blockbench mesh the item is drawn from, null for a tool. */
    String mesh() {
        if (item == null) {
            return null;
        }
        int mark = item.indexOf("_mk");
        if (mark > 0) {
            String part = item.substring(0, mark);
            return com.wrights.research.Ages.id(item.charAt(mark + 3) - '0') + "_" + (part.equals("chassis") ? DroneMeshes.KIT : part);
        }
        if (item.endsWith("_solar_panel")) {
            // The Solar Panels are block models without a mesh. The Solar Module stands in over the lab.
            return "solar_module";
        }
        return switch (item) {
            // The lenses are flat pictures. The modules that change what ores give stand in, for each its own.
            case "metals_lens" -> "fortune_module_1";
            case "minerals_lens" -> "fortune_module_2";
            case "gems_lens" -> "fortune_module_3";
            case "deep_lens" -> "silk_touch_module";
            case "personal_wrightport" -> "personal_port";
            case "basic_assembler" -> DroneMeshes.ASSEMBLER_BASIC;
            case "advanced_assembler" -> DroneMeshes.ASSEMBLER_ADVANCED;
            // The Coal Generator is a block model without a mesh. The module that burns the same fuel stands in over the lab.
            case "coal_generator" -> "fuel_module";
            // The Crystal Generator is a block model too. The Fusion Core, its near relation, stands in.
            case "crystal_generator" -> "fusion_core_module";
            // The mod's chests are block models too. The Wright Bay Upgrade, which also makes room, stands in.
            case "storage_chest" -> "bay_upgrade";
            // The Beam Link is a block model as well. The Energy Upgrade, another small thing for power, stands in.
            case "beam_link" -> "energy_upgrade";
            default -> item;
        };
    }
}
