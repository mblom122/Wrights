package com.wrights.menu;

import org.jetbrains.annotations.Nullable;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;

import com.wrights.block.BasicAssemblerBlockEntity;
import com.wrights.block.ModBlocks;

/** The Basic Assembler screen: a wright, its new parts, the finished wright and the old parts. */
public class BasicAssemblerMenu extends AbstractContainerMenu {
    public static final int WIDTH = 196;
    public static final int HEIGHT = 226;
    public static final int WRIGHT_X = 14;
    public static final int PARTS_X = 52;
    public static final int PART_STEP = 25;
    public static final int RESULT_X = 166;
    public static final int TOP_Y = 34;
    public static final int RETURNED_Y = 68;
    public static final int INV_X = 18;
    public static final int INV_Y = 144;
    public static final int HOTBAR_Y = 202;

    public static final int START = 0;
    public static final int STOP = 1;

    private static final int INV_START = BasicAssemblerBlockEntity.SLOTS;
    private static final int HOTBAR_START = INV_START + 27;
    private static final int END = HOTBAR_START + 9;

    private final ItemStackHandler items;
    private final ContainerData data;
    private final ContainerLevelAccess access;
    @Nullable
    private final BasicAssemblerBlockEntity bench;

    /** Client side: the bench is known only by what the server sends. */
    public BasicAssemblerMenu(int id, Inventory inventory) {
        this(id, inventory, new BasicAssemblerBlockEntity.Items(), new SimpleContainerData(BasicAssemblerBlockEntity.DATA_COUNT),
                ContainerLevelAccess.NULL, null);
    }

    /** Server side. */
    public BasicAssemblerMenu(int id, Inventory inventory, BasicAssemblerBlockEntity bench) {
        this(id, inventory, bench.items(), bench.data(), ContainerLevelAccess.create(bench.getLevel(), bench.getBlockPos()), bench);
    }

    private BasicAssemblerMenu(int id, Inventory inventory, ItemStackHandler items, ContainerData data, ContainerLevelAccess access,
            @Nullable BasicAssemblerBlockEntity bench) {
        super(ModMenus.BASIC_ASSEMBLER.get(), id);
        this.items = items;
        this.data = data;
        this.access = access;
        this.bench = bench;
        addSlot(new SlotItemHandler(items, BasicAssemblerBlockEntity.WRIGHT, WRIGHT_X, TOP_Y));
        for (int i = BasicAssemblerBlockEntity.PARTS; i < BasicAssemblerBlockEntity.RESULT; i++) {
            addSlot(new SlotItemHandler(items, i, PARTS_X + (i - BasicAssemblerBlockEntity.PARTS) * PART_STEP, TOP_Y));
        }
        addSlot(new SlotItemHandler(items, BasicAssemblerBlockEntity.RESULT, RESULT_X, TOP_Y));
        for (int i = BasicAssemblerBlockEntity.RETURNED; i < BasicAssemblerBlockEntity.SLOTS; i++) {
            addSlot(new SlotItemHandler(items, i, PARTS_X + (i - BasicAssemblerBlockEntity.RETURNED) * PART_STEP, RETURNED_Y));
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
    }

    public ItemStackHandler items() {
        return items;
    }

    /** The tier being built, 0 at rest. */
    public int working() {
        return data.get(BasicAssemblerBlockEntity.DATA_TARGET);
    }

    public float progress() {
        return Math.clamp(data.get(BasicAssemblerBlockEntity.DATA_PROGRESS) / 1000F, 0F, 1F);
    }

    /** Wrights the run has finished. */
    public int made() {
        return data.get(BasicAssemblerBlockEntity.DATA_MADE);
    }

    /** The line for what a waiting run needs emptied, or null. */
    @Nullable
    public String waiting() {
        return BasicAssemblerBlockEntity.roomKey(data.get(BasicAssemblerBlockEntity.DATA_WAITING));
    }

    public int secondsLeft() {
        return data.get(BasicAssemblerBlockEntity.DATA_SECONDS);
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (bench == null) {
            return false;
        }
        if (id == START) {
            return bench.start(player);
        }
        if (id == STOP && bench.running()) {
            bench.stop();
            return true;
        }
        return false;
    }

    @Override
    public boolean stillValid(Player player) {
        return stillValid(access, player, ModBlocks.BASIC_ASSEMBLER.get());
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (index < 0 || index >= slots.size() || !slots.get(index).hasItem()) {
            return ItemStack.EMPTY;
        }
        Slot slot = slots.get(index);
        ItemStack before = slot.getItem().copy();
        // Moved as a copy, so the bench's slots are always changed through their handler.
        ItemStack left = before.copy();
        if (index < INV_START) {
            moveItemStackTo(left, INV_START, END, true);
        } else {
            for (int i = 0; i < BasicAssemblerBlockEntity.RESULT && !left.isEmpty(); i++) {
                left = items.insertItem(i, left, false);
            }
            if (left.getCount() == before.getCount()) {
                boolean hotbar = index >= HOTBAR_START;
                moveItemStackTo(left, hotbar ? INV_START : HOTBAR_START, hotbar ? HOTBAR_START : END, false);
            }
        }
        if (left.getCount() == before.getCount()) {
            return ItemStack.EMPTY;
        }
        slot.setByPlayer(left);
        slot.onTake(player, left);
        // The rest stays: nothing more to do for this click.
        return ItemStack.EMPTY;
    }
}
