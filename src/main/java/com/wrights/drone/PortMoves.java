package com.wrights.drone;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;

import com.wrights.block.WrightportBlockEntity;
import com.wrights.platform.Chunks;
import com.wrights.platform.Players;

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

    /** All the player's ports of that dimension that are loaded. */
    static List<WrightportBlockEntity> loaded(ServerLevel level, UUID owner) {
        return WrightLedger.get(level.getServer()).networks(owner, level.dimension()).networks().stream().flatMap(List::stream).map(pos -> port(level, owner, pos)).filter(Objects::nonNull).toList();
    }

    /** That wright and the placed port it lives in, however far away. Null when it lives in none of the player's that are loaded. */
    @Nullable
    public static WrightHomes.FreeWright find(ServerLevel level, UUID owner, UUID wright) {
        WrightLedger ledger = WrightLedger.get(level.getServer());
        WrightHomes.FreeWright found = in(level, owner, wright, ledger.seen(wright));
        if (found == null) {
            for (WrightportBlockEntity port : loaded(level, owner)) {
                port.swarm().units().forEach(unit -> ledger.saw(unit.id(), port.getBlockPos()));
            }
            found = in(level, owner, wright, ledger.seen(wright));
        }
        return found;
    }

    @Nullable
    private static WrightHomes.FreeWright in(ServerLevel level, UUID owner, UUID wright, @Nullable BlockPos pos) {
        WrightportBlockEntity port = pos == null ? null : port(level, owner, pos);
        Swarm.Unit unit = port == null ? null : port.swarm().unit(wright);
        return unit == null ? null : new WrightHomes.FreeWright(unit, port.getBlockPos().immutable());
    }

    /** The ports that port works with, itself among them. Also those in chunks that are not loaded. Empty when it is no port of the player's. */
    public static List<BlockPos> with(ServerLevel level, UUID owner, BlockPos port) {
        return network(level, owner, port);
    }

    /** The ports that port works with whose wrights can be sent out now, itself first and then the nearest. */
    public static List<WrightportBlockEntity> awake(ServerLevel level, UUID owner, BlockPos port) {
        return network(level, owner, port).stream().sorted(Comparator.comparingDouble(port::distSqr)).filter(pos -> runs(level, pos)).map(pos -> port(level, owner, pos)).filter(Objects::nonNull).toList();
    }

    /**
     * Whether things run in the chunk of that place, or will as soon as the chunks beside it are there. Not at the edge of what is
     * loaded, and not in a chunk that was only woken for a moment.
     */
    public static boolean runs(ServerLevel level, BlockPos pos) {
        return level.getChunkSource().chunkMap.getDistanceManager().inEntityTickingRange(Chunks.key(pos));
    }

    /** Whether a wright can leave from there for a job: its chunk is loaded, and not only because it was woken for a moment. At the edge of what is loaded it flies instead of taking the portal. */
    public static boolean sends(ServerLevel level, BlockPos pos) {
        return PortWake.here(level, pos) && (!PortWake.woken(level, pos) || runs(level, pos));
    }

    /** Whether that port, or one it works with, covers any part of the area. Also counts ports in chunks that are not loaded. */
    public static boolean covers(ServerLevel level, UUID owner, BlockPos port, BlockPos min, BlockPos max) {
        return WrightHomes.portCoversArea(level.dimension(), port, level.dimension(), min, max) || covers(level, network(level, owner, port), min, max);
    }

    private static boolean covers(ServerLevel level, List<BlockPos> network, BlockPos min, BlockPos max) {
        return network.stream().anyMatch(pos -> WrightHomes.portCoversArea(level.dimension(), pos, level.dimension(), min, max));
    }

    private static List<BlockPos> network(ServerLevel level, UUID owner, BlockPos port) {
        return WrightLedger.get(level.getServer()).networks(owner, level.dimension()).network(port);
    }

    /** The ports of the player's whose wrights may work in that area and can leave now, the nearest first. */
    static List<WrightportBlockEntity> reaching(ServerLevel level, UUID owner, BlockPos min, BlockPos max) {
        return WrightLedger.get(level.getServer()).networks(owner, level.dimension()).networks().stream().filter(network -> covers(level, network, min, max))
                .flatMap(List::stream).filter(pos -> sends(level, pos)).sorted(Comparator.comparingDouble(pos -> away(pos, min, max))).map(pos -> port(level, owner, pos)).filter(Objects::nonNull).toList();
    }

    /** The placed ports that help the player where they stand, by the same rule as for a job there: in the area of one of them or of one it works with. The nearest first. */
    public static List<WrightportBlockEntity> around(net.minecraft.server.level.ServerPlayer player) {
        return reaching(Players.level(player), player.getUUID(), player.blockPosition(), player.blockPosition());
    }

    /** The ports of the player's whose wrights may work in that area, but that are in chunks that are not loaded. The nearest first. */
    public static List<BlockPos> asleep(ServerLevel level, UUID owner, BlockPos min, BlockPos max) {
        return WrightLedger.get(level.getServer()).networks(owner, level.dimension()).networks().stream().filter(network -> covers(level, network, min, max))
                .flatMap(List::stream).filter(pos -> !sends(level, pos)).sorted(Comparator.comparingDouble(pos -> away(pos, min, max))).toList();
    }

    /** The square of how far that port is from the nearest part of the area. */
    public static double away(BlockPos pos, BlockPos min, BlockPos max) {
        return pos.distSqr(new BlockPos(near(pos.getX(), min.getX(), max.getX()), near(pos.getY(), min.getY(), max.getY()), near(pos.getZ(), min.getZ(), max.getZ())));
    }

    private static int near(int at, int one, int two) {
        return Math.clamp(at, Math.min(one, two), Math.max(one, two));
    }

    /**
     * Moves a wright with all it is, in one step. Only between two loaded ports of one network, and only into a free bay.
     *
     * @return whether it lives in {@code to} now; when not, nothing has changed
     */
    public static boolean move(ServerLevel level, UUID owner, UUID wright, BlockPos from, BlockPos to) {
        if (from.equals(to) || !network(level, owner, from).contains(to)) {
            return false;
        }
        WrightportBlockEntity old = port(level, owner, from);
        WrightportBlockEntity next = port(level, owner, to);
        if (old == null || next == null) {
            return false;
        }
        Swarm.Unit unit = old.swarm().unit(wright);
        Swarm there = next.swarm();
        // adopt() lets a port hold more than its own bays, which is for wrights that have nowhere else to go.
        if (unit == null || there.room() <= 0) {
            return false;
        }
        Swarm with = there.adopt(unit);
        if (with == there) {
            return false;
        }
        boolean moved = MoveLog.of(level.getServer()).move(level, owner, unit, from, to, () -> {
            old.setSwarm(old.swarm().without(Set.of(wright)));
            next.setSwarm(with);
        });
        if (!moved) {
            return false;
        }
        WrightLedger.get(level.getServer()).saw(wright, to.immutable());
        return true;
    }
}
