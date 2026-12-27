package com.wrights.dig;

import java.util.Comparator;
import java.util.List;
import java.util.function.IntUnaryOperator;
import java.util.function.ToIntBiFunction;

import org.jetbrains.annotations.Nullable;

import com.wrights.crew.CrewPick;
import com.wrights.drone.WrightTier;

/**
 * What a digging job will take, as far as that can be told before it starts. All blocks count as stone.
 *
 * @param crew      the wrights that go, in the order they are sent
 * @param each      Forge Energy for one block, on average over the crew
 * @param energy    Forge Energy for all of it, or -1 when that is not known
 * @param ticks     how long it takes without the flight, or -1 when that is not known
 * @param perSecond blocks a second for the whole crew
 */
public record DigPlan(DigMode mode, List<Digger> crew, int each, long energy, long ticks, double perSecond) {
    private static final float STONE = 1.5F;

    /** @param fortune its Fortune level or 0, @param silk 1 with Silk Touch, @param free its work costs nothing, @param chosen the player picked it to go first */
    public record Digger(String name, int rotor, int fabricator, int core, int fortune, int silk, boolean free, boolean chosen) {
        public Digger(String name, int rotor, int fabricator, int core, int fortune, int silk, boolean free) {
            this(name, rotor, fabricator, core, fortune, silk, free, false);
        }

        public int level(DigMode mode) {
            return mode == DigMode.FORTUNE ? fortune : mode == DigMode.SILK ? silk : 1;
        }
    }

    private static CrewPick.Work work(int blocks, @Nullable int[] size, float hardness) {
        // A cube when the shape is not known.
        int side = (int) Math.ceil(Math.cbrt(blocks) - 1e-9);
        return size != null ? CrewPick.Work.box(blocks, size[0], size[1], size[2], hardness) : CrewPick.Work.box(blocks, side, side, side, hardness);
    }

    /**
     * @param blocks how many blocks, or -1 when that is not known
     * @param free   the wrights without a job
     * @param limit  how many may go
     * @param price  Forge Energy for a block by the way of digging and the level, before the wright's parts count
     */
    public static DigPlan of(DigMode mode, long blocks, List<Digger> free, int limit, ToIntBiFunction<DigMode, Integer> price) {
        return of(mode, blocks, null, free, limit, price, WrightTier::actionsPerTick);
    }

    /**
     * @param size   how far it goes each way, or null when that is not known
     * @param atOnce how many blocks a build head of that tier does at a time now
     */
    public static DigPlan of(DigMode mode, long blocks, @Nullable int[] size, List<Digger> free, int limit, ToIntBiFunction<DigMode, Integer> price,
            IntUnaryOperator atOnce) {
        List<Digger> can = free.stream().filter(digger -> digger.level(mode) > 0)
                .sorted(Comparator.comparing((Digger digger) -> !digger.chosen()).thenComparing(digger -> -digger.fabricator()).thenComparing(digger -> -digger.rotor())).toList();
        List<Digger> crew = blocks <= 0 ? can.stream().limit(limit).toList()
                : CrewPick.pick(can.stream().map(digger -> new CrewPick.Hand(digger.chosen(), digger.rotor(), digger.fabricator(), 0)).toList(),
                        work((int) Math.min(blocks, Integer.MAX_VALUE), size, mode == DigMode.VOID ? 0F : STONE), limit).stream().map(can::get).toList();
        if (crew.isEmpty()) {
            return new DigPlan(mode, crew, price.applyAsInt(mode, 1), -1, -1, 0);
        }
        float hardness = mode == DigMode.VOID ? 0F : STONE;
        double speed = 0;
        double paid = 0;
        for (Digger digger : crew) {
            double mine = atOnce.applyAsInt(WrightTier.clamp(digger.fabricator())) / (double) DigSpeed.pace(hardness, digger.fabricator());
            int cost = digger.free() ? 0 : WrightTier.energyCost(price.applyAsInt(mode, digger.level(mode)), digger.rotor(), digger.fabricator(), digger.core());
            speed += mine;
            paid += mine * cost;
        }
        double each = paid / speed;
        int known = (int) Math.min(blocks, Integer.MAX_VALUE);
        return new DigPlan(mode, crew, (int) Math.round(each), known < 0 ? -1 : Math.round(each * known),
                known < 0 ? -1 : DigSpeed.jobTicks(known, hardness, crew.stream().mapToInt(Digger::fabricator).toArray(), atOnce), speed * 20);
    }
}
