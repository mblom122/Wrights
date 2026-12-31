package com.wrights.item;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;

import com.wrights.platform.Stacks;

/**
 * The Scanning Modules that controllers from older worlds still hold. Scanning needs none, and none can be fitted any more, but
 * whoever has one in a controller can take it out.
 */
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
        for (ItemStack stack : Stacks.inside(contents)) {
            if (stack.getItem() instanceof ControllerModuleItem && modules.size() < SLOTS) {
                modules.add(stack);
            }
        }
        return modules;
    }

    /** Copies one module onto the controller, as older versions did. The caller takes it off the offered stack when this says FITTED. */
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
