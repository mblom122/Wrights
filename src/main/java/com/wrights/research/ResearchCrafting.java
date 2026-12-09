package com.wrights.research;

import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerListener;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;

import com.wrights.WrightsMod;
import com.wrights.item.ModItems;

/**
 * Keeps a player from crafting an item they have not researched. A crafting recipe is never
 * told who is crafting, so the result slot is watched instead: when it fills with a locked
 * item, it is emptied again before the player can take it.
 * <p>
 * This covers crafting tables and anything else a player opens that crafts into a result
 * slot. A machine that crafts with no player at it can still make the item; the item then does
 * nothing for a player without the research, because each feature checks again when it is used.
 */
@EventBusSubscriber(modid = WrightsMod.MOD_ID)
public final class ResearchCrafting {
    private ResearchCrafting() {
    }

    /** The project this item is locked behind, or null for an item anyone may make. */
    public static ResearchNode nodeFor(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        Item item = stack.getItem();
        if (item == ModItems.SCANNING_MODULE.get()) {
            return ResearchNode.SCANNING;
        }
        if (item == ModItems.SOLAR_MODULE.get()) {
            return ResearchNode.SOLAR;
        }
        if (item == ModItems.KINETIC_MODULE.get()) {
            return ResearchNode.KINETIC;
        }
        if (item == ModItems.FUEL_MODULE.get()) {
            return ResearchNode.FUEL;
        }
        if (item == ModItems.PORT_KIT_MK2.get()) {
            return ResearchNode.PORT_MK2;
        }
        if (item == ModItems.PORT_KIT_MK3.get()) {
            return ResearchNode.PORT_MK3;
        }
        return null;
    }

    /** Every recipe that makes a locked item needs the full 3x3 grid, so the 2x2 grid in the inventory needs no guard. */
    @SubscribeEvent
    public static void onOpen(PlayerContainerEvent.Open event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            event.getContainer().addSlotListener(new Guard(player));
        }
    }

    /**
     * The server tells its listeners about a changed slot at the end of the very click that
     * changed it, before it reads the player's next click. So the result is gone again before
     * it can be taken.
     */
    private record Guard(ServerPlayer player) implements ContainerListener {
        @Override
        public void slotChanged(AbstractContainerMenu menu, int index, ItemStack stack) {
            if (stack.isEmpty() || index < 0 || index >= menu.slots.size()) {
                return;
            }
            Slot slot = menu.getSlot(index);
            if (!(slot.container instanceof ResultContainer)) {
                return;
            }
            ResearchNode node = nodeFor(stack);
            if (node == null || !Research.refuse(player, node)) {
                return;
            }
            slot.set(ItemStack.EMPTY);
            // The menu still believes the client has the result, so it sends nothing more for this
            // slot now and an empty slot again next tick. This packet empties it on screen at once.
            player.connection.send(new ClientboundContainerSetSlotPacket(menu.containerId, menu.incrementStateId(), index, ItemStack.EMPTY));
        }

        @Override
        public void dataChanged(AbstractContainerMenu menu, int index, int value) {
        }
    }
}
