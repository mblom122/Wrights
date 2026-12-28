package com.wrights.client;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import net.minecraft.resources.ResourceLocation;

import com.wrights.logistics.StorageBoard;
import com.wrights.network.OwnedPayloads;

class PickOrderTest {
    private static final ResourceLocation APPLE = ResourceLocation.parse("minecraft:apple");
    private static final ResourceLocation BREAD = ResourceLocation.parse("minecraft:bread");
    private static final ResourceLocation COAL = ResourceLocation.parse("minecraft:coal");
    private static final ResourceLocation DIRT = ResourceLocation.parse("minecraft:dirt");

    private static List<String> sorted(String typed, Map<String, Long> owned, String... names) {
        return PickOrder.sorted(List.of(names), typed, name -> name, name -> owned.getOrDefault(name, 0L));
    }

    private static void stored(Map<ResourceLocation, Long> counts) {
        PickOrder.hear(new OwnedPayloads.Stored(counts.entrySet().stream().map(each -> new StorageBoard.Total(each.getKey(), each.getValue())).toList()));
    }

    @Test
    void theMostOwnedComesFirstAndThenByName() {
        assertEquals(List.of("Iron Ore", "Coal", "Stick", "Apple", "Bread"),
                sorted("", Map.of("Iron Ore", 900L, "Coal", 12L, "Stick", 12L), "Stick", "Bread", "Iron Ore", "Apple", "Coal"));
    }

    @Test
    void theItemWithJustTheTypedNameStaysFirst() {
        assertEquals(List.of("Glass", "Tinted Glass", "Glass Pane", "Lime Stained Glass"),
                sorted(" glass ", Map.of("Tinted Glass", 5L), "Lime Stained Glass", "Glass Pane", "Tinted Glass", "Glass"));
    }

    @Test
    void theListStaysPutUntilTheSearchChangesOrTheServerAnswers() {
        PickOrder.Still still = new PickOrder.Still();
        stored(Map.of(COAL, 5L));
        assertEquals(List.of(COAL, APPLE, BREAD), still.of(List.of(APPLE, BREAD, COAL), "", ResourceLocation::getPath));
        assertEquals(5L, still.amount(COAL));
        // Something new comes at the end, and what went away leaves no gap in the order of the rest.
        assertEquals(List.of(COAL, BREAD, DIRT), still.of(List.of(DIRT, BREAD, COAL), "", ResourceLocation::getPath));
        assertEquals(List.of(COAL, APPLE, BREAD, DIRT), still.of(List.of(DIRT, APPLE, BREAD, COAL), "", ResourceLocation::getPath));
        stored(Map.of(DIRT, 64L, COAL, 5L));
        assertEquals(List.of(DIRT, COAL, APPLE, BREAD), still.of(List.of(APPLE, BREAD, COAL, DIRT), "", ResourceLocation::getPath));
        assertEquals(64L, still.amount(DIRT));
        assertEquals(List.of(APPLE, COAL), still.of(List.of(COAL, APPLE), "apple", ResourceLocation::getPath));
    }
}
