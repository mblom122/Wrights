package com.wrights.energy;

import javax.annotation.Nullable;

import net.minecraft.world.entity.player.Player;

import com.wrights.WrightsConfig;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightTier;
import com.wrights.item.FreeWork;

/** Whether there is power for a wright to work with. Asked by the server and by the player's screens, so both say the same. */
public final class WrightPower {
    private WrightPower() {
    }

    /**
     * True when it could not even pay for the cheapest block. One from a placed port is paid by that port alone, one from the
     * port the player wears by all the energy the player carries.
     *
     * @param port the placed port it lives in, or null for one the player wears
     */
    public static boolean lacks(Player player, @Nullable WrightportBlockEntity port, Swarm.Unit unit) {
        return new Check(player).lacks(port, unit, WrightsConfig.leastEnergy());
    }

    /** Asks the same for many wrights at once, for blocks of a known price. What the player has and carries is looked up one time. */
    public static final class Check {
        private final Player player;
        @Nullable
        private Boolean free;
        private int carried = -1;

        public Check(Player player) {
            this.player = player;
        }

        /** @param base Forge Energy for one block, before the parts of the wright count */
        public boolean lacks(@Nullable WrightportBlockEntity port, Swarm.Unit unit, int base) {
            int cost = WrightTier.energyCost(base, unit.parts().rotor(), unit.parts().fabricator(), unit.parts().core());
            if (cost <= 0) {
                return false;
            }
            if (free == null) {
                free = FreeWork.of(player);
            }
            if (free) {
                return false;
            }
            if (port != null) {
                return port.energyStored() < cost;
            }
            if (carried < 0) {
                carried = PortEnergy.available(player);
            }
            return carried < cost && !FusionCore.pays(player, unit.id());
        }
    }

    /** Whether some wright of a placed port can work with the one amount of energy and not with the other. */
    public static boolean differs(Swarm swarm, int one, int other) {
        int low = Math.min(one, other);
        int high = Math.max(one, other);
        int base = WrightsConfig.leastEnergy();
        return swarm.units().stream().mapToInt(unit -> WrightTier.energyCost(base, unit.parts().rotor(), unit.parts().fabricator(), unit.parts().core()))
                .anyMatch(cost -> low < cost && cost <= high);
    }
}
