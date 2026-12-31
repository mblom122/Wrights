package com.wrights.drone;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import com.wrights.item.WrightModuleItem;
import com.wrights.platform.Players;
import com.wrights.research.Research;
import com.wrights.util.Messages;

/** Modules without a screen: right-click with one fits it to a wright of the worn Personal Wrightport, and sneaking takes one back. */
public final class ModuleHand {
    private static final int WARN = 0xFFFF5555;

    private ModuleHand() {
    }

    /** Fits the held module to the wright of the highest tier that is at home with that slot empty. */
    public static boolean fit(ServerPlayer player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        if (!(held.getItem() instanceof WrightModuleItem module) || Research.refuse(player, module.kind().research())) {
            return false;
        }
        ModuleSlot slot = module.kind().slot();
        // A copy, as the module may leave the hand.
        Component name = held.getHoverName().copy();
        return on(player, wright -> !wright.has(slot), true, "message.wrights.module_no_free", (home, unit) ->
                WrightActions.putModule(player, home, unit.id(), slot, hand == InteractionHand.MAIN_HAND ? Players.slot(player.getInventory()) : Inventory.SLOT_OFFHAND),
                "message.wrights.module_fitted", name);
    }

    /** Takes a module of the held kind from the wright of the lowest tier that is at home with one. */
    public static boolean unfit(ServerPlayer player, ItemStack held) {
        if (!(held.getItem() instanceof WrightModuleItem module)) {
            return false;
        }
        return on(player, wright -> wright.has(module), false, "message.wrights.module_none_fitted", (home, unit) ->
                WrightActions.takeModule(player, home, unit.id(), module.kind().slot()), "message.wrights.module_taken", held.getHoverName().copy());
    }

    /** Takes everything out of the slots of one wright held as an item. All of it finds room, or nothing is changed. */
    public static boolean empty(ServerPlayer player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        WrightModules modules = WrightModules.of(held);
        if (modules.isEmpty()) {
            return false;
        }
        Inventory inventory = player.getInventory();
        List<ItemStack> out = java.util.Arrays.stream(ModuleSlot.values()).filter(modules::has).map(slot -> modules.in(slot).copy()).toList();
        ItemStack wright = held.copyWithCount(1);
        WrightModules.NONE.write(wright);
        // Counted as if none of it could join a stack.
        long free = Players.items(inventory).stream().filter(ItemStack::isEmpty).count();
        if (free < out.size() + (held.getCount() > 1 ? 1 : 0)) {
            Messages.actionBar(player, WARN, "message.wrights.inv_no_space");
            return false;
        }
        if (held.getCount() > 1) {
            held.shrink(1);
            inventory.add(wright);
        } else {
            player.setItemInHand(hand, wright);
        }
        out.forEach(inventory::add);
        Messages.actionBar(player, "message.wrights.module_emptied");
        return true;
    }

    private interface Move {
        boolean with(CraftDeliveries.Hangar home, Swarm.Unit unit);
    }

    private static boolean on(ServerPlayer player, java.util.function.Predicate<WrightModules> which, boolean highest, String none, Move move, String done, Component module) {
        ItemStack port = Wrightports.worn(player);
        WrightportPlaces.Spot spot = WrightportPlaces.find(player, port);
        if (spot == null) {
            Messages.actionBar(player, WARN, "message.wrights.module_no_port");
            return false;
        }
        Comparator<Swarm.Unit> tier = Comparator.comparingInt(unit -> unit.parts().topTier());
        List<Swarm.Unit> units = Swarm.from(port).units();
        Optional<Swarm.Unit> found = units.stream().filter(unit -> which.test(WrightModules.of(unit)) && !ManageLock.away(player, unit.id()))
                .min(highest ? tier.reversed() : tier);
        if (found.isEmpty()) {
            Messages.actionBar(player, WARN, none);
            return false;
        }
        Swarm.Unit unit = found.get();
        if (!move.with(CraftDeliveries.Hangar.personal(player.getUUID(), spot.kind(), spot.index()), unit)) {
            return false;
        }
        Messages.actionBar(player, done, module, unit.title(units.indexOf(unit) + 1));
        return true;
    }
}
