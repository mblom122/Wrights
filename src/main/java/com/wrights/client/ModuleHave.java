package com.wrights.client;

import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.drone.CraftDeliveries.Hangar;
import com.wrights.drone.ModuleSlot;
import com.wrights.drone.ModuleStore.Found;
import com.wrights.network.UpgradePayloads;

/** The modules the player has for the wrights of the port a screen shows, as the server last counted them. */
public final class ModuleHave {
    @Nullable
    private static Hangar port;
    private static List<Found> found = List.of();

    private ModuleHave() {
    }

    /** Asks the server to count again. For when a port is opened, and about once a second while it is open. */
    static void ask(Hangar home) {
        PacketDistributor.sendToServer(new UpgradePayloads.ModulesAsk(home));
    }

    public static void accept(Hangar home, List<Found> answer) {
        port = home;
        found = List.copyOf(answer);
    }

    /** What can go in that place instead of what is there, the best first, or null until the server has counted. */
    @Nullable
    static List<ModulePick.Have> of(Hangar home, ModuleSlot slot, ItemStack now) {
        return !home.equals(port) ? null : found.stream().filter(one -> one.slot() == slot && !ItemStack.isSameItemSameComponents(one.one(), now))
                .map(one -> new ModulePick.Have(one.one().getHoverName(), WrightModuleRow.picture(one.one()), one.one(), one.bag(), one.chest(), one.net())).toList();
    }
}
