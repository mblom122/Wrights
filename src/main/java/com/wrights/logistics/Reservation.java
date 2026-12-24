package com.wrights.logistics;

import java.util.Collection;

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
}
