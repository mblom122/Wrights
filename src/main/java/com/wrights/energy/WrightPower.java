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
        int cost = WrightTier.energyCost(WrightsConfig.leastEnergy(), unit.parts().rotor(), unit.parts().fabricator(), unit.parts().core());
        if (cost <= 0 || FreeWork.of(player)) {
            return false;
        }
        return port != null ? port.energyStored() < cost : PortEnergy.available(player) < cost && !FusionCore.pays(player, unit.id());
    }

    /** A port with less than this may be out of power for some wright. */
    public static int low() {
        return WrightTier.energyCost(WrightsConfig.leastEnergy(), WrightTier.APEX, WrightTier.APEX, WrightTier.BASIC);
    }
}
