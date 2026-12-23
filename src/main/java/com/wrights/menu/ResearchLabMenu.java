package com.wrights.menu;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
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

import com.wrights.block.ModBlocks;
import com.wrights.block.ResearchLabBlockEntity;
import com.wrights.item.ModItems;
import com.wrights.research.ResearchNode;

/** The Research Lab screen: one sample slot, the lab's progress, and its owner's research tree. */
public class ResearchLabMenu extends AbstractContainerMenu {
    /** Matches textures/gui/research_lab.png (made by art/concepts/game_tex.py). */
    public static final int WIDTH = 506;
    public static final int HEIGHT = 290;
    public static final int SAMPLE_X = 329;
    public static final int SAMPLE_Y = 85;
    public static final int INV_X = 332;
    public static final int INV_Y = 211;
    public static final int HOTBAR_Y = 269;

    public static final int SAMPLE_SLOT = 0;
    public static final int PLAYER_INV_START = 1;
    public static final int PLAYER_INV_END = PLAYER_INV_START + 27;
    public static final int HOTBAR_END = PLAYER_INV_END + 9;

    private final ContainerLevelAccess access;
    private final ContainerData data;
    private final ResearchLabBlockEntity lab;
    private final boolean mine;
    private final String ownerName;

    /** Client side: the lab is known only by what the server sends. */
    public ResearchLabMenu(int id, Inventory inventory, RegistryFriendlyByteBuf buf) {
        this(id, inventory, buf.readBlockPos(), buf.readBoolean(), buf.readUtf(64));
    }

    private ResearchLabMenu(int id, Inventory inventory, BlockPos pos, boolean mine, String ownerName) {
        this(id, inventory, clientSamples(), new SimpleContainerData(ResearchLabBlockEntity.DATA_COUNT),
                ContainerLevelAccess.NULL, null, mine, ownerName);
    }

    /** The client's stand-in for the lab's slot. It takes what the real one takes, so a click looks right at once. */
    private static ItemStackHandler clientSamples() {
        return new ItemStackHandler(1) {
            @Override
            public boolean isItemValid(int slot, ItemStack stack) {
                return stack.is(ModItems.RESEARCH_SAMPLE.get());
            }
        };
    }

    /** Server side. */
    public ResearchLabMenu(int id, Inventory inventory, ResearchLabBlockEntity lab) {
        this(id, inventory, lab.samples(), lab.data(),
                ContainerLevelAccess.create(lab.getLevel(), lab.getBlockPos()), lab,
                lab.ownedBy(inventory.player), lab.ownerName());
    }

    private ResearchLabMenu(int id, Inventory inventory, IItemHandler samples, ContainerData data,
            ContainerLevelAccess access, ResearchLabBlockEntity lab, boolean mine, String ownerName) {
        super(ModMenus.RESEARCH_LAB.get(), id);
        this.access = access;
        this.data = data;
        this.lab = lab;
        this.mine = mine;
        this.ownerName = ownerName == null ? "" : ownerName;
        addSlot(new SlotItemHandler(samples, 0, SAMPLE_X, SAMPLE_Y));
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

    /** True when the player looking at the screen is the one this lab works for. */
    public boolean mine() {
        return mine;
    }

    public String ownerName() {
        return ownerName;
    }

    /** How far the lab is through the sample it is working on, 0 to 1. */
    public float progress() {
        return Math.max(0, Math.min(1000, data.get(ResearchLabBlockEntity.DATA_PROGRESS))) / 1000.0F;
    }

    /** Seconds until that sample is done. */
    public int secondsLeft() {
        return Math.max(0, data.get(ResearchLabBlockEntity.DATA_SECONDS));
    }

    /** The project the lab is working on, or null. */
    public ResearchNode target() {
        return ResearchNode.at(data.get(ResearchLabBlockEntity.DATA_TARGET) - 1);
    }

    /** The owner's finished projects, one bit each. */
    public long doneMask() {
        long mask = 0L;
        for (int word = 0; word < ResearchLabBlockEntity.DONE_WORDS; word++) {
            long part = data.get(ResearchLabBlockEntity.DATA_DONE + word) & ((1 << ResearchLabBlockEntity.DONE_BITS) - 1);
            mask |= part << (word * ResearchLabBlockEntity.DONE_BITS);
        }
        return mask;
    }

    /** The projects waiting in the lab's queue, first first. */
    public java.util.List<ResearchNode> queue() {
        java.util.List<ResearchNode> list = new java.util.ArrayList<>();
        for (int i = 0; i < ResearchLabBlockEntity.QUEUE_MAX; i++) {
            ResearchNode node = ResearchNode.at(data.get(ResearchLabBlockEntity.DATA_QUEUE + i) - 1);
            if (node != null) {
                list.add(node);
            }
        }
        return list;
    }

    /** Button ids: action times {@link #ACTIONS} plus the project's index. */
    public static final int ACTIONS = 64;
    public static final int PICK = 0;
    public static final int QUEUE = 1;
    public static final int UP = 2;
    public static final int DOWN = 3;

    public static int button(int action, ResearchNode node) {
        return action * ACTIONS + node.ordinal();
    }

    /** Samples the owner has already put into this project. */
    public int points(ResearchNode node) {
        return node == null ? 0 : data.get(ResearchLabBlockEntity.DATA_POINTS + node.ordinal());
    }

    /** The screen sends an action and the project it is for (see {@link #button}). Only the owner may change the lab. */
    @Override
    public boolean clickMenuButton(Player player, int id) {
        ResearchNode node = ResearchNode.at(id % ACTIONS);
        if (node == null || lab == null || !lab.ownedBy(player)) {
            return false;
        }
        switch (id / ACTIONS) {
            case PICK -> lab.pick(node);
            case QUEUE -> lab.toggleQueue(node);
            case UP -> lab.move(node, true);
            case DOWN -> lab.move(node, false);
            default -> {
                return false;
            }
        }
        broadcastChanges();
        return true;
    }

    @Override
    public boolean stillValid(Player player) {
        return stillValid(access, player, ModBlocks.RESEARCH_LAB.get());
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (index < SAMPLE_SLOT || index >= HOTBAR_END || index >= slots.size()) {
            return ItemStack.EMPTY;
        }
        Slot slot = slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();
        if (index == SAMPLE_SLOT) {
            if (!moveItemStackTo(stack, PLAYER_INV_START, HOTBAR_END, true)) {
                return ItemStack.EMPTY;
            }
        } else if (stack.is(ModItems.RESEARCH_SAMPLE.get())) {
            if (!moveItemStackTo(stack, SAMPLE_SLOT, SAMPLE_SLOT + 1, false)) {
                return ItemStack.EMPTY;
            }
        } else if (index < PLAYER_INV_END) {
            if (!moveItemStackTo(stack, PLAYER_INV_END, HOTBAR_END, false)) {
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
        if (lab != null) {
            // A Shift-click can grow or shrink the sample stack in place, which the lab's slot does not see.
            lab.setChanged();
        }
        if (stack.getCount() == copy.getCount()) {
            return ItemStack.EMPTY;
        }
        slot.onTake(player, stack);
        return copy;
    }
}
