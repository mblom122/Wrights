package com.wrights.drone;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;

import javax.annotation.Nullable;

import net.minecraft.server.level.ServerPlayer;

import com.wrights.block.WrightportBlockEntity;
import com.wrights.drone.CraftDeliveries.Hangar;
import com.wrights.menu.WrightportMenu;
import com.wrights.platform.Ids;
import com.wrights.util.Messages;

/**
 * What a screen does with a wright in a port, by the wright's id. The bays may have changed since the screen was drawn, and
 * a click must never reach another wright than the one it was on. Each answers false, and tells the player, when none of the
 * wrights is in that port any more.
 */
public final class WrightActions {
    private static final Set<Integer> ACTIONS = Set.of(HangarOps.TAKE, HangarOps.SEND, HangarOps.REMOVE, HangarOps.UP, HangarOps.DOWN);

    /** Stands for the item on the player's cursor, in place of a slot of the inventory. */
    public static final int CURSOR = -1;

    private WrightActions() {
    }

    public static boolean act(ServerPlayer player, Hangar home, UUID wright, int action) {
        if (!ACTIONS.contains(action)) {
            return false;
        }
        int[] bay = bays(player, home, List.of(wright));
        if (bay.length == 0) {
            return false;
        }
        WrightportMenu menu = menu(player, home);
        if (!home.placed()) {
            HangarOps.editPort(player, home.kind(), home.index(), action, bay[0]);
        } else if (menu != null) {
            WrightportOps.apply(player, menu, action, bay[0]);
        } else {
            PlacedPortManage.edit(player, dimension(home), home.pos(), action, bay[0]);
        }
        return true;
    }

    public static boolean rename(ServerPlayer player, Hangar home, UUID wright, String name) {
        int[] bay = bays(player, home, List.of(wright));
        if (bay.length == 0) {
            return false;
        }
        WrightportMenu menu = menu(player, home);
        if (!home.placed()) {
            HangarOps.renamePort(player, home.kind(), home.index(), bay[0], name);
        } else if (menu != null) {
            WrightportOps.rename(player, menu, bay[0], name);
        } else {
            PlacedPortManage.renameUnit(player, dimension(home), home.pos(), bay[0], name);
        }
        return true;
    }

    /** Takes those of the wrights that are still there and at home. */
    public static boolean takeMarked(ServerPlayer player, Hangar home, List<UUID> wrights) {
        int[] bays = bays(player, home, wrights);
        if (bays.length == 0) {
            return false;
        }
        WrightportMenu menu = menu(player, home);
        if (!home.placed()) {
            HangarOps.batchPort(player, home.kind(), home.index(), HangarOps.TAKE_MARKED, 0, bays);
        } else if (menu != null) {
            WrightportOps.batch(player, menu, HangarOps.TAKE_MARKED, 0, bays);
        } else {
            PlacedPortManage.batch(player, dimension(home), home.pos(), HangarOps.TAKE_MARKED, 0, bays);
        }
        return true;
    }

    /**
     * Puts one item from the player's inventory in that slot of the wright. What was in the slot goes to the player. Nothing
     * changes, and the player is told why, when the wright is out, the item does not belong there or the old one finds no room.
     *
     * @param from a slot of the player's inventory, or {@link #CURSOR}
     */
    public static boolean putModule(ServerPlayer player, Hangar home, UUID wright, ModuleSlot slot, int from) {
        return change(player, home, wright, (swarm, bay) -> ModuleOps.put(player, swarm, bay, slot, from));
    }

    /** The same with one that lies in a chest or the network. */
    static boolean fetchModule(ServerPlayer player, Hangar home, UUID wright, ModuleSlot slot, net.minecraft.world.item.ItemStack wanted, ModuleStore.Source source) {
        return change(player, home, wright, (swarm, bay) -> ModuleOps.fetch(player, swarm, bay, slot, wanted, source));
    }

    /** Takes what is in that slot of the wright to the player's inventory, under the same rules. */
    public static boolean takeModule(ServerPlayer player, Hangar home, UUID wright, ModuleSlot slot) {
        return change(player, home, wright, (swarm, bay) -> ModuleOps.take(player, swarm, bay, slot));
    }

    private interface Change {
        Swarm of(Swarm swarm, int bay);
    }

    /** True when something was changed. */
    private static boolean change(ServerPlayer player, Hangar home, UUID wright, Change change) {
        int[] bay = bays(player, home, List.of(wright));
        if (bay.length == 0) {
            return false;
        }
        return change(player, home, swarm -> change.of(swarm, bay[0]));
    }

    /** Whose port that is: the player's own, or the owner of the placed one they have open. */
    static UUID owner(ServerPlayer player, Hangar home) {
        WrightportMenu menu = menu(player, home);
        return menu != null && player.level().getBlockEntity(menu.pos()) instanceof WrightportBlockEntity port && port.owner() != null ? port.owner() : player.getUUID();
    }

    /** Any change to the wrights in that port. True when something was changed. */
    static boolean change(ServerPlayer player, Hangar home, UnaryOperator<Swarm> change) {
        boolean[] changed = new boolean[1];
        UnaryOperator<Swarm> on = swarm -> {
            Swarm next = change.apply(swarm);
            changed[0] = next != swarm;
            return next;
        };
        WrightportMenu menu = menu(player, home);
        if (!home.placed()) {
            HangarOps.changePort(player, home.kind(), home.index(), on);
        } else if (menu != null) {
            WrightportOps.change(player, menu, on);
        } else {
            PlacedPortManage.change(player, dimension(home), home.pos(), on);
        }
        return changed[0];
    }

    /** The bays those wrights are in now. Tells the player when there is none. */
    private static int[] bays(ServerPlayer player, Hangar home, List<UUID> wrights) {
        WrightportMenu menu = menu(player, home);
        Swarm found;
        if (!home.placed()) {
            found = CraftDeliveries.swarmAt(player, home);
        } else if (menu != null) {
            found = player.level().getBlockEntity(menu.pos()) instanceof WrightportBlockEntity port ? port.swarm() : null;
        } else {
            found = PlacedPortManage.owned(player, dimension(home), home.pos());
        }
        Swarm swarm = found;
        Set<UUID> asked = Set.copyOf(wrights);
        int[] bays = swarm == null ? new int[0]
                : java.util.stream.IntStream.range(0, swarm.units().size()).filter(bay -> asked.contains(swarm.units().get(bay).id())).toArray();
        if (bays.length == 0) {
            Messages.actionBar(player, 0xFFFF5555, "message.wrights.wright_gone");
            if (home.placed() && menu == null) {
                PlacedPortManage.swarm(player, dimension(home), home.pos());
            }
        }
        return bays;
    }

    /** The hangar of that placed port, when the player has it open. Its rules are used then, as others may use it than the owner. */
    @Nullable
    private static WrightportMenu menu(ServerPlayer player, Hangar home) {
        return home.placed() && player.containerMenu instanceof WrightportMenu open && open.pos().equals(home.pos())
                && player.level().dimension().equals(home.dimension()) ? open : null;
    }

    private static String dimension(Hangar home) {
        return Ids.of(home.dimension()).toString();
    }
}
