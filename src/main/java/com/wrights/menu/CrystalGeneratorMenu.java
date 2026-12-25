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
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;

import com.wrights.power.CrystalFuel;
import com.wrights.power.CrystalGeneratorBlockEntity;

/** The window of a Crystal Generator: one slot for amethyst or Resonance Crystals. Laid out as the Coal Generator's. */
public class CrystalGeneratorMenu extends AbstractContainerMenu {
    public static final int PLAYER_INV_START = 1;
    public static final int PLAYER_INV_END = PLAYER_INV_START + 27;
    public static final int HOTBAR_END = PLAYER_INV_END + 9;

    private final ContainerLevelAccess access;
    private final CrystalGeneratorBlockEntity generator;
    private final ContainerData data;

    /** Client side: it is known only by what the server sends. */
    public CrystalGeneratorMenu(int id, Inventory inventory) {
        this(id, inventory, new ItemStackHandler(1) {
            @Override
            public boolean isItemValid(int slot, ItemStack stack) {
                return CrystalFuel.is(stack);
            }
        }, new SimpleContainerData(CrystalGeneratorBlockEntity.DATA_COUNT), ContainerLevelAccess.NULL, null);
    }

    /** Server side. */
    public CrystalGeneratorMenu(int id, Inventory inventory, CrystalGeneratorBlockEntity generator) {
        this(id, inventory, generator.fuel(), generator.data(), ContainerLevelAccess.create(generator.getLevel(), generator.getBlockPos()), generator);
    }

    private CrystalGeneratorMenu(int id, Inventory inventory, IItemHandler fuel, ContainerData data, ContainerLevelAccess access, CrystalGeneratorBlockEntity generator) {
        super(ModMenus.CRYSTAL_GENERATOR.get(), id);
        this.access = access;
        this.generator = generator;
        this.data = data;
        addSlot(new SlotItemHandler(fuel, 0, CoalGeneratorMenu.FUEL_X, CoalGeneratorMenu.FUEL_Y));
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(inventory, col + (row + 1) * 9, CoalGeneratorMenu.INV_X + col * 18, CoalGeneratorMenu.INV_Y + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(inventory, col, CoalGeneratorMenu.INV_X + col * 18, CoalGeneratorMenu.HOTBAR_Y));
        }
        addDataSlots(data);
    }

    /** The Forge Energy it holds. */
    public int energy() {
        return (data.get(CrystalGeneratorBlockEntity.DATA_ENERGY_HIGH) & 0xFFFF) << 15 | data.get(CrystalGeneratorBlockEntity.DATA_ENERGY_LOW) & 0x7FFF;
    }

    /** How much of the burning fuel is left, 0 to 1. */
    public float burn() {
        return Math.clamp(data.get(CrystalGeneratorBlockEntity.DATA_BURN), 0, 1000) / 1000.0F;
    }

    /** Its level of Resonance Overdrive, 0 to 3. */
    public int level() {
        return com.wrights.power.CrystalLevels.level(data.get(CrystalGeneratorBlockEntity.DATA_LEVEL));
    }

    public boolean overdrive() {
        return level() > 0;
    }

    /** The fuel that burns now. Null when none does. */
    @org.jetbrains.annotations.Nullable
    public CrystalFuel.Kind burning() {
        return CrystalFuel.Kind.byNumber(data.get(CrystalGeneratorBlockEntity.DATA_FUEL));
    }

    /** Whole seconds the burning fuel has left at full speed. */
    public int seconds() {
        return Math.max(0, data.get(CrystalGeneratorBlockEntity.DATA_SECONDS));
    }

    /** Whether an Overdrive Core is fitted. */
    public boolean core() {
        return (data.get(CrystalGeneratorBlockEntity.DATA_FLAGS) & CrystalGeneratorBlockEntity.FLAG_CORE) != 0;
    }

    /** Whether the owner has Resonance Overdrive III and the generator has no Overdrive Core, so it stays at level II. */
    public boolean coreMissing() {
        int flags = data.get(CrystalGeneratorBlockEntity.DATA_FLAGS);
        return (flags & CrystalGeneratorBlockEntity.FLAG_THIRD) != 0 && (flags & CrystalGeneratorBlockEntity.FLAG_CORE) == 0;
    }

    public CrystalGeneratorBlockEntity.State state() {
        CrystalGeneratorBlockEntity.State[] all = CrystalGeneratorBlockEntity.State.values();
        return all[Math.clamp(data.get(CrystalGeneratorBlockEntity.DATA_STATE), 0, all.length - 1)];
    }

    public Slot fuelSlot() {
        return slots.get(0);
    }

    @Override
    public boolean stillValid(Player player) {
        return generator == null || stillValid(access, player, generator.getBlockState().getBlock());
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (index < 0 || index >= slots.size() || !slots.get(index).hasItem()) {
            return ItemStack.EMPTY;
        }
        Slot slot = slots.get(index);
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();
        boolean moved;
        if (index < PLAYER_INV_START) {
            moved = moveItemStackTo(stack, PLAYER_INV_START, HOTBAR_END, true);
        } else if (CrystalFuel.is(stack)) {
            moved = moveItemStackTo(stack, 0, PLAYER_INV_START, false);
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
        if (generator != null) {
            // A Shift-click can grow or shrink a stack in place, which its slot does not see.
            generator.setChanged();
        }
        slot.onTake(player, stack);
        return copy;
    }
}
