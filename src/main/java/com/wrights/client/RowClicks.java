package com.wrights.client;

import java.util.HashMap;
import java.util.Map;
import java.util.function.LongSupplier;

import org.jetbrains.annotations.Nullable;

/** Clicks on rows that can move while the player looks: none hits another row than the one that was meant, and what cannot be taken back asks first. */
final class RowClicks {
    /** How long a button keeps asking "are you sure". */
    static final long ASK_MILLIS = 4000;
    /** A row that slid in under the mouse takes no click for this long. */
    static final long MOVED_MILLIS = 500;

    private final LongSupplier clock;
    @Nullable
    private Object asked;
    private long askedAt;
    private Map<?, Integer> places = Map.of();
    private final Map<Object, Long> moved = new HashMap<>();
    private boolean seen;

    RowClicks(LongSupplier clock) {
        this.clock = clock;
    }

    /** Called each time the rows are listed, with a number for the place of each. */
    void shown(Map<?, Integer> next) {
        long now = clock.getAsLong();
        next.forEach((id, place) -> {
            if (seen && !place.equals(places.get(id))) {
                moved.put(id, now);
            }
        });
        moved.keySet().retainAll(next.keySet());
        places = next;
        seen = true;
    }

    boolean steady(Object id) {
        Long at = moved.get(id);
        return at == null || clock.getAsLong() - at > MOVED_MILLIS;
    }

    /** Does it only when the row has stood still for a moment. */
    Runnable steady(Object id, Runnable click) {
        return () -> {
            if (steady(id)) {
                click.run();
            }
        };
    }

    /** True at the second click. The first one asks. */
    boolean sure(Object id) {
        if (asking(id)) {
            asked = null;
            return true;
        }
        asked = id;
        askedAt = clock.getAsLong();
        return false;
    }

    /** It asked about this one and waits for the second click. */
    boolean asking(Object id) {
        return id.equals(asked) && clock.getAsLong() - askedAt <= ASK_MILLIS;
    }
}
