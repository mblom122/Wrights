package com.wrights.research;

import java.util.HashSet;
import java.util.Set;

import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerListener;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;

import com.wrights.WrightsMod;
import com.wrights.item.ControllerItem;
import com.wrights.item.ControllerModuleItem;
import com.wrights.item.ControllerModules;
import com.wrights.item.ModItems;
import com.wrights.item.PersonalWrightportItem;
import com.wrights.item.PortTier;

/**
 * Keeps a player from crafting an item they have not researched. A crafting recipe is never
 * told who is crafting, so the result slot is watched instead: when it fills with a locked
 * item, it is emptied again before the player can take it.
 * <p>
 * This covers crafting tables and the 2×2 inventory grid. A machine that crafts with no player
 * at it can still make the item; the item then does nothing for a player without the research,
 * because each feature checks again when it is used.
 */
@EventBusSubscriber(modid = WrightsMod.MOD_ID)
public final class ResearchCrafting {
    private ResearchCrafting() {
    }

    /** The project this crafted item is locked behind, or null for an item anyone may make. */
    public static ResearchNode nodeFor(ItemStack stack) {
        return nodeFor(stack, null);
    }

    /**
     * Like {@link #nodeFor(ItemStack)}, and for port upgrades / module fitting also looks at the
     * crafting grid so extracting a module or crafting a plain Mk I port is never blocked.
     */
    public static ResearchNode nodeFor(ItemStack stack, AbstractContainerMenu menu) {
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
        if (item == ModItems.PORT_KIT_MK2.get()) {
            return ResearchNode.PORT_MK2;
        }
        if (item == ModItems.PORT_KIT_MK3.get()) {
            return ResearchNode.PORT_MK3;
        }
        if (item == ModItems.WRIGHTPORT_KIT_MK2.get()) {
            return ResearchNode.WRIGHTPORT_MK2;
        }
        if (item == ModItems.WRIGHTPORT_KIT_MK3.get()) {
            return ResearchNode.WRIGHTPORT_MK3;
        }
        if (stack.getItem() instanceof PersonalWrightportItem) {
            ItemStack input = findInCraft(menu, PersonalWrightportItem.class);
            int resultTier = PortTier.of(stack);
            int inputTier = input.isEmpty() ? 0 : PortTier.of(input);
            if (resultTier > inputTier) {
                return resultTier >= PortTier.MK3 ? ResearchNode.PORT_MK3
                        : resultTier >= PortTier.MK2 ? ResearchNode.PORT_MK2 : ResearchNode.PORT_MK1;
            }
            return null;
        }
        if (item instanceof com.wrights.item.WrightPartItem part) {
            return Research.partNode(part.slot(), part.tier());
        }
        if (stack.getItem() instanceof ControllerItem) {
            ItemStack input = findInCraft(menu, ControllerItem.class);
            Set<ControllerModuleItem.Kind> before = kinds(input);
            for (ItemStack module : ControllerModules.of(stack)) {
                if (!(module.getItem() instanceof ControllerModuleItem fitted)) {
                    continue;
                }
                if (before.contains(fitted.kind())) {
                    continue;
                }
                ResearchNode node = nodeFor(module);
                if (node != null) {
                    return node;
                }
            }
        }
        return null;
    }

    /**
     * The first project this player still needs before taking {@code stack} out of a crafting
     * grid, or null when they may. A wright needs every part tier it is built from.
     */
    public static ResearchNode lockedFor(net.minecraft.world.entity.player.Player player, ItemStack stack, AbstractContainerMenu menu) {
        if (stack != null && stack.getItem() instanceof com.wrights.item.WrightItem) {
            com.wrights.drone.Loadout parts = com.wrights.item.WrightItem.parts(stack);
            for (com.wrights.drone.PartSlot slot : com.wrights.drone.PartSlot.values()) {
                ResearchNode node = Research.partNode(slot, parts.tier(slot));
                if (!Research.has(player, node)) {
                    return node;
                }
            }
            return null;
        }
        ResearchNode node = nodeFor(stack, menu);
        return Research.has(player, node) ? null : node;
    }

    private static Set<ControllerModuleItem.Kind> kinds(ItemStack controller) {
        Set<ControllerModuleItem.Kind> kinds = new HashSet<>();
        if (controller == null || controller.isEmpty()) {
            return kinds;
        }
        for (ItemStack module : ControllerModules.of(controller)) {
            if (module.getItem() instanceof ControllerModuleItem fitted) {
                kinds.add(fitted.kind());
            }
        }
        return kinds;
    }

    private static ItemStack findInCraft(AbstractContainerMenu menu, Class<?> itemClass) {
        if (menu == null) {
            return ItemStack.EMPTY;
        }
        for (Slot slot : menu.slots) {
            if (!(slot.container instanceof CraftingContainer)) {
                continue;
            }
            ItemStack stack = slot.getItem();
            if (!stack.isEmpty() && itemClass.isInstance(stack.getItem())) {
                return stack;
            }
        }
        return ItemStack.EMPTY;
    }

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
            ResearchNode node = lockedFor(player, stack, menu);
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
