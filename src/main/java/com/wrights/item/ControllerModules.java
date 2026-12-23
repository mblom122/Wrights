package com.wrights.item;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;

/** The module slots on a controller. The modules are kept on the item, so they travel with it. */
public final class ControllerModules {
    /** Slots on every controller. */
    public static final int SLOTS = 3;

    /** What happened when a module was offered to a controller. */
    public enum Fit {
        FITTED,
        /** The controller already holds a module of that kind. */
        DUPLICATE,
        FULL,
        /** Not a controller, or not a module. */
        REFUSED
    }

    private ControllerModules() {
    }

    /** The modules fitted to this controller, in slot order. Never holds empty stacks. */
    public static List<ItemStack> of(ItemStack controller) {
        List<ItemStack> modules = new ArrayList<>(SLOTS);
        if (controller == null || controller.isEmpty() || !(controller.getItem() instanceof ControllerItem)) {
            return modules;
        }
        ItemContainerContents contents = controller.get(ModDataComponents.MODULES.get());
        if (contents == null) {
            return modules;
        }
        for (ItemStack stack : contents.nonEmptyItems()) {
            if (stack.getItem() instanceof ControllerModuleItem && modules.size() < SLOTS) {
                modules.add(stack);
            }
        }
        return modules;
    }

    /** True when this controller can do what that module kind adds. The Creative Controller can do all of it. */
    public static boolean has(ItemStack controller, ControllerModuleItem.Kind kind) {
        if (controller == null || controller.isEmpty()) {
            return false;
        }
        if (controller.getItem() instanceof CreativeControllerItem) {
            return true;
        }
        for (ItemStack stack : of(controller)) {
            if (stack.getItem() instanceof ControllerModuleItem module && module.kind() == kind) {
                return true;
            }
        }
        return false;
    }

    /** The controller in the player's hand, main hand first. Empty when neither hand holds one. */
    public static ItemStack held(Player player) {
        if (player == null) {
            return ItemStack.EMPTY;
        }
        if (player.getMainHandItem().getItem() instanceof ControllerItem) {
            return player.getMainHandItem();
        }
        if (player.getOffhandItem().getItem() instanceof ControllerItem) {
            return player.getOffhandItem();
        }
        return ItemStack.EMPTY;
    }

    /** True when the controller this player is holding can scan for ores. */
    public static boolean scanner(Player player) {
        return has(held(player), ControllerModuleItem.Kind.SCANNER);
    }

    /** Copies one module onto the controller. The caller takes it off the offered stack when this says FITTED. */
    public static Fit fit(ItemStack controller, ItemStack offered) {
        if (controller == null || controller.isEmpty() || !(controller.getItem() instanceof ControllerItem)
                || offered == null || !(offered.getItem() instanceof ControllerModuleItem module)) {
            return Fit.REFUSED;
        }
        List<ItemStack> modules = of(controller);
        for (ItemStack stack : modules) {
            if (stack.getItem() instanceof ControllerModuleItem fitted && fitted.kind() == module.kind()) {
                return Fit.DUPLICATE;
            }
        }
        if (modules.size() >= SLOTS) {
            return Fit.FULL;
        }
        List<ItemStack> next = copies(modules);
        next.add(offered.copyWithCount(1));
        write(controller, next);
        return Fit.FITTED;
    }

    /** Takes the module out of that slot. Empty when the slot holds nothing. */
    public static ItemStack take(ItemStack controller, int slot) {
        List<ItemStack> modules = of(controller);
        if (slot < 0 || slot >= modules.size()) {
            return ItemStack.EMPTY;
        }
        List<ItemStack> next = copies(modules);
        ItemStack out = next.remove(slot);
        write(controller, next);
        return out;
    }

    /** Takes out the module that was fitted last. */
    public static ItemStack takeLast(ItemStack controller) {
        return take(controller, of(controller).size() - 1);
    }

    /** The Mining page asked for a module back: out of the held controller and into the inventory. */
    public static void eject(ServerPlayer player, int slot) {
        ItemStack controller = held(player);
        if (controller.isEmpty()) {
            return;
        }
        ItemStack out = take(controller, slot);
        if (out.isEmpty()) {
            return;
        }
        player.getInventory().add(out);
        if (!out.isEmpty()) {
            player.drop(out, false);
        }
        player.playNotifySound(SoundEvents.ITEM_FRAME_REMOVE_ITEM, player.getSoundSource(), 0.8F, 1.2F);
    }

    private static List<ItemStack> copies(List<ItemStack> modules) {
        List<ItemStack> copies = new ArrayList<>(SLOTS);
        for (ItemStack stack : modules) {
            copies.add(stack.copy());
        }
        return copies;
    }

    private static void write(ItemStack controller, List<ItemStack> modules) {
        if (modules.isEmpty()) {
            controller.remove(ModDataComponents.MODULES.get());
        } else {
            controller.set(ModDataComponents.MODULES.get(), ItemContainerContents.fromItems(modules));
        }
    }
}
