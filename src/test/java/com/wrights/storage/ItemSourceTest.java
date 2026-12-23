package com.wrights.storage;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ItemSourceTest {
    @Test
    void onlyReserveTheDeficitAndRecheckLocalStock() {
        assertEquals(0, ItemSource.shortfall(4, 2, 2));
        assertEquals(1, ItemSource.shortfall(4, 1, 2));
        assertEquals(2, ItemSource.shortfall(4, 1, 1));
        assertEquals(0, ItemSource.shortfall(4, Integer.MAX_VALUE, Integer.MAX_VALUE));
    }
}
