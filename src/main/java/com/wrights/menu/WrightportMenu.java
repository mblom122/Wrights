package com.wrights.menu;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.block.ModBlocks;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.drone.WrightportOps;
import com.wrights.hangar.HangarLayout;
import com.wrights.item.WrightItem;
import com.wrights.network.PortEnergySync;
import com.wrights.platform.Players;

public class WrightportMenu extends AbstractContainerMenu {
    /** Hidden swarm-data slot, then the generator modules, fuel and upgrades; player inventory starts after those. */
    public static final int MODULE_START = 1;
    public static final int FUEL_SLOT = MODULE_START + com.wrights.item.PortItems.FUEL;
    public static final int PLAYER_INV_START = MODULE_START + com.wrights.item.PortItems.SIZE;
    public static final int PLAYER_INV_END = PLAYER_INV_START + 27;
    public static final int HOTBAR_END = PLAYER_INV_END + 9;

    private final BlockPos pos;
    private final ContainerLevelAccess access;
    private final Player player;
    /** Burn left of the fuel in the port: percent, then seconds. */
    private final net.minecraft.world.inventory.ContainerData burn = new net.minecraft.world.inventory.SimpleContainerData(2);
    /** Whether the client shows the places for items now. */
    private boolean slotsShown = true;
    private int sentStored = Integer.MIN_VALUE;
    private int sentCapacity = Integer.MIN_VALUE;
    /** What the player was told about the port's chest, and the ticks until it is looked at again. */
    private com.wrights.logistics.BoundChest chest;
    private com.wrights.logistics.PortStorage.Look store;
    private int chestAsked;
    /** The job the player was told of that waits because of what the wrights here are set to, and the ticks until it is looked for again. */
    private java.util.Optional<com.wrights.crew.WorkHint> hint = java.util.Optional.empty();
    private int hintAsked;

    /** The port, when this was opened from the menu, so that the player need not stand by it. Null when it was opened at the block. */
    @javax.annotation.Nullable
    private WrightportBlockEntity afar;

    public WrightportMenu fromAfar(WrightportBlockEntity port) {
        afar = port;
        return this;
    }

    public WrightportMenu(int id, Inventory inventory, RegistryFriendlyByteBuf buf) {
        this(id, inventory, buf.readBlockPos());
    }

    public WrightportMenu(int id, Inventory inventory, BlockPos pos) {
        super(ModMenus.WRIGHTPORT.get(), id);
        this.pos = pos.immutable();
        this.player = inventory.player;
        Level level = inventory.player.level();
        this.access = ContainerLevelAccess.create(level, this.pos);
        net.minecraft.world.Container container = level.getBlockEntity(this.pos) instanceof WrightportBlockEntity port
                ? port.items()
                : new SimpleContainer(1);
        addSlot(new Slot(container, 0, 0, 0) {
            @Override
            public boolean isActive() {
                return false;
            }

            @Override
            public boolean mayPlace(ItemStack stack) {
                return false;
            }

            @Override
            public boolean mayPickup(Player player) {
                return false;
            }
        });
        WrightportBlockEntity port = level.getBlockEntity(this.pos) instanceof WrightportBlockEntity found ? found : null;
        net.minecraft.world.Container held = port != null ? port.modules() : new SimpleContainer(com.wrights.item.PortItems.SIZE);
        for (int i = 0; i < com.wrights.item.PortItems.SIZE; i++) {
            int[] at = HangarLayout.moduleSlot(i);
            addSlot(new ModuleSlot(held, i, at[0], at[1]));
        }
        int left = HangarLayout.invSlotLeft();
        int top = HangarLayout.invSlotTop();
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new BagSlot(inventory, col + (row + 1) * 9, left + col * 18, top + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new BagSlot(inventory, col, left + col * 18, top + 58));
        }
        addDataSlots(burn);
    }

    public void showSlots(boolean shown) {
        slotsShown = shown;
    }

    private final class BagSlot extends Slot {
        BagSlot(Inventory inventory, int index, int x, int y) {
            super(inventory, index, x, y);
        }

        @Override
        public boolean isActive() {
            return slotsShown;
        }
    }

    /** How much of the burning fuel is left, 0..100 (0 when nothing burns). */
    public int burnPercent() {
        return burn.get(0);
    }

    /** Seconds the burning fuel has left. */
    public int burnSeconds() {
        return burn.get(1);
    }

    public BlockPos pos() {
        return pos;
    }

    /**
     * A generator module place, the fuel place or an upgrade place. A module goes in once per port; a
     * Kinetic Charger and a Fusion Core only work carried, and an unresearched module is refused. An upgrade place takes
     * its own kind, as many as the player's research allows.
     */
    private final class ModuleSlot extends Slot {
        ModuleSlot(net.minecraft.world.Container container, int index, int x, int y) {
            super(container, index, x, y);
        }

        @Override
        public boolean isActive() {
            return slotsShown;
        }

        private com.wrights.item.PortUpgrades.Kind upgrade() {
            return com.wrights.item.PortItems.upgradeAt(getContainerSlot());
        }

        @Override
        public int getMaxStackSize() {
            com.wrights.item.PortUpgrades.Kind upgrade = upgrade();
            if (upgrade != null) {
                return Math.max(1, com.wrights.item.PortUpgrades.limit(player, upgrade));
            }
            return getContainerSlot() == com.wrights.item.PortItems.FUEL ? 64 : 1;
        }

        @Override
        public int getMaxStackSize(ItemStack stack) {
            return Math.min(getMaxStackSize(), stack.getMaxStackSize());
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            com.wrights.item.PortUpgrades.Kind upgrade = upgrade();
            if (upgrade != null) {
                return com.wrights.item.PortUpgrades.kindOf(stack) == upgrade
                        && com.wrights.item.PortUpgrades.limit(player, upgrade) > getItem().getCount();
            }
            if (getContainerSlot() == com.wrights.item.PortItems.FUEL) {
                return com.wrights.item.PortItems.isFuel(stack);
            }
            if (!(stack.getItem() instanceof com.wrights.item.PortModuleItem module)
                    || module.kind().carriedOnly()) {
                return false;
            }
            if (!com.wrights.research.Research.has(player, com.wrights.item.PortModuleItem.research(module.kind()))) {
                return false;
            }
            for (int i = 0; i < com.wrights.item.PortItems.MODULE_SLOTS; i++) {
                if (i != getContainerSlot() && container.getItem(i).getItem() instanceof com.wrights.item.PortModuleItem other
                        && other.kind() == module.kind()) {
                    return false;
                }
            }
            return true;
        }
    }

    /** The placed port this menu shows, as this side knows it. */
    public WrightportBlockEntity port() {
        return player.level().getBlockEntity(pos) instanceof WrightportBlockEntity port ? port : null;
    }

    /** Tells about the chest and the storage at once, for when the player has just changed something. */
    public void lookAgain() {
        chestAsked = 0;
        hintAsked = 0;
    }

    @Override
    public void broadcastChanges() {
        access.execute((level, at) -> {
            if (level.getBlockEntity(at) instanceof WrightportBlockEntity port && port.burnTotal() > 0 && port.burnLeft() > 0) {
                burn.set(0, Math.max(1, (int) ((long) port.burnLeft() * 100 / port.burnTotal())));
                burn.set(1, Math.min(Short.MAX_VALUE, (port.burnLeft() + 19) / 20));
            } else {
                burn.set(0, 0);
                burn.set(1, 0);
            }
        });
        super.broadcastChanges();
        if (!(player instanceof ServerPlayer server)) {
            return;
        }
        access.execute((level, at) -> {
            if (!(level.getBlockEntity(at) instanceof WrightportBlockEntity port)) {
                return;
            }
            if (chestAsked-- <= 0) {
                chestAsked = 10;
                chest = com.wrights.network.PortChestSync.tell(server, containerId, chest, com.wrights.logistics.BoundChest.ofPort(Players.level(server), at));
                store = com.wrights.network.PortStorePayloads.Sync.tell(server, containerId, store, com.wrights.logistics.PortStorage.look(server, at));
            }
            if (hintAsked-- <= 0) {
                hintAsked = 40;
                hint = com.wrights.network.PortHintSync.tell(server, containerId, hint, com.wrights.job.PortHints.of(server, Players.level(server), at));
            }
            int stored = port.energyStored();
            int capacity = port.energyCapacity();
            if (stored == sentStored && capacity == sentCapacity) {
                return;
            }
            sentStored = stored;
            sentCapacity = capacity;
            PacketDistributor.sendToPlayer(server, new PortEnergySync(at, stored, capacity));
        });
    }

    @Override
    public boolean stillValid(Player player) {
        if (afar != null) {
            // The very same port: the places for items here are those of the one that was opened, not of a new one on its spot.
            return player instanceof ServerPlayer server && com.wrights.drone.PlacedPortManage.inSight(server, pos) == afar;
        }
        return stillValid(access, player, ModBlocks.WRIGHTPORT.get());
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (index < MODULE_START || index >= HOTBAR_END || index >= slots.size()) {
            return ItemStack.EMPTY;
        }
        Slot slot = slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();
        // Shift-click a wright → first free hangar bay slot (not inv↔hotbar shuffle).
        if (stack.getItem() instanceof WrightItem) {
            if (player instanceof ServerPlayer server) {
                if (!WrightportOps.quickDepositWright(server, this, stack)) {
                    return ItemStack.EMPTY;
                }
            } else if (clientHangarRoom()) {
                stack.shrink(1);
            } else {
                return ItemStack.EMPTY;
            }
            if (stack.isEmpty()) {
                slot.setByPlayer(ItemStack.EMPTY);
            } else {
                slot.setChanged();
            }
            return copy;
        }
        if (index >= MODULE_START && index < PLAYER_INV_START) {
            if (!moveItemStackTo(stack, PLAYER_INV_START, HOTBAR_END, true)) {
                return ItemStack.EMPTY;
            }
            if (stack.isEmpty()) {
                slot.setByPlayer(ItemStack.EMPTY);
            } else {
                slot.setChanged();
            }
            return copy;
        }
        if (stack.getItem() instanceof com.wrights.item.PortModuleItem || stack.getItem() instanceof com.wrights.item.PortUpgradeItem
                || com.wrights.item.PortItems.isFuel(stack)) {
            // Into the port first: a module into a free module place, fuel into the fuel place, an upgrade into its own place.
            if (moveItemStackTo(stack, MODULE_START, PLAYER_INV_START, false)) {
                if (stack.isEmpty()) {
                    slot.setByPlayer(ItemStack.EMPTY);
                } else {
                    slot.setChanged();
                }
                return copy;
            }
        }
        if (index < PLAYER_INV_END) {
            if (!moveItemStackTo(stack, PLAYER_INV_END, HOTBAR_END, true)) {
                return ItemStack.EMPTY;
            }
        } else if (!moveItemStackTo(stack, PLAYER_INV_START, PLAYER_INV_END, false)) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return copy;
    }

    private boolean clientHangarRoom() {
        if (!(player.level().getBlockEntity(pos) instanceof WrightportBlockEntity port)) {
            return false;
        }
        return port.swarm().units().size() < port.swarm().slots();
    }
}
