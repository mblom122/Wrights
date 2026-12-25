package com.wrights.ore;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Predicate;

/**
 * The ores in one chunk when it was surveyed: how many of each kind, and a few places to draw. The kinds are the real
 * ones, so this stays on the server; {@link #seen} is what a player may be told. No game classes, so it can be tested on its own.
 *
 * @param time   the game time of the survey
 * @param counts ore blocks of each kind
 * @param veins  how many veins they lie in. One that goes on in the next chunk counts in both
 * @param rich   the blocks in the biggest vein of each kind
 * @param dots   at most {@link #MOST_DOTS}, with at least one for each kind as long as there is room
 */
public record OreChunk(long time, Map<String, Integer> counts, Map<String, Integer> veins, Map<String, Integer> rich, List<Dot> dots) {
    public static final int MOST_DOTS = 32;
    /** The kind of all the ores together that a player cannot tell apart. */
    public static final String UNKNOWN = "";

    /** Seen from above, 0 to 15 both ways. */
    public record Dot(int x, int z, String kind) {
    }

    public OreChunk {
        counts = Collections.unmodifiableMap(new TreeMap<>(counts));
        veins = Collections.unmodifiableMap(new TreeMap<>(veins));
        rich = Collections.unmodifiableMap(new TreeMap<>(rich));
        dots = List.copyOf(dots);
    }

    /** @param ores for each kind where its blocks are, as {@link Veins#cell} counts them */
    static OreChunk of(long time, Map<String, int[]> ores) {
        Map<String, Integer> counts = new TreeMap<>();
        Map<String, Integer> veins = new TreeMap<>();
        Map<String, Integer> rich = new TreeMap<>();
        Map<String, List<Integer>> columns = new TreeMap<>();
        ores.forEach((kind, cells) -> {
            List<Integer> places = new ArrayList<>(java.util.Arrays.stream(cells).map(cell -> cell & 255).distinct().boxed().toList());
            if (cells.length > 0) {
                counts.put(kind, cells.length);
                List<int[]> found = Veins.of(cells);
                veins.put(kind, found.size());
                rich.put(kind, found.stream().mapToInt(vein -> vein.length).max().orElse(0));
                // A fixed order that jumps about, so that the first few lie all over the chunk.
                places.sort(Comparator.comparingInt(place -> place * 167 & 255));
                columns.put(kind, places);
            }
        });
        // The rarest first, one dot each in turn, so no kind is lost among another.
        List<String> kinds = new ArrayList<>(counts.keySet());
        kinds.sort(Comparator.<String>comparingInt(counts::get).thenComparing(Comparator.naturalOrder()));
        List<Dot> dots = new ArrayList<>();
        Set<Integer> taken = new HashSet<>();
        for (int turn = 0; turn < 256 && dots.size() < MOST_DOTS; turn++) {
            for (String kind : kinds) {
                List<Integer> places = columns.get(kind);
                if (turn < places.size() && dots.size() < MOST_DOTS && (taken.add(places.get(turn)) || turn == 0 && places.size() == 1)) {
                    dots.add(new Dot(places.get(turn) & 15, places.get(turn) >> 4, kind));
                }
            }
        }
        return new OreChunk(time, counts, veins, rich, dots);
    }

    /** What a player who can tell only those kinds apart is told: all others are one lump of {@link #UNKNOWN}. */
    public OreChunk seen(Predicate<String> named) {
        return new OreChunk(time, seen(counts, named, Integer::sum), seen(veins, named, Integer::sum), seen(rich, named, Math::max), dots.stream().map(dot -> named.test(dot.kind()) ? dot : new Dot(dot.x(), dot.z(), UNKNOWN)).toList());
    }

    private static Map<String, Integer> seen(Map<String, Integer> all, Predicate<String> named, java.util.function.BinaryOperator<Integer> sum) {
        Map<String, Integer> seen = new TreeMap<>();
        all.forEach((kind, number) -> seen.merge(named.test(kind) ? kind : UNKNOWN, number, sum));
        return seen;
    }

    private static Map<String, Integer> left(Map<String, Integer> all, Predicate<String> gone) {
        Map<String, Integer> left = new TreeMap<>(all);
        left.keySet().removeIf(gone);
        return left;
    }

    OreChunk without(Predicate<String> gone) {
        return new OreChunk(time, left(counts, gone), left(veins, gone), left(rich, gone), dots.stream().filter(dot -> !gone.test(dot.kind())).toList());
    }

    OreChunk at(long time) {
        return new OreChunk(time, counts, veins, rich, dots);
    }
}
