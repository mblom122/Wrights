package com.wrights.drone;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;

import com.wrights.block.WrightportBlockEntity;

/** Wrights that move from one placed port to another of the same network. */
public final class PortMoves {
    private PortMoves() {
    }

    /** That port of the player's, or null when it is gone, another's or not loaded. It loads nothing. */
    @Nullable
    public static WrightportBlockEntity port(ServerLevel level, UUID owner, BlockPos pos) {
        var chunk = level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()));
        return chunk != null && chunk.getBlockEntity(pos) instanceof WrightportBlockEntity port && !port.isRemoved() && owner != null && owner.equals(port.owner()) ? port : null;
    }

    /**
     * Where a wright of {@code from} lives while it does a job: the port nearest the job among those that cover it, or else
     * among all in the network. Where it is now when no other is better or has a free bay.
     *
     * @param power whether a port can pay for its work
     */
    public static BlockPos home(ServerLevel level, UUID owner, BlockPos from, BlockPos min, BlockPos max, Predicate<WrightportBlockEntity> power) {
        BlockPos best = from;
        boolean bestCovers = false;
        double bestAway = Double.MAX_VALUE;
        List<BlockPos> network = WrightLedger.get(level.getServer()).networks(owner, level.dimension()).network(from);
        for (BlockPos pos : network) {
            WrightportBlockEntity port = port(level, owner, pos);
            if (port == null || !pos.equals(from) && port.swarm().room() <= 0 || !power.test(port)) {
                continue;
            }
            boolean covers = WrightHomes.portCoversArea(level.dimension(), pos, level.dimension(), min, max);
            double away = away(pos, min, max);
            boolean better = covers != bestCovers ? covers : away < bestAway || away == bestAway && pos.equals(from);
            if (better) {
                best = pos;
                bestCovers = covers;
                bestAway = away;
            }
        }
        return best;
    }

    private static double away(BlockPos pos, BlockPos min, BlockPos max) {
        return pos.distSqr(new BlockPos(Math.clamp(pos.getX(), min.getX(), max.getX()), Math.clamp(pos.getY(), min.getY(), max.getY()), Math.clamp(pos.getZ(), min.getZ(), max.getZ())));
    }

    /**
     * Moves a wright with all it is, in one step. Only between two loaded ports of one network, and only into a free bay.
     *
     * @return whether it lives in {@code to} now; when not, nothing has changed
     */
    public static boolean move(ServerLevel level, UUID owner, UUID wright, BlockPos from, BlockPos to) {
        if (from.equals(to) || !WrightLedger.get(level.getServer()).networks(owner, level.dimension()).network(from).contains(to)) {
            return false;
        }
        WrightportBlockEntity old = port(level, owner, from);
        WrightportBlockEntity next = port(level, owner, to);
        if (old == null || next == null) {
            return false;
        }
        Swarm.Unit unit = old.swarm().units().stream().filter(each -> each.id().equals(wright)).findFirst().orElse(null);
        Swarm there = next.swarm();
        // adopt() lets a port hold more than its own bays, which is for wrights that have nowhere else to go.
        if (unit == null || there.room() <= 0) {
            return false;
        }
        Swarm with = there.adopt(unit);
        if (with == there) {
            return false;
        }
        old.setSwarm(old.swarm().without(Set.of(wright)));
        next.setSwarm(with);
        return true;
    }
}
