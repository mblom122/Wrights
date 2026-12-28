package com.wrights.client;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

class ItemSearchTest {
    @Test
    void theItemWithJustThatNameComesFirst() {
        List<String> found = Stream.of("lime stained glass pane", "glass pane", "tinted glass", "glass")
                .sorted(java.util.Comparator.comparingInt(name -> ItemSearch.place(name, "glass", name.equals("tinted glass")))).toList();
        assertEquals(List.of("glass", "tinted glass", "glass pane", "lime stained glass pane"), found);
    }
}
