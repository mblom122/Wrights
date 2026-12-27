package com.wrights.client;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToLongFunction;

import org.jetbrains.annotations.Nullable;

import com.wrights.blueprint.ShapeMaterials.FillMode;

/**
 * How many of each block a job takes, and what is missing.
 *
 * @param counts what each block is needed for; when {@code any} they stand in for each other
 */
record BlockNeed<T>(Map<T, Long> counts, long blocks, boolean any) {
    record Part<T>(T item, int weight) {
    }

    /** @param only the one block that is missing, or null when it is none or several */
    record Missing<T>(long blocks, @Nullable T only) {
    }

    static <T> BlockNeed<T> of(List<Part<T>> parts, FillMode mode, long blocks) {
        Map<T, Long> counts = new LinkedHashMap<>();
        long weights = 0;
        for (Part<T> part : parts) {
            weights += mode == FillMode.RANDOM ? Math.max(1, part.weight()) : 1;
        }
        long before = 0;
        long given = 0;
        for (Part<T> part : parts) {
            before += mode == FillMode.RANDOM ? Math.max(1, part.weight()) : 1;
            // Rounded on the running sum, so the parts always add up to the whole.
            long until = Math.round(blocks * (double) before / weights);
            counts.merge(part.item(), until - given, Long::sum);
            given = until;
        }
        return new BlockNeed<>(counts, parts.isEmpty() ? 0 : blocks, mode == FillMode.PRIORITY);
    }

    Missing<T> missing(ToLongFunction<T> have) {
        if (counts.isEmpty()) {
            return new Missing<>(0, null);
        }
        if (any) {
            long all = 0;
            for (T item : counts.keySet()) {
                all += have.applyAsLong(item);
            }
            long lack = Math.max(0, blocks - all);
            return new Missing<>(lack, lack == 0 ? null : counts.keySet().iterator().next());
        }
        long lack = 0;
        int kinds = 0;
        T only = null;
        for (Map.Entry<T, Long> entry : counts.entrySet()) {
            long lacks = Math.max(0, entry.getValue() - have.applyAsLong(entry.getKey()));
            if (lacks > 0) {
                lack += lacks;
                kinds++;
                only = entry.getKey();
            }
        }
        return new Missing<>(lack, kinds == 1 ? only : null);
    }

    /** About how long the job takes, or -1 when that cannot be told. {@code perTick} is what one wright places each tick. */
    static int seconds(long blocks, int wrights, double perTick) {
        if (blocks < 0 || wrights <= 0) {
            return -1;
        }
        // The flight there and home counts too, whatever the size of the job.
        return 2 + (int) Math.min(359_999, Math.ceil(blocks / (20.0 * wrights * Math.max(0.05, perTick))));
    }
}
