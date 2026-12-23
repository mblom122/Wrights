package com.wrights.job;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlacementPaymentTest {
    @Test
    void failedExtraRefundsEarlierMaterialsAndEnergyInReverseOrder() {
        List<String> returned = new ArrayList<>();
        try (var payment = new JobSupply.Payment()) {
            assertTrue(payment.reserve(() -> returned.add("energy")));
            assertTrue(payment.reserve(() -> returned.add("block")));
            assertTrue(payment.reserve(() -> returned.add("first camo")));
            assertFalse(payment.reserve(null));
        }
        assertEquals(List.of("first camo", "block", "energy"), returned);
    }

    @Test
    void cancellationRollsBackExactlyOnce() {
        List<String> returned = new ArrayList<>();
        var payment = new JobSupply.Payment();
        payment.reserve(() -> returned.add("block"));
        payment.close();
        payment.close();
        assertEquals(List.of("block"), returned);
    }

    @Test
    void acceptedPlacementKeepsItsCharge() {
        List<String> returned = new ArrayList<>();
        try (var payment = new JobSupply.Payment()) {
            payment.reserve(() -> returned.add("block"));
            payment.commit();
        }
        assertTrue(returned.isEmpty());
    }
}
