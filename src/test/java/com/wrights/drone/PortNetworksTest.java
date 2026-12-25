package com.wrights.drone;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import net.minecraft.core.BlockPos;

import org.junit.jupiter.api.Test;

import com.wrights.drone.PortNetworks.Port;

import static org.junit.jupiter.api.Assertions.*;

class PortNetworksTest {
    /** A port somewhere in that chunk. */
    private static BlockPos in(int chunkX, int chunkZ) {
        return new BlockPos(chunkX * 16 + 5, 64, chunkZ * 16 + 11);
    }

    private static PortNetworks of(BlockPos... ports) {
        return PortNetworks.of(Arrays.stream(ports).map(pos -> new Port(pos, true)).toList());
    }

    private static boolean connect(BlockPos one, BlockPos two) {
        PortNetworks both = of(one, two);
        boolean connected = both.connected(one).equals(List.of(two));
        assertEquals(connected, both.connected(two).equals(List.of(one)));
        assertEquals(connected ? 1 : 2, both.networks().size());
        assertEquals(connected, PortNetworks.meet(one, two));
        return connected;
    }

    @Test
    void sixChunksApartConnectsAndSevenDoesNot() {
        assertEquals(6, PortNetworks.APART);
        for (int start : new int[] {0, 3, 6, -1, -4, -7, -100}) {
            for (int[] way : new int[][] {{1, 0}, {0, 1}, {1, 1}, {1, -1}, {-1, -1}, {-1, 0}}) {
                BlockPos from = in(start, start);
                assertTrue(connect(from, in(start + 6 * way[0], start + 6 * way[1])), start + " " + Arrays.toString(way));
                assertFalse(connect(from, in(start + 7 * way[0], start + 7 * way[1])), start + " " + Arrays.toString(way));
            }
        }
        assertFalse(connect(in(0, 0), in(6, 7)));
        // It is the chunks that count, not the blocks between.
        assertTrue(connect(new BlockPos(0, 0, 0), new BlockPos(6 * 16 + 15, 300, 0)));
        assertFalse(connect(new BlockPos(15, 0, 0), new BlockPos(7 * 16, 0, 0)));
        assertTrue(connect(new BlockPos(-1, 0, 0), new BlockPos(-7 * 16, 0, 0)));
        assertFalse(connect(new BlockPos(0, 0, 0), new BlockPos(-6 * 16 - 1, 0, 0)));
    }

    @Test
    void aChainIsOneNetwork() {
        BlockPos a = in(0, 0);
        BlockPos b = in(6, 0);
        BlockPos c = in(12, -6);
        BlockPos away = in(40, 0);
        PortNetworks ports = of(c, away, a, b);
        assertEquals(List.of(List.of(a, b, c), List.of(away)), ports.networks());
        assertEquals(List.of(a, b, c), ports.network(c));
        assertEquals(List.of(b), ports.connected(a));
        assertEquals(List.of(a, c), ports.connected(b));
        assertEquals(List.of(), ports.connected(away));
        assertEquals(List.of(), ports.network(in(1, 1)));
    }

    @Test
    void aPortThatIsSwitchedOffStandsAloneAndBreaksTheChain() {
        BlockPos a = in(0, 0);
        BlockPos b = in(6, 0);
        BlockPos c = in(12, 0);
        PortNetworks ports = PortNetworks.of(List.of(new Port(a, true), new Port(b, false), new Port(c, true)));
        assertEquals(List.of(List.of(a), List.of(b), List.of(c)), ports.networks());
        assertEquals(List.of(), ports.connected(b));
        // One that is put down there meets the others, but not the one that is off.
        assertEquals(List.of(a, c), ports.around(in(6, 1)));
    }

    @Test
    void itFindsTheSameAsLookingAtEveryPair() {
        Random random = new Random(7);
        for (int round = 0; round < 60; round++) {
            Set<BlockPos> places = new HashSet<>();
            for (int i = 0; i < 60; i++) {
                places.add(in(random.nextInt(90) - 45, random.nextInt(90) - 45));
            }
            List<Port> ports = places.stream().map(pos -> new Port(pos, random.nextInt(8) > 0)).toList();
            PortNetworks found = PortNetworks.of(ports);
            for (Port port : ports) {
                Set<BlockPos> reached = new HashSet<>(Set.of(port.pos()));
                List<Port> next = new ArrayList<>(List.of(port));
                while (!next.isEmpty()) {
                    Port at = next.removeLast();
                    for (Port other : ports) {
                        if (at.joins() && other.joins() && PortNetworks.meet(at.pos(), other.pos()) && reached.add(other.pos())) {
                            next.add(other);
                        }
                    }
                }
                assertEquals(reached, new HashSet<>(found.network(port.pos())));
            }
            assertEquals(places.size(), found.networks().stream().mapToInt(List::size).sum());
        }
    }
}
