package com.wrights.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;

/** All items in the game that fit what is typed, in the order of {@link PickOrder}. */
final class ItemSearch {
    private List<ResourceLocation> shown = List.of();
    private String shownFor = "\0";
    private int shownWith = -1;
    private Map<ResourceLocation, Long> counts = Map.of();
    private final Map<ResourceLocation, String> names = new HashMap<>();

    /** The list is opened: asks for what the player has stored. */
    void opened(Consumer<CustomPacketPayload> send) {
        PickOrder.ask(send);
    }

    /** The same list until something else is typed, or more is known of what is stored. */
    List<ResourceLocation> kinds(String query) {
        String wanted = query.strip().toLowerCase(Locale.ROOT);
        if (wanted.equals(shownFor) && shownWith == PickOrder.news()) {
            return shown;
        }
        List<ResourceLocation> found = new ArrayList<>();
        BuiltInRegistries.ITEM.forEach(item -> {
            ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
            if (item != Items.AIR && (wanted.isEmpty() || id.getPath().contains(wanted) || name(id).contains(wanted))) {
                found.add(id);
            }
        });
        counts = PickOrder.owned();
        shown = PickOrder.sorted(found, wanted, this::name, this::owned);
        shownFor = wanted;
        shownWith = PickOrder.news();
        return shown;
    }

    private String name(ResourceLocation item) {
        return names.computeIfAbsent(item, id -> StorageTool.itemName(id).toLowerCase(Locale.ROOT));
    }

    /** How many the player had when the list was put in order. */
    long owned(ResourceLocation item) {
        return counts.getOrDefault(item, 0L);
    }
}
