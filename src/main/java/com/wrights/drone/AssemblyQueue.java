package com.wrights.drone;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import com.wrights.item.WrightItem;
import com.wrights.recipe.AssemblerRecipe;

/** What an Advanced Assembler has been asked to make, oldest first. Knows nothing of the world. */
public final class AssemblyQueue {
    public static final int MAX = 16;

    /**
     * One wright to build or take up a tier, or one batch of a component. While it is here, the wright is nowhere else.
     *
     * @param wright the wright to work on, or null for a new one
     * @param home the port it was sent from and goes back to, or null when it was put in by hand
     * @param target the tier of the finished wright, or 0 for a component
     * @param component what is made instead of a wright, or null
     */
    public record Order(UUID id, @Nullable ItemStack wright, @Nullable CraftDeliveries.Hangar home, int target, @Nullable AssemblerRecipe component) {
        public Order(UUID id, @Nullable ItemStack wright, @Nullable CraftDeliveries.Hangar home, int target) {
            this(id, wright, home, target, null);
        }

        /** The items it takes. */
        public Map<Item, Integer> wants() {
            if (component != null) {
                return component.needs();
            }
            Map<Item, Integer> out = new LinkedHashMap<>();
            int[] needs = AssemblyPlan.needs(wright == null ? null : WrightItem.parts(wright), target);
            for (PartSlot part : PartSlot.UPGRADE_ORDER) {
                if (needs[part.ordinal()] > 0) {
                    out.put(part.item(target), needs[part.ordinal()]);
                }
            }
            return out;
        }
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
