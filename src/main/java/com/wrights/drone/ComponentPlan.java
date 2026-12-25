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

    /**
     * One batch that is planned.
     *
     * @param before what wrights that come before it are to get as it is. It takes none of that.
     * @param later whether it is made of parts that are still on a wright, and come off it in an earlier step
     */
    public record Making(AssemblerRecipe recipe, Map<Item, Integer> before, boolean later) {
    }

    private final List<AssemblerRecipe> all;
    private final ToIntFunction<Item> free;
    private final Predicate<Item> craftable;
    private final Predicate<Item> coming;
    private final List<AssemblerRecipe> path = new ArrayList<>();
    private Map<Item, Integer> left = new HashMap<>();
    private Map<Item, Integer> lacks = new LinkedHashMap<>();
    private Map<Item, Integer> asked = new LinkedHashMap<>();
    private final List<Making> makings = new ArrayList<>();
    private Map<Item, Integer> demand = new HashMap<>();
    /** What has come off the wright in the steps so far. */
    private Map<Item, Integer> back = new HashMap<>();
    /** What the wrights so far get as it is. */
    private final Map<Item, Integer> direct = new HashMap<>();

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
        Source source = find(item, need);
        direct.merge(item, need, Integer::sum);
        return source;
    }

    /** Adds all steps of a wright. What comes off it in one of them can be used in those after it. */
    public void wants(List<Order> steps) {
        wants(Map.of(), steps);
    }

    /** @param off what has come off it before the first of those steps, and is not among the other things yet */
    public void wants(Map<Item, Integer> off, List<Order> steps) {
        back = new HashMap<>(off);
        for (Order step : steps) {
            step.wants().forEach(this::want);
            comesOff(step.returns());
        }
        back.clear();
    }

    /** What comes off the wright in a step can be used in the next ones, until {@link #nextWright}. */
    public void comesOff(Map<Item, Integer> parts) {
        parts.forEach((item, count) -> back.merge(item, count, Integer::sum));
    }

    public void nextWright() {
        back.clear();
    }

    private Source find(Item item, int wanted) {
        int own = Math.clamp(left.computeIfAbsent(item, free::applyAsInt), 0, wanted);
        int off = Math.min(back.getOrDefault(item, 0), wanted - own);
        back.computeIfPresent(item, (same, there) -> there - off);
        int need = wanted - off;
        demand.merge(item, need, Integer::sum);
        int have = own;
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
            Map<Item, Integer> demanded = new HashMap<>(demand);
            Map<Item, Integer> onWright = new HashMap<>(back);
            int planned = makings.size();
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
            demand = demanded;
            back = onWright;
            makings.subList(planned, makings.size()).clear();
        }
        left.put(item, 0);
        (network ? asked : lacks).merge(item, need - have, Integer::sum);
        return network ? new Source(0, need - have, 0) : new Source(0, 0, need - have);
    }

    /** One batch, and before it what it takes. False when something for it is lacking. */
    private boolean make(AssemblerRecipe recipe) {
        boolean whole = true;
        path.add(recipe);
        boolean later = false;
        for (Map.Entry<Item, Integer> each : recipe.needs().entrySet()) {
            int off = back.getOrDefault(each.getKey(), 0);
            whole &= find(each.getKey(), each.getValue()).lacking() == 0;
            later |= off > back.getOrDefault(each.getKey(), 0);
        }
        path.removeLast();
        makings.add(new Making(recipe, Map.copyOf(direct), later));
        return whole;
    }

    /** The batches to make, each after those it is made of. */
    public List<AssemblerRecipe> orders() {
        return makings.stream().map(Making::recipe).toList();
    }

    public List<Making> makings() {
        return makings;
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
        return orders().stream().filter(each -> each != wanted).distinct().map(AssemblerRecipe::makes).toList();
    }

    /**
     * How many of an item are left for a new order.
     *
     * @param have in the assembler and the storage network together
     */
    public static int free(Item item, int have, @Nullable Order job, List<Order> orders) {
        int free = have + made(job, item) - (job == null ? 0 : job.later().getOrDefault(item, 0));
        for (Order order : orders) {
            free += made(order, item) - order.all().getOrDefault(item, 0);
        }
        return free;
    }

    private static int made(@Nullable Order order, Item item) {
        return order != null && order.component() != null && !order.network() && order.component().makes().is(item) ? order.component().makes().getCount() : 0;
    }
}
