package com.wrights.item;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Set;

import org.junit.jupiter.api.Test;

/** Which place on the hotbar a menu takes the controller from. */
class ControllerSlotTest {
    private static int slot(int selected, Integer... controllers) {
        return ControllerItem.hotbarSlot(selected, Set.of(controllers)::contains);
    }

    @Test
    void theOneInTheHandStays() {
        assertEquals(4, slot(4, 1, 4, 8));
    }

    @Test
    void elseTheFirstOnTheHotbar() {
        assertEquals(1, slot(4, 1, 8));
        assertEquals(8, slot(0, 8));
        assertEquals(0, slot(8, 0));
    }

    @Test
    void theBagDoesNotCount() {
        assertEquals(-1, slot(0));
        assertEquals(-1, slot(0, 9, 35, 40));
    }
}
