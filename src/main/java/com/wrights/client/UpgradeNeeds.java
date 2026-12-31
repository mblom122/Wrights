package com.wrights.client;

import java.util.UUID;

import javax.annotation.Nullable;


import com.wrights.drone.Loadout;
import com.wrights.drone.Swarm;
import com.wrights.drone.UpgradeCheck;
import com.wrights.network.UpgradePayloads;
import com.wrights.platform.client.ToServer;

/** What the wright shown in a port lacks for its next tier. The server is asked once for each wright that is shown. */
public final class UpgradeNeeds {
    @Nullable
    private static UUID unit;
    @Nullable
    private static Loadout parts;
    @Nullable
    private static UpgradeCheck check;

    private UpgradeNeeds() {
    }

    /** Forgets the answer, for when a port is opened. */
    static void reset() {
        unit = null;
        parts = null;
        check = null;
    }

    /** The answer for that wright, or null until it has come. Asks when it is another wright than last time, or its parts have changed. */
    @Nullable
    static UpgradeCheck of(Swarm.Unit shown) {
        if (!shown.id().equals(unit) || !shown.parts().equals(parts)) {
            unit = shown.id();
            parts = shown.parts();
            check = null;
            ToServer.send(new UpgradePayloads.Ask(unit, parts));
        }
        return check;
    }

    public static void accept(UUID about, UpgradeCheck answer) {
        if (about.equals(unit)) {
            check = answer;
        }
    }
}
