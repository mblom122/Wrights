package com.wrights.menu;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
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

import com.wrights.block.CrystalGrowth;
import com.wrights.block.ResearchLabBlockEntity;
import com.wrights.item.ResearchSampleItem;
import com.wrights.research.Ages;
import com.wrights.research.Breakthrough;
import com.wrights.research.ResearchNode;
import com.wrights.sound.ModSounds;
import com.wrights.sound.WrightSounds;

/** The screen of a Research Lab or a Basic Research Lab: one sample slot, the lab's progress, and its owner's research tree. */
public class ResearchLabMenu extends AbstractContainerMenu {
    /** The window at its full size. The slots are in the sample panel at its right side (see ResearchLabLayout). */
    public static final int WIDTH = 464;
    public static final int HEIGHT = 256;
    public static final int SAMPLE_X = 289;
    public static final int SAMPLE_Y = 53;
    public static final int INV_X = 289;
    public static final int INV_Y = 80;
    public static final int HOTBAR_Y = 138;
    /** The first of the crystal's slots; the others are placed from it. */
    public static final int CRYSTAL_X = 289;
    public static final int CRYSTAL_Y = 53;
    private static final int CRYSTAL_STEP = 22;
    /** From the first ingredient to the slot the crystal comes out of. */
    private static final int CRYSTAL_RESULT = 144;

    public static final int SAMPLE_SLOT = 0;
    public static final int PLAYER_INV_START = 1;
    public static final int PLAYER_INV_END = PLAYER_INV_START + 27;
    public static final int HOTBAR_END = PLAYER_INV_END + 9;

    private final ContainerLevelAccess access;
    private final ContainerData data;
    private final ResearchLabBlockEntity lab;
    private final boolean mine;
    private final String ownerName;
    private final int labAge;
    /** Client side: whether the sample panel is open. Its slots are out of reach while it is closed. */
    private boolean slotsShown = true;
    /** Client side: whether the panel shows the crystal's slots and not the sample's. */
    private boolean crystalShown;
    /** The crystal's numbers and the index of its first slot; null and -1 in a lab that grows none. */
    private final ContainerData crystal;
    private int crystalStart = -1;

    /** Client side: the lab is known only by what the server sends. */
    public ResearchLabMenu(int id, Inventory inventory, RegistryFriendlyByteBuf buf) {
        this(id, inventory, buf.readBlockPos(), buf.readBoolean(), buf.readUtf(64), buf.readVarInt(), buf.readBoolean());
    }

    private ResearchLabMenu(int id, Inventory inventory, BlockPos pos, boolean mine, String ownerName, int labAge, boolean crystals) {
        this(id, inventory, clientSamples(), new SimpleContainerData(ResearchLabBlockEntity.DATA_COUNT),
                ContainerLevelAccess.NULL, null, mine, ownerName, labAge,
                crystals ? new CrystalGrowth.Slots() : null, crystals ? new SimpleContainerData(CrystalGrowth.DATA_COUNT) : null);
    }

    /** The client's stand-in for the lab's slot. It takes what the real one takes, so a click looks right at once. */
    private static ItemStackHandler clientSamples() {
        return new ItemStackHandler(1) {
            @Override
            public boolean isItemValid(int slot, ItemStack stack) {
                return stack.getItem() instanceof ResearchSampleItem;
            }
        };
    }

    /** Server side. */
    public ResearchLabMenu(int id, Inventory inventory, ResearchLabBlockEntity lab) {
        this(id, inventory, lab.samples(), lab.data(),
                ContainerLevelAccess.create(lab.getLevel(), lab.getBlockPos()), lab,
                lab.ownedBy(inventory.player), lab.ownerName(), lab.highestAge(),
                lab.crystal() == null ? null : lab.crystal().items(), lab.crystal() == null ? null : lab.crystal().data());
    }

    private ResearchLabMenu(int id, Inventory inventory, IItemHandler samples, ContainerData data,
            ContainerLevelAccess access, ResearchLabBlockEntity lab, boolean mine, String ownerName, int labAge,
            IItemHandler crystalItems, ContainerData crystal) {
        super(ModMenus.RESEARCH_LAB.get(), id);
        this.access = access;
        this.data = data;
        this.lab = lab;
        this.mine = mine;
        this.ownerName = ownerName == null ? "" : ownerName;
        this.labAge = labAge;
        this.crystal = crystal;
        addSlot(new SlotItemHandler(samples, 0, SAMPLE_X, SAMPLE_Y) {
            @Override
            public boolean isActive() {
                return slotsShown && !crystalShown;
            }
        });
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(playerSlot(inventory, col + (row + 1) * 9, INV_X + col * 18, INV_Y + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(playerSlot(inventory, col, INV_X + col * 18, HOTBAR_Y));
        }
        addDataSlots(data);
        if (crystal != null) {
            addCrystal(crystalItems);
        }
    }

    /** Where a crystal slot is, counted as the other slots' places are. */
    public static int crystalX(int slot) {
        return CRYSTAL_X + (slot == CrystalGrowth.RESULT ? CRYSTAL_RESULT : slot * CRYSTAL_STEP);
    }

    /** Last of all, so nothing else changes place with it. */
    private void addCrystal(IItemHandler items) {
        crystalStart = slots.size();
        for (int slot = 0; slot < CrystalGrowth.SLOTS; slot++) {
            addSlot(new SlotItemHandler(items, slot, crystalX(slot), CRYSTAL_Y) {
                @Override
                public boolean isActive() {
                    return slotsShown && crystalShown;
                }
            });
        }
        addDataSlots(crystal);
    }

    /** Whether this lab grows crystals. */
    public boolean growsCrystals() {
        return crystal != null;
    }

    /** One of the crystal's slots, by its number in {@link CrystalGrowth}. */
    public Slot crystalSlot(int slot) {
        return slots.get(crystalStart + slot);
    }

    public boolean isCrystalSlot(Slot slot) {
        return crystalStart >= 0 && slot.index >= crystalStart && slot.index < crystalStart + CrystalGrowth.SLOTS;
    }

    public CrystalGrowth.State crystalState() {
        CrystalGrowth.State[] states = CrystalGrowth.State.values();
        return states[Math.clamp(crystal.get(CrystalGrowth.DATA_STATE), 0, states.length - 1)];
    }

    /** How far the crystal has grown, 0 to 1. */
    public float crystalProgress() {
        return Math.clamp(crystal.get(CrystalGrowth.DATA_PROGRESS), 0, 1000) / 1000.0F;
    }

    /** Seconds the crystal still needs. */
    public int crystalSeconds() {
        return Math.max(0, crystal.get(CrystalGrowth.DATA_SECONDS));
    }

    /** Client side: shows the crystal's slots in the open panel, or the sample's. */
    public void showCrystal(boolean shown) {
        crystalShown = shown && growsCrystals();
    }

    public boolean crystalShown() {
        return crystalShown;
    }

    private Slot playerSlot(Inventory inventory, int index, int x, int y) {
        return new Slot(inventory, index, x, y) {
            @Override
            public boolean isActive() {
                return slotsShown;
            }
        };
    }

    public void showSlots(boolean shown) {
        slotsShown = shown;
    }

    /** False on the client until the server has told what the lab is doing. */
    public boolean ready() {
        return data.get(ResearchLabBlockEntity.DATA_AGE) != 0;
    }

    /** True when the player looking at the screen is the one this lab works for. */
    public boolean mine() {
        return mine;
    }

    public String ownerName() {
        return ownerName;
    }

    /** The last age this lab can do projects of. */
    public int labAge() {
        return labAge;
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

    /** The age the owner has reached. */
    public int age() {
        return Ages.clamp(data.get(ResearchLabBlockEntity.DATA_AGE));
    }

    /** Blocks the owner's wrights have placed in this age. */
    public int built() {
        int part = (1 << ResearchLabBlockEntity.DONE_BITS) - 1;
        return data.get(ResearchLabBlockEntity.DATA_BUILT) & part
                | (data.get(ResearchLabBlockEntity.DATA_BUILT + 1) & part) << ResearchLabBlockEntity.DONE_BITS;
    }

    /** Whether the owner has flown a full wright of this age. */
    public boolean flown() {
        return data.get(ResearchLabBlockEntity.DATA_FLOWN) != 0;
    }

    /** The age of the samples in the lab, or 0 when there are none. */
    public int sampleAge() {
        return ResearchSampleItem.ageOf(getSlot(SAMPLE_SLOT).getItem());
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
    public static final int OPEN_AGE = 4;

    public static int button(int action, ResearchNode node) {
        return action * ACTIONS + node.ordinal();
    }

    /** The button that opens the age after {@code age}. It names the age, so a second click cannot open one more. */
    public static int openAge(int age) {
        return OPEN_AGE * ACTIONS + age;
    }

    /** Samples the owner has already put into this project. */
    public int points(ResearchNode node) {
        return node == null ? 0 : data.get(ResearchLabBlockEntity.DATA_POINTS + node.ordinal());
    }

    /** The screen sends an action and the project it is for (see {@link #button}). Only the owner may change the lab. */
    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (id / ACTIONS == OPEN_AGE) {
            if (lab == null || !lab.ownedBy(player) || !(player instanceof ServerPlayer server) || id % ACTIONS != age() || !Breakthrough.open(server)) {
                return false;
            }
            broadcastChanges();
            return true;
        }
        ResearchNode node = ResearchNode.at(id % ACTIONS);
        if (node == null || lab == null || !lab.ownedBy(player)) {
            return false;
        }
        ResearchNode before = lab.target();
        switch (id / ACTIONS) {
            case PICK -> lab.pick(node);
            case QUEUE -> lab.toggleQueue(node);
            case UP -> lab.move(node, true);
            case DOWN -> lab.move(node, false);
            default -> {
                return false;
            }
        }
        if (player instanceof ServerPlayer server) {
            if (lab.target() == node && before != node) {
                WrightSounds.tell(server, ModSounds.RESEARCH_START.get(), 0.6F);
            } else if (id / ACTIONS == QUEUE && lab.queue().contains(node)) {
                WrightSounds.tell(server, ModSounds.RESEARCH_QUEUE_ADD.get(), 0.6F);
            }
        }
        broadcastChanges();
        return true;
    }

    @Override
    public boolean stillValid(Player player) {
        return lab == null || stillValid(access, player, lab.getBlockState().getBlock());
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (index < SAMPLE_SLOT || index >= slots.size()) {
            return ItemStack.EMPTY;
        }
        Slot slot = slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();
        int ingredient = growsCrystals() ? CrystalGrowth.slotFor(stack) : -1;
        if (index == SAMPLE_SLOT || isCrystalSlot(slot)) {
            if (!moveItemStackTo(stack, PLAYER_INV_START, HOTBAR_END, true)) {
                return ItemStack.EMPTY;
            }
        } else if (stack.getItem() instanceof ResearchSampleItem) {
            if (!moveItemStackTo(stack, SAMPLE_SLOT, SAMPLE_SLOT + 1, false)) {
                return ItemStack.EMPTY;
            }
        } else if (ingredient >= 0) {
            if (!moveItemStackTo(stack, crystalStart + ingredient, crystalStart + ingredient + 1, false)) {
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
