package com.wrights.drone;

import java.util.Optional;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import com.wrights.item.PersonalWrightportItem;
import com.wrights.ore.SurveyFleet;

import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.SlotResult;
import top.theillusivec4.curios.api.type.capability.ICuriosItemHandler;
import top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler;
import top.theillusivec4.curios.api.type.inventory.IDynamicStackHandler;

public final class Wrightports {
    public static final String SLOT = "wrightport";

    private Wrightports() {
    }

    public static ItemStack worn(Player player) {
        ICuriosItemHandler handler = CuriosApi.getCuriosInventory(player).orElse(null);
        if (handler == null) {
            return ItemStack.EMPTY;
        }
        return handler.findFirstCurio(stack -> stack.getItem() instanceof PersonalWrightportItem)
                .map(SlotResult::stack)
                .orElse(ItemStack.EMPTY);
    }

    /** What came of wearing a port from the hand. */
    public enum Wear {
        WORN, SWAPPED,
        /** Wrights of the one worn now are out, and it is where they come home to. */
        WRIGHTS_OUT,
        NO_SLOT
    }

    /**
     * Puts the port in that hand where it is worn. One that is worn already goes to the hand. The stacks themselves
     * move, so nothing is copied or lost.
     */
    public static Wear wear(ServerPlayer player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        ICuriosItemHandler handler = CuriosApi.getCuriosInventory(player).orElse(null);
        IDynamicStackHandler places = handler == null ? null : handler.getStacksHandler(SLOT).map(ICurioStacksHandler::getStacks).orElse(null);
        if (!(held.getItem() instanceof PersonalWrightportItem) || places == null || places.getSlots() == 0) {
            return Wear.NO_SLOT;
        }
        int place = 0;
        while (place < places.getSlots() && !places.getStackInSlot(place).isEmpty()) {
            place++;
        }
        if (place == places.getSlots()) {
            place = 0;
        }
        ItemStack before = places.getStackInSlot(place);
        for (Swarm.Unit unit : Swarm.from(before).units()) {
            if (ManageLock.away(player, unit.id()) || SurveyFleet.out(player.level().getServer(), unit.id()) || com.wrights.tidy.TidyFleet.out(player.level().getServer(), unit.id())) {
                return Wear.WRIGHTS_OUT;
            }
        }
        player.setItemInHand(hand, before);
        handler.setEquippedCurio(SLOT, place, held);
        return before.isEmpty() ? Wear.WORN : Wear.SWAPPED;
    }

    public static Swarm swarm(Player player) {
        return Swarm.from(worn(player));
    }

    public static boolean replaceWorn(Player player, Swarm swarm) {
        ICuriosItemHandler handler = CuriosApi.getCuriosInventory(player).orElse(null);
        if (handler == null) {
            return false;
        }
        Optional<SlotResult> found = handler.findFirstCurio(stack -> stack.getItem() instanceof PersonalWrightportItem);
        if (found.isEmpty()) {
            return false;
        }
        SlotResult result = found.get();
        ItemStack stack = result.stack();
        Swarm.write(stack, swarm);
        handler.setEquippedCurio(result.slotContext().identifier(), result.slotContext().index(), stack);
        return true;
    }
}
