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
import com.wrights.menu.PersonalHangarMenu;
import com.wrights.research.Research;
import com.wrights.research.ResearchNode;
import com.wrights.util.Messages;

/**
 * What a personal wrightport holds besides wrights: three generator module slots and one fuel
 * slot. Everything is kept on the item, and every change is made on the item itself, so the
 * hangar screen never works on a copy that can go stale.
 */
public final class PortItems {
    /** Module slots on the top tier. A lower tier uses the first few. */
    public static final int MODULE_SLOTS = 3;
    /** Slot index of the fuel. */
    public static final int FUEL = MODULE_SLOTS;
    public static final int SIZE = MODULE_SLOTS + 1;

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
    }

    /** The generator kinds this port runs: the modules in the slots its tier has. */
    public static Set<PortModuleItem.Kind> kinds(ItemStack port) {
        Set<PortModuleItem.Kind> kinds = EnumSet.noneOf(PortModuleItem.Kind.class);
        if (port == null || port.isEmpty() || !port.has(ModDataComponents.PORT_ITEMS.get())) {
            return kinds;
        }
        NonNullList<ItemStack> items = read(port);
        int slots = PortTier.moduleSlots(port);
        for (int slot = 0; slot < slots; slot++) {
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
                && stack.getBurnTime(RecipeType.SMELTING) > 0;
    }

    /** A click on a module or fuel slot in the hangar. Works with the stack on the cursor, like a normal slot. */
    public static void click(ServerPlayer player, int kind, int index, int slot, int button, boolean shift) {
        if (!(player.containerMenu instanceof PersonalHangarMenu menu) || menu.kind() != kind || menu.index() != index) {
            return;
        }
        ItemStack port = menu.portStack();
        if (!(port.getItem() instanceof PersonalWrightportItem) || slot < 0 || slot >= SIZE) {
            return;
        }
        NonNullList<ItemStack> items = read(port);
        boolean changed = slot == FUEL
                ? clickFuel(player, menu, port, items, button, shift)
                : clickModule(player, menu, port, items, slot, shift);
        if (changed) {
            write(port, items);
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
            Messages.actionBar(player, TIP_TAKE, "message.wrights.port_module_removed", fitted.getHoverName());
            hand(player, menu, fitted, shift);
            player.playNotifySound(SoundEvents.ITEM_FRAME_REMOVE_ITEM, player.getSoundSource(), 0.8F, 1.2F);
            return true;
        }
        if (!(carried.getItem() instanceof PortModuleItem module)) {
            return false;
        }
        if (Research.refuse(player, ResearchNode.PORT_MODULES) || Research.refuse(player, PortModuleItem.research(module.kind()))) {
            return false;
        }
        if (slot >= PortTier.moduleSlots(port)) {
            Messages.actionBar(player, TIP_WARN, "message.wrights.port_module_locked");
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
            menu.setCarried(fitted);
        } else {
            items.set(slot, carried.split(1));
            menu.setCarried(carried.isEmpty() ? ItemStack.EMPTY : carried);
        }
        Messages.actionBar(player, TIP_ADD, "message.wrights.port_module_fitted", items.get(slot).getHoverName());
        player.playNotifySound(SoundEvents.ARMOR_EQUIP_IRON.value(), player.getSoundSource(), 0.8F, 1.4F);
        return true;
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

    /** Shift-click from the inventory: one module into the first free slot. False when it does not fit. */
    public static boolean quickFit(ServerPlayer player, int kind, int index, ItemStack stack) {
        if (!(stack.getItem() instanceof PortModuleItem module)) {
            return false;
        }
        ItemStack port = WrightportPlaces.stack(player, kind, index);
        if (!(port.getItem() instanceof PersonalWrightportItem)) {
            return false;
        }
        if (Research.refuse(player, ResearchNode.PORT_MODULES) || Research.refuse(player, PortModuleItem.research(module.kind()))) {
            return false;
        }
        NonNullList<ItemStack> items = read(port);
        int slots = PortTier.moduleSlots(port);
        int free = -1;
        for (int slot = 0; slot < MODULE_SLOTS; slot++) {
            ItemStack fitted = items.get(slot);
            if (fitted.getItem() instanceof PortModuleItem same && same.kind() == module.kind()) {
                Messages.actionBar(player, TIP_WARN, "message.wrights.port_module_duplicate");
                return false;
            }
            if (free < 0 && slot < slots && fitted.isEmpty()) {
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
        player.playNotifySound(SoundEvents.ARMOR_EQUIP_IRON.value(), player.getSoundSource(), 0.8F, 1.4F);
        return true;
    }

    /** What came out of a slot goes onto the cursor, or with Shift straight into the inventory. */
    private static void hand(ServerPlayer player, PersonalHangarMenu menu, ItemStack out, boolean shift) {
        if (!shift) {
            menu.setCarried(out);
            return;
        }
        if (!player.getInventory().add(out) && !out.isEmpty()) {
            player.drop(out, false);
        }
    }
}
