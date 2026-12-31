package com.wrights.client;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import com.wrights.learn.Lesson;

/** Client-only storyboards. Each stop has a model, a short instruction and a seek point. */
record GuideScene(String id, String first, String middle, String last, String cargo, String group, Motion motion, int tier) {
    enum Motion { ORIGINAL, PART, MAKE, LAB, QUARRY, GRID, STACK, FIT, SCAN, RECYCLE, FLOW, BUILD, FORM, DIG, SORT, ROUTE, PORT, SWAP, COPY, NETWORK, LOCK, RELAY, GROW }

    GuideScene(String id, String first, String middle, String last, String cargo) {
        this(id, first, middle, last, cargo, null, Motion.ORIGINAL, 1);
    }

    String icon() {
        return id.startsWith("item_") ? id.substring(5) : middle;
    }

    static Motion motionFor(String name) {
        GuideScene scene = INDEX.get(name);
        return scene == null ? Motion.ORIGINAL : scene.motion();
    }

    static final List<GuideScene> ALL = GuideCatalog.extend(List.of(
            new GuideScene("start", "wrightport", "basic_assembler", "wright", "wright"),
            new GuideScene("modes", "controller", "minecraft:bricks", "minecraft:bricks", "minecraft:bricks"),
            new GuideScene("research", "basic_research_lab", "research_sample", "research_lab", "research_sample"),
            new GuideScene("new", "minecraft:oak_planks", "blueprint", "minecraft:oak_planks", "blueprint"),
            new GuideScene("build", "storage_chest", "wright", "minecraft:bricks", "minecraft:bricks"),
            new GuideScene("place", "controller", "minecraft:oak_planks", "minecraft:oak_planks", "minecraft:oak_planks"),
            new GuideScene("mirror", "minecraft:quartz_block", "controller", "minecraft:quartz_block", "minecraft:quartz_block"),
            new GuideScene("shape", "controller", "minecraft:prismarine", "minecraft:prismarine", "minecraft:prismarine"),
            new GuideScene("exchange", "minecraft:bricks", "minecraft:quartz_block", "minecraft:quartz_block", "minecraft:quartz_block"),
            new GuideScene("bind", "controller", "minecraft:barrel", "wright", "minecraft:stone"),
            new GuideScene("mining", "controller", "minecraft:iron_ore", "storage_chest", "minecraft:raw_iron"),
            new GuideScene("modules", "controller", "metals_lens", "minecraft:gold_ore", "minecraft:raw_gold"),
            new GuideScene("carry", "personal_wrightport", "carry_module", "minecraft:chest", "minecraft:chest"),
            new GuideScene("chests", "storage_chest", "dump_chest", "storage_chest", "minecraft:wheat"),
            new GuideScene("jobs", "wright", "storage_chest", "minecraft:stone_bricks", "minecraft:stone_bricks"),
            new GuideScene("work", "wrightport", "wright", "minecraft:red_sandstone", "minecraft:red_sandstone"),
            new GuideScene("ports", "wrightport", "bay_upgrade", "energy_upgrade", "wright"),
            new GuideScene("hangar", "wrightport", "wright", "advanced_assembler", "wright"),
            new GuideScene("parts", "chassis_mk1", "basic_assembler", "wright", "rotor_mk1"),
            new GuideScene("energy", "coal_generator", "energy_cable", "wrightport", "minecraft:coal"),
            new GuideScene("manage", "controller", "wrightport", "wright", "wright"),
            new GuideScene("info", "controller", "storage_chest", "minecraft:stone", "minecraft:stone"),
            new GuideScene("link", "controller", "minecraft:chest", "minecraft:bricks", "minecraft:bricks"),
            new GuideScene("library", "blueprint", "blueprint_folder", "minecraft:oak_planks", "blueprint"),
            new GuideScene("supply", "supply_chest", "wrightport", "minecraft:bricks", "minecraft:bricks"),
            new GuideScene("keys", "controller", "minecraft:oak_planks", "minecraft:oak_planks", "minecraft:oak_planks"),
            new GuideScene("crystal", "minecraft:amethyst_shard", "crystal_grower", "crystal_generator", "resonance_crystal"),
            new GuideScene("smelt", "storage_chest", "minecraft:furnace", "storage_chest", "minecraft:iron_ingot"),
            new GuideScene("request", "storage_chest", "wright", "request_chest", "minecraft:torch"),
            new GuideScene("harvest", "controller", "minecraft:budding_amethyst", "storage_chest", "minecraft:amethyst_shard"),
            new GuideScene("beam", "coal_generator", "beam_link", "wrightport", "beam_link"),
            new GuideScene("survey", "survey_module", "wright", "minecraft:map", "minecraft:gold_ore"),
            new GuideScene("order", "minecraft:iron_ore", "wrightport", "storage_chest", "minecraft:raw_iron"),
            new GuideScene("tunnel", "controller", "minecraft:stone", "storage_chest", "minecraft:cobblestone"),
            new GuideScene("stairs", "controller", "minecraft:oak_planks", "minecraft:oak_planks", "minecraft:oak_planks"),
            new GuideScene("dome", "controller", "minecraft:oxidized_copper", "minecraft:oxidized_copper", "minecraft:oxidized_copper"),
            new GuideScene("silk", "silk_touch_module", "minecraft:glass", "storage_chest", "minecraft:glass"),
            new GuideScene("solar", "scout_solar_panel", "energy_cable", "wrightport", "wright")));

    private static final Map<String, GuideScene> INDEX = ALL.stream()
            .collect(Collectors.toUnmodifiableMap(GuideScene::id, Function.identity()));

    String category() {
        if (group != null) return group;
        return switch (id) {
            case "modes", "build", "place", "mirror", "shape", "exchange", "new", "library", "stairs", "dome" -> "building";
            case "mining", "modules", "harvest", "order", "survey", "tunnel", "silk" -> "digging";
            case "bind", "chests", "link", "request", "smelt", "supply", "carry" -> "storage";
            case "energy", "solar", "beam", "crystal" -> "power";
            default -> "basics";
        };
    }

    static GuideScene get(String id) {
        return java.util.Objects.requireNonNull(INDEX.get(id), id);
    }

    static GuideScene lesson(Lesson lesson) {
        return get(switch (lesson) {
            case WAKE -> "start";
            case BRIDGE -> "place";
            case COPY -> "new";
            case SHAPE -> "shape";
            case DIG -> "mining";
            case PARTS -> "parts";
        });
    }

    static ItemStack model(String name) {
        ResourceLocation key = name.contains(":") ? ResourceLocation.parse(name)
                : ResourceLocation.fromNamespaceAndPath("wrights", name);
        return new ItemStack(BuiltInRegistries.ITEM.get(key));
    }
}
