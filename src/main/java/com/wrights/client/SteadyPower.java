package com.wrights.client;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.Util;

import com.wrights.drone.Swarm;
import com.wrights.drone.WrightHomes;

/**
 * Which wrights the pages show as without power. A weak source and a wright at work make the energy of a port go up and down
 * around the price of a block, many times in a second. So one that had no power is shown so until it has had power for a while.
 */
final class SteadyPower {
    static final long WAIT = 3000;
    /** When each was last without power. */
    private static final Map<UUID, Long> LACKED = new HashMap<>();

    private SteadyPower() {
    }

    static Set<UUID> of(WrightHomes.Nearby near) {
        Set<UUID> without = new HashSet<>();
        for (Swarm.Unit unit : near.units()) {
            if (lacks(unit.id(), near.unpowered().contains(unit.id()))) {
                without.add(unit.id());
            }
        }
        return without;
    }

    static boolean lacks(UUID wright, boolean now) {
        return lacks(wright, now, Util.getMillis());
    }

    static boolean lacks(UUID wright, boolean now, long millis) {
        if (now) {
            LACKED.put(wright, millis);
            return true;
        }
        Long last = LACKED.get(wright);
        if (last != null && millis - last >= WAIT) {
            LACKED.remove(wright);
            last = null;
        }
        return last != null;
    }
}
