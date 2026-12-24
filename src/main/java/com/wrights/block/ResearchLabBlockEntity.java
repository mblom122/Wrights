package com.wrights.block;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.wrapper.ForwardingItemHandler;

import com.wrights.WrightsConfig;
import com.wrights.item.ResearchSampleItem;
import com.wrights.menu.ResearchLabMenu;
import com.wrights.research.Ages;
import com.wrights.research.Research;
import com.wrights.research.ResearchLedger;
import com.wrights.research.ResearchNode;
import com.wrights.research.ResearchQueue;

/**
 * A Research Lab or a Basic Research Lab, which differ only in the last age they can do projects of. It works for the player who placed it: it takes one Research Sample at a
 * time from its slot, spends a while on it, and counts it towards the project its owner picked.
 * Several labs can work at once, on the same project or on different ones.
 * Every other project can wait in its queue; when one is done the next one starts.
 */
public class ResearchLabBlockEntity extends BlockEntity implements MenuProvider {
    /**
     * Numbers the open screen is sent: the work on the current sample, the project, and the
     * owner's research. Each one travels as a short, so the work is sent as parts per thousand
     * and seconds, never as ticks.
     */
    public static final int DATA_PROGRESS = 0;
    /** Seconds until the sample in the lab is done. */
    public static final int DATA_SECONDS = 1;
    /** The project's index plus one; 0 when the lab is idle. */
    public static final int DATA_TARGET = 2;
    /** First of the owner's finished projects, {@link #DONE_BITS} per number so each fits in a short. */
    public static final int DATA_DONE = 3;
    public static final int DONE_BITS = 15;
    public static final int DONE_WORDS = (ResearchNode.count() + DONE_BITS - 1) / DONE_BITS;
    /** Projects waiting in the lab's queue: index plus one each, 0 for a free place. */
    public static final int QUEUE_MAX = ResearchNode.count();
    public static final int DATA_QUEUE = DATA_DONE + DONE_WORDS;
    /** First of one number per project: the samples already worked into it. */
    public static final int DATA_POINTS = DATA_QUEUE + QUEUE_MAX;
    /** The owner's age, the blocks built in it ({@link #DONE_BITS} per number, the low ones first) and whether a full wright has flown. */
    public static final int DATA_AGE = DATA_POINTS + ResearchNode.count();
    public static final int DATA_BUILT = DATA_AGE + 1;
    public static final int DATA_FLOWN = DATA_BUILT + 2;
    public static final int DATA_COUNT = DATA_FLOWN + 1;

    private final ItemStackHandler samples = new ItemStackHandler(1) {
        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return stack.getItem() instanceof ResearchSampleItem;
        }

        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
        }
    };

    /** What hoppers and pipes reach. Only a Basic Research Lab lets them take samples out again. */
    private final IItemHandler pipes;
    private final OldLabCrystal oldCrystal = new OldLabCrystal();

    @Nullable
    private UUID owner;
    private String ownerName = "";
    @Nullable
    private ResearchNode target;
    private int cycle;
    private final List<ResearchNode> queue = new ArrayList<>();
    /** What the lab shows, as last sent to clients ({@link #display()}); -1 before the first send. */
    private int sentDisplay = -1;
    /** Client side: what the lab shows, as the server last sent it. */
    private LabDisplay shown = LabDisplay.OFF;
    private final LabHologram hologram = new LabHologram();
    /** Client side: the age of the samples last seen in each holder, for one that is fading away. */
    private final int[] holderAge = {Ages.FIRST, Ages.FIRST};
    /** Client side: false until the first display arrives, so a lab that comes into view shows its bay as it is. */
    private boolean displayReceived;
    /** Client side: game times when each bay holder last filled or emptied, and when work last started or stopped. */
    private final long[] holderChanged = {LONG_AGO, LONG_AGO};
    private long workChanged = LONG_AGO;
    /** Client side: how long the samples have been turning, in ticks, up to {@link #workChanged}. */
    private long turned;

    private final ContainerData data = new ContainerData() {
        @Override
        public int get(int index) {
            if (index == DATA_PROGRESS) {
                return (int) Math.min(1000L, cycle * 1000L / WrightsConfig.researchSampleTicks());
            }
            if (index == DATA_SECONDS) {
                return Math.max(0, (WrightsConfig.researchSampleTicks() - cycle + 19) / 20);
            }
            if (index == DATA_TARGET) {
                return target == null ? 0 : target.ordinal() + 1;
            }
            if (index >= DATA_QUEUE && index < DATA_QUEUE + QUEUE_MAX) {
                int at = index - DATA_QUEUE;
                return at < queue.size() ? queue.get(at).ordinal() + 1 : 0;
            }
            if (!(level instanceof ServerLevel server) || owner == null) {
                return 0;
            }
            ResearchLedger ledger = ResearchLedger.get(server.getServer());
            if (index >= DATA_DONE && index < DATA_DONE + DONE_WORDS) {
                return doneWord(ledger.mask(owner), index - DATA_DONE);
            }
            if (index == DATA_AGE) {
                return ledger.age(owner);
            }
            if (index == DATA_BUILT || index == DATA_BUILT + 1) {
                return doneWord(ledger.built(owner), index - DATA_BUILT);
            }
            if (index == DATA_FLOWN) {
                return ledger.flown(owner) ? 1 : 0;
            }
            ResearchNode node = ResearchNode.at(index - DATA_POINTS);
            return node == null ? 0 : Math.min(Short.MAX_VALUE, ledger.points(owner, node, Research.cost(node)));
        }

        @Override
        public void set(int index, int value) {
        }

        @Override
        public int getCount() {
            return DATA_COUNT;
        }
    };

    public ResearchLabBlockEntity(BlockPos pos, BlockState state) {
        super(((ResearchLabBlock) state.getBlock()).entityType(), pos, state);
        pipes = highestAge() < Ages.LAST ? samples : new ForwardingItemHandler(samples) {
            @Override
            public ItemStack extractItem(int slot, int amount, boolean simulate) {
                return ItemStack.EMPTY;
            }
        };
    }

    /** The last age this lab can do projects of. */
    public int highestAge() {
        return ((ResearchLabBlock) getBlockState().getBlock()).highestAge();
    }

    /** The last age it can do projects of for its owner now. */
    private int reach() {
        return Math.min(age(), highestAge());
    }

    public ItemStackHandler samples() {
        return samples;
    }

    public IItemHandler pipes() {
        return pipes;
    }

    /** Takes out what is left from when labs grew crystals. The caller has to put it somewhere. */
    public List<ItemStack> takeOldCrystal() {
        List<ItemStack> things = oldCrystal.take();
        if (!things.isEmpty()) {
            setChanged();
        }
        return things;
    }

    public ContainerData data() {
        return data;
    }

    /** One short-sized part of a done mask, as the lab sends it. */
    public static int doneWord(long mask, int word) {
        return (int) ((mask >>> (word * DONE_BITS)) & ((1 << DONE_BITS) - 1));
    }

    /** The projects waiting after the current one, first first. */
    public List<ResearchNode> queue() {
        return List.copyOf(queue);
    }

    @Nullable
    public UUID owner() {
        return owner;
    }

    public String ownerName() {
        return ownerName;
    }

    public boolean ownedBy(Player player) {
        return player != null && player.getUUID().equals(owner);
    }

    public void assignOwner(UUID id, String name) {
        owner = id;
        ownerName = name == null ? "" : name;
        target = null;
        cycle = 0;
        queue.clear();
        setChanged();
    }

    @Nullable
    public ResearchNode target() {
        return target;
    }

    /**
     * The owner picked a project to work on now. Picking the one the lab is on stops it, and the
     * next project in the queue starts. A project that is done, or that still waits on another
     * one, is refused.
     */
    public void pick(ResearchNode node) {
        long mask = mask();
        if (mask < 0 || !ResearchQueue.canPick(node, mask, reach(), target)) {
            return;
        }
        if (node == target) {
            target = null;
        } else {
            queue.remove(node);
            if (target != null) {
                // The project it was on waits at the front of the queue, with its samples kept.
                queue.add(0, target);
            }
            target = node;
        }
        // Work on a sample belongs to the project it was started for.
        cycle = 0;
        settle(mask);
        setChanged();
    }

    /**
     * Puts a project at the end of the queue, or takes it out when it is in it already. A project
     * may wait for one that is ahead of it in the queue, or that the lab is working on.
     */
    public void toggleQueue(ResearchNode node) {
        long mask = mask();
        if (mask < 0 || node == null || node == target) {
            return;
        }
        if (queue.remove(node)) {
            settle(mask);
            setChanged();
            return;
        }
        if (!ResearchQueue.canQueue(node, mask, reach(), target, queue)) {
            return;
        }
        queue.add(node);
        settle(mask);
        setChanged();
    }

    /** Moves a queued project one place up (towards the front) or down. A move that would put it before a project it needs is refused. */
    public void move(ResearchNode node, boolean up) {
        long mask = mask();
        List<ResearchNode> moved = mask < 0 ? null : ResearchQueue.moved(queue, node, up, mask, target);
        if (moved == null) {
            return;
        }
        queue.clear();
        queue.addAll(moved);
        setChanged();
    }

    /** Drops queued projects that can no longer be reached, and starts the next one when the lab is free. */
    private void settle(long mask) {
        List<ResearchNode> keep = ResearchQueue.kept(queue, mask, target);
        queue.clear();
        queue.addAll(keep);
        ResearchNode next = target == null ? ResearchQueue.next(queue, mask, reach()) : null;
        if (next != null) {
            queue.remove(next);
            target = next;
            cycle = 0;
        }
    }

    /** The age the owner has reached. */
    private int age() {
        return level instanceof ServerLevel server ? ResearchLedger.get(server.getServer()).age(owner) : Ages.FIRST;
    }

    /** The owner's done mask, or -1 off the server or with no owner. */
    private long mask() {
        if (!(level instanceof ServerLevel server) || owner == null) {
            return -1L;
        }
        return ResearchLedger.get(server.getServer()).mask(owner);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, ResearchLabBlockEntity lab) {
        if (level instanceof ServerLevel server) {
            lab.work(server);
            int display = lab.display().pack();
            if (display != lab.sentDisplay) {
                lab.sentDisplay = display;
                server.sendBlockUpdated(pos, state, state, Block.UPDATE_CLIENTS);
            }
        }
    }

    /**
     * What the lab shows right now. It is working only while it really gets through a sample: with a
     * project, and with samples in it that are good enough for that project.
     */
    private LabDisplay display() {
        ItemStack stack = samples.getStackInSlot(0);
        int age = ResearchSampleItem.ageOf(stack);
        boolean working = owner != null && WrightsConfig.research() && target != null && Research.sampleWorks(age, target)
                && target.available(mask(), reach());
        if (!working || !(level instanceof ServerLevel server)) {
            return new LabDisplay(null, stack.getCount(), age, 0, owner != null && WrightsConfig.research() ? target : null);
        }
        int cost = Research.cost(target);
        return new LabDisplay(target, stack.getCount(), age, LabDisplay.tenths(ResearchLedger.get(server.getServer()).points(owner, target, cost),
                cycle, WrightsConfig.researchSampleTicks(), cost));
    }

    /** Client side: what the lab shows. */
    public LabDisplay shown() {
        return shown;
    }

    /** Client side: the hologram over the projector. */
    public LabHologram hologram() {
        return hologram;
    }

    /** Client side: whether the lab is working through a sample. */
    public boolean shownWorking() {
        return shown.project() != null;
    }

    /** Sample holders in the Analysis Bay, the front one first. */
    public static final int BAY_HOLDERS = 2;
    /** Ticks a sample takes to appear in its holder or leave it, and the scan to fade in when work starts. */
    private static final float BAY_TICKS = 14.0F;
    private static final long LONG_AGO = -1000L;

    /** Whether a sample lies in a holder: the front one with one sample in the lab, both with two or more. */
    private static boolean holderFilled(LabDisplay display, int holder) {
        return display.samples() > holder;
    }

    /** Client side: the age of the sample in a holder, or of the one that is just leaving it. */
    public int shownSampleAge(int holder) {
        return holderAge[holder];
    }

    /** Client side: how far the sample in a holder has appeared, 0 (none) to 1. */
    public float shownSample(int holder, float partialTick) {
        return since(holderChanged[holder], partialTick, holderFilled(shown, holder));
    }

    /** Client side: how strongly the samples are being scanned, 0 (at rest) to 1. */
    public float shownScan(float partialTick) {
        return since(workChanged, partialTick, shownWorking());
    }

    /** Client side: how long the samples have been turning, in seconds. It stands still while the lab does. */
    public float shownTurning(float partialTick) {
        return (turned + (shownWorking() ? gameTime() - workChanged + partialTick : 0.0F)) / 20.0F;
    }

    private float since(long change, float partialTick, boolean on) {
        float t = Math.clamp((gameTime() - change + partialTick) / BAY_TICKS, 0.0F, 1.0F);
        t = t * t * (3.0F - 2.0F * t);
        return on ? t : 1.0F - t;
    }

    private long gameTime() {
        return level == null ? 0L : level.getGameTime();
    }

    private void show(LabDisplay display) {
        LabDisplay before = shown;
        shown = display;
        for (int holder = 0; holder < BAY_HOLDERS; holder++) {
            if (holderFilled(display, holder)) {
                holderAge[holder] = display.sampleAge();
            }
        }
        if (!displayReceived) {
            displayReceived = true;
            hologram.start(display.project());
            return;
        }
        long now = gameTime();
        hologram.show(display.project(), now);
        for (int holder = 0; holder < BAY_HOLDERS; holder++) {
            if (holderFilled(before, holder) != holderFilled(display, holder)) {
                holderChanged[holder] = now;
            }
        }
        if ((before.project() == null) != (display.project() == null)) {
            if (before.project() != null) {
                turned += now - workChanged;
            }
            workChanged = now;
        }
    }

    /** Only what the hologram needs: the owner's research and the samples stay on the server. */
    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("Display", display().pack());
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider registries) {
        if (tag.contains("Display")) {
            show(LabDisplay.unpack(tag.getInt("Display")));
        }
    }

    @Override
    public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket packet, HolderLookup.Provider registries) {
        CompoundTag tag = packet.getTag();
        if (tag != null) {
            handleUpdateTag(tag, registries);
        }
    }

    private void work(ServerLevel server) {
        if (owner == null || !WrightsConfig.research()) {
            return;
        }
        if (target == null) {
            int waiting = queue.size();
            if (waiting > 0) {
                settle(ResearchLedger.get(server.getServer()).mask(owner));
                if (queue.size() != waiting) {
                    setChanged();
                }
            }
            return;
        }
        ResearchLedger ledger = ResearchLedger.get(server.getServer());
        if (!target.available(ledger.mask(owner))) {
            // Another lab finished it first. The sample in the slot was not used.
            target = null;
            cycle = 0;
            settle(ledger.mask(owner));
            setChanged();
            return;
        }
        if (!target.available(ledger.mask(owner), reach())) {
            // Chosen before there were ages, or for a better lab. It waits, and lets a queued project that can start go first.
            ResearchNode next = ResearchQueue.next(queue, ledger.mask(owner), reach());
            if (next != null) {
                queue.remove(next);
                queue.add(0, target);
                target = next;
                cycle = 0;
                setChanged();
            }
            return;
        }
        if (!Research.sampleWorks(ResearchSampleItem.ageOf(samples.getStackInSlot(0)), target)) {
            // Out of samples, or the ones in it are of too early an age: the lab waits where it is and uses none.
            return;
        }
        cycle++;
        if (cycle < WrightsConfig.researchSampleTicks()) {
            if (cycle % 20 == 0) {
                setChanged();
            }
            return;
        }
        cycle = 0;
        samples.extractItem(0, 1, false);
        ResearchNode node = target;
        if (ledger.add(owner, node, Research.cost(node))) {
            target = null;
            Research.finished(server.getServer(), owner, node);
            settle(ledger.mask(owner));
        }
        setChanged();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.put("Samples", samples.serializeNBT(registries));
        oldCrystal.save(tag, registries);
        if (owner != null) {
            tag.putUUID("Owner", owner);
        }
        tag.putString("OwnerName", ownerName);
        if (target != null) {
            tag.putString("Target", target.id());
        }
        tag.putInt("Cycle", cycle);
        ListTag waiting = new ListTag();
        for (ResearchNode node : queue) {
            waiting.add(StringTag.valueOf(node.id()));
        }
        tag.put("Queue", waiting);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("Samples")) {
            samples.deserializeNBT(registries, tag.getCompound("Samples"));
        }
        oldCrystal.load(tag, registries);
        owner = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
        ownerName = tag.getString("OwnerName");
        target = ResearchNode.byId(tag.getString("Target"));
        cycle = Math.clamp(tag.getInt("Cycle"), 0, WrightsConfig.researchSampleTicks() - 1);
        queue.clear();
        ListTag waiting = tag.getList("Queue", Tag.TAG_STRING);
        for (int i = 0; i < waiting.size() && queue.size() < QUEUE_MAX; i++) {
            ResearchNode node = ResearchNode.byId(waiting.getString(i));
            if (node != null && node != target && !queue.contains(node)) {
                queue.add(node);
            }
        }
    }

    @Override
    public Component getDisplayName() {
        return getBlockState().getBlock().getName();
    }

    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
        return new ResearchLabMenu(id, inventory, this);
    }
}
