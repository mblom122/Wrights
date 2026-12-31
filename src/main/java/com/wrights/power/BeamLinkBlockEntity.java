package com.wrights.power;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import it.unimi.dsi.fastutil.longs.LongArrayList;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.energy.IEnergyStorage;

import com.wrights.block.ModBlockEntities;
import com.wrights.energy.PortEnergy;
import com.wrights.platform.Chunks;
import com.wrights.platform.Nbt;
import com.wrights.research.Research;
import com.wrights.research.ResearchNode;
import com.wrights.platform.SavedBlockEntity;
import com.wrights.platform.Sockets;
import com.wrights.platform.Rollback;

/**
 * A Beam Link. A Send link takes power from the block it sits on, and a Receive link gives power to the block it sits on. A Send
 * link knows the links it beams to, which are Receive links or other Send links. A Receive link can beam to other Receive links: it
 * sends on what its own block has no room for. A Send link that another link beams to does the same when it sits on a machine or a
 * Wrightport ({@link #fills}): it fills that first and never empties it. All the links that are joined make one network ({@link BeamNets}). The network moves
 * the power, once in a tick: see {@link BeamNet}. A link holds no power of its
 * own but {@link #carry()}: what a cable or a generator pushed into a Send link since the last tick, what a block took less of than
 * it said it would, and what a link of its network held that was broken. That is saved, so none is made and none is lost.
 */
public class BeamLinkBlockEntity extends SavedBlockEntity {
    /** Ticks its tip and its beams stay lit after the last power went through. */
    public static final int GLOW = 40;
    /** Ticks between two looks at its owner's research. */
    private static final int LOOK_EVERY = 20;
    /** Ticks between two looks at which of its beams have gone dark. */
    private static final int LOOK_BEAMS = 5;
    /** How long its arms take to fold in or out, in ticks. */
    private static final double FOLD_TICKS = 10.0;
    private static final long NEVER = Long.MIN_VALUE / 2;
    private static final String OWNER = "Owner";
    private static final String TARGETS = "Targets";
    private static final String LIVE = "Live";
    /** Written since beams go one way, and which beams of an older world have not been looked at yet: see {@link BeamNets}. */
    private static final String ONE_WAY = "OneWay";
    private static final String OLD = "Old";
    private static final String TIER = "Tier";
    private static final String CARRY = "Carry";
    private static final String FROM = "From";
    private static final Direction[] SIDES = Direction.values();

    @Nullable
    private UUID owner;
    /** Client only: how far its arms are folded in, below 0 until it is first seen, and when that was last looked up. */
    private float fold = -1.0F;
    private double foldAt;
    /** The links it beams to, in the order they were joined. */
    private final List<BlockPos> targets = new ArrayList<>();
    /** Of those, the ones power went over the beam to a moment ago. On the client: what its beams show. */
    private final Set<BlockPos> live = new HashSet<>();
    /** Of {@link #targets}, those from a world where power went over a beam both ways. */
    private final Set<BlockPos> old = new HashSet<>();
    /** When power last went over the beam to each of {@link #targets}. */
    private long[] flowedAt = new long[0];
    /** True when a beam has lit up since the clients were last told. */
    private boolean beamsChanged;
    private long beamsLooked = NEVER;
    /** 1 in the Tempest age, 2 and 3 with the second and third research. 0 until the first look. */
    private int tier;
    private int sinceLook;
    /** Power that waits in it for the network's next go. See the class. */
    private int carry;
    /** On a Send link: where the links are that beam to it, also those that are not loaded now. */
    private long[] from = new long[0];
    /** Whether the block it sits on has been seen to give power: it is a cable or a store of some kind, and no machine. */
    private boolean hostGives;
    private final IEnergyStorage socket = new Socket(null);
    private final IEnergyStorage[] sockets = new IEnergyStorage[SIDES.length];
    private long lastFlow = NEVER;
    /** What went through in this second and in the one before, for those who look at it. */
    private long second = Long.MIN_VALUE;
    private long inSecond;
    private long inSecondBefore;
    /** Of that, what went out over its beams. */
    private long onInSecond;
    private long onInSecondBefore;
    /** The network it is in. Null until it is found, and again when something about it changed. Kept by {@link BeamNets}. */
    @Nullable
    BeamNet net;
    /** Its number in that network. */
    int place = -1;
    /** Whether {@link BeamNets} knows it. */
    boolean registered;
    /** The socket of the block it sits on, kept by the game until that block changes. */
    @Nullable
    private java.util.function.Supplier<IEnergyStorage> hostCache;

    public BeamLinkBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.BEAM_LINK.get(), pos, state);
    }

    public BeamMode mode() {
        return getBlockState().getValue(BeamLinkBlock.MODE);
    }

    public Direction facing() {
        return getBlockState().getValue(BeamLinkBlock.FACING);
    }

    @Nullable
    public UUID owner() {
        return owner;
    }

    /** One placed by a machine or a command works for the first player to use it. */
    public void claim(Player player) {
        if (owner == null) {
            owner = player.getUUID();
            tier = 0;
            BeamNets.changed(this);
            setChanged();
        }
    }

    /**
     * How far its arms are folded in towards the crystal, for the renderer: 1 is in, as on a Send link, and 0 is out, as on a Receive
     * link. They move there when the link changes, and stand right from the start on one that is seen for the first time.
     *
     * @param now the time in ticks, with the part of the tick
     */
    public float fold(double now) {
        float goal = mode() == BeamMode.SEND ? 1.0F : 0.0F;
        if (fold < 0.0F) {
            fold = goal;
        } else if (fold != goal) {
            float step = (float) Math.clamp((now - foldAt) / FOLD_TICKS, 0.0, 1.0);
            fold = goal > fold ? Math.min(goal, fold + step) : Math.max(goal, fold - step);
        }
        foldAt = now;
        return fold * fold * (3.0F - 2.0F * fold);
    }

    /** The links it beams to. Power goes over a beam only from this link to that one. */
    public List<BlockPos> targets() {
        return Collections.unmodifiableList(targets);
    }

    /** Whether power went over the beam to that link a moment ago. */
    public boolean live(BlockPos target) {
        return live.contains(target);
    }

    /** Whether power went over any of its beams a moment ago. */
    public boolean sendsNow() {
        return !live.isEmpty();
    }

    /** Whether it has a beam from a world where power went over a beam both ways, or that very one, which may have to be turned round. */
    boolean hasOld() {
        return !old.isEmpty();
    }

    boolean old(BlockPos target) {
        return old.contains(target);
    }

    void settleOld() {
        if (!old.isEmpty()) {
            old.clear();
            setChanged();
        }
    }

    /** Whether any power may come out of the block it sits on, or be pushed in from beside it, now or later. */
    boolean mayGive() {
        if (carry > 0 || !level.isLoaded(hostPos())) {
            return true;
        }
        IEnergyStorage on = hostStore();
        if (on != null && on.canExtract()) {
            return true;
        }
        for (Direction side : Direction.values()) {
            BlockPos beside = worldPosition.relative(side);
            if (beside.equals(hostPos())) {
                continue;
            }
            if (!level.isLoaded(beside)) {
                return true;
            }
            BlockState there = level.getBlockState(beside);
            if (there.isAir() || there.getBlock() instanceof BeamLinkBlock) {
                continue;
            }
            if (there.getBlock() instanceof EnergyCableBlock) {
                return true;
            }
            IEnergyStorage socket = Sockets.energy(level, beside, side.getOpposite());
            if (socket != null && socket.canExtract()) {
                return true;
            }
        }
        return false;
    }

    /** 1, 2 or 3, as last looked up. On the client: as the server last said. */
    public int tier() {
        return Math.max(1, tier);
    }

    /** Its owner's research, looked up now. */
    public int lookUpTier() {
        if (level != null && !level.isClientSide()) {
            int before = tier;
            tier = researched();
            sinceLook = 0;
            if (Math.max(1, before) != tier) {
                // Its beams reach and carry something else now.
                BeamNets.changed(this);
                show();
            }
        }
        return tier();
    }

    private int researched() {
        return 1 + Research.level(level.getServer(), owner, ResearchNode.STRONGER_BEAMS);
    }

    /** The first look, for the network that is being found: what its beams carry must be known by then. */
    void settleTier() {
        if (tier == 0 && level != null && !level.isClientSide()) {
            tier = researched();
            // Not all look again in the same tick.
            sinceLook = Math.floorMod(worldPosition.hashCode(), LOOK_EVERY);
        }
    }

    /** What the block beside it sees: a Send link takes power in, a Receive link takes none. */
    public IEnergyStorage socket() {
        return socket;
    }

    /** The same for the block on that side of it. */
    public IEnergyStorage socket(@Nullable Direction side) {
        if (side == null) {
            return socket;
        }
        int at = side.ordinal();
        if (sockets[at] == null) {
            sockets[at] = new Socket(side);
        }
        return sockets[at];
    }

    /**
     * Whether a Send link that another link beams to fills the block it sits on, whose socket is {@code on}, before it sends anything
     * on, and never takes from it. So it is on a machine and on a Wrightport. A generator, a cable and a battery give their power there too.
     */
    boolean fills(IEnergyStorage on) {
        return on instanceof PortEnergy.Buffer || onMachine(on);
    }

    /** Whether the block it sits on only uses power, as far as has been seen. */
    boolean onMachine(IEnergyStorage on) {
        hostGives |= on.canExtract();
        return !hostGives && on.canReceive() && !EnergyCableBlock.isSocket(on);
    }

    /** Remembers which links beam to it. {@code aimed}: those that are loaded, or null. One that is not loaded is kept until it is seen to be gone. */
    void learnFrom(@Nullable LongArrayList aimed) {
        LongArrayList now = aimed == null ? new LongArrayList() : new LongArrayList(aimed);
        for (long at : from) {
            if (!now.contains(at) && (!level.isLoaded(BlockPos.of(at))
                    || level.getBlockEntity(BlockPos.of(at)) instanceof BeamLinkBlockEntity owner && owner.targets().contains(worldPosition))) {
                now.add(at);
            }
        }
        long[] all = now.toLongArray();
        Arrays.sort(all);
        if (!Arrays.equals(all, from)) {
            from = all;
            BeamNet.saveLater((ServerLevel) level, Chunks.key(worldPosition));
        }
    }

    /** Whether a link that is not loaded now beams to it. */
    boolean fedFromAway() {
        for (long at : from) {
            if (!level.isLoaded(BlockPos.of(at))) {
                return true;
            }
        }
        return false;
    }

    /** Forge Energy per tick that went through it in the last full second. */
    public int rate() {
        return lastSecond(inSecondBefore, inSecond);
    }

    /** Of {@link #rate()}: what went out over its beams. The rest went into its own block. */
    public int rateOn() {
        return lastSecond(onInSecondBefore, onInSecond);
    }

    private int lastSecond(long before, long latest) {
        if (level == null) {
            return 0;
        }
        long now = level.getGameTime() / 20;
        return now == second ? BeamMath.perTick(before) : now == second + 1 ? BeamMath.perTick(latest) : 0;
    }

    /** Power that waits in it for the network's next go. */
    public int carry() {
        return carry;
    }

    // ------------------------------------------------------------------ joining

    /**
     * It beams to {@code target} from now on: power goes there from this link and never back. A Send link sends what it takes and what
     * comes to it, and a Receive link what comes to it and its own block has no room for.
     */
    public void connect(BlockPos target) {
        if (!targets.contains(target) && !target.equals(worldPosition)) {
            BlockPos to = target.immutable();
            targets.add(to);
            flowedAt = Arrays.copyOf(flowedAt, targets.size());
            flowedAt[targets.size() - 1] = NEVER;
            BeamNets.joined(this, to);
            changedLinks();
        }
    }

    public void disconnect(BlockPos target) {
        int slot = targets.indexOf(target);
        if (slot >= 0) {
            targets.remove(slot);
            int left = targets.size();
            System.arraycopy(flowedAt, slot + 1, flowedAt, slot, left - slot);
            flowedAt = Arrays.copyOf(flowedAt, left);
            live.remove(target);
            old.remove(target);
            BeamNets.parted(this, target);
            changedLinks();
        }
    }

    /**
     * Send becomes Receive and back. Returns what it is now. It lets go of the beams it owns, which mean something else on the other
     * kind; the beams that other links have to it stay.
     */
    public BeamMode change() {
        BeamMode next = mode().other();
        if (next == BeamMode.RECEIVE) {
            letGoOfPower();
        }
        for (int i = targets.size() - 1; i >= 0; i--) {
            BeamNets.parted(this, targets.get(i));
        }
        targets.clear();
        flowedAt = new long[0];
        live.clear();
        old.clear();
        lastFlow = NEVER;
        hostCache = null;
        level.setBlock(worldPosition, getBlockState().setValue(BeamLinkBlock.MODE, next).setValue(BeamLinkBlock.ACTIVE, false), Block.UPDATE_ALL);
        BeamNets.changed(this);
        changedLinks();
        return next;
    }

    private void changedLinks() {
        setChanged();
        show();
    }

    /** Tells the clients what its beams look like now. */
    private void show() {
        if (level != null && !level.isClientSide()) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    // ------------------------------------------------------------------ in the world

    @Override
    public void onLoad() {
        super.onLoad();
        BeamNets.add(this);
    }

    @Override
    public void setRemoved() {
        BeamNets.remove(this);
        hostCache = null;
        super.setRemoved();
    }

    @Override
    public void onChunkUnloaded() {
        BeamNets.remove(this);
        super.onChunkUnloaded();
    }

    @Override
    public void clearRemoved() {
        super.clearRemoved();
        BeamNets.add(this);
    }

    /**
     * The link is being taken away, or stops sending: the power that waits in it goes to another Send link of its network that beams
     * to somebody, as far along the beams as there is one, or into
     * the block it sits on, or to a Receive link of its network, which puts it into its own block. One that is
     * all alone keeps it. Only when that one is broken is it lost, and that is never more than its beams carried in a tick.
     */
    public void letGoOfPower() {
        if (carry <= 0 || !(level instanceof ServerLevel)) {
            return;
        }
        BeamNet around = BeamNets.of(this);
        for (int i = around.size() - 1; i >= 0 && carry > 0; i--) {
            hand(around, i, around.leadsOn(i));
        }
        if (carry > 0) {
            IEnergyStorage into = host();
            if (into != null && into.canReceive()) {
                carry -= Math.clamp(into.receiveEnergy(carry, false), 0, carry);
            }
        }
        for (int i = 0; i < around.size() && carry > 0; i++) {
            hand(around, i, around.link(i).mode() == BeamMode.RECEIVE);
        }
        setChanged();
    }

    private void hand(BeamNet around, int place, boolean fits) {
        BeamLinkBlockEntity other = around.link(place);
        if (fits && other != this && !other.isRemoved()) {
            other.addCarry(carry);
            other.setChanged();
            carry = 0;
        }
    }

    // ------------------------------------------------------------------ power

    public static void serverTick(Level level, BlockPos pos, BlockState state, BeamLinkBlockEntity link) {
        if (!BeamNets.held()) {
            link.tick(level, pos, state, level.getGameTime());
        }
    }

    /**
     * Its tick. The first link of a network to tick lets the network move its power; for the others that costs a look. The rest is
     * what the link shows: its lit tip and its lit beams, told to the clients only when they change.
     */
    void tick(Level world, BlockPos pos, BlockState state, long now) {
        boolean send = state.getValue(BeamLinkBlock.MODE) == BeamMode.SEND;
        boolean beams = send || !targets.isEmpty();
        if (beams) {
            settleTier();
            if (++sinceLook >= LOOK_EVERY) {
                lookUpTier();
            }
        }
        BeamNet around = net;
        if (around == null || around.dead()) {
            around = BeamNets.of(this);
        }
        around.tick(now);
        if (around.dead()) {
            // It saw that something about it has changed, and moved nothing.
            BeamNets.of(this).tick(now);
        }
        if (!send && carry > 0) {
            // From a Send link that was broken, or from when it was one itself.
            IEnergyStorage into = host();
            if (into != null && into.canReceive()) {
                int took = Math.clamp(into.receiveEnergy(carry, false), 0, carry);
                if (took > 0) {
                    carry -= took;
                    setChanged();
                }
            }
        }
        boolean active = now - lastFlow < GLOW;
        if (state.getValue(BeamLinkBlock.ACTIVE) != active) {
            world.setBlock(pos, state.setValue(BeamLinkBlock.ACTIVE, active), Block.UPDATE_CLIENTS);
        }
        // What lights up is shown at once. What went dark is looked for now and then: most ticks change nothing.
        if (beams && (beamsChanged || now - beamsLooked >= LOOK_BEAMS) && (active || !live.isEmpty())) {
            beamsChanged = false;
            beamsLooked = now;
            showBeams(now);
        }
    }

    /** Tells the clients which beams carry power, when that is something else than they know. */
    private void showBeams(long now) {
        boolean same = true;
        int lit = 0;
        for (int i = 0; i < flowedAt.length && same; i++) {
            boolean on = now - flowedAt[i] < GLOW;
            lit += on ? 1 : 0;
            same = on == live.contains(targets.get(i));
        }
        if (same && lit == live.size()) {
            return;
        }
        live.clear();
        for (int i = 0; i < flowedAt.length; i++) {
            if (now - flowedAt[i] < GLOW) {
                live.add(targets.get(i));
            }
        }
        show();
    }

    /** The block it sits on. */
    BlockPos hostPos() {
        return BeamLinkBlock.host(getBlockState(), worldPosition);
    }

    /** The socket of the block it sits on, on the face it sits on. Null when that block has none, or is not loaded. */
    @Nullable
    public IEnergyStorage host() {
        if (level == null) {
            return null;
        }
        if (level instanceof ServerLevel) {
            return hostStore();
        }
        BlockPos on = hostPos();
        return level.isLoaded(on) ? Sockets.energy(level, on, facing()) : null;
    }

    /** As {@link #host()}, on the server: the game keeps the answer until the block it sits on changes. */
    @Nullable
    IEnergyStorage hostStore() {
        if (hostCache == null) {
            if (!(level instanceof ServerLevel world)) {
                return null;
            }
            hostCache = Sockets.energyCache(world, hostPos(), facing());
        }
        return hostCache.get();
    }

    /** The block it sits on is another one now, and may have been swapped for one without a word to the game's own cache. */
    void hostChanged() {
        hostCache = null;
        hostGives = false;
    }

    @Override
    public void setBlockState(BlockState state) {
        if (state.getValue(BeamLinkBlock.FACING) != facing()) {
            // Turned round: it sits on another block now.
            hostCache = null;
            BeamNets.changed(this);
        }
        super.setBlockState(state);
    }

    /** Takes up to {@code most} of the power that waits in it. Whoever calls this and the next sees to it that the chunk is saved. */
    int takeCarry(int most) {
        int out = Math.clamp(most, 0, carry);
        carry -= out;
        return out;
    }

    void addCarry(int amount) {
        carry = (int) Math.min(Integer.MAX_VALUE, (long) carry + Math.max(0, amount));
    }

    /** Power went over its beam number {@code slot}. */
    void beamCarried(int slot, long now) {
        if (slot >= 0 && slot < flowedAt.length) {
            beamsChanged |= now - flowedAt[slot] >= GLOW;
            flowedAt[slot] = now;
        }
    }

    /** Power went through this link. {@code on}: how much of it went out over its beams. */
    void passed(long amount, long on, long now) {
        lastFlow = now;
        long at = now / 20;
        if (at != second) {
            inSecondBefore = at == second + 1 ? inSecond : 0;
            onInSecondBefore = at == second + 1 ? onInSecond : 0;
            inSecond = 0;
            onInSecond = 0;
            second = at;
        }
        inSecond += amount;
        onInSecond += on;
    }

    /** What a socket changes. All sides share it. */
    private record Waiting(int carry, boolean hostGives) {
    }

    private final Rollback<Waiting> rollback = new Rollback<>(() -> new Waiting(carry, hostGives), before -> {
        carry = before.carry();
        hostGives = before.hostGives();
    });

    /**
     * What a generator or a cable beside a Send link pushes in. It waits in the link and goes out with the network's next go, in
     * this tick or the next. The link takes no more than its beams carry in a tick, and nothing while no Receive link it reaches
     * has room.
     */
    private final class Socket implements IEnergyStorage {
        /** The side of the link it is on. Null when that is not known. */
        @Nullable
        private final Direction side;

        private Socket(@Nullable Direction side) {
            this.side = side;
        }

        @Override
        public int receiveEnergy(int toReceive, boolean simulate) {
            if (toReceive <= 0 || !(level instanceof ServerLevel) || isRemoved() || mode() != BeamMode.SEND) {
                return 0;
            }
            BeamNet around = BeamNets.of(BeamLinkBlockEntity.this);
            if (around.busy() || !around.wants(BeamLinkBlockEntity.this)) {
                return 0;
            }
            int amount = Math.min(toReceive, around.most(BeamLinkBlockEntity.this) - carry);
            if (amount <= 0) {
                return 0;
            }
            if (!simulate) {
                rollback.before();
                carry += amount;
                hostGives |= side == facing().getOpposite();
                BeamNet.saveLater((ServerLevel) level, Chunks.key(worldPosition));
                around.wake();
            }
            return amount;
        }

        @Override
        public int extractEnergy(int toExtract, boolean simulate) {
            return 0;
        }

        @Override
        public int getEnergyStored() {
            return carry;
        }

        @Override
        public int getMaxEnergyStored() {
            return level instanceof ServerLevel && !isRemoved() && mode() == BeamMode.SEND ? Math.max(carry, BeamNets.of(BeamLinkBlockEntity.this).most(BeamLinkBlockEntity.this)) : carry;
        }

        @Override
        public boolean canExtract() {
            return false;
        }

        @Override
        public boolean canReceive() {
            return mode() == BeamMode.SEND;
        }
    }

    // ------------------------------------------------------------------ saving and showing

    private static long[] longs(Collection<BlockPos> all) {
        return all.stream().mapToLong(BlockPos::asLong).toArray();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (owner != null) {
            Nbt.putUUID(tag, OWNER, owner);
        }
        tag.putLongArray(TARGETS, longs(targets));
        tag.putBoolean(ONE_WAY, true);
        if (!old.isEmpty()) {
            tag.putLongArray(OLD, longs(old));
        }
        if (carry > 0) {
            tag.putInt(CARRY, carry);
        }
        if (from.length > 0) {
            tag.putLongArray(FROM, from);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        owner = Nbt.hasUUID(tag, OWNER) ? Nbt.getUUID(tag, OWNER) : null;
        // One that is in the world already is told anew where its beams go.
        boolean again = registered;
        if (again) {
            BeamNets.remove(this);
        }
        targets.clear();
        for (long at : Nbt.getLongArray(tag, TARGETS)) {
            BlockPos target = BlockPos.of(at);
            if (!targets.contains(target)) {
                targets.add(target);
            }
        }
        live.clear();
        for (long at : Nbt.getLongArray(tag, LIVE)) {
            live.add(BlockPos.of(at));
        }
        old.clear();
        for (long at : Nbt.getLongArray(tag, Nbt.getBoolean(tag, ONE_WAY) ? OLD : TARGETS)) {
            if (mode() == BeamMode.SEND) {
                old.add(BlockPos.of(at));
            }
        }
        flowedAt = new long[targets.size()];
        Arrays.fill(flowedAt, NEVER);
        carry = Math.max(0, Nbt.getInt(tag, CARRY));
        from = Nbt.getLongArray(tag, FROM);
        tier = Nbt.getInt(tag, TIER);
        if (again) {
            BeamNets.add(this);
        }
    }

    /** What the clients are told: where its beams go and which of them carry power. */
    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putLongArray(TARGETS, longs(targets));
        tag.putLongArray(LIVE, longs(live));
        tag.putInt(TIER, tier());
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
