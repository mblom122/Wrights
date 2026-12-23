package com.wrights.client;

import java.util.Arrays;

/**
 * One nearest-block budget shared by all holograms in a frame. Keep a max heap only
 * once the budget fills, so small previews retain their original order. Store the
 * coordinates and state id together without retaining any jobs between frames.
 */
final class GhostBatch {
    @FunctionalInterface
    interface Draw {
        void draw(int x, int y, int z, int stateId);
    }

    private int[] cells = new int[0];
    private double[] distances = new double[0];
    private int size;
    private int limit;
    private double rangeSq;

    void begin(int budget, double rangeSq) {
        this.size = 0;
        this.limit = Math.max(0, budget);
        this.rangeSq = rangeSq;
    }

    boolean enabled() {
        return limit > 0;
    }

    /** Check before looking up the world block or planning a material. */
    boolean accepts(double distanceSq) {
        return enabled() && distanceSq <= rangeSq && (size < limit || distanceSq < distances[0]);
    }

    void offer(double distanceSq, int x, int y, int z, int stateId) {
        if (!accepts(distanceSq)) {
            return;
        }
        if (size == limit) {
            set(0, distanceSq, x, y, z, stateId);
            siftDown(0);
            return;
        }
        if (size == distances.length) {
            int capacity = Math.min(limit, Math.max(256, size * 2));
            distances = Arrays.copyOf(distances, capacity);
            cells = Arrays.copyOf(cells, capacity * 4);
        }
        set(size++, distanceSq, x, y, z, stateId);
        if (size == limit) {
            for (int i = size / 2 - 1; i >= 0; i--) {
                siftDown(i);
            }
        }
    }

    boolean isEmpty() {
        return size == 0;
    }

    void forEach(Draw draw) {
        for (int i = 0; i < size * 4; i += 4) {
            draw.draw(cells[i], cells[i + 1], cells[i + 2], cells[i + 3]);
        }
    }

    private void set(int index, double distanceSq, int x, int y, int z, int stateId) {
        distances[index] = distanceSq;
        int at = index * 4;
        cells[at] = x;
        cells[at + 1] = y;
        cells[at + 2] = z;
        cells[at + 3] = stateId;
    }

    private void siftDown(int root) {
        int at = root * 4;
        int x = cells[at], y = cells[at + 1], z = cells[at + 2], stateId = cells[at + 3];
        double distance = distances[root];
        while (root < size / 2) {
            int child = root * 2 + 1;
            if (child + 1 < size && distances[child + 1] > distances[child]) {
                child++;
            }
            if (distances[child] <= distance) {
                break;
            }
            distances[root] = distances[child];
            System.arraycopy(cells, child * 4, cells, root * 4, 4);
            root = child;
        }
        set(root, distance, x, y, z, stateId);
    }
}
