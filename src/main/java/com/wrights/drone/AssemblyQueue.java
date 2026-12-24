package com.wrights.drone;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import net.minecraft.world.item.ItemStack;

/** What an Advanced Assembler has been asked to build, oldest first. Knows nothing of the world. */
public final class AssemblyQueue {
    public static final int MAX = 16;

    /**
     * One wright to build or take up a tier. While it is here, the wright is nowhere else.
     *
     * @param wright the wright to work on, or null for a new one
     * @param home the port it was sent from and goes back to, or null when it was put in by hand
     */
    public record Order(UUID id, @Nullable ItemStack wright, @Nullable CraftDeliveries.Hangar home, int target) {
    }

    private final List<Order> orders = new ArrayList<>();

    public List<Order> orders() {
        return Collections.unmodifiableList(orders);
    }

    public int size() {
        return orders.size();
    }

    /** False when it is full or already has that order. */
    public boolean add(Order order) {
        if (orders.size() >= MAX || find(order.id()) != null) {
            return false;
        }
        orders.add(order);
        return true;
    }

    /** The oldest order that is ready. One that waits does not hold up those after it. */
    @Nullable
    public Order next(Predicate<Order> ready) {
        for (Order order : orders) {
            if (ready.test(order)) {
                return order;
            }
        }
        return null;
    }

    /** Takes an order out and hands it over with the wright in it, or null when there is no such order. */
    @Nullable
    public Order cancel(UUID id) {
        Order order = find(id);
        orders.remove(order);
        return order;
    }

    @Nullable
    private Order find(UUID id) {
        return next(order -> order.id().equals(id));
    }

    public void clear() {
        orders.clear();
    }
}
