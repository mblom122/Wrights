package com.wrights.drone;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToIntFunction;

import org.jetbrains.annotations.Nullable;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import com.wrights.drone.AssemblyQueue.Order;
import com.wrights.recipe.AssemblerRecipe;

/**
 * What goes into the queue for a component: also those it is made of that are missing and that the assembler can make, each
 * before what it is for.
 *
 * @param orders in the order they are to be made
 * @param lacks what is missing and has to come from the player
 */
public record ComponentPlan(List<AssemblerRecipe> orders, Map<Item, Integer> lacks) {
    /** What there is of an item that the storage network can make. */
    private static final int ENOUGH = Integer.MAX_VALUE / 2;

    /** @param free how many of an item nothing in the queue has a claim on */
    public static ComponentPlan of(AssemblerRecipe wanted, int count, List<AssemblerRecipe> all, ToIntFunction<Item> free) {
        ComponentPlan plan = new ComponentPlan(new ArrayList<>(), new LinkedHashMap<>());
        Map<Item, Integer> left = new HashMap<>();
        for (int i = 0; i < count; i++) {
            plan.make(wanted, all, free, left, new ArrayList<>());
        }
        return plan;
    }

    private void make(AssemblerRecipe recipe, List<AssemblerRecipe> all, ToIntFunction<Item> free, Map<Item, Integer> left, List<AssemblerRecipe> path) {
        path.add(recipe);
        recipe.needs().forEach((item, need) -> {
            left.computeIfAbsent(item, free::applyAsInt);
            AssemblerRecipe maker = AssemblerRecipe.making(all, item);
            while (left.get(item) < need && maker != null && !path.contains(maker)) {
                make(maker, all, free, left, path);
                left.merge(item, maker.makes().getCount(), Integer::sum);
            }
            int short_ = need - Math.max(0, left.get(item));
            if (short_ > 0) {
                lacks.merge(item, short_, Integer::sum);
            }
            left.put(item, Math.max(0, left.get(item) - need));
        });
        path.remove(recipe);
        orders.add(recipe);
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
    public static int free(Item item, int have, boolean craftable, @Nullable Order job, List<Order> orders) {
        if (craftable) {
            return ENOUGH;
        }
        int free = have + made(job, item);
        for (Order order : orders) {
            free += made(order, item) - order.wants().getOrDefault(item, 0);
        }
        return free;
    }

    private static int made(@Nullable Order order, Item item) {
        return order != null && order.component() != null && order.component().makes().is(item) ? order.component().makes().getCount() : 0;
    }
}
