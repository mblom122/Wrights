package com.wrights.blueprint;

import java.util.List;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ShapeSupplyTest {
    @Test
    void missingOrDamagedOrderKeepsHandsLast() {
        for (String raw : new String[] {null, "", "-1,6", "bad"}) {
            assertEquals(ShapeSupply.DEFAULT_ORDER, ShapeSupply.encode(ShapeSupply.parse(raw)));
        }
    }

    @Test
    void invalidSourcesDoNotEnableExcludedHandsOrDigitalStorage() {
        assertEquals(List.of(3, 4), ShapeSupply.parse("-1,3,4,4,9"));
    }
}
