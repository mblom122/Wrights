package com.wrights.dig;

import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The blocks one wright has started on, by their place in the job. Never saved: a wright that stops, or a world that is
 * closed, starts the block over, and nothing is paid before a block breaks.
 */
public final class DigCells {
    /** {@code ticks}: how long it takes in all. {@code crack}: its number in {@link DigCracks}. */
    public record Cell(BlockPos pos, BlockState state, long start, int ticks, int crack) {
        public boolean ripe(long now) {
            return now - start >= ticks;
        }
    }

    private final Map<Integer, Cell> cells = new LinkedHashMap<>();
    private long seen = Long.MIN_VALUE;

    /** Call first each tick. A wright that has not dug for a tick or more has lost what it had started on. */
    public boolean busy(long now) {
        if (seen < now - 1) {
            drop();
        }
        return !cells.isEmpty();
    }

    public Map<Integer, Cell> cells() {
        return cells;
    }

    public boolean has(int index) {
        return cells.containsKey(index);
    }

    public void start(ServerLevel level, int index, BlockPos pos, BlockState state, int ticks) {
        cells.put(index, new Cell(pos.immutable(), state, level.getGameTime(), ticks, DigCracks.next()));
    }

    public void stop(int index) {
        Cell cell = cells.remove(index);
        if (cell != null) {
            DigCracks.clear(cell.crack());
        }
    }

    /** Everything still being dug was dug this tick too. */
    public void show(ServerLevel level) {
        long now = level.getGameTime();
        seen = now;
        for (Cell cell : cells.values()) {
            DigCracks.show(cell.crack(), level, cell.pos(), (int) Math.clamp((now - cell.start()) * 10 / Math.max(1, cell.ticks()), 0, 9));
        }
    }

    public void drop() {
        cells.values().forEach(cell -> DigCracks.clear(cell.crack()));
        cells.clear();
    }
}
