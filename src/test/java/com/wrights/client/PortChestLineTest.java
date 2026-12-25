package com.wrights.client;

import java.util.List;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

import org.junit.jupiter.api.Test;

import com.wrights.logistics.BoundChest.State;

import static org.junit.jupiter.api.Assertions.*;

class PortChestLineTest {
    static final PortChestLine LONG = new PortChestLine(State.OK, Component.literal("Everything that has to do with stone and dirt"), 12);
    static final List<PortChestLine> ALL = List.of(PortChestLine.NONE, LONG, new PortChestLine(State.OK, Component.literal("Chest"), -1), new PortChestLine(State.FULL, Component.literal("Chest"), 3),
            new PortChestLine(State.GONE, Component.empty(), 3), new PortChestLine(State.FAR, Component.literal("Chest"), 3));

    private static String key(Component text) {
        return ((TranslatableContents) text.getContents()).getKey();
    }

    @Test
    void aGoodChestShowsItsNameAndHowFarItIs() {
        assertEquals("Everything that has to do with stone and dirt", LONG.title().getString());
        assertEquals("screen.wrights.port_chest_distance", key(LONG.more()));
        assertEquals("screen.wrights.port_chest_beside", key(new PortChestLine(State.OK, Component.literal("Chest"), 1).more()));
        assertEquals("screen.wrights.port_chest_other_world", key(new PortChestLine(State.OK, Component.literal("Chest"), -1).more()));
        assertFalse(LONG.warns());
    }

    /** Anything wrong is told in the warning colour, and only a full chest needs no new one. */
    @Test
    void whatIsWrongIsTold() {
        assertEquals("screen.wrights.port_chest_none", key(PortChestLine.NONE.title()));
        for (PortChestLine one : ALL) {
            assertEquals(one.state() != State.OK, one.warns());
            assertEquals(one.state() != State.OK && one.state() != State.FULL, one.bind());
        }
    }

    @Test
    void everyLineHasItsWords() throws Exception {
        try (var in = new java.io.InputStreamReader(getClass().getResourceAsStream("/assets/wrights/lang/en_us.json"), java.nio.charset.StandardCharsets.UTF_8)) {
            var texts = com.google.gson.JsonParser.parseReader(in).getAsJsonObject();
            for (PortChestLine one : ALL) {
                for (Component text : List.of(one.title(), one.more(), one.tip(true), one.tip(false))) {
                    if (text.getContents() instanceof TranslatableContents said) {
                        assertTrue(texts.has(said.getKey()), said.getKey());
                    }
                }
            }
        }
    }
}
