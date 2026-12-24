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
            case CHASSIS_RANGER, CHASSIS_VECTOR, CHASSIS_TEMPEST, CHASSIS_APEX -> item("chassis_mk" + node.tier());
            case ROTOR_RANGER, ROTOR_VECTOR, ROTOR_TEMPEST, ROTOR_APEX -> item("rotor_mk" + node.tier());
            case FABRICATOR_RANGER, FABRICATOR_VECTOR, FABRICATOR_TEMPEST, FABRICATOR_APEX -> item("fabricator_mk" + node.tier());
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
        return switch (item) {
            case "personal_wrightport" -> "personal_port";
            case "basic_assembler" -> DroneMeshes.ASSEMBLER_BASIC;
            case "advanced_assembler" -> DroneMeshes.ASSEMBLER_ADVANCED;
            default -> item;
        };
    }
}
