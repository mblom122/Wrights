package com.wrights.drone;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;

/**
 * Which placed ports of one player in one dimension work together. Two connect when both are set to and their areas
 * share a chunk. A network is all that hang together that way, so the first and the last of a chain may be far apart.
 */
public final class PortNetworks {
    /** The most chunks between two ports whose areas share one. */
    public static final int APART = WrightHomes.PORT_CHUNKS * 2;
    /** Ports in the same square of this many chunks always connect, and others only with those in the squares around. */
    private static final int SQUARE = APART + 1;
    private static final Comparator<BlockPos> ORDER = Comparator.<BlockPos>comparingInt(BlockPos::getX).thenComparingInt(BlockPos::getZ).thenComparingInt(BlockPos::getY);
    public static final PortNetworks NONE = of(List.of());

    /** @param joins whether it works with other ports */
    public record Port(BlockPos pos, boolean joins) {
    }

    private final Map<Square, List<BlockPos>> squares = new HashMap<>();
    private final Map<BlockPos, List<BlockPos>> networkOf = new HashMap<>();
    private final List<List<BlockPos>> networks;

    private record Square(int x, int z) {
        static Square of(BlockPos port) {
            return new Square(Math.floorDiv(SectionPos.blockToSectionCoord(port.getX()), SQUARE), Math.floorDiv(SectionPos.blockToSectionCoord(port.getZ()), SQUARE));
        }
    }

    private PortNetworks(Collection<Port> ports) {
        List<BlockPos> alone = new ArrayList<>();
        for (Port port : ports) {
            BlockPos pos = port.pos().immutable();
            if (port.joins()) {
                squares.computeIfAbsent(Square.of(pos), ignored -> new ArrayList<>()).add(pos);
            } else {
                alone.add(pos);
            }
        }
        List<List<BlockPos>> found = new ArrayList<>();
        Set<Square> seen = new HashSet<>();
        for (Square start : squares.keySet()) {
            if (!seen.add(start)) {
                continue;
            }
            List<BlockPos> network = new ArrayList<>();
            ArrayDeque<Square> next = new ArrayDeque<>(List.of(start));
            while (!next.isEmpty()) {
                Square at = next.poll();
                network.addAll(squares.get(at));
                for (int x = -1; x <= 1; x++) {
                    for (int z = -1; z <= 1; z++) {
                        Square beside = new Square(at.x + x, at.z + z);
                        if (squares.containsKey(beside) && !seen.contains(beside) && touch(squares.get(at), squares.get(beside))) {
                            seen.add(beside);
                            next.add(beside);
                        }
                    }
                }
            }
            found.add(network);
        }
        alone.forEach(pos -> found.add(new ArrayList<>(List.of(pos))));
        found.forEach(network -> network.sort(ORDER));
        found.sort(Comparator.comparing(List::getFirst, ORDER));
        networks = found.stream().map(List::copyOf).toList();
        networks.forEach(network -> network.forEach(pos -> networkOf.put(pos, network)));
    }

    public static PortNetworks of(Collection<Port> ports) {
        return new PortNetworks(ports);
    }

    /** Whether the areas of two ports share a chunk. */
    public static boolean meet(BlockPos one, BlockPos two) {
        return Math.abs(SectionPos.blockToSectionCoord(one.getX()) - SectionPos.blockToSectionCoord(two.getX())) <= APART
                && Math.abs(SectionPos.blockToSectionCoord(one.getZ()) - SectionPos.blockToSectionCoord(two.getZ())) <= APART;
    }

    private static boolean touch(List<BlockPos> some, List<BlockPos> others) {
        for (BlockPos one : some) {
            for (BlockPos two : others) {
                if (meet(one, two)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Every network, also those of a single port, always in the same order. */
    public List<List<BlockPos>> networks() {
        return networks;
    }

    /** The ports that port works with, itself among them. Empty when there is no such port. */
    public List<BlockPos> network(BlockPos port) {
        return networkOf.getOrDefault(port, List.of());
    }

    /** The ports a port that joins would connect to directly if it stood there, without itself. */
    public List<BlockPos> around(BlockPos place) {
        List<BlockPos> around = new ArrayList<>();
        Square at = Square.of(place);
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                for (BlockPos other : squares.getOrDefault(new Square(at.x + x, at.z + z), List.of())) {
                    if (!other.equals(place) && meet(place, other)) {
                        around.add(other);
                    }
                }
            }
        }
        around.sort(ORDER);
        return around;
    }

    /** The ports that port is directly connected to. */
    public List<BlockPos> connected(BlockPos port) {
        return squares.getOrDefault(Square.of(port), List.of()).contains(port) ? around(port) : List.of();
    }
}
