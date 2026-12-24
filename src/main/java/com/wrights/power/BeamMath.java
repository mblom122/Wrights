package com.wrights.power;

import java.util.Arrays;
import java.util.Comparator;

/** The sums of a Beam Link: who is in reach and how power is shared. No game classes here, so they can be tested on their own. */
public final class BeamMath {
    private BeamMath() {
    }

    /** Whether two blocks are within {@code range} blocks of each other, from middle to middle. */
    public static boolean inRange(int dx, int dy, int dz, int range) {
        return range > 0 && (long) dx * dx + (long) dy * dy + (long) dz * dz <= (long) range * range;
    }

    /** How far apart they are in whole blocks, rounded up: the smallest range that reaches. */
    public static int distance(int dx, int dy, int dz) {
        long square = (long) dx * dx + (long) dy * dy + (long) dz * dz;
        int whole = (int) Math.sqrt((double) square);
        while ((long) whole * whole < square) {
            whole++;
        }
        while (whole > 0 && (long) (whole - 1) * (whole - 1) >= square) {
            whole--;
        }
        return whole;
    }

    /**
     * Shares {@code amount} evenly between receivers that have room. One with less room than its share gets what it has room for,
     * and the others share the rest. The shares add up to {@code amount}, or to all the room there is when that is less.
     *
     * @param room what each receiver can take; a negative room counts as none
     */
    public static int[] share(int amount, int[] room) {
        int[] share = new int[room.length];
        if (amount <= 0 || room.length == 0) {
            return share;
        }
        Integer[] order = new Integer[room.length];
        for (int i = 0; i < order.length; i++) {
            order[i] = i;
        }
        // The smallest rooms first, so what they cannot take is known before the larger ones get theirs.
        Arrays.sort(order, Comparator.comparingInt(i -> room[i]));
        int left = amount;
        for (int k = 0; k < order.length && left > 0; k++) {
            int i = order[k];
            int rest = order.length - k;
            int even = (left + rest - 1) / rest;
            share[i] = Math.clamp(room[i], 0, even);
            left -= share[i];
        }
        return share;
    }

    public static int sum(int[] values) {
        long sum = 0;
        for (int value : values) {
            sum += value;
        }
        return (int) Math.min(Integer.MAX_VALUE, sum);
    }

    /** Forge Energy per tick, from what went through in the ticks of one second. */
    public static int perTick(long inASecond) {
        return (int) Math.min(Integer.MAX_VALUE, (inASecond + 10) / 20);
    }
}
