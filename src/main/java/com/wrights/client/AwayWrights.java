package com.wrights.client;

import javax.annotation.Nullable;

import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.drone.AssemblyTransfers.AwayList;
import com.wrights.drone.CraftDeliveries.Hangar;
import com.wrights.network.UpgradePayloads;

/** The wrights of the port a screen shows that are in assemblers, as the server last told. */
public final class AwayWrights {
    @Nullable
    private static Hangar port;
    @Nullable
    private static AwayList list;

    private AwayWrights() {
    }

    /** Asks the server again. For when a port is opened, and about once a second while it is open. */
    public static void ask(Hangar home) {
        PacketDistributor.sendToServer(new UpgradePayloads.AwayAsk(home));
    }

    /** The last answer for that port, or null until one has come. */
    @Nullable
    public static AwayList of(Hangar home) {
        return home.equals(port) ? list : null;
    }

    public static void accept(Hangar home, AwayList answer) {
        port = home;
        list = answer;
    }
}
