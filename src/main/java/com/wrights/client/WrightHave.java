package com.wrights.client;

import java.util.Arrays;
import java.util.List;

import javax.annotation.Nullable;

import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.drone.CraftDeliveries.Hangar;
import com.wrights.drone.ModuleSlot;
import com.wrights.drone.WrightModules;
import com.wrights.item.WrightItem;
import com.wrights.network.UpgradePayloads;

/** The wrights the player can put into the port a screen shows, as the server last counted them. */
public final class WrightHave {
    @Nullable
    private static Hangar port;
    private static WrightPick.Stock stock = new WrightPick.Stock(List.of(), 0, 0);

    private WrightHave() {
    }

    /** Asks the server to count again. For when the list opens, and about once a second while it is open. */
    static void ask(Hangar home) {
        PacketDistributor.sendToServer(new UpgradePayloads.WrightsAsk(home));
    }

    public static void accept(UpgradePayloads.WrightsAnswer answer) {
        port = answer.home();
        stock = new WrightPick.Stock(answer.found().stream().map(each -> {
            WrightModules modules = WrightModules.of(each.one());
            return new WrightPick.Have(WrightItem.nameOf(each.one()), WrightItem.parts(each.one()),
                    Arrays.stream(ModuleSlot.values()).filter(modules::has).map(slot -> new WrightPick.Module(modules.in(slot).getHoverName(), WrightModuleRow.picture(modules.in(slot)))).toList(),
                    each.one(), each.bag(), each.chest(), each.net());
        }).toList(), answer.left(), answer.most());
    }

    /** Null until the server has counted. */
    @Nullable
    static WrightPick.Stock of(Hangar home) {
        return home.equals(port) ? stock : null;
    }
}
