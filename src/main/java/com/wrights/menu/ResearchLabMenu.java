package com.wrights.menu;

import java.util.Collections;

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

import com.wrights.WrightsConfig;
import com.wrights.block.PortPower;
import com.wrights.block.ResearchLabBlockEntity;
import com.wrights.item.ResearchSampleItem;
import com.wrights.research.Ages;
import com.wrights.research.Breakthrough;
import com.wrights.research.LabTeam;
import com.wrights.research.ResearchNode;
import com.wrights.sound.ModSounds;
import com.wrights.sound.WrightSounds;
import com.wrights.platform.KeptItems;

/** The screen of a Research Lab or a Basic Research Lab: one sample slot, the lab's progress, and its owner's research tree. */
public class ResearchLabMenu extends AbstractContainerMenu {
    /** The window at its full size. The slots are in the sample panel at its right side (see ResearchLabLayout). */
    public static final int WIDTH = 464;
    public static final int HEIGHT = 256;
    public static final int SAMPLE_X = 289;
    public static final int SAMPLE_Y = 51;
    public static final int INV_X = 289;
    /** From one sample slot to the next: a Research Lab has five, as wide together as the inventory. */
    public static final int SAMPLE_STEP = 36;
    public static final int INV_Y = 97;
    public static final int HOTBAR_Y = 154;

    /** The first sample slot. The player's own slots come after the last. */
    public static final int SAMPLE_SLOT = 0;

    private final ContainerLevelAccess access;
    private final ContainerData data;
    private final ResearchLabBlockEntity lab;
    private final boolean mine;
    private final String ownerName;
    private final int labAge;
    /** Client side: whether the sample panel is open. Its slots are out of reach while it is closed. */
    private boolean slotsShown = true;

    /** Client side: the lab is known only by what the server sends. */
    public ResearchLabMenu(int id, Inventory inventory, RegistryFriendlyByteBuf buf) {
        this(id, inventory, buf.readBlockPos(), buf.readBoolean(), buf.readUtf(64), buf.readVarInt());
    }

    private ResearchLabMenu(int id, Inventory inventory, BlockPos pos, boolean mine, String ownerName, int labAge) {
        this(id, inventory, clientSamples(labAge), new SimpleContainerData(ResearchLabBlockEntity.DATA_COUNT),
                ContainerLevelAccess.NULL, null, mine, ownerName, labAge);
    }

    /** The client's stand-in for the lab's slots. They take what the real ones take, so a click looks right at once. */
    private static ItemStackHandler clientSamples(int labAge) {
        return new KeptItems(labAge) {
            @Override
            public boolean isItemValid(int slot, ItemStack stack) {
                return ResearchLabBlockEntity.goesIn(slot, stack);
            }
        };
    }

    /** Server side. */
    public ResearchLabMenu(int id, Inventory inventory, ResearchLabBlockEntity lab) {
        this(id, inventory, lab.samples(), lab.data(),
                ContainerLevelAccess.create(lab.getLevel(), lab.getBlockPos()), lab,
                lab.ownedBy(inventory.player), lab.ownerName(), lab.highestAge());
    }

    private ResearchLabMenu(int id, Inventory inventory, IItemHandler samples, ContainerData data,
            ContainerLevelAccess access, ResearchLabBlockEntity lab, boolean mine, String ownerName, int labAge) {
        super(ModMenus.RESEARCH_LAB.get(), id);
        this.access = access;
        this.data = data;
        this.lab = lab;
        this.mine = mine;
        this.ownerName = ownerName == null ? "" : ownerName;
        this.labAge = labAge;
        for (int slot = 0; slot < labAge; slot++) {
            addSlot(new SlotItemHandler(samples, slot, SAMPLE_X + slot * SAMPLE_STEP, SAMPLE_Y) {
                @Override
                public boolean isActive() {
                    return slotsShown;
                }
            });
        }
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(playerSlot(inventory, col + (row + 1) * 9, INV_X + col * 18, INV_Y + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(playerSlot(inventory, col, INV_X + col * 18, HOTBAR_Y));
        }
        addDataSlots(data);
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

    /** What the owner's labs together have done of the samples they are on, 1 for a whole one. */
    public float progress() {
        return Math.max(0, data.get(ResearchLabBlockEntity.DATA_PROGRESS)) / (float) ResearchLabBlockEntity.SAMPLE_PARTS;
    }

    /** How many of the owner's labs work now. */
    public int labs() {
        return Math.max(0, data.get(ResearchLabBlockEntity.DATA_LABS));
    }

    /** What all of them stand still for. */
    public LabTeam.Wait waits() {
        LabTeam.Wait[] all = LabTeam.Wait.values();
        return all[Math.clamp(data.get(ResearchLabBlockEntity.DATA_WAIT), 0, all.length - 1)];
    }

    /** The Forge Energy this lab holds. */
    public int energy() {
        int part = (1 << ResearchLabBlockEntity.DONE_BITS) - 1;
        return data.get(ResearchLabBlockEntity.DATA_ENERGY) & part
                | (data.get(ResearchLabBlockEntity.DATA_ENERGY + 1) & part) << ResearchLabBlockEntity.DONE_BITS;
    }

    /** What the Wrightports beside it do. */
    public PortPower.Ports ports() {
        PortPower.Ports[] all = PortPower.Ports.values();
        return all[Math.clamp(data.get(ResearchLabBlockEntity.DATA_PORTS), 0, all.length - 1)];
    }

    /** The project this lab itself is on, or lacks only the power for. Null when it rests or waits for something else. */
    public ResearchNode on() {
        return ResearchNode.at(data.get(ResearchLabBlockEntity.DATA_ON) - 1);
    }

    /** Whether this lab stands still because it has no power. */
    public boolean dark() {
        return data.get(ResearchLabBlockEntity.DATA_DARK) != 0;
    }

    /** Whether something this lab can do takes power from its owner. */
    public boolean usesPower() {
        return data.get(ResearchLabBlockEntity.DATA_FREE) == 0 && WrightsConfig.researchMostPerTick(labAge) > 0;
    }

    /** Whether projects take power from the owner in any of their labs. */
    public boolean paysPower() {
        return data.get(ResearchLabBlockEntity.DATA_FREE) == 0 && WrightsConfig.researchMostPerTick(Ages.LAST) > 0;
    }

    /** Where the player's own slots start: there is one sample slot for each age the lab can do. */
    public int inventoryStart() {
        return SAMPLE_SLOT + labAge;
    }

    /** Samples of that age in the lab. */
    public int samples(int age) {
        return age < 1 || age > labAge ? 0 : getSlot(SAMPLE_SLOT + age - 1).getItem().getCount();
    }

    /** Samples in the lab that work for that project; all of them without one. */
    public int samplesFor(ResearchNode node) {
        int count = 0;
        for (int age = node == null ? 1 : node.age(); age <= labAge; age++) {
            count += samples(age);
        }
        return count;
    }

    /** The age of the samples the lab takes for that project: its own first, then the nearest later. Its own too when there are none. */
    public int sampleAge(ResearchNode node) {
        for (int age = node.age(); age <= labAge; age++) {
            if (samples(age) > 0) {
                return age;
            }
        }
        return node.age();
    }

    /** Seconds until the first of those samples is done. */
    public int secondsLeft() {
        return Math.max(0, data.get(ResearchLabBlockEntity.DATA_SECONDS));
    }

    /** The project the lab is working on, or null. */
    public ResearchNode target() {
        return ResearchNode.at(data.get(ResearchLabBlockEntity.DATA_TARGET) - 1);
    }

    /** The owner's finished projects. */
    public com.wrights.research.ResearchSet doneMask() {
        return com.wrights.research.ResearchSet.ofParts(ResearchLabBlockEntity.DONE_WORDS, word -> data.get(ResearchLabBlockEntity.DATA_DONE + word));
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

    /** The projects waiting in the owner's queue, first first. One with levels is there once for each level that waits. */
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

    /** Button ids: action times {@link #ACTIONS}, plus which of the project's levels in the queue times {@link #LEVELS}, plus the project's index. */
    public static final int ACTIONS = 10_000;
    static final int LEVELS = 500;
    public static final int PICK = 0;
    public static final int QUEUE = 1;
    public static final int UP = 2;
    public static final int DOWN = 3;
    public static final int OPEN_AGE = 4;
    public static final int REMOVE = 5;

    public static int button(int action, ResearchNode node) {
        return button(action, node, 0);
    }

    /** {@code nth}: which of the project's levels that wait in the queue, 0 for the first. */
    public static int button(int action, ResearchNode node, int nth) {
        return action * ACTIONS + nth * LEVELS + node.ordinal();
    }

    /** The button that opens the age after {@code age}. It names the age, so a second click cannot open one more. */
    public static int openAge(int age) {
        return OPEN_AGE * ACTIONS + age;
    }

    /** Samples the owner has already put into the next level of this project. */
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
        ResearchNode node = ResearchNode.at(id % ACTIONS % LEVELS);
        int nth = id % ACTIONS / LEVELS;
        if (node == null || lab == null || !lab.ownedBy(player)) {
            return false;
        }
        ResearchNode before = lab.target();
        int waited = Collections.frequency(lab.queue(), node);
        switch (id / ACTIONS) {
            case PICK -> lab.pick(node);
            case QUEUE -> lab.toggleQueue(node);
            case UP -> lab.move(node, nth, true);
            case DOWN -> lab.move(node, nth, false);
            case REMOVE -> lab.remove(node, nth);
            default -> {
                return false;
            }
        }
        if (player instanceof ServerPlayer server) {
            if (lab.target() == node && before != node) {
                WrightSounds.tell(server, ModSounds.RESEARCH_START.get(), 0.6F);
            } else if (id / ACTIONS == QUEUE && Collections.frequency(lab.queue(), node) > waited) {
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
        int bag = inventoryStart();
        int hotbar = bag + 27;
        if (index < bag) {
            if (!moveItemStackTo(stack, bag, hotbar + 9, true)) {
                return ItemStack.EMPTY;
            }
        } else if (stack.getItem() instanceof ResearchSampleItem) {
            if (!moveItemStackTo(stack, SAMPLE_SLOT, bag, false)) {
                return ItemStack.EMPTY;
            }
        } else if (index < hotbar) {
            if (!moveItemStackTo(stack, hotbar, hotbar + 9, false)) {
                return ItemStack.EMPTY;
            }
        } else if (!moveItemStackTo(stack, bag, hotbar, false)) {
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
