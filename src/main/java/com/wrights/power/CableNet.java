package com.wrights.power;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

import org.jetbrains.annotations.Nullable;

import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.energy.IEnergyStorage;

import com.wrights.WrightsConfig;
import com.wrights.platform.Sockets;
import com.wrights.platform.Rollback;

/**
 * One run of Energy Cables and Resonance Cables that touch. It carries each tick what its weakest cable carries: a run of only
 * Resonance Cables a hundred times what a run with an Energy Cable in it does. It holds no power: what is pushed in at one end is handed to the blocks at its other ends in
 * the same call, and what they do not take is never accepted. So none is lost and none is made, and a ring of cables is only one run.
 */
public final class CableNet {
    /** More cables than this in one run and the rest are left out, so a huge run cannot stall the server. */
    public static final int MOST = 4096;
    /** Ticks a run is used before it is looked over again, for chunks that load and machines that come and go without a block update. */
    static final int LASTS = 100;
    /** Ticks the line stays lit after the last power went through. */
    public static final int GLOW = 40;
    private static final Direction[] SIDES = Direction.values();
    private static final int QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    /** A block that touches the run and has a socket for power. {@code side}: from the cable to it. */
    private record End(BlockPos pos, Direction side) {
    }

    private final LongArrayList cables = new LongArrayList();
    private final List<End> ends = new ArrayList<>();
    private final long built;
    /** The kinds of cable in it, so its limit follows the settings without a look at every cable. */
    private final List<EnergyCableBlock> kinds = new ArrayList<>(2);
    /** The game tick power last went through, and how much has gone through in that tick. */
    private long lastFlow;
    private int moved;
    /** Whether its cables have been lit since it was built. */
    private boolean lit;
    /** True while it hands power on: what comes back in then, through another mod's cable, is refused. */
    private boolean busy;
    private boolean dead;
    private int turn;
    private final Rollback<Flow> rollback = new Rollback<>(() -> new Flow(lastFlow, moved, turn), before -> {
        lastFlow = before.last();
        moved = before.moved();
        turn = before.turn();
    });

    private record Flow(long last, int moved, int turn) {
    }

    CableNet(ServerLevel level, BlockPos start) {
        built = level.getGameTime();
        lastFlow = Long.MIN_VALUE / 2;
        LongOpenHashSet seen = new LongOpenHashSet();
        ArrayDeque<BlockPos> open = new ArrayDeque<>();
        open.add(start.immutable());
        seen.add(start.asLong());
        while (!open.isEmpty()) {
            BlockPos at = open.poll();
            cables.add(at.asLong());
            BlockState here = level.getBlockState(at);
            if (here.getBlock() instanceof EnergyCableBlock kind && !kinds.contains(kind)) {
                kinds.add(kind);
            }
            if (here.getValue(EnergyCableBlock.POWERED)) {
                // Lit before this was built: it goes dim a while from now, not at once.
                lastFlow = built;
            }
            for (Direction side : SIDES) {
                BlockPos next = at.relative(side);
                if (!level.isLoaded(next)) {
                    continue;
                }
                BlockState state = level.getBlockState(next);
                if (state.getBlock() instanceof EnergyCableBlock) {
                    if (seen.size() < MOST && seen.add(next.asLong())) {
                        open.add(next);
                    }
                } else if (!state.isAir() && Sockets.energy(level, next, side.getOpposite()) != null) {
                    ends.add(new End(next, side));
                }
            }
        }
    }

    LongArrayList cables() {
        return cables;
    }

    boolean stale(long now) {
        return dead || now - built >= LASTS;
    }

    void kill() {
        dead = true;
    }

    public int size() {
        return cables.size();
    }

    /** Forge Energy the run carries each tick: what its weakest kind of cable carries. */
    public int transfer() {
        int least = Integer.MAX_VALUE;
        for (int i = 0; i < kinds.size(); i++) {
            least = Math.min(least, kinds.get(i).transfer());
        }
        return kinds.isEmpty() ? WrightsConfig.energyCableTransfer() : least;
    }

    /** Ticks since power last went through. */
    long idle(long now) {
        return now - lastFlow;
    }

    void dimmed() {
        lit = false;
    }

    /**
     * Hands on power that comes in at one cable. Returns what was taken.
     *
     * @param from the block it comes from, which gets none of it back; null when that is not known
     */
    int push(ServerLevel level, @Nullable BlockPos from, int amount, boolean simulate) {
        if (busy || dead || amount <= 0 || ends.isEmpty()) {
            return 0;
        }
        long now = level.getGameTime();
        int before = now == lastFlow ? moved : 0;
        int budget = Math.min(amount, transfer() - before);
        if (budget <= 0) {
            return 0;
        }
        busy = true;
        try {
            List<IEnergyStorage> takers = new ArrayList<>(ends.size());
            for (int i = 0; i < ends.size(); i++) {
                End end = ends.get((i + turn) % ends.size());
                if (end.pos().equals(from) || !level.isLoaded(end.pos())) {
                    continue;
                }
                IEnergyStorage taker = Sockets.energy(level, end.pos(), end.side().getOpposite());
                if (taker != null && taker.canReceive()) {
                    takers.add(taker);
                }
            }
            int left = budget;
            int[] got = new int[takers.size()];
            for (int i = 0; i < takers.size() && left > 0; i++) {
                int rest = takers.size() - i;
                got[i] = Math.clamp(takers.get(i).receiveEnergy((left + rest - 1) / rest, simulate), 0, left);
                left -= got[i];
            }
            // What one would not take goes to those that take more. While only looking, what each has said yes to is still to come.
            for (int i = 0; i < takers.size() - 1 && left > 0; i++) {
                int had = simulate ? got[i] : 0;
                left -= Math.clamp((long) takers.get(i).receiveEnergy(had + left, simulate) - had, 0, left);
            }
            int given = budget - left;
            if (!simulate && given > 0) {
                rollback.before();
                moved = before + given;
                lastFlow = now;
                turn = (turn + 1) % ends.size();
                if (!lit) {
                    rollback.after(() -> light(level));
                }
            }
            return given;
        } finally {
            busy = false;
        }
    }

    /** Lights the line of every cable. Each one looks again later and goes dim by itself when nothing came through. */
    private void light(ServerLevel level) {
        lit = true;
        for (int i = 0; i < cables.size(); i++) {
            BlockPos at = BlockPos.of(cables.getLong(i));
            if (!level.isLoaded(at)) {
                continue;
            }
            BlockState state = level.getBlockState(at);
            if (!(state.getBlock() instanceof EnergyCableBlock)) {
                continue;
            }
            if (!state.getValue(EnergyCableBlock.POWERED)) {
                level.setBlock(at, state.setValue(EnergyCableBlock.POWERED, true), QUIET);
            }
            if (!level.getBlockTicks().hasScheduledTick(at, state.getBlock())) {
                level.scheduleTick(at, state.getBlock(), GLOW);
            }
        }
    }

    /** A cable's own look, {@link #GLOW} ticks after it was lit. */
    static void look(ServerLevel level, BlockPos pos, BlockState state) {
        if (!state.getValue(EnergyCableBlock.POWERED)) {
            return;
        }
        CableNet net = CableNets.at(level, pos);
        long idle = net.idle(level.getGameTime());
        if (idle >= GLOW) {
            net.dimmed();
            level.setBlock(pos, state.setValue(EnergyCableBlock.POWERED, false), QUIET);
        } else {
            level.scheduleTick(pos, state.getBlock(), (int) Math.max(1, GLOW - idle));
        }
    }
}
