package com.wrights.research;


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
import com.wrights.item.ModItems;
import com.wrights.item.PersonalWrightportItem;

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
     * Like {@link #nodeFor(ItemStack)}, and for the personal wrightport also looks at
     * the crafting grid, so a recipe that only hands back what was put in is never blocked.
     */
    public static ResearchNode nodeFor(ItemStack stack, AbstractContainerMenu menu) {
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        Item item = stack.getItem();
        if (item == ModItems.SOLAR_MODULE.get()) {
            return ResearchNode.SOLAR;
        }
        if (item == ModItems.KINETIC_MODULE.get()) {
            return ResearchNode.KINETIC;
        }
        if (item == com.wrights.block.ModBlocks.BEAM_LINK_ITEM.get()) {
            return ResearchNode.BEAM_LINKS;
        }
        if (item == com.wrights.block.ModBlocks.CRYSTAL_GENERATOR_ITEM.get()) {
            return ResearchNode.CRYSTAL_GENERATOR;
        }
        if (item == com.wrights.block.ModBlocks.RESONANCE_CABLE_ITEM.get()) {
            return ResearchNode.RESONANCE_OVERDRIVE_1;
        }
        if (item == ModItems.OVERDRIVE_CORE.get()) {
            // With both its levels.
            return ResearchNode.STRONGER_OVERDRIVE;
        }
        if (item instanceof net.minecraft.world.item.BlockItem block && block.getBlock() instanceof com.wrights.power.SolarPanelBlock panel) {
            return switch (panel.tier()) {
                case SCOUT -> ResearchNode.SOLAR;
                case RANGER -> ResearchNode.RANGER_SOLAR_PANEL;
                case VECTOR -> ResearchNode.VECTOR_SOLAR_PANEL;
                case TEMPEST -> ResearchNode.TEMPEST_SOLAR_PANEL;
                case APEX -> ResearchNode.APEX_SOLAR_PANEL;
            };
        }
        if (item instanceof com.wrights.item.WrightModuleItem module) {
            return module.kind().research();
        }
        if (item == ModItems.FUSION_CORE_MODULE.get()) {
            return ResearchNode.FUSION_CORE;
        }
        if (item == com.wrights.block.ModBlocks.ADVANCED_ASSEMBLER_ITEM.get()) {
            return ResearchNode.ADVANCED_ASSEMBLER;
        }
        if (item instanceof net.minecraft.world.item.BlockItem block && block.getBlock() instanceof com.wrights.block.RoleChestBlock) {
            return com.wrights.logistics.StorageEdits.CHESTS;
        }
        if (item == com.wrights.block.ModBlocks.RESEARCH_LAB_ITEM.get()) {
            return ResearchNode.RESEARCH_LAB;
        }
        if (item instanceof com.wrights.item.StackUpgradeItem upgrade) {
            return upgrade.node();
        }
        if (item instanceof com.wrights.item.OreLensItem lens) {
            return lens.lens().node();
        }
        if (item instanceof com.wrights.item.PortUpgradeItem upgrade) {
            return upgrade.kind().node(1);
        }
        if (stack.getItem() instanceof PersonalWrightportItem) {
            // A new port needs the research; a recipe that hands back a port it was given does not.
            return findInCraft(menu, PersonalWrightportItem.class).isEmpty() ? ResearchNode.PERSONAL_PORT : null;
        }
        if (item instanceof com.wrights.item.WrightPartItem part) {
            return Research.partNode(part.slot(), part.tier());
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
        if (stack != null && stack.getItem() instanceof com.wrights.item.PartMaterialItem) {
            return materialLock(player, stack.getItem());
        }
        if (stack != null && stack.is(com.wrights.block.ModBlocks.CRYSTAL_GROWER_ITEM.get())) {
            // It opens with what it makes.
            return materialLock(player, ModItems.RESONANCE_CRYSTAL.get());
        }
        ResearchNode node = nodeFor(stack, menu);
        return Research.has(player, node) ? null : node;
    }

    /**
     * What a plating or other part material still needs, or null when it may be made. Any one project
     * with a use for it opens it, so a part that is researched can always be made.
     */
    private static ResearchNode materialLock(net.minecraft.world.entity.player.Player player, Item item) {
        java.util.List<ResearchNode> any = materialNodes(item);
        return any.isEmpty() || any.stream().anyMatch(node -> Research.has(player, node)) ? null : any.getFirst();
    }

    /** The same for a machine that works for its owner, who may be away. Creative counts while they are here. */
    public static boolean mayMake(net.minecraft.server.MinecraftServer server, java.util.UUID owner, Item item) {
        ServerPlayer player = server.getPlayerList().getPlayer(owner);
        if (player != null) {
            return materialLock(player, item) == null;
        }
        java.util.List<ResearchNode> any = materialNodes(item);
        return any.isEmpty() || any.stream().anyMatch(node -> Research.has(server, owner, node));
    }

    /** The project missing before a machine may make that part or material for its owner, or null. */
    public static ResearchNode missing(Item item, java.util.function.Predicate<ResearchNode> done) {
        java.util.List<ResearchNode> any = item instanceof com.wrights.item.WrightPartItem part ? java.util.Arrays.asList(Research.partNode(part.slot(), part.tier())) : materialNodes(item);
        if (any.isEmpty()) {
            any = java.util.Arrays.asList(nodeFor(new ItemStack(item)));
        }
        return any.stream().anyMatch(node -> node == null || done.test(node)) ? null : any.getFirst();
    }

    /** The projects that open a part material, the one to name while none of them is done first. Empty when it is always open. */
    public static java.util.List<ResearchNode> materialNodes(Item item) {
        java.util.List<ResearchNode> any = new java.util.ArrayList<>();
        for (int tier = com.wrights.drone.WrightTier.RANGER; tier <= com.wrights.drone.WrightTier.APEX; tier++) {
            for (com.wrights.drone.PartSlot slot : com.wrights.drone.PartSlot.UPGRADE_ORDER) {
                if (item == ModItems.PLATINGS.get(tier - 1).get()
                        || item == ModItems.LIFT_COIL.get() && slot == com.wrights.drone.PartSlot.ROTOR
                        // The Apex Core is made with Lift Coils too, and its project needs no rotor project.
                        || item == ModItems.LIFT_COIL.get() && slot == com.wrights.drone.PartSlot.CORE && tier == com.wrights.drone.WrightTier.APEX
                        || item == ModItems.SWARM_THREAD.get() && tier >= com.wrights.drone.WrightTier.VECTOR
                        || item == ModItems.RESONANCE_CRYSTAL.get() && tier >= com.wrights.drone.WrightTier.TEMPEST) {
                    any.add(Research.partNode(slot, tier));
                }
            }
        }
        if (item == ModItems.PLATINGS.get(com.wrights.drone.WrightTier.TEMPEST - 1).get() || item == ModItems.LIFT_COIL.get()
                || item == ModItems.SWARM_THREAD.get() || item == ModItems.RESONANCE_CRYSTAL.get()) {
            // The Carry Module is made of these, and its project needs no project for a Tempest part.
            any.add(ResearchNode.CARRY);
        }
        // The digging modules are made with the plating of their age.
        if (item == ModItems.PLATINGS.get(com.wrights.drone.WrightTier.RANGER - 1).get()) {
            any.add(ResearchNode.FORTUNE_1);
            any.add(ResearchNode.SILK_TOUCH);
        } else if (item == ModItems.PLATINGS.get(com.wrights.drone.WrightTier.VECTOR - 1).get()) {
            any.add(ResearchNode.FORTUNE_2);
            any.add(ResearchNode.SURVEY);
        } else if (item == ModItems.PLATINGS.get(com.wrights.drone.WrightTier.APEX - 1).get()) {
            any.add(ResearchNode.FORTUNE_3);
        }
        if (item == ModItems.PLATINGS.get(com.wrights.drone.WrightTier.TEMPEST - 1).get() || item == ModItems.LIFT_COIL.get()) {
            // So is the Crystal Generator.
            any.add(ResearchNode.CRYSTAL_GENERATOR);
            // And the Beam Link. Its Gold Plating and Resonance Crystal come with the Advanced Assembler its project needs.
            any.add(ResearchNode.BEAM_LINKS);
        }
        if (item == ModItems.RESONANCE_CRYSTAL.get()) {
            // The Advanced Assembler is made with one too, and its project needs none of the others. It is the one to name first.
            any.addFirst(ResearchNode.ADVANCED_ASSEMBLER);
            // The last two ore lenses take one each.
            any.add(ResearchNode.GEMS_LENS);
            any.add(ResearchNode.DEEP_LENS);
        }
        return any;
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
