package com.wrights.client;

import java.io.Reader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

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
    private static final String[] PARTS = {BODY, ROTOR, FABRICATOR, CORE};
    /** The worn personal wrightport, and its teleport effects (art/tools/export_personal_port.py). */
    private static final String PORT = "personal_port";
    private static final String PORT_FX = "personal_port_fx";
    /** The controller, and its creative version in purple (art/tools/export_controller.py). */
    private static final String CONTROLLER = "controller";
    private static final String CONTROLLER_CREATIVE = "controller_creative";
    /** Items with a mesh of their own, named by item id (art/tools/export_items.py). */
    private static final List<String> GEAR = List.of("fuel_module", "solar_module", "kinetic_module", "scanning_module",
            "wrightport_kit_mk2", "wrightport_kit_mk3", "port_kit_mk2", "port_kit_mk3", "blueprint", "blueprint_folder");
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

    /** The mesh of a module, upgrade kit, blueprint or blueprint folder by item id. Null until resources load. */
    public static DroneMesh gear(String id) {
        return meshes.get(id);
    }

    private static List<String> names() {
        List<String> names = new ArrayList<>(List.of(PORT, PORT_FX, CONTROLLER));
        names.addAll(GEAR);
        for (String tier : TIERS) {
            for (String part : PARTS) {
                names.add(tier + "_" + part);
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
                loaded.put(name, DroneMesh.parse(JsonParser.parseReader(reader).getAsJsonObject()));
            } catch (Exception e) {
                WrightsMod.LOGGER.error("Could not load drone mesh {}", id, e);
            }
        }
        DroneMesh controller = loaded.get(CONTROLLER);
        if (controller != null) {
            loaded.put(CONTROLLER_CREATIVE, controller.retextured(CONTROLLER, CONTROLLER_CREATIVE));
        }
        return loaded;
    }

    @Override
    protected void apply(Map<String, DroneMesh> loaded, ResourceManager resources, ProfilerFiller profiler) {
        meshes = Map.copyOf(loaded);
        HoloTextures.clear();
    }
}
