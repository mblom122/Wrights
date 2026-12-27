package com.wrights.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import net.minecraft.network.chat.Component;

import org.junit.jupiter.api.Test;

import com.wrights.TestLang;
import com.wrights.drone.Loadout;

class WrightPickTest {
    static WrightPick.Have have(String name, int tier, int bag, int chest, int net) {
        return new WrightPick.Have(name, new Loadout(tier, tier, tier, tier), List.of(), null, bag, chest, net);
    }

    @Test
    void theTipTellsWhatItIsAndWhereItLies() {
        String plain = TestLang.text(have("", 1, 2, 0, 12).tip());
        assertTrue(plain.startsWith("Scout, Tier 1\n"), plain);
        assertTrue(plain.endsWith("\n2 in your bag, 12 in storage\nClick to put it in this port"), plain);
        assertFalse(plain.contains("wrights."), plain);
        var fitted = new WrightPick.Have("Berta", new Loadout(2, 2, 2, 2), List.of(new WrightPick.Module(Component.literal("Fortune III"), (draw, at) -> { })), null, 0, 1, 0);
        String named = TestLang.text(fitted.tip());
        assertTrue(named.startsWith("Berta, Tier 2\n") && named.contains("\nFortune III\n1 in a chest\n"), named);
    }

    @Test
    void withNoneItSaysHowToGetOne() {
        var none = new WrightPick.Stock(List.of(), 5, 200);
        for (boolean order : new boolean[] {false, true}) {
            String text = TestLang.text(WrightPick.nothing(none, new AddWrights.Stock(0, 0, order, false)));
            assertEquals(order, text.contains("Advanced Assembler"), text);
            assertTrue(text.contains("Build a Scout in a Basic Assembler"), text);
        }
    }
}
