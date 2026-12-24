package com.wrights.drone;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;

import org.jetbrains.annotations.Nullable;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import com.wrights.drone.AssemblyQueue.Order;
import com.wrights.recipe.AssemblerRecipe;

/**
 * Where the things come from that an Advanced Assembler needs. It uses what there is, makes the rest itself when all that
 * takes can be had, also when that has to be made first, and only then leaves it to the storage network. What none of them
 * has is lacking; it is still planned, to be made when the player brings what it takes.
 */
public final class ComponentPlan {
    /**
     * Where a number of one item comes from.
     *
     * @param made by the assembler itself
     * @param asked of the storage network, which has a pattern for it
     * @param lacking nowhere to be had
     */
    public record Source(int made, int asked, int lacking) {
        private static final Source HERE = new Source(0, 0, 0);
    }

    private final List<AssemblerRecipe> all;
    private final ToIntFunction<Item> free;
    private final Predicate<Item> craftable;
    private final Predicate<Item> coming;
    private final List<AssemblerRecipe> path = new ArrayList<>();
    private Map<Item, Integer> left = new HashMap<>();
    private Map<Item, Integer> lacks = new LinkedHashMap<>();
    private Map<Item, Integer> asked = new LinkedHashMap<>();
    private final List<AssemblerRecipe> orders = new ArrayList<>();
    private final Map<Item, Integer> demand = new HashMap<>();

    /**
     * @param all the recipes it may use by itself
     * @param free how many of an item nothing in the queue has a claim on
     * @param craftable what the storage network can make
     * @param coming what the network has already been asked to make, so the assembler does not make it too
     */
    public ComponentPlan(List<AssemblerRecipe> all, ToIntFunction<Item> free, Predicate<Item> craftable, Predicate<Item> coming) {
        this.all = all;
        this.free = free;
        this.craftable = craftable;
        this.coming = coming;
    }

    /** The plan for that many batches of a component. */
    public static ComponentPlan of(AssemblerRecipe wanted, int count, List<AssemblerRecipe> all, ToIntFunction<Item> free, Predicate<Item> craftable) {
        ComponentPlan plan = new ComponentPlan(all, free, craftable, item -> false);
        for (int i = 0; i < count; i++) {
            plan.make(wanted);
        }
        return plan;
    }

    /** Adds that many of an item to what is needed. */
    public Source want(Item item, int need) {
        demand.merge(item, need, Integer::sum);
        int have = Math.clamp(left.computeIfAbsent(item, free::applyAsInt), 0, need);
        if (have == need) {
            left.merge(item, -need, Integer::sum);
            return Source.HERE;
        }
        boolean network = craftable.test(item);
        AssemblerRecipe maker = network && coming.test(item) ? null : AssemblerRecipe.making(all, item);
        if (maker != null && !path.contains(maker)) {
            Map<Item, Integer> before = new HashMap<>(left);
            Map<Item, Integer> lacked = new LinkedHashMap<>(lacks);
            Map<Item, Integer> askedFor = new LinkedHashMap<>(asked);
            int planned = orders.size();
            boolean whole = true;
            while (left.get(item) < need) {
                whole &= make(maker);
                left.merge(item, maker.makes().getCount(), Integer::sum);
            }
            if (whole || !network) {
                left.merge(item, -need, Integer::sum);
                return whole ? new Source(need - have, 0, 0) : new Source(0, 0, need - have);
            }
            left = before;
            lacks = lacked;
            asked = askedFor;
            orders.subList(planned, orders.size()).clear();
        }
        left.put(item, 0);
        (network ? asked : lacks).merge(item, need - have, Integer::sum);
        return network ? new Source(0, need - have, 0) : new Source(0, 0, need - have);
    }

    /** One batch, and before it what it takes. False when something for it is lacking. */
    private boolean make(AssemblerRecipe recipe) {
        boolean whole = true;
        path.add(recipe);
        for (Map.Entry<Item, Integer> each : recipe.needs().entrySet()) {
            whole &= want(each.getKey(), each.getValue()).lacking() == 0;
        }
        path.removeLast();
        orders.add(recipe);
        return whole;
    }

    /** The batches to make, each after those it is made of. */
    public List<AssemblerRecipe> orders() {
        return orders;
    }

    /** All that has been wanted of each item, also for what is made first. */
    public Map<Item, Integer> demand() {
        return demand;
    }

    /** What is missing and has to come from the player. */
    public Map<Item, Integer> lacks() {
        return lacks;
    }

    /** What the storage network is left to make. */
    public Map<Item, Integer> asked() {
        return asked;
    }

    /** The other components that are made first, each once. */
    public List<ItemStack> first(AssemblerRecipe wanted) {
        return orders.stream().filter(each -> each != wanted).distinct().map(AssemblerRecipe::makes).toList();
    }

    /**
     * How many of an item are left for a new order.
     *
     * @param have in the assembler and the storage network together
     */
    public static int free(Item item, int have, @Nullable Order job, List<Order> orders) {
        int free = have + made(job, item);
        for (Order order : orders) {
            free += made(order, item) - order.wants().getOrDefault(item, 0);
        }
        return free;
    }

    private static int made(@Nullable Order order, Item item) {
        return order != null && order.component() != null && !order.network() && order.component().makes().is(item) ? order.component().makes().getCount() : 0;
    }
}
