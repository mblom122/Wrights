package com.wrights.power;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;

import com.wrights.WrightsConfig;
import com.wrights.block.ModBlockEntities;
import com.wrights.research.Research;
import com.wrights.research.ResearchNode;

/**
 * A Beam Link. A Send link knows the Receive links it is joined to and holds no power: what it takes or is handed goes to them in
 * the same tick, in equal shares, and what they have no room for is never taken. So none is made and none is lost. A Receive link
 * only knows the block it sits on.
 */
public class BeamLinkBlockEntity extends BlockEntity {
    /** Ticks its tip and its beams stay lit after the last power went through. */
    public static final int GLOW = 40;
    /** Ticks between two looks at its owner's research. */
    private static final int LOOK_EVERY = 20;
    /** How long its arms take to fold in or out, in ticks. */
    private static final double FOLD_TICKS = 10.0;
    private static final String OWNER = "Owner";
    private static final String TARGETS = "Targets";
    private static final String LIVE = "Live";
    private static final String TIER = "Tier";
    private static final String CARRY = "Carry";

    /** A Receive link in reach, and the socket of the block it sits on. */
    private record Taker(BeamLinkBlockEntity link, IEnergyStorage into) {
    }

    @Nullable
    private UUID owner;
    /** Client only: how far its arms are folded in, below 0 until it is first seen, and when that was last looked up. */
    private float fold = -1.0F;
    private double foldAt;
    /** The Receive links a Send link is joined to, in the order they were joined. */
    private final List<BlockPos> targets = new ArrayList<>();
    /** Of those, the ones power went to a moment ago. On the client: what its beams show. */
    private final Set<BlockPos> live = new HashSet<>();
    /** 1 in the Tempest age, 2 with the second research. 0 until the first look. */
    private int tier;
    private int sinceLook;
    /** Power that was taken and then refused after all. It goes out first in the next tick. Nearly always 0. */
    private int carry;
    private final IEnergyStorage socket = new Socket();
    /** The game tick power last went through, and what has gone through in that tick. */
    private long flowTick = Long.MIN_VALUE;
    private int moved;
    private long lastFlow = Long.MIN_VALUE / 2;
    /** When power last went to each Receive link. */
    private final Object2LongOpenHashMap<BlockPos> flowed = new Object2LongOpenHashMap<>();
    /** True while it hands power on: what comes back in then, round a ring, is refused. */
    private boolean busy;
    private long gatheredAt = Long.MIN_VALUE;
    private List<Taker> gathered = List.of();
    /** What went through in this second and in the one before, for those who look at it. */
    private long second = Long.MIN_VALUE;
    private long inSecond;
    private long inSecondBefore;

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

    /** The Receive links it is joined to. */
    public List<BlockPos> targets() {
        return java.util.Collections.unmodifiableList(targets);
    }

    /** Whether power went to that Receive link a moment ago. */
    public boolean live(BlockPos target) {
        return live.contains(target);
    }

    /** 1 or 2, as last looked up. On the client: as the server last said. */
    public int tier() {
        return Math.max(1, tier);
    }

    /** Its owner's research, looked up now. */
    public int lookUpTier() {
        if (level != null && !level.isClientSide) {
            tier = Research.has(level.getServer(), owner, ResearchNode.BEAM_LINKS_2) ? 2 : 1;
            sinceLook = 0;
        }
        return tier();
    }

    /** What the block beside it sees: a Send link takes power in, a Receive link takes none. */
    public IEnergyStorage socket() {
        return socket;
    }

    /** Forge Energy per tick that went through it in the last full second. */
    public int rate() {
        if (level == null) {
            return 0;
        }
        long now = level.getGameTime() / 20;
        return now == second ? BeamMath.perTick(inSecondBefore) : now == second + 1 ? BeamMath.perTick(inSecond) : 0;
    }

    /** Power that waits in it: only what a receiver refused after it was taken. */
    public int carry() {
        return carry;
    }

    // ------------------------------------------------------------------ joining

    public void connect(BlockPos target) {
        if (mode() == BeamMode.SEND && !targets.contains(target) && !target.equals(worldPosition)) {
            targets.add(target.immutable());
            changedLinks();
        }
    }

    public void disconnect(BlockPos target) {
        if (targets.remove(target)) {
            live.remove(target);
            flowed.removeLong(target);
            changedLinks();
        }
    }

    /** Send becomes Receive and back. Returns what it is now. */
    public BeamMode change() {
        BeamMode next = mode().other();
        targets.clear();
        live.clear();
        flowed.clear();
        gatheredAt = Long.MIN_VALUE;
        lastFlow = Long.MIN_VALUE / 2;
        level.setBlock(worldPosition, getBlockState().setValue(BeamLinkBlock.MODE, next).setValue(BeamLinkBlock.ACTIVE, false), Block.UPDATE_ALL);
        changedLinks();
        return next;
    }

    private void changedLinks() {
        gatheredAt = Long.MIN_VALUE;
        setChanged();
        show();
    }

    /** Tells the clients what its beams look like now. */
    private void show() {
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    // ------------------------------------------------------------------ power

    public static void serverTick(Level level, BlockPos pos, BlockState state, BeamLinkBlockEntity link) {
        link.tick(level, pos, state);
    }

    private void tick(Level world, BlockPos pos, BlockState state) {
        long now = world.getGameTime();
        boolean send = state.getValue(BeamLinkBlock.MODE) == BeamMode.SEND;
        if (send) {
            if (tier == 0 || ++sinceLook >= LOOK_EVERY) {
                int before = tier;
                lookUpTier();
                if (before != 0 && before != tier) {
                    show();
                }
            }
            pull(world, now);
        } else if (carry > 0) {
            // Left from when it was a Send link.
            IEnergyStorage into = host();
            if (into != null && into.canReceive()) {
                carry -= Math.clamp(into.receiveEnergy(carry, false), 0, carry);
                setChanged();
            }
        }
        boolean active = now - lastFlow < GLOW;
        if (state.getValue(BeamLinkBlock.ACTIVE) != active) {
            world.setBlock(pos, state.setValue(BeamLinkBlock.ACTIVE, active), Block.UPDATE_CLIENTS);
        }
        if (send && (active || !live.isEmpty())) {
            Set<BlockPos> lit = new HashSet<>();
            for (BlockPos target : targets) {
                if (now - flowed.getOrDefault(target, Long.MIN_VALUE / 2) < GLOW) {
                    lit.add(target);
                }
            }
            if (!lit.equals(live)) {
                live.clear();
                live.addAll(lit);
                show();
            }
        }
    }

    /** The socket of the block it sits on, on the face it sits on. Null when that block has none. */
    @Nullable
    public IEnergyStorage host() {
        if (level == null) {
            return null;
        }
        BlockPos on = BeamLinkBlock.host(getBlockState(), worldPosition);
        return level.isLoaded(on) ? level.getCapability(Capabilities.EnergyStorage.BLOCK, on, facing()) : null;
    }

    /** What is left of this tick's limit. */
    private int budget(long now) {
        if (flowTick != now) {
            flowTick = now;
            moved = 0;
        }
        return Math.max(0, WrightsConfig.beamLinkPerTick(tier()) - moved);
    }

    /** The Receive links that can be given power in this tick. Links that are gone are forgotten; ones out of reach or not loaded wait. */
    private List<Taker> takers(Level world, long now) {
        if (gatheredAt == now) {
            return gathered;
        }
        gatheredAt = now;
        List<Taker> found = new ArrayList<>(targets.size());
        int range = WrightsConfig.beamLinkRange(tier());
        boolean dropped = false;
        for (int i = targets.size() - 1; i >= 0; i--) {
            BlockPos target = targets.get(i);
            if (!world.isLoaded(target)) {
                continue;
            }
            if (!(world.getBlockEntity(target) instanceof BeamLinkBlockEntity other) || other.mode() != BeamMode.RECEIVE) {
                targets.remove(i);
                live.remove(target);
                flowed.removeLong(target);
                dropped = true;
                continue;
            }
            if (!BeamMath.inRange(target.getX() - worldPosition.getX(), target.getY() - worldPosition.getY(), target.getZ() - worldPosition.getZ(), range)) {
                continue;
            }
            IEnergyStorage into = other.host();
            if (into != null && into.canReceive()) {
                found.add(0, new Taker(other, into));
            }
        }
        gathered = found;
        if (dropped) {
            setChanged();
            show();
        }
        return found;
    }

    /** Hands {@code amount} to the receivers in equal shares. Returns what they took, or would take when only looking. */
    private int give(List<Taker> takers, int amount, long now, boolean simulate) {
        if (amount <= 0 || takers.isEmpty()) {
            return 0;
        }
        int[] room = new int[takers.size()];
        for (int i = 0; i < room.length; i++) {
            room[i] = takers.get(i).into().receiveEnergy(amount, true);
        }
        int[] share = BeamMath.share(amount, room);
        if (simulate) {
            return BeamMath.sum(share);
        }
        int given = 0;
        for (int i = 0; i < share.length; i++) {
            if (share[i] <= 0) {
                continue;
            }
            Taker taker = takers.get(i);
            int took = Math.clamp(taker.into().receiveEnergy(share[i], false), 0, share[i]);
            if (took > 0) {
                given += took;
                flowed.put(taker.link().getBlockPos(), now);
                taker.link().passed(took, now);
            }
        }
        if (given > 0) {
            moved += given;
            passed(given, now);
        }
        return given;
    }

    /** Power went through this link. */
    private void passed(int amount, long now) {
        lastFlow = now;
        long at = now / 20;
        if (at != second) {
            inSecondBefore = at == second + 1 ? inSecond : 0;
            inSecond = 0;
            second = at;
        }
        inSecond += amount;
    }

    /** A Send link's own tick: it takes what the block it sits on lets go of, as much as its receivers have room for. */
    private void pull(Level world, long now) {
        int budget = budget(now);
        if (budget <= 0 || busy) {
            return;
        }
        List<Taker> takers = takers(world, now);
        if (takers.isEmpty()) {
            return;
        }
        busy = true;
        try {
            if (carry > 0) {
                int out = give(takers, Math.min(carry, budget), now, false);
                if (out > 0) {
                    carry -= out;
                    budget -= out;
                    setChanged();
                }
                if (carry > 0) {
                    return;
                }
            }
            IEnergyStorage from = host();
            if (budget <= 0 || from == null || !from.canExtract()) {
                return;
            }
            int there = from.extractEnergy(budget, true);
            int wanted = give(takers, there, now, true);
            if (wanted <= 0) {
                return;
            }
            int taken = Math.max(0, from.extractEnergy(wanted, false));
            int out = give(takers, taken, now, false);
            if (taken > out) {
                carry += taken - out;
                setChanged();
            }
        } finally {
            busy = false;
        }
    }

    /** What a generator or a cable beside a Send link pushes in. It goes straight on. */
    private final class Socket implements IEnergyStorage {
        @Override
        public int receiveEnergy(int toReceive, boolean simulate) {
            if (busy || toReceive <= 0 || level == null || level.isClientSide || isRemoved() || mode() != BeamMode.SEND) {
                return 0;
            }
            long now = level.getGameTime();
            int amount = Math.min(toReceive, budget(now));
            if (amount <= 0) {
                return 0;
            }
            busy = true;
            try {
                return give(takers(level, now), amount, now, simulate);
            } finally {
                busy = false;
            }
        }

        @Override
        public int extractEnergy(int toExtract, boolean simulate) {
            return 0;
        }

        @Override
        public int getEnergyStored() {
            return 0;
        }

        @Override
        public int getMaxEnergyStored() {
            return mode() == BeamMode.SEND ? WrightsConfig.beamLinkPerTick(tier()) : 0;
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

    private static long[] longs(java.util.Collection<BlockPos> all) {
        return all.stream().mapToLong(BlockPos::asLong).toArray();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (owner != null) {
            tag.putUUID(OWNER, owner);
        }
        tag.putLongArray(TARGETS, longs(targets));
        if (carry > 0) {
            tag.putInt(CARRY, carry);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        owner = tag.hasUUID(OWNER) ? tag.getUUID(OWNER) : null;
        targets.clear();
        for (long at : tag.getLongArray(TARGETS)) {
            BlockPos target = BlockPos.of(at);
            if (!targets.contains(target)) {
                targets.add(target);
            }
        }
        live.clear();
        for (long at : tag.getLongArray(LIVE)) {
            live.add(BlockPos.of(at));
        }
        carry = Math.max(0, tag.getInt(CARRY));
        tier = tag.getInt(TIER);
        gatheredAt = Long.MIN_VALUE;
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
