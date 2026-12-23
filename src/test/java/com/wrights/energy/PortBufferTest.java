package com.wrights.energy;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

class PortBufferTest {
    @Test
    void cablesMarkRealTransfersForSavingEvenWithinOneGaugeBar() {
        AtomicInteger changes = new AtomicInteger();
        PortEnergy.Buffer port = new PortEnergy.Buffer(changes::incrementAndGet);
        port.loadAmount(500);
        assertEquals(5, port.receiveEnergy(5, true));
        assertEquals(5, port.extractEnergy(5, true));
        assertEquals(500, port.stored());
        assertEquals(0, changes.get());
        assertEquals(5, port.receiveEnergy(5, false));
        assertEquals(2, port.extractEnergy(2, false));
        assertEquals(503, port.stored());
        assertEquals(2, changes.get());
        port.loadAmount(port.limit());
        assertEquals(0, port.receiveEnergy(1, false));
        port.loadAmount(0);
        assertEquals(0, port.extractEnergy(1, false));
        assertEquals(2, changes.get());
    }

    @Test
    void largeRefundStopsAtCapacity() {
        PortEnergy.Buffer port = new PortEnergy.Buffer(() -> {});
        port.loadAmount(500);
        port.refund(Integer.MAX_VALUE);
        assertEquals(port.limit(), port.stored());
    }

    @Test
    void itemGaugeHandlesTheMaximumConfiguredStore() {
        assertEquals(0, EnergyBars.itemWidth(0, 0));
        assertEquals(1, EnergyBars.itemWidth(1, 1_000_000_000));
        assertEquals(6, EnergyBars.itemWidth(500_000_000, 1_000_000_000));
        assertEquals(13, EnergyBars.itemWidth(1_000_000_000, 1_000_000_000));
    }
}
