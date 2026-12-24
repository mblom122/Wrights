package com.wrights.client;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.network.chat.Component;

import org.junit.jupiter.api.Test;

import com.wrights.client.QuickEditLayout.Area;

import static org.junit.jupiter.api.Assertions.*;

class MenuPartsTest {
    private final List<String> done = new ArrayList<>();
    private final MenuParts parts = new MenuParts();

    private void button(String id, Area at) {
        parts.button(id, at, Component.literal(id), false, () -> done.add(id));
    }

    private void click(double x, double y) {
        MenuParts.Part hit = parts.at(x, y);
        if (hit != null && hit.click() != null) {
            hit.click().run();
        }
    }

    @Test
    void aClickHitsOnlyWhatIsUnderIt() {
        button("a", new Area(24, 40, 50, 20));
        button("b", new Area(80, 40, 50, 20));
        click(81, 41);
        click(77, 41);
        assertEquals(List.of("b"), done);
    }

    @Test
    void textIsNotInTheWayOfAClick() {
        button("a", new Area(24, 40, 50, 20));
        parts.text(new Area(24, 40, 50, 10), Component.literal("x"), 1F, HoloStyle.TEXT);
        click(30, 42);
        assertEquals(List.of("a"), done);
    }

    @Test
    void whatIsScrolledOutOfItsListCannotBeClicked() {
        parts.clip(new Area(24, 60, 100, 40));
        button("half", new Area(24, 50, 100, 20));
        parts.clip(null);
        click(30, 55);
        assertEquals(List.of(), done);
        click(30, 65);
        assertEquals(List.of("half"), done);
    }

    @Test
    void aLockedPartSaysWhyAndDoesNothing() {
        parts.button("a", new Area(24, 40, 50, 20), Component.literal("a"), false, () -> done.add("a"))
                .lock(Component.literal("Needs research"));
        MenuParts.Part hit = parts.at(30, 45);
        assertNull(hit.click());
        assertEquals("Needs research", hit.tip().getString());
        assertTrue(hit.live());
    }

    @Test
    void aBarGivesTheValueUnderTheMouseAndStopsAtItsEnds() {
        Area bar = new Area(100, 40, 101, 8);
        assertEquals(1, MenuParts.valueAt(bar, 50, 1, 11));
        assertEquals(6, MenuParts.valueAt(bar, 150, 1, 11));
        assertEquals(11, MenuParts.valueAt(bar, 900, 1, 11));
        assertEquals(4, MenuParts.valueAt(bar, 150, 4, 4));
    }

    @Test
    void aListScrollsOnlyAsFarAsItHasMore() {
        assertEquals(0, MenuParts.scrolled(0, 1, 30, 200, 100));
        assertEquals(30, MenuParts.scrolled(0, -1, 30, 200, 100));
        assertEquals(100, MenuParts.scrolled(90, -1, 30, 200, 100));
        assertEquals(0, MenuParts.scrolled(40, -1, 30, 60, 100));
    }

    @Test
    void typedNumbersStayInTheRange() {
        assertEquals(64, MenuParts.typed("900", 1, 64, 5));
        assertEquals(1, MenuParts.typed("0", 1, 64, 5));
        assertEquals(-3, MenuParts.typed("-3", -16, 16, 5));
        assertEquals(5, MenuParts.typed("", 1, 64, 5));
        assertEquals(5, MenuParts.typed("-", -16, 16, 5));
    }
}
