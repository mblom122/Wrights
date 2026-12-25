package com.wrights.client;

import java.io.Reader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.wrights.WrightsMod;
import com.wrights.drone.WrightTier;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

/** Loads the drone part meshes from {@code assets/wrights/drone/<tier>_<part>.json} on each resource reload. */
public final class DroneMeshes extends SimplePreparableReloadListener<Map<String, DroneMesh>> {
    public static final DroneMeshes INSTANCE = new DroneMeshes();

    public static final String BODY = "body";
    public static final String ROTOR = "rotor";
    public static final String FABRICATOR = "fabricator";
    public static final String CORE = "core";
    /** The body once more, cut into the pieces an assembler puts on ({@link WrightSkin}). */
    static final String SKIN = "skin";
    /** The upgrade kit, Ranger to Apex, and what is under a wright's skin (art/tools/upgrade_kit.py). */
    static final String KIT = "kit";
    private static final String FRAME = "wright_frame";
    private static final String[] PARTS = {BODY, ROTOR, FABRICATOR, CORE};
    /** The worn personal wrightport, and its teleport effects (art/tools/export_personal_port.py). */
    private static final String PORT = "personal_port";
    private static final String PORT_FX = "personal_port_fx";
    /** The controller, and the creative one in purple (art/tools/export_controller.py). */
    private static final String CONTROLLER = "controller";
    private static final String CONTROLLER_CREATIVE = "controller_creative";
    /** The Basic Assembler block and item (art/tools/export_assembler.py). */
    static final String ASSEMBLER_BASIC = "assembler_basic";
    /** The Advanced Assembler with its four arms (art/tools/export_advanced.py). */
    static final String ASSEMBLER_ADVANCED = "assembler_advanced";
    /** Items with a mesh of their own, named by item id (art/tools/export_items.py). */
    private static final List<String> GEAR = List.of("fuel_module", "solar_module", "kinetic_module", "scanning_module",
            "energy_upgrade", "bay_upgrade", "blueprint", "blueprint_folder", "research_lab", "basic_research_lab", "fusion_core_module", "carry_module",
            "fortune_module_1", "fortune_module_2", "fortune_module_3", "silk_touch_module", "survey_module",
            FusionCoreWorn.MESH);
    /** File prefix per tier, Scout to Apex. */
    private static final String[] TIERS = {"scout", "ranger", "vector", "tempest", "apex"};

    private static volatile Map<String, DroneMesh> meshes = Map.of();

    private DroneMeshes() {
    }

    /** The mesh of {@code part} for a tier; tiers below Scout use the Scout model. Null until resources load. */
    public static DroneMesh get(int tier, String part) {
        int index = Math.max(WrightTier.SCOUT, Math.min(WrightTier.APEX, tier)) - WrightTier.SCOUT;
        return meshes.get(TIERS[index] + "_" + part);
    }

    /** The worn personal wrightport. Null until resources load. */
    public static DroneMesh personalPort() {
        return meshes.get(PORT);
    }

    /** Light effects of a wright passing the worn port's force field. Null until resources load. */
    public static DroneMesh personalPortFx() {
        return meshes.get(PORT_FX);
    }

    /** The controller item. Null until resources load. */
    public static DroneMesh controller(boolean creative) {
        return meshes.get(creative ? CONTROLLER_CREATIVE : CONTROLLER);
    }

    /** The Basic Assembler. Null until resources load. */
    public static DroneMesh basicAssembler() {
        return meshes.get(ASSEMBLER_BASIC);
    }

    /** The Advanced Assembler. Null until resources load. */
    public static DroneMesh advancedAssembler() {
        return meshes.get(ASSEMBLER_ADVANCED);
    }

    /** The mesh of a module, the blueprint or the blueprint folder by item id. Null until resources load. */
    public static DroneMesh gear(String id) {
        return meshes.get(switch (id) {
            case "basic_assembler" -> ASSEMBLER_BASIC;
            case "advanced_assembler" -> ASSEMBLER_ADVANCED;
            default -> id;
        });
    }

    /** The mesh with that file name. Null until resources load. */
    static DroneMesh named(String name) {
        return meshes.get(name);
    }

    /** The inner frame of every wright. Null until resources load. */
    static DroneMesh frame() {
        return meshes.get(FRAME);
    }

    /** Adds a mesh as it was read, and the cut skin with a body. */
    static void add(Map<String, DroneMesh> loaded, String name, JsonObject json) {
        loaded.put(name, DroneMesh.parse(json));
        if (name.endsWith("_" + BODY)) {
            loaded.put(name.substring(0, name.length() - BODY.length()) + SKIN, DroneMesh.parse(WrightSkin.cut(json)));
        }
    }

    /** For tests, which have no resource manager. */
    static void use(Map<String, DroneMesh> loaded) {
        meshes = Map.copyOf(loaded);
    }

    static List<String> names() {
        List<String> names = new ArrayList<>(List.of(PORT, PORT_FX, CONTROLLER, CONTROLLER_CREATIVE, ASSEMBLER_BASIC, ASSEMBLER_ADVANCED, FRAME));
        names.addAll(GEAR);
        for (String tier : TIERS) {
            for (String part : PARTS) {
                names.add(tier + "_" + part);
            }
            if (!tier.equals(TIERS[0])) {
                names.add(tier + "_" + KIT);
            }
        }
        return names;
    }

    @Override
    protected Map<String, DroneMesh> prepare(ResourceManager resources, ProfilerFiller profiler) {
        Map<String, DroneMesh> loaded = new HashMap<>();
        for (String name : names()) {
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "drone/" + name + ".json");
            Optional<Resource> resource = resources.getResource(id);
            if (resource.isEmpty()) {
                WrightsMod.LOGGER.warn("Missing drone mesh {}", id);
                continue;
            }
            try (Reader reader = resource.get().openAsReader()) {
                add(loaded, name, JsonParser.parseReader(reader).getAsJsonObject());
            } catch (Exception e) {
                WrightsMod.LOGGER.error("Could not load drone mesh {}", id, e);
            }
        }
        return loaded;
    }

    @Override
    protected void apply(Map<String, DroneMesh> loaded, ResourceManager resources, ProfilerFiller profiler) {
        meshes = Map.copyOf(loaded);
        HoloTextures.clear();
    }
}
