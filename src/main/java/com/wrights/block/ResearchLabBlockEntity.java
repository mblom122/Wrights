package com.wrights.block;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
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
import com.wrights.item.FreeWork;
import com.wrights.item.ModItems;
import com.wrights.item.ResearchSampleItem;
import com.wrights.menu.ResearchLabMenu;
import com.wrights.platform.Nbt;
import com.wrights.platform.Stacks;
import com.wrights.research.Ages;
import com.wrights.research.LabTeam;
import com.wrights.research.LabWork;
import com.wrights.research.Research;
import com.wrights.research.ResearchLedger;
import com.wrights.research.ResearchNode;
import com.wrights.research.ResearchProgress;
import com.wrights.research.ResearchSet;

/**
 * A Research Lab or a Basic Research Lab, which differ only in the last age they can do projects of. It works for the player who placed it: it takes one Research Sample at a
 * time from its slots, spends a while on it, and counts it towards the project its owner picked. That project and the
 * queue after it are the player's and not the lab's ({@link ResearchProgress#line}), so all their labs work together.
 */
public class ResearchLabBlockEntity extends BlockEntity implements MenuProvider {
    /**
     * Numbers the open screen is sent: the work all the owner's labs have done on the samples they are on, the project,
     * and the owner's research. Each one travels as a short, so the work is sent as parts of a sample and seconds.
     */
    public static final int DATA_PROGRESS = 0;
    /** Seconds until the next sample of the project is done, in whichever lab. */
    public static final int DATA_SECONDS = 1;
    /** The project's index plus one; 0 when the lab is idle. */
    public static final int DATA_TARGET = 2;
    /** First of the owner's finished projects, as the parts of a {@link ResearchSet}. */
    public static final int DATA_DONE = 3;
    /** What fits of a bigger number in one that travels as a short. */
    public static final int DONE_BITS = 15;
    public static final int DONE_WORDS = ResearchSet.parts(ResearchNode.places());
    /** Projects waiting in the owner's queue: index plus one each, 0 for a free place. One with levels can wait once for each. */
    public static final int QUEUE_MAX = ResearchNode.places();
    public static final int DATA_QUEUE = DATA_DONE + DONE_WORDS;
    /** First of one number per project: the samples already worked into its next level. */
    public static final int DATA_POINTS = DATA_QUEUE + QUEUE_MAX;
    /** The owner's age, the blocks built in it ({@link #DONE_BITS} per number, the low ones first) and whether a full wright has flown. */
    public static final int DATA_AGE = DATA_POINTS + ResearchNode.count();
    public static final int DATA_BUILT = DATA_AGE + 1;
    public static final int DATA_FLOWN = DATA_BUILT + 2;
    /** How many of the owner's labs work now, and why none does (a {@link LabTeam.Wait}). */
    public static final int DATA_LABS = DATA_FLOWN + 1;
    public static final int DATA_WAIT = DATA_LABS + 1;
    /** The Forge Energy this lab holds ({@link #DONE_BITS} per number, the low ones first), and what the Wrightports beside it do. */
    public static final int DATA_ENERGY = DATA_WAIT + 1;
    public static final int DATA_PORTS = DATA_ENERGY + 2;
    /** The project this lab itself is on or lacks only the power for, index plus one, and whether it stands still for power. */
    public static final int DATA_ON = DATA_PORTS + 1;
    public static final int DATA_DARK = DATA_ON + 1;
    /** Whether the owner pays nothing, as in Creative. */
    public static final int DATA_FREE = DATA_DARK + 1;
    public static final int DATA_COUNT = DATA_FREE + 1;
    /** Parts of a sample {@link #DATA_PROGRESS} counts in. Many labs together can have several samples started. */
    public static final int SAMPLE_PARTS = 100;

    /** One slot for each age the lab can do, the first age first. */
    private final ItemStackHandler samples;
    /** The same slots, as the work knows them. */
    private final LabWork.Samples stock = new LabWork.Samples() {
        @Override
        public int count(int age) {
            return age <= samples.getSlots() ? samples.getStackInSlot(age - 1).getCount() : 0;
        }

        @Override
        public void take(int age) {
            samples.extractItem(age - 1, 1, false);
        }

        @Override
        public boolean giveBack(int age) {
            return samples.insertItem(age - 1, new ItemStack(ModItems.sample(age)), false).isEmpty();
        }
    };

    private final class Slots extends ItemStackHandler {
        private Slots(int count) {
            super(count);
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return goesIn(slot, stack);
        }

        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
        }
    }

    /** What hoppers and pipes reach. They put samples in, and take none out. */
    private final IItemHandler pipes;
    private final OldLabCrystal oldCrystal = new OldLabCrystal();

    @Nullable
    private UUID owner;
    private String ownerName = "";
    private final LabWork work = new LabWork();
    private final LabPower power = new LabPower(this);
    private final PortPower ports = new PortPower();
    /** Whether the owner pays nothing now, as looked up each tick. */
    private boolean free;
    /** The project and queue this lab was saved with before all labs shared one. They go to the owner's as soon as it ticks. */
    private final List<ResearchNode.Level> oldQueue = new ArrayList<>();
    /** Samples from the lab's old single slot that none of the new ones takes. They drop beside it as soon as it ticks. */
    private final List<ItemStack> noSlot = new ArrayList<>();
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
            if (!(level instanceof ServerLevel server) || owner == null) {
                return 0;
            }
            ResearchLedger ledger = ResearchLedger.get(server.getServer());
            ResearchProgress research = ledger.of(owner);
            ResearchNode target = research.line().target();
            LabTeam labs = research.labs();
            if (index == DATA_PROGRESS) {
                return (int) Math.min(Short.MAX_VALUE, labs.started(target) * SAMPLE_PARTS);
            }
            if (index == DATA_SECONDS) {
                return labs.secondsLeft(target, WrightsConfig.researchSampleTicks());
            }
            if (index == DATA_TARGET) {
                return target == null ? 0 : target.ordinal() + 1;
            }
            if (index >= DATA_QUEUE && index < DATA_QUEUE + QUEUE_MAX) {
                int at = index - DATA_QUEUE;
                return at < research.line().waiting().size() ? research.line().waiting().get(at).ordinal() + 1 : 0;
            }
            if (index == DATA_LABS) {
                return labs.shown();
            }
            if (index == DATA_ENERGY || index == DATA_ENERGY + 1) {
                return power.getEnergyStored() >>> (index - DATA_ENERGY) * DONE_BITS & (1 << DONE_BITS) - 1;
            }
            if (index == DATA_PORTS) {
                return ports.ports().ordinal();
            }
            if (index == DATA_ON) {
                ResearchNode on = work.wants() != null ? work.wants() : labs.claim(key());
                return on == null ? 0 : on.ordinal() + 1;
            }
            if (index == DATA_DARK) {
                return work.dark() ? 1 : 0;
            }
            if (index == DATA_FREE) {
                return free ? 1 : 0;
            }
            if (index == DATA_WAIT) {
                return research.waits().ordinal();
            }
            if (index >= DATA_DONE && index < DATA_DONE + DONE_WORDS) {
                return ledger.mask(owner).part(index - DATA_DONE);
            }
            if (index == DATA_AGE) {
                return ledger.age(owner);
            }
            if (index == DATA_BUILT || index == DATA_BUILT + 1) {
                return ledger.built(owner) >>> (index - DATA_BUILT) * DONE_BITS & (1 << DONE_BITS) - 1;
            }
            if (index == DATA_FLOWN) {
                return ledger.flown(owner) ? 1 : 0;
            }
            ResearchNode node = ResearchNode.at(index - DATA_POINTS);
            return node == null ? 0 : Math.min(Short.MAX_VALUE, ledger.points(owner, node, Research.cost(node, research.mask())));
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
        samples = new Slots(highestAge());
        pipes = new ForwardingItemHandler(samples) {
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

    /** Whether that sample belongs in that slot. Each slot takes one age only. */
    public static boolean goesIn(int slot, ItemStack stack) {
        return stack.getItem() instanceof ResearchSampleItem && ResearchSampleItem.ageOf(stack) == slot + 1;
    }

    public ItemStackHandler samples() {
        return samples;
    }

    public IItemHandler pipes() {
        return pipes;
    }

    /** What cables see, from every side. */
    public LabPower power() {
        return power;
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

    /** The owner's research, or null off the server or with no owner. */
    @Nullable
    private ResearchProgress research() {
        return level instanceof ServerLevel server && owner != null ? ResearchLedger.get(server.getServer()).of(owner) : null;
    }

    /** The projects waiting after the current one, first first. */
    public List<ResearchNode> queue() {
        ResearchProgress research = research();
        return research == null ? List.of() : research.line().waiting();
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
        leave();
        owner = id;
        ownerName = name == null ? "" : name;
        oldQueue.clear();
        setChanged();
    }

    /** This lab, among all of the owner's. */
    private GlobalPos key() {
        return GlobalPos.of(level.dimension(), worldPosition);
    }

    /** The lab is not there to work any more, so the others may do what it was on. */
    private void leave() {
        ResearchProgress research = research();
        if (research != null) {
            research.labs().leave(key());
        }
    }

    @Override
    public void setRemoved() {
        leave();
        super.setRemoved();
    }

    /** Samples in the lab, with the one it is working on. */
    public int sampleCount() {
        int count = work.started() > 0 ? 1 : 0;
        for (int slot = 0; slot < samples.getSlots(); slot++) {
            count += samples.getStackInSlot(slot).getCount();
        }
        return count;
    }

    /** Everything in the lab, the sample it is working on whole. For a lab that is broken. */
    public List<ItemStack> takeSamples() {
        leave();
        List<ItemStack> all = new ArrayList<>(noSlot);
        noSlot.clear();
        for (int slot = 0; slot < samples.getSlots(); slot++) {
            all.add(samples.extractItem(slot, samples.getSlotLimit(slot), false));
        }
        int started = work.stop();
        if (started > 0) {
            all.add(new ItemStack(ModItems.sample(started)));
        }
        all.removeIf(ItemStack::isEmpty);
        return all;
    }

    /** What the owner's labs are on, or null. */
    @Nullable
    public ResearchNode target() {
        ResearchProgress research = research();
        return research == null ? null : research.line().target();
    }

    /**
     * The owner picked a project to work on now, or its next level. Picking the one the labs are on stops it, and the
     * next project in the queue starts. A project that is done, that still waits on another
     * one, or that this lab cannot do is refused.
     */
    public void pick(ResearchNode node) {
        ResearchProgress research = research();
        changed(research != null && research.line().pick(node, research.mask(), research.age(), highestAge()));
    }

    /**
     * Puts a project at the end of the queue, or takes it out when it is in it already. One with levels goes in
     * once more instead, for the level after ({@link #remove}). A project
     * may wait for one that is ahead of it in the queue, or that the labs are working on.
     */
    public void toggleQueue(ResearchNode node) {
        ResearchProgress research = research();
        changed(research != null && research.line().toggle(node, research.mask(), research.age(), highestAge()));
    }

    /** Takes a project out of the queue. {@code nth}: which of its levels that wait, 0 for the first. */
    public void remove(ResearchNode node, int nth) {
        ResearchProgress research = research();
        changed(research != null && research.line().remove(node, nth, research.mask(), research.age()));
    }

    /** Moves a queued project one place up (towards the front) or down. A move that would put it before a project it needs is refused. */
    public void move(ResearchNode node, int nth, boolean up) {
        ResearchProgress research = research();
        changed(research != null && research.line().move(node, nth, up, research.mask()));
    }

    private void changed(boolean changed) {
        if (changed && level instanceof ServerLevel server) {
            ResearchLedger.get(server.getServer()).setDirty();
        }
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, ResearchLabBlockEntity lab) {
        if (level instanceof ServerLevel server) {
            lab.ports.tick(level, pos, lab.owner, lab.power);
            lab.work(server);
            int display = lab.display().pack();
            if (display != lab.sentDisplay) {
                lab.sentDisplay = display;
                server.sendBlockUpdated(pos, state, state, Block.UPDATE_CLIENTS);
            }
        }
    }

    /**
     * What the lab shows right now: the owner's project while this lab really gets through a sample. A lab that rests
     * because the others are on the last samples waits for nothing.
     */
    private LabDisplay display() {
        ResearchProgress research = WrightsConfig.research() ? research() : null;
        ResearchNode target = research == null ? null : research.line().target();
        int count = sampleCount();
        int best = 0;
        for (int slot = 0; slot < samples.getSlots(); slot++) {
            if (!samples.getStackInSlot(slot).isEmpty() && (best == 0 || target != null && best < target.age())) {
                best = slot + 1;
            }
        }
        if (work.started() > 0) {
            best = work.started();
        }
        if (target == null) {
            return new LabDisplay(null, count, best, 0);
        }
        int cost = Research.cost(target, research.mask());
        int points = research.points(target, cost);
        if (work.dark()) {
            return new LabDisplay(null, count, best, 0, work.wants(), true);
        }
        // Without a claim it still works when it only waits a moment for a weak supply.
        if (research.labs().claim(key()) == null && work.wants() == null) {
            return new LabDisplay(null, count, best, 0, points + research.labs().claimed(target) < cost ? target : null);
        }
        int ticks = WrightsConfig.researchSampleTicks();
        return new LabDisplay(target, count, best, LabDisplay.tenths(points, (int) (research.labs().started(target) * ticks), ticks, cost));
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
            show(LabDisplay.unpack(Nbt.getInt(tag, "Display")));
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
        for (ItemStack stack : noSlot) {
            Block.popResource(server, worldPosition.above(), stack);
        }
        noSlot.clear();
        if (owner == null) {
            return;
        }
        ResearchLedger ledger = ResearchLedger.get(server.getServer());
        ResearchProgress research = ledger.of(owner);
        if (!oldQueue.isEmpty()) {
            research.line().merge(oldQueue, research.mask(), research.age());
            oldQueue.clear();
            ledger.setDirty();
            setChanged();
        }
        if (!WrightsConfig.research()) {
            leave();
            return;
        }
        if (research.line().settle(research.mask(), research.age())) {
            ledger.setDirty();
        }
        ServerPlayer player = server.getServer().getPlayerList().getPlayer(owner);
        free = player != null && FreeWork.of(player);
        ResearchSet before = research.mask();
        ResearchNode node = work.tick(research, key(), stock, (age, look) -> power.pay(free ? 0 : WrightsConfig.researchPerTick(age), look), highestAge(), project -> Research.cost(project, research.mask()), WrightsConfig.researchSampleTicks(), server.getServer().getTickCount());
        if (node != null) {
            ledger.setDirty();
            if (research.level(node) > before.level(node)) {
                Research.finished(server.getServer(), owner, node, research.level(node));
            }
        }
        if (node != null || work.started() > 0 && server.getGameTime() % 20 == 0) {
            setChanged();
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.put("Samples", samples.serializeNBT(registries));
        saveStacks(tag, registries);
        oldCrystal.save(tag, registries);
        if (owner != null) {
            Nbt.putUUID(tag, "Owner", owner);
        }
        tag.putString("OwnerName", ownerName);
        tag.putInt("Started", work.started());
        tag.putInt("Energy", power.getEnergyStored());
        ListTag spent = new ListTag();
        for (double ticks : work.spent()) {
            spent.add(DoubleTag.valueOf(ticks));
        }
        tag.put("Spent", spent);
        if (!oldQueue.isEmpty()) {
            ListTag waiting = new ListTag();
            for (ResearchNode.Level saved : oldQueue) {
                waiting.add(StringTag.valueOf(saved.node().stepId(saved.level())));
            }
            tag.put("Queue", waiting);
        }
    }

    private void saveStacks(CompoundTag tag, HolderLookup.Provider registries) {
        if (noSlot.isEmpty()) {
            return;
        }
        ListTag list = new ListTag();
        for (ItemStack stack : noSlot) {
            list.add(Stacks.save(stack, registries));
        }
        tag.put("NoSlot", list);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        loadSamples(tag, registries);
        oldCrystal.load(tag, registries);
        owner = Nbt.hasUUID(tag, "Owner") ? Nbt.getUUID(tag, "Owner") : null;
        ownerName = Nbt.getString(tag, "OwnerName");
        power.load(Nbt.getInt(tag, "Energy"));
        oldQueue.clear();
        addOld(Nbt.getString(tag, "Target"));
        for (Tag node : Nbt.getList(tag, "Queue", Tag.TAG_STRING)) {
            addOld(node.getAsString());
        }
    }

    private void addOld(String id) {
        ResearchNode.Level saved = ResearchNode.byName(id);
        if (saved != null && !oldQueue.contains(saved)) {
            oldQueue.add(saved);
        }
    }

    /** Puts each sample in the slot of its age. A lab from before it had one for each age has them all in one. */
    private void loadSamples(CompoundTag tag, HolderLookup.Provider registries) {
        noSlot.clear();
        for (Tag stack : Nbt.getList(tag, "NoSlot", Tag.TAG_COMPOUND)) {
            noSlot.add(Stacks.parseOptional(registries, (CompoundTag) stack));
        }
        ItemStackHandler saved = new ItemStackHandler();
        saved.deserializeNBT(registries, Nbt.getCompound(tag, "Samples"));
        for (int slot = 0; slot < samples.getSlots(); slot++) {
            samples.setStackInSlot(slot, ItemStack.EMPTY);
        }
        int first = 0;
        for (int slot = 0; slot < saved.getSlots(); slot++) {
            ItemStack stack = saved.getStackInSlot(slot);
            int age = ResearchSampleItem.ageOf(stack);
            first = first == 0 ? age : first;
            ItemStack left = age > 0 && age <= samples.getSlots() ? samples.insertItem(age - 1, stack, false) : stack;
            if (!left.isEmpty()) {
                noSlot.add(left);
            }
        }
        double[] spent = new double[Ages.LAST + 1];
        // It used to work on the sample in its slot, and took it out when that was done.
        spent[first] = Nbt.getInt(tag, "Cycle");
        ListTag ticks = Nbt.getList(tag, "Spent", Tag.TAG_DOUBLE);
        for (int age = 0; age < Math.min(spent.length, ticks.size()); age++) {
            spent[age] = Nbt.getDouble(ticks, age);
        }
        work.restore(Nbt.getInt(tag, "Started"), spent);
    }

    @Override
    public Component getDisplayName() {
        return getBlockState().getBlock().getName();
    }

    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
        return new ResearchLabMenu(id, inventory, this);
    }

    /** Here and not where the block is clicked: a spectator's click opens the screen without the block. */
    @Override
    public void writeClientSideData(AbstractContainerMenu menu, net.minecraft.network.RegistryFriendlyByteBuf buffer) {
        buffer.writeBlockPos(getBlockPos());
        buffer.writeBoolean(menu instanceof ResearchLabMenu lab && lab.mine());
        buffer.writeUtf(ownerName, 64);
        buffer.writeVarInt(highestAge());
    }
}
