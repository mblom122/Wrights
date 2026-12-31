package com.wrights.item;

import java.util.EnumSet;
import java.util.Set;

import net.minecraft.core.NonNullList;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.crafting.RecipeType;

import com.wrights.drone.WrightportPlaces;
import com.wrights.energy.FusionCore;
import com.wrights.menu.PersonalHangarMenu;
import com.wrights.research.Research;
import com.wrights.util.Messages;
import com.wrights.platform.Players;
import com.wrights.platform.Stacks;

/**
 * What a wrightport holds besides wrights: three module slots, one fuel slot, and one
 * upgrade slot per {@link PortUpgrades.Kind}. A personal wrightport keeps these on the item, and
 * every change is made on the item itself, so the hangar screen never works on a copy that can go
 * stale. A placed Wrightport keeps the same layout in its block entity.
 */
public final class PortItems {
    public static final int MODULE_SLOTS = 3;
    /** Slot index of the fuel. */
    public static final int FUEL = MODULE_SLOTS;
    /** First upgrade slot: Energy Upgrades, then Wright Bay Upgrades. */
    public static final int UPGRADES = FUEL + 1;
    public static final int SIZE = UPGRADES + PortUpgrades.Kind.values().length;

    private static final int TIP_ADD = 0xFF6FCF97;
    private static final int TIP_TAKE = 0xFFC47A3A;
    private static final int TIP_WARN = 0xFFFF5555;

    private PortItems() {
    }

    /** Copies of the port's module and fuel stacks, by slot. Always {@link #SIZE} long. */
    public static NonNullList<ItemStack> read(ItemStack port) {
        NonNullList<ItemStack> items = NonNullList.withSize(SIZE, ItemStack.EMPTY);
        if (port == null || port.isEmpty()) {
            return items;
        }
        ItemContainerContents contents = port.get(ModDataComponents.PORT_ITEMS.get());
        if (contents != null) {
            contents.copyInto(items);
        }
        return items;
    }

    public static void write(ItemStack port, NonNullList<ItemStack> items) {
        boolean any = false;
        for (ItemStack stack : items) {
            any |= !stack.isEmpty();
        }
        if (any) {
            port.set(ModDataComponents.PORT_ITEMS.get(), ItemContainerContents.fromItems(items));
        } else {
            port.remove(ModDataComponents.PORT_ITEMS.get());
        }
        FusionCore.changed(port);
    }

    /** The kinds of module this port has. */
    public static Set<PortModuleItem.Kind> kinds(ItemStack port) {
        Set<PortModuleItem.Kind> kinds = EnumSet.noneOf(PortModuleItem.Kind.class);
        if (port == null || port.isEmpty() || !port.has(ModDataComponents.PORT_ITEMS.get())) {
            return kinds;
        }
        NonNullList<ItemStack> items = read(port);
        for (int slot = 0; slot < MODULE_SLOTS; slot++) {
            if (items.get(slot).getItem() instanceof PortModuleItem module) {
                kinds.add(module.kind());
            }
        }
        return kinds;
    }

    /** Anything a furnace burns, except a module. */
    public static boolean isFuel(ItemStack stack) {
        return stack != null && !stack.isEmpty()
                && !(stack.getItem() instanceof PortModuleItem)
                && Stacks.burnTime(stack, RecipeType.SMELTING) > 0;
    }

    /** The upgrade slot a slot index is, or null for a module or fuel slot. */
    public static PortUpgrades.Kind upgradeAt(int slot) {
        int k = slot - UPGRADES;
        return k >= 0 && k < PortUpgrades.Kind.values().length ? PortUpgrades.Kind.values()[k] : null;
    }

    /** A click on a module, fuel or upgrade slot in the hangar. Works with the stack on the cursor, like a normal slot. */
    public static void click(ServerPlayer player, int kind, int index, int slot, int button, boolean shift) {
        if (!(player.containerMenu instanceof PersonalHangarMenu menu) || menu.kind() != kind || menu.index() != index) {
            return;
        }
        ItemStack port = menu.portStack();
        if (!(port.getItem() instanceof PersonalWrightportItem) || slot < 0 || slot >= SIZE) {
            return;
        }
        NonNullList<ItemStack> items = read(port);
        PortUpgrades.Kind upgrade = upgradeAt(slot);
        boolean changed = upgrade != null
                ? clickUpgrade(player, menu, items, upgrade, button, shift)
                : slot == FUEL
                ? clickFuel(player, menu, port, items, button, shift)
                : clickModule(player, menu, port, items, slot, shift);
        if (changed) {
            write(port, items);
            if (upgrade == PortUpgrades.Kind.ENERGY && port.has(ModDataComponents.PORT_ENERGY.get())) {
                // Lowering capacity must also clamp the component read by external chargers.
                com.wrights.energy.PortEnergy.writeItem(port, com.wrights.energy.PortEnergy.itemStored(port));
            }
            WrightportPlaces.touch(player, kind, index);
            menu.broadcastChanges();
        }
    }

    private static boolean clickModule(ServerPlayer player, PersonalHangarMenu menu, ItemStack port, NonNullList<ItemStack> items, int slot, boolean shift) {
        ItemStack carried = menu.getCarried();
        ItemStack fitted = items.get(slot);
        if (carried.isEmpty()) {
            if (fitted.isEmpty()) {
                return false;
            }
            items.set(slot, ItemStack.EMPTY);
            FusionCore.removed(port, fitted);
            Messages.actionBar(player, TIP_TAKE, "message.wrights.port_module_removed", fitted.getHoverName());
            hand(player, menu, fitted, shift);
            Players.hear(player, SoundEvents.ITEM_FRAME_REMOVE_ITEM, player.getSoundSource(), 0.8F, 1.2F);
            return true;
        }
        if (!(carried.getItem() instanceof PortModuleItem module)) {
            return false;
        }
        if (Research.refuse(player, PortModuleItem.research(module.kind()))) {
            return false;
        }
        for (int other = 0; other < MODULE_SLOTS; other++) {
            if (other != slot && items.get(other).getItem() instanceof PortModuleItem same && same.kind() == module.kind()) {
                Messages.actionBar(player, TIP_WARN, "message.wrights.port_module_duplicate");
                return false;
            }
        }
        if (!fitted.isEmpty()) {
            // Swap only when the cursor holds a single module, so the old one has somewhere to go.
            if (carried.getCount() != 1) {
                return false;
            }
            items.set(slot, carried.copy());
            FusionCore.removed(port, fitted);
            menu.setCarried(fitted);
        } else {
            items.set(slot, carried.split(1));
            menu.setCarried(carried.isEmpty() ? ItemStack.EMPTY : carried);
        }
        Messages.actionBar(player, TIP_ADD, "message.wrights.port_module_fitted", items.get(slot).getHoverName());
        Players.hear(player, SoundEvents.ARMOR_EQUIP_IRON.value(), player.getSoundSource(), 0.8F, 1.4F);
        return true;
    }

    /** Takes upgrades out (left: all, right: half) or adds them up to what the player has researched. */
    private static boolean clickUpgrade(ServerPlayer player, PersonalHangarMenu menu, NonNullList<ItemStack> items, PortUpgrades.Kind kind,
            int button, boolean shift) {
        ItemStack carried = menu.getCarried();
        int slot = kind.slot();
        ItemStack fitted = items.get(slot);
        if (carried.isEmpty()) {
            if (fitted.isEmpty()) {
                return false;
            }
            int count = button == 1 ? (fitted.getCount() + 1) / 2 : fitted.getCount();
            ItemStack out = fitted.split(count);
            items.set(slot, fitted.isEmpty() ? ItemStack.EMPTY : fitted);
            hand(player, menu, out, shift);
            Players.hear(player, SoundEvents.ITEM_FRAME_REMOVE_ITEM, player.getSoundSource(), 0.8F, 1.2F);
            return true;
        }
        if (PortUpgrades.kindOf(carried) != kind) {
            return false;
        }
        int moved = fitUpgrades(player, items, kind, button == 1 ? 1 : carried.getCount());
        if (moved <= 0) {
            return false;
        }
        carried.shrink(moved);
        menu.setCarried(carried.isEmpty() ? ItemStack.EMPTY : carried);
        return true;
    }

    /**
     * Adds up to {@code wanted} upgrades of a kind to a port's slots, as many as the player's research
     * allows. Says on the action bar what happened. Returns how many went in.
     */
    public static int fitUpgrades(ServerPlayer player, NonNullList<ItemStack> items, PortUpgrades.Kind kind, int wanted) {
        int limit = PortUpgrades.limit(player, kind);
        if (limit <= 0) {
            Research.refuse(player, kind.node(1));
            return 0;
        }
        int have = PortUpgrades.count(items, kind);
        int moved = Math.min(wanted, limit - have);
        if (moved <= 0) {
            Messages.actionBar(player, TIP_WARN, "message.wrights.port_upgrade_full", limit);
            return 0;
        }
        items.set(kind.slot(), new ItemStack(PortUpgradeItem.item(kind), have + moved));
        Messages.actionBar(player, TIP_ADD, "message.wrights.port_upgrade_fitted", have + moved, limit);
        Players.hear(player, SoundEvents.ARMOR_EQUIP_IRON.value(), player.getSoundSource(), 0.8F, 1.4F);
        return moved;
    }

    private static boolean clickFuel(ServerPlayer player, PersonalHangarMenu menu, ItemStack port, NonNullList<ItemStack> items, int button, boolean shift) {
        ItemStack carried = menu.getCarried();
        ItemStack fuel = items.get(FUEL);
        if (carried.isEmpty()) {
            if (fuel.isEmpty()) {
                return false;
            }
            // Left-click takes the stack, right-click takes half, as in any slot.
            int count = button == 1 ? (fuel.getCount() + 1) / 2 : fuel.getCount();
            ItemStack out = fuel.split(count);
            items.set(FUEL, fuel.isEmpty() ? ItemStack.EMPTY : fuel);
            hand(player, menu, out, shift);
            return true;
        }
        if (!isFuel(carried)) {
            return false;
        }
        if (!kinds(port).contains(PortModuleItem.Kind.FUEL)) {
            Messages.actionBar(player, TIP_WARN, "message.wrights.port_fuel_no_module");
            return false;
        }
        if (fuel.isEmpty()) {
            items.set(FUEL, carried.split(button == 1 ? 1 : carried.getCount()));
        } else if (ItemStack.isSameItemSameComponents(fuel, carried)) {
            int room = fuel.getMaxStackSize() - fuel.getCount();
            int moved = Math.min(room, button == 1 ? 1 : carried.getCount());
            if (moved <= 0) {
                return false;
            }
            fuel.grow(moved);
            carried.shrink(moved);
        } else if (button == 0) {
            items.set(FUEL, carried.copy());
            menu.setCarried(fuel);
            return true;
        } else {
            return false;
        }
        menu.setCarried(carried.isEmpty() ? ItemStack.EMPTY : carried);
        return true;
    }

    /**
     * Shift-click from the inventory: one module into the first free slot, or upgrades into their
     * slot as far as research allows. False when nothing fits.
     */
    public static boolean quickFit(ServerPlayer player, int kind, int index, ItemStack stack) {
        ItemStack port = WrightportPlaces.stack(player, kind, index);
        if (!(port.getItem() instanceof PersonalWrightportItem)) {
            return false;
        }
        PortUpgrades.Kind upgrade = PortUpgrades.kindOf(stack);
        if (upgrade != null) {
            NonNullList<ItemStack> items = read(port);
            int moved = fitUpgrades(player, items, upgrade, stack.getCount());
            if (moved <= 0) {
                return false;
            }
            stack.shrink(moved);
            write(port, items);
            WrightportPlaces.touch(player, kind, index);
            return true;
        }
        if (!(stack.getItem() instanceof PortModuleItem module)) {
            return false;
        }
        if (Research.refuse(player, PortModuleItem.research(module.kind()))) {
            return false;
        }
        NonNullList<ItemStack> items = read(port);
        int free = -1;
        for (int slot = 0; slot < MODULE_SLOTS; slot++) {
            ItemStack fitted = items.get(slot);
            if (fitted.getItem() instanceof PortModuleItem same && same.kind() == module.kind()) {
                Messages.actionBar(player, TIP_WARN, "message.wrights.port_module_duplicate");
                return false;
            }
            if (free < 0 && fitted.isEmpty()) {
                free = slot;
            }
        }
        if (free < 0) {
            Messages.actionBar(player, TIP_WARN, "message.wrights.port_module_full");
            return false;
        }
        items.set(free, stack.split(1));
        write(port, items);
        WrightportPlaces.touch(player, kind, index);
        Messages.actionBar(player, TIP_ADD, "message.wrights.port_module_fitted", items.get(free).getHoverName());
        Players.hear(player, SoundEvents.ARMOR_EQUIP_IRON.value(), player.getSoundSource(), 0.8F, 1.4F);
        return true;
    }

    /** What came out of a slot goes onto the cursor, or with Shift straight into the inventory, and to the feet when that is full. */
    private static void hand(ServerPlayer player, PersonalHangarMenu menu, ItemStack out, boolean shift) {
        if (!shift) {
            menu.setCarried(out);
            return;
        }
        player.getInventory().placeItemBackInInventory(out);
    }
}
