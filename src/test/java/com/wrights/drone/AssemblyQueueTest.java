package com.wrights.drone;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.wrights.drone.AssemblyQueue.Order;

class AssemblyQueueTest {
    private static Order order(int target) {
        return new Order(UUID.randomUUID(), null, CraftDeliveries.Hangar.personal(UUID.randomUUID(), 0, 0), target);
    }

    @Test
    void waitingOrderDoesNotBlockNext() {
        AssemblyQueue queue = new AssemblyQueue();
        Order waits = order(5);
        Order ready = order(2);
        Order later = order(2);
        assertTrue(queue.add(waits) && queue.add(ready) && queue.add(later));
        assertSame(ready, queue.next(order -> order.target() == 2));
        assertSame(waits, queue.next(order -> true));
        assertNull(queue.next(order -> false));
    }

    @Test
    void queueStopsAtSixteen() {
        AssemblyQueue queue = new AssemblyQueue();
        for (int i = 0; i < 16; i++) {
            assertTrue(queue.add(order(1)));
        }
        assertFalse(queue.add(order(1)));
        assertEquals(16, queue.size());
    }

    @Test
    void cancelGivesTheOrderBackOnce() {
        AssemblyQueue queue = new AssemblyQueue();
        Order order = order(3);
        queue.add(order);
        assertFalse(queue.add(order), "The same wright twice");
        assertNull(queue.cancel(UUID.randomUUID()));
        assertSame(order, queue.cancel(order.id()));
        assertNull(queue.cancel(order.id()));
        assertEquals(0, queue.size());
    }

    /** One goes up a tier at a time, and keeps its place at the front between them. */
    @Test
    void anOrderKnowsHowFarItGoes() {
        Order one = order(2);
        assertTrue(one.goal() == 2 && one.last(), "Without a goal it stops at its target");
        Order far = new Order(UUID.randomUUID(), null, null, 1, null, AssemblyQueue.From.PLAYER, 5);
        assertFalse(far.last());
        assertEquals(4, new Order(UUID.randomUUID(), null, null, 4, null, AssemblyQueue.From.PLAYER, 0).goal(), "It never stops before its next step");
    }

    @Test
    void theOneThatWaitsComesFirst() {
        AssemblyQueue queue = new AssemblyQueue();
        for (int i = 0; i < AssemblyQueue.MAX; i++) {
            queue.add(order(1));
        }
        Order begun = order(2);
        queue.addFirst(begun);
        assertSame(begun, queue.orders().getFirst(), "It is never lost, not even in a full line");
        assertEquals(AssemblyQueue.MAX + 1, queue.size());
    }
}
