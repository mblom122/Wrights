package com.wrights.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;

/** All items in the game that fit what is typed, those the player's chests hold first. */
final class ItemSearch {
    private List<ResourceLocation> shown = List.of();
    private String shownFor = "\0";
    private int shownWith = -1;
    private Map<ResourceLocation, Long> counts = Map.of();
    private final Map<ResourceLocation, String> names = new HashMap<>();

    /** The same list until something else is typed, or more is known of the chests. */
    List<ResourceLocation> kinds(String query) {
        Map<ResourceLocation, Long> held = StoragePage.totals();
        String wanted = query.strip().toLowerCase(Locale.ROOT);
        if (wanted.equals(shownFor) && held.size() == shownWith) {
            return shown;
        }
        Map<ResourceLocation, Boolean> found = new LinkedHashMap<>();
        held.keySet().forEach(item -> add(found, item, wanted));
        BuiltInRegistries.ITEM.keySet().forEach(item -> add(found, item, wanted));
        shown = new ArrayList<>(found.keySet());
        shownFor = wanted;
        shownWith = held.size();
        counts = held;
        return shown;
    }

    private void add(Map<ResourceLocation, Boolean> found, ResourceLocation item, String wanted) {
        if (BuiltInRegistries.ITEM.get(item) != Items.AIR
                && (wanted.isEmpty() || item.getPath().contains(wanted) || names.computeIfAbsent(item, id -> StorageTool.itemName(id).toLowerCase(Locale.ROOT)).contains(wanted))) {
            found.put(item, true);
        }
    }

    /** How many lie in the chests, as far as that is known. */
    long stored(ResourceLocation item) {
        return counts.getOrDefault(item, 0L);
    }
}
