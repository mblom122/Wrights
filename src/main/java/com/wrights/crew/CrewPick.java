package com.wrights.crew;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToDoubleFunction;

import com.wrights.WrightsConfig;
import com.wrights.dig.DigSpeed;
import com.wrights.drone.WrightTier;

/**
 * How many of the wrights that may go are sent. The first in the order always goes, and the next ones only while there
 * is more work than those before them can do at the same time, and only when the job ends sooner with them.
 */
public final class CrewPick {
    /** Blocks from one stop to the next. */
    private static final int STEP = 3;

    /** @param chosen the player picked it, so it goes before others, @param away blocks from its home to the work */
    public record Hand(boolean chosen, int rotor, int fabricator, double away) {
    }

    /**
     * @param blocks   how many
     * @param needs    of those, how many need at least that build head, by its tier. The rest is for all
     * @param stops    the places to stand, for one that reaches all it can from each
     * @param lanes    how many can work side by side
     * @param hardness of a block to dig on average, or 0 for work that takes no time
     * @param reach    the most blocks from one stop
     */
    public record Work(int blocks, int[] needs, int stops, int lanes, float hardness, int reach) {
        public static Work box(int blocks, int sizeX, int sizeY, int sizeZ, float hardness) {
            return new Work(blocks, new int[WrightTier.APEX + 1], CrewPick.stops(blocks, sizeX, sizeY, sizeZ), Math.max(1, Math.max(sizeX, sizeZ)), hardness,
                    WrightsConfig.placeAoeCapacity(sizeX, sizeY, sizeZ));
        }

        /** What is left of it when so many blocks are. */
        public Work left(int blocks) {
            if (blocks >= this.blocks) {
                return this;
            }
            int[] needs = new int[this.needs.length];
            for (int tier = 0; tier < needs.length; tier++) {
                needs[tier] = (int) Math.ceilDiv((long) this.needs[tier] * blocks, this.blocks);
            }
            return new Work(blocks, needs, Math.max(1, (int) Math.ceilDiv((long) stops * blocks, this.blocks)), lanes, hardness, reach);
        }

        /** The blocks that need that build head or a better one. */
        private int from(int tier) {
            int sum = 0;
            for (int need = tier; need < needs.length; need++) {
                sum += needs[need];
            }
            return sum;
        }

        /** The blocks some build head up to that one can take. */
        private int upTo(int tier) {
            return tier < 0 ? 0 : blocks - from(tier + 1);
        }
    }

    private CrewPick() {
    }

    static int stops(int blocks, int sizeX, int sizeY, int sizeZ) {
        long stops = 1;
        for (int size : new int[] {sizeX, sizeY, sizeZ}) {
            stops *= Math.ceilDiv(Math.max(1, size), STEP);
        }
        return (int) Math.min(Math.max(1, blocks), stops);
    }

    /**
     * Which of them go.
     *
     * @param hands in the order they are asked
     * @param limit no more than this
     * @return their places in the list
     */
    public static List<Integer> pick(List<Hand> hands, Work work, int limit) {
        List<Integer> picked = new ArrayList<>();
        int best = hands.stream().mapToInt(hand -> WrightTier.clamp(hand.fabricator)).max().orElse(0);
        for (int at = 0; at < hands.size() && picked.size() < Math.min(limit, work.lanes); at++) {
            Hand hand = hands.get(at);
            if (work.upTo(WrightTier.clamp(hand.fabricator)) <= 0) {
                continue;
            }
            picked.add(at);
            if (enough(of(hands, picked), work, best, one -> perStop(one, work))) {
                break;
            }
        }
        // From the last one: does it end as soon without it?
        long time = ticks(of(hands, picked), work, best);
        for (int at = picked.size() - 1; at > 0; at--) {
            if (hands.get(picked.get(at)).chosen) {
                continue;
            }
            List<Integer> fewer = new ArrayList<>(picked);
            fewer.remove(at);
            if (ticks(of(hands, fewer), work, best) == time) {
                picked = fewer;
            }
        }
        return picked;
    }

    private static List<Hand> of(List<Hand> hands, List<Integer> places) {
        return places.stream().map(hands::get).toList();
    }

    /** Blocks it takes from one place, on average. */
    private static double perStop(Hand hand, Work work) {
        int most = Math.min(work.reach, WrightTier.actionsPerTick(hand.fabricator));
        return Math.min(most, work.blocks / (double) work.stops);
    }

    /** Ticks until they are done with all that they can take between them, the flight out included. */
    static long ticks(List<Hand> hands, Work work) {
        return ticks(hands, work, hands.stream().mapToInt(hand -> WrightTier.clamp(hand.fabricator)).max().orElse(0));
    }

    private static long ticks(List<Hand> hands, Work work, int best) {
        long low = 0;
        long high = 1L << 40;
        while (low < high) {
            long middle = (low + high) / 2;
            if (enough(hands, work, best, hand -> by(hand, work, middle))) {
                high = middle;
            } else {
                low = middle + 1;
            }
        }
        return low;
    }

    /** Whether they take all that the best build head can. What needs a good one has to be done by those that have it. */
    private static boolean enough(List<Hand> hands, Work work, int best, ToDoubleFunction<Hand> takes) {
        for (int tier = 0; tier <= best; tier++) {
            double can = 0;
            for (Hand hand : hands) {
                if (WrightTier.clamp(hand.fabricator) >= tier) {
                    can += takes.applyAsDouble(hand);
                }
            }
            if (can < work.upTo(best) - work.upTo(tier - 1) - 1e-6) {
                return false;
            }
        }
        return true;
    }

    /** How many blocks one has done by then. */
    private static double by(Hand hand, Work work, long ticks) {
        double fly = WrightTier.flyClose(hand.rotor);
        long there = (long) Math.ceil(hand.away / fly);
        long hop = (long) Math.ceil(STEP / fly);
        long stop = Math.max(1, DigSpeed.ticks(work.hardness, hand.fabricator));
        return ticks < there + stop ? 0 : (ticks - there + hop) / (stop + hop) * perStop(hand, work);
    }
}
