package com.wrights.drone.carry;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * The way one carried block has gone, as far as the disk may not know it yet. The carry list and the chunks are
 * written at different times, so every lift and drop has a number of its own, and the chunk stores that number
 * together with the change. After a stop the chunk itself tells which moves reached the disk; nothing is guessed.
 *
 * <p>A move stays here until its chunk is on the disk. The list is written before the world is touched.
 *
 * @param moves lifts and drops not known to be on the disk, oldest first; they always take turns
 * @param held a wright has the block; otherwise it stands where the last drop put it
 */
public record CarryTrail(List<Move> moves, boolean held) {
    /** Before the first lift. */
    public static final CarryTrail START = new CarryTrail(List.of(), false);

    public record Spot(String dimension, int x, int y, int z) {
        public Area area() {
            return new Area(dimension, x >> 4, z >> 4);
        }
    }

    /** A chunk: what is written to the disk in one piece. */
    public record Area(String dimension, int x, int z) {
    }

    public record Move(long number, boolean lift, Spot at) {
    }

    /**
     * What to do after the first load of a chunk.
     *
     * @param stale places in it where the disk still has a copy from before a lift: to be taken away
     * @param returned the drop was never written, so the wright has the block again
     * @param reached numbers found in the chunk: those moves are on the disk
     */
    public record Settled(CarryTrail trail, List<Spot> stale, boolean returned, Set<Long> reached) {
    }

    public CarryTrail {
        moves = List.copyOf(moves);
    }

    public CarryTrail lift(long number, Spot at) {
        return with(new Move(number, true, at));
    }

    public CarryTrail drop(long number, Spot at) {
        return with(new Move(number, false, at));
    }

    private CarryTrail with(Move move) {
        if (move.lift() == held) {
            throw new IllegalStateException(held ? "It is carried already" : "It is not carried");
        }
        List<Move> next = new ArrayList<>(moves);
        next.add(move);
        return new CarryTrail(next, move.lift());
    }

    /** Set down, and every chunk on the way is on the disk: nothing left to remember. */
    public boolean done() {
        return !held && moves.isEmpty();
    }

    /** Set down here, and not known to be on the disk. */
    public boolean droppedAt(Spot at) {
        Move drop = openDrop();
        return drop != null && drop.at().equals(at);
    }

    /** Set down there by this move, unless a wright has taken it since. */
    public boolean endsWith(long number) {
        Move drop = openDrop();
        return drop != null && drop.number() == number;
    }

    /** Where the block stands, when the drop that put it there is one of these. */
    public Optional<Spot> landed(Set<Long> reached) {
        Move drop = openDrop();
        return drop != null && reached.contains(drop.number()) ? Optional.of(drop.at()) : Optional.empty();
    }

    /** Every place in this chunk it was lifted from or set down at. */
    public Set<Spot> spots(Area area) {
        Set<Spot> spots = new LinkedHashSet<>();
        for (Move move : moves) {
            if (move.at().area().equals(area)) {
                spots.add(move.at());
            }
        }
        return spots;
    }

    /** The drop that ended the way, when it is not known to be on the disk. Once it is, an older lift may still be open. */
    private Move openDrop() {
        return held || moves.isEmpty() || moves.getLast().lift() ? null : moves.getLast();
    }

    /** Without the moves that are on the disk now. */
    public CarryTrail without(Set<Long> numbers) {
        return new CarryTrail(moves.stream().filter(move -> !numbers.contains(move.number())).toList(), held);
    }

    public Set<Area> areas() {
        Set<Area> areas = new LinkedHashSet<>();
        moves.forEach(move -> areas.add(move.at().area()));
        return areas;
    }

    /** The numbers of the moves in this chunk. */
    public Set<Long> in(Area area) {
        Set<Long> numbers = new HashSet<>();
        for (Move move : moves) {
            if (move.at().area().equals(area)) {
                numbers.add(move.number());
            }
        }
        return numbers;
    }

    /**
     * The first load of a chunk since the server started, with the numbers stored in it.
     *
     * <p>Known gap, the same as for any block in Minecraft: a player who breaks the block after the drop has the
     * item, and players and chunks are written apart. A stop before the chunk is written can then leave both.
     */
    public Settled settle(Area area, Set<Long> numbers) {
        Set<Long> reached = in(area);
        reached.retainAll(numbers);
        Move last = openDrop();
        boolean dropHere = last != null && last.at().area().equals(area);
        boolean placed = dropHere && reached.contains(last.number());
        List<Spot> stale = new ArrayList<>();
        for (Spot spot : spots(area)) {
            if (onDisk(spot, reached) && !(placed && spot.equals(last.at()))) {
                stale.add(spot);
            }
        }
        boolean returned = dropHere && !placed;
        CarryTrail next = without(reached);
        if (returned) {
            next = new CarryTrail(next.moves().subList(0, next.moves().size() - 1), true);
        }
        return new Settled(next, stale, returned, reached);
    }

    /** Whether the chunk was written while the block stood there: after a drop, or before the first lift. */
    private boolean onDisk(Spot spot, Set<Long> reached) {
        Boolean there = null;
        for (Move move : moves) {
            if (move.at().equals(spot)) {
                if (there == null) {
                    there = move.lift();
                }
                if (reached.contains(move.number())) {
                    there = !move.lift();
                }
            }
        }
        return Boolean.TRUE.equals(there);
    }
}
