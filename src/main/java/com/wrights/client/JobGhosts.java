package com.wrights.client;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;

import com.wrights.client.WrightsClientState.Ghost;

/** Dense storage for indexed rendering and constant-time removal by local block position. */
final class JobGhosts {
    private final ArrayList<Ghost> cells;
    private final List<Ghost> view;
    private final Long2IntOpenHashMap positions;

    JobGhosts(int expected) {
        cells = new ArrayList<>(expected);
        view = Collections.unmodifiableList(cells);
        positions = new Long2IntOpenHashMap(expected);
        positions.defaultReturnValue(-1);
    }

    List<Ghost> view() {
        return view;
    }

    void put(Ghost ghost) {
        int at = positions.putIfAbsent(key(ghost.x(), ghost.y(), ghost.z()), cells.size());
        if (at < 0) {
            cells.add(ghost);
        } else {
            cells.set(at, ghost);
        }
    }

    boolean remove(int x, int y, int z) {
        int at = positions.remove(key(x, y, z));
        if (at < 0) {
            return false;
        }
        // Rendering picks the nearest cells each frame, so insertion order need not be preserved.
        Ghost last = cells.removeLast();
        if (at < cells.size()) {
            cells.set(at, last);
            positions.put(key(last.x(), last.y(), last.z()), at);
        }
        return true;
    }

    private static long key(int x, int y, int z) {
        // JobHologram and JobGhostDrop carry unsigned 16-bit local offsets on all axes.
        return ((long) x << 32) | ((long) y << 16) | z;
    }
}
