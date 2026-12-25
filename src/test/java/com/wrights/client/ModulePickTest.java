package com.wrights.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import net.minecraft.network.chat.Component;

import org.junit.jupiter.api.Test;

import com.wrights.TestLang;
import com.wrights.drone.ModuleSlot;

class ModulePickTest {
    private static ModulePick.Have have(String name, int bag, int chest, int net) {
        return new ModulePick.Have(Component.literal(name), (draw, at) -> { }, null, bag, chest, net);
    }

    @Test
    void theCountAlwaysHasRoom() {
        assertEquals(List.of("0", "999", "1k", "1.2k", "12k", "999k", "1M", "2.1M", "999M"), java.util.stream.LongStream.of(0, 999, 1000, 1234, 12345, 999_999, 1_000_000, 2_147_483, 5_000_000_000L)
                .mapToObj(ModulePick::brief).toList());
    }

    @Test
    void thePlaceSaysHowManyThereAreAndWhere() {
        var place = new WrightModuleRow.Place(ModuleSlot.MINING, null, null, List.of(have("Fortune III", 2, 0, 12), have("Fortune I", 0, 1, 0)));
        assertEquals(15, place.count());
        assertEquals("Mining module\nFortune III: 2 in your bag, 12 in storage\nFortune I: 1 in a chest\nClick to choose", TestLang.text(WrightModuleRow.tip(place)));
        assertEquals("Tool\nYou have nothing that goes in there", TestLang.text(WrightModuleRow.tip(new WrightModuleRow.Place(ModuleSlot.TOOL, null, null, List.of()))));
        assertEquals("Tool: Pick\nClick to take it out", TestLang.text(WrightModuleRow.tip(new WrightModuleRow.Place(ModuleSlot.TOOL, Component.literal("Pick"), (draw, at) -> { }, List.of()))));
        String many = TestLang.text(WrightModuleRow.tip(new WrightModuleRow.Place(ModuleSlot.TOOL, null, null, java.util.Collections.nCopies(9, have("Pick", 1, 0, 0)))));
        assertTrue(many.contains("and 5 more kinds"), many);
        assertFalse(many.contains("screen."), many);
    }
}
