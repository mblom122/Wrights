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
    /** Storage networks get no more places than this, so that there is always room for the player's own orders. */
    public static final int NETWORK_MAX = MAX / 2;

    /** Who wants an order done. */
    public enum From {
        PLAYER,
        /** The assembler itself, for a wright in line. Such an order is never in the queue. */
        ASSEMBLER,
        /** A storage network that brought what it takes. The order holds that, and what it makes goes out again. */
        NETWORK,
        /** The assembler itself, to keep a number in stock. Such an order is never in the queue. */
        STOCK
    }

    /**
     * One wright to build or take up a tier, or one batch of a component. While it is here, the wright is nowhere else.
     *
     * @param wright the wright to work on, or null for a new one
     * @param home the port it was sent from and goes back to, or null when it was put in by hand
     * @param target the tier of the finished wright, or 0 for a component
     * @param component what is made instead of a wright, or null
     * @param goal the tier it is to have in the end. After each step the same order goes on with the wright as it is then.
     */
    public record Order(UUID id, @Nullable ItemStack wright, @Nullable CraftDeliveries.Hangar home, int target, @Nullable AssemblerRecipe component, From from, int goal) {
        public Order {
            goal = Math.max(goal, target);
        }

        public Order(UUID id, @Nullable ItemStack wright, @Nullable CraftDeliveries.Hangar home, int target, @Nullable AssemblerRecipe component, From from) {
            this(id, wright, home, target, component, from, target);
        }

        public Order(UUID id, @Nullable ItemStack wright, @Nullable CraftDeliveries.Hangar home, int target, @Nullable AssemblerRecipe component) {
            this(id, wright, home, target, component, From.PLAYER);
        }

        /** Whether the assembler makes it by itself. */
        public boolean own() {
            return from == From.ASSEMBLER || from == From.STOCK;
        }

        /** Whether it is made only to keep a number in stock. */
        public boolean forStock() {
            return from == From.STOCK;
        }

        public boolean network() {
            return from == From.NETWORK;
        }

        /** What came with it. */
        public Map<Item, Integer> holds() {
            return network() ? component.needs() : Map.of();
        }

        public Order(UUID id, @Nullable ItemStack wright, @Nullable CraftDeliveries.Hangar home, int target) {
            this(id, wright, home, target, null);
        }

        /** The items it takes from the assembler. */
        public Map<Item, Integer> wants() {
            if (network()) {
                return Map.of();
            }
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

        /** The parts that come off its wright in this step. */
        public Map<Item, Integer> returns() {
            Map<Item, Integer> out = new LinkedHashMap<>();
            if (component == null && wright != null) {
                Loadout before = WrightItem.parts(wright);
                int[] returns = AssemblyPlan.returns(before, target);
                for (PartSlot part : PartSlot.values()) {
                    if (returns[part.ordinal()] > 0) {
                        out.put(part.item(before.tier(part)), returns[part.ordinal()]);
                    }
                }
            }
            return out;
        }

        /** Whether the wright is finished after this step. */
        public boolean last() {
            return target >= goal;
        }

        /** What it goes on as when this step is done. */
        public Order next(ItemStack built) {
            return new Order(id, built, home, target + 1, component, from, goal);
        }

        /** Itself, and what it will be in each step after this one. */
        public List<Order> steps() {
            List<Order> out = new ArrayList<>(List.of(this));
            while (!out.getLast().last()) {
                out.add(out.getLast().next(WrightItem.tierStack(out.getLast().target())));
            }
            return out;
        }

        /** The items it takes in all its steps, without what comes off the wright on the way. */
        public Map<Item, Integer> all() {
            return sum(steps());
        }

        /** The same without this step. */
        public Map<Item, Integer> later() {
            return sum(steps().subList(1, goal - target + 1));
        }

        private static Map<Item, Integer> sum(List<Order> steps) {
            Map<Item, Integer> out = new LinkedHashMap<>();
            steps.forEach(step -> step.wants().forEach((item, count) -> out.merge(item, count, Integer::sum)));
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

    /** Puts one that has been begun back in front of the others. It has kept its place, so there is always room. */
    public void addFirst(Order order) {
        orders.addFirst(order);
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
