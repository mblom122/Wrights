package com.wrights.logistics;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.GlobalPos;
import net.minecraft.world.item.Item;

/**
 * What the trips under way have spoken for: items waiting in a source chest for a wright that is coming,
 * and room in a target chest for items that are on their way. It is read from the trips themselves, so a
 * trip that ends, fails or times out lets go of both the moment it is removed.
 */
public final class Reservation {
    private Reservation() {
    }

    /** Items of this kind in the chest that a wright is on its way to pick up. */
    public static int taken(Collection<HaulTrip> trips, GlobalPos source, Item item) {
        int total = 0;
        for (HaulTrip trip : trips) {
            if (trip.phase() == HaulTrip.Phase.TO_SOURCE && trip.item() == item && trip.source().equals(source)) {
                total += trip.count();
            }
        }
        return total;
    }

    /** Items of this kind that are on their way into the chest. */
    public static int incoming(Collection<HaulTrip> trips, GlobalPos target, Item item) {
        int total = 0;
        for (HaulTrip trip : trips) {
            if (trip.item() != item) {
                continue;
            }
            if (trip.phase() == HaulTrip.Phase.BACK) {
                total += trip.source().equals(target) ? trip.carried() : 0;
            } else if (trip.target().equals(target)) {
                total += trip.phase() == HaulTrip.Phase.TO_SOURCE ? trip.count() : trip.carried();
            }
        }
        return total;
    }

    /** True while a trip has this wright out. */
    public static boolean flying(Collection<HaulTrip> trips, java.util.UUID unit) {
        for (HaulTrip trip : trips) {
            if (trip.unit().equals(unit)) {
                return true;
            }
        }
        return false;
    }

    /** The same for many questions at once: the trips are gone through one time. It is old as soon as a trip changes. */
    static final class Book {
        private final Map<GlobalPos, Map<Item, Integer>> taken = new HashMap<>();
        private final Map<GlobalPos, Map<Item, Integer>> incoming = new HashMap<>();
        private final Set<UUID> flying = new HashSet<>();

        Book(Collection<HaulTrip> trips) {
            for (HaulTrip trip : trips) {
                flying.add(trip.unit());
                if (trip.phase() == HaulTrip.Phase.TO_SOURCE) {
                    add(taken, trip.source(), trip.item(), trip.count());
                    add(incoming, trip.target(), trip.item(), trip.count());
                } else {
                    add(incoming, trip.phase() == HaulTrip.Phase.BACK ? trip.source() : trip.target(), trip.item(), trip.carried());
                }
            }
        }

        private static void add(Map<GlobalPos, Map<Item, Integer>> book, GlobalPos chest, Item item, int count) {
            if (count > 0) {
                book.computeIfAbsent(chest, at -> new HashMap<>()).merge(item, count, Integer::sum);
            }
        }

        int taken(GlobalPos source, Item item) {
            return taken.getOrDefault(source, Map.of()).getOrDefault(item, 0);
        }

        int incoming(GlobalPos target, Item item) {
            return incoming.getOrDefault(target, Map.of()).getOrDefault(item, 0);
        }

        /** All that wrights are on their way to take from there, by kind. */
        Map<Item, Integer> taken(GlobalPos source) {
            return taken.getOrDefault(source, Map.of());
        }

        /** All that is on its way there, by kind. */
        Map<Item, Integer> incoming(GlobalPos target) {
            return incoming.getOrDefault(target, Map.of());
        }

        boolean flying(UUID unit) {
            return flying.contains(unit);
        }

        /**
         * How many more of the item fit when everything on its way has come. Another kind that is coming needs slots of
         * its own once its stacks there are full, so two wrights never count on the same empty slot.
         */
        long room(GlobalPos chest, StorageIndex.Entry held, Item item) {
            Map<Item, Integer> coming = incoming.getOrDefault(chest, Map.of());
            long slots = held.emptySlots();
            for (Map.Entry<Item, Integer> other : coming.entrySet()) {
                long over = other.getValue() - held.roomInStacks().getOrDefault(other.getKey(), 0);
                if (other.getKey() != item && over > 0) {
                    long each = (long) other.getKey().getDefaultMaxStackSize() * Math.max(1, held.stacks());
                    slots -= (over + each - 1) / each;
                }
            }
            return held.roomInStacks().getOrDefault(item, 0) + Math.max(0L, slots) * item.getDefaultMaxStackSize() * Math.max(1, held.stacks())
                    - coming.getOrDefault(item, 0);
        }
    }
}
