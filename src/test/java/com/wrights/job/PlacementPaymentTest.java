package com.wrights.job;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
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
    void failedSnapshotRollbackStillReturnsItemsAndEnergy() {
        var payment = new JobSupply.Payment();
        List<String> returned = new ArrayList<>();
        var snapshot = new IllegalStateException("snapshot failed");
        var inventory = new IllegalStateException("inventory failed");
        payment.reserve(() -> returned.add("energy"));
        payment.reserve(() -> { throw inventory; });
        payment.reserve(() -> returned.add("item"));
        payment.reserve(() -> { throw snapshot; });
        var failure = assertThrows(IllegalStateException.class, payment::close);
        assertSame(snapshot, failure);
        assertEquals(List.of(inventory), List.of(failure.getSuppressed()));
        payment.close();
        assertEquals(List.of("item", "energy"), returned);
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
