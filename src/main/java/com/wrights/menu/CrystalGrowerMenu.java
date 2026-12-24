package com.wrights.menu;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.SlotItemHandler;

import com.wrights.block.CrystalGrowth;
import com.wrights.block.CrystalGrowerBlockEntity;
import com.wrights.block.PortPower;

/** The window of a Crystal Grower: the ingredients, and the slot the crystal comes out of. */
public class CrystalGrowerMenu extends AbstractContainerMenu {
    public static final int WIDTH = 178;
    public static final int HEIGHT = 175;
    /** The first of the crystal's slots; the others are placed from it. */
    public static final int CRYSTAL_X = 9;
    public static final int CRYSTAL_Y = 24;
    public static final int POWER_Y = 66;
    private static final int CRYSTAL_STEP = 22;
    /** From the first ingredient to the slot the crystal comes out of. */
    private static final int CRYSTAL_RESULT = 144;
    public static final int INV_X = 9;
    public static final int INV_Y = 91;
    public static final int HOTBAR_Y = 149;

    public static final int PLAYER_INV_START = CrystalGrowth.SLOTS;
    public static final int PLAYER_INV_END = PLAYER_INV_START + 27;
    public static final int HOTBAR_END = PLAYER_INV_END + 9;

    private final ContainerLevelAccess access;
    private final CrystalGrowerBlockEntity grower;
    private final ContainerData data;
    /** The stored energy in two halves, because a number for a window is sent with 16 bits, and then what the ports beside it do. */
    private final ContainerData power;

    /** Client side: the crystal is known only by what the server sends. */
    public CrystalGrowerMenu(int id, Inventory inventory) {
        this(id, inventory, new CrystalGrowth.Slots(), new SimpleContainerData(CrystalGrowth.DATA_COUNT), new SimpleContainerData(3), ContainerLevelAccess.NULL, null);
    }

    /** Server side. */
    public CrystalGrowerMenu(int id, Inventory inventory, CrystalGrowerBlockEntity grower) {
        this(id, inventory, grower.crystal().items(), grower.crystal().data(), power(grower), ContainerLevelAccess.create(grower.getLevel(), grower.getBlockPos()), grower);
    }

    private CrystalGrowerMenu(int id, Inventory inventory, IItemHandler items, ContainerData data, ContainerData power, ContainerLevelAccess access, CrystalGrowerBlockEntity grower) {
        super(ModMenus.CRYSTAL_GROWER.get(), id);
        this.access = access;
        this.grower = grower;
        this.data = data;
        this.power = power;
        for (int slot = 0; slot < CrystalGrowth.SLOTS; slot++) {
            boolean leftover = slot == CrystalGrowth.LEFTOVER;
            addSlot(new SlotItemHandler(items, slot, crystalX(slot), CRYSTAL_Y) {
                /** The slot for leftovers is only there while it holds something. */
                @Override
                public boolean isActive() {
                    return !leftover || hasItem();
                }
            });
        }
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(inventory, col + (row + 1) * 9, INV_X + col * 18, INV_Y + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(inventory, col, INV_X + col * 18, HOTBAR_Y));
        }
        addDataSlots(data);
        addDataSlots(power);
    }

    private static ContainerData power(CrystalGrowerBlockEntity grower) {
        return new ContainerData() {
            @Override
            public int get(int index) {
                if (index == 2) {
                    return grower.ports().ordinal();
                }
                int stored = grower.power().getEnergyStored();
                return index == 0 ? stored & 0x7FFF : stored >> 15;
            }

            @Override
            public void set(int index, int value) {
            }

            @Override
            public int getCount() {
                return 3;
            }
        };
    }

    /** The Forge Energy it holds. */
    public int energy() {
        return (power.get(1) & 0xFFFF) << 15 | power.get(0) & 0x7FFF;
    }

    /** What the Wrightports beside it do. */
    public PortPower.Ports ports() {
        PortPower.Ports[] all = PortPower.Ports.values();
        return all[Math.clamp(power.get(2), 0, all.length - 1)];
    }

    public static int crystalX(int slot) {
        return CRYSTAL_X + (slot == CrystalGrowth.RESULT ? CRYSTAL_RESULT : Math.min(slot, CrystalGrowth.INGREDIENTS.size()) * CRYSTAL_STEP);
    }

    /** Whether it holds things crystals took before. */
    public boolean leftover() {
        return crystalSlot(CrystalGrowth.LEFTOVER).hasItem();
    }

    /** One of the crystal's slots, by its number in {@link CrystalGrowth}. */
    public Slot crystalSlot(int slot) {
        return slots.get(slot);
    }

    public boolean isCrystalSlot(Slot slot) {
        return slot.index < CrystalGrowth.SLOTS;
    }

    public CrystalGrowth.State crystalState() {
        CrystalGrowth.State[] states = CrystalGrowth.State.values();
        return states[Math.clamp(data.get(CrystalGrowth.DATA_STATE), 0, states.length - 1)];
    }

    /** How far the crystal has grown, 0 to 1. */
    public float crystalProgress() {
        return Math.clamp(data.get(CrystalGrowth.DATA_PROGRESS), 0, 1000) / 1000.0F;
    }

    /** Seconds the crystal still needs. */
    public int crystalSeconds() {
        return Math.max(0, data.get(CrystalGrowth.DATA_SECONDS));
    }

    @Override
    public boolean stillValid(Player player) {
        return grower == null || stillValid(access, player, grower.getBlockState().getBlock());
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (index < 0 || index >= slots.size() || !slots.get(index).hasItem()) {
            return ItemStack.EMPTY;
        }
        Slot slot = slots.get(index);
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();
        int ingredient = CrystalGrowth.slotFor(stack);
        boolean moved;
        if (index < PLAYER_INV_START) {
            moved = moveItemStackTo(stack, PLAYER_INV_START, HOTBAR_END, true);
        } else if (ingredient >= 0) {
            moved = moveItemStackTo(stack, ingredient, ingredient + 1, false);
        } else if (index < PLAYER_INV_END) {
            moved = moveItemStackTo(stack, PLAYER_INV_END, HOTBAR_END, false);
        } else {
            moved = moveItemStackTo(stack, PLAYER_INV_START, PLAYER_INV_END, false);
        }
        if (!moved) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        if (grower != null) {
            // A Shift-click can grow or shrink a stack in place, which its slots do not see.
            grower.setChanged();
        }
        slot.onTake(player, stack);
        return copy;
    }
}
