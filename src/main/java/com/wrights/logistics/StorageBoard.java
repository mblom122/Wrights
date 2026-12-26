package com.wrights.logistics;

import javax.annotation.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import net.minecraft.core.GlobalPos;
import net.minecraft.resources.ResourceLocation;

/**
 * What the Storage page shows of one net: a row for each tagged chest, the items of the whole net counted
 * together, and what lies in a dump chest with nowhere to go. Only names and numbers, so that it can be sent
 * and tested as it is.
 */
public final class StorageBoard {
    /** The parts of a chest's fill bar. */
    public static final int SEGMENTS = 12;
    /** The most chests one net shows. */
    public static final int MAX_ROWS = 128;
    /** The kinds of items sent at a time. More kinds come on more pages. */
    public static final int TOTALS_PER_PAGE = 200;
    public static final int MAX_PAGES = 10;
    public static final int MAX_NO_ROOM = 8;
    public static final int MAX_NETS = 16;

    private StorageBoard() {
    }

    /**
     * One tagged chest.
     *
     * @param name      what the player called it, or empty for the name of its block
     * @param block     the block it is, or air when its chunk is not loaded
     * @param used      slots with something in them
     * @param reachable false when it could not be opened when last looked at; the numbers are then old
     * @param digital   the owner's digital storage network sees this chest, so wrights carry nothing between the two
     */
    public record Row(GlobalPos pos, ChestRole role, ChestFilter filter, int priority, String name, ResourceLocation block,
            int used, int slots, boolean reachable, boolean digital, boolean stopped) {
        public Row(GlobalPos pos, ChestRole role, ChestFilter filter, int priority, String name, ResourceLocation block,
                int used, int slots, boolean reachable, boolean digital) {
            this(pos, role, filter, priority, name, block, used, slots, reachable, digital, false);
        }

        /** The same row for a machine that is no longer fed, because it did not hold what it was given. */
        public Row stopped(boolean is) {
            return new Row(pos, role, filter, priority, name, block, used, slots, reachable, digital, is);
        }

        /** A chest no digital storage network sees. */
        public Row(GlobalPos pos, ChestRole role, ChestFilter filter, int priority, String name, ResourceLocation block,
                int used, int slots, boolean reachable) {
            this(pos, role, filter, priority, name, block, used, slots, reachable, false);
        }

        /** The same row, known to be a part of the digital storage or not. */
        public Row inDigital(boolean part) {
            return new Row(pos, role, filter, priority, name, block, used, slots, reachable, part, stopped);
        }

        /** How many parts of the fill bar are lit. A chest with anything in it lights at least one. */
        public int segments() {
            return StorageBoard.segments(used, slots);
        }

        /** A storage chest that is over nine tenths full: there is soon no room for what it is meant to take. */
        public boolean crowded() {
            return role == ChestRole.STORAGE && slots > 0 && used * 10L > slots * 9L;
        }
    }

    /** One kind of item and how many of it the net holds. */
    /** The role built into a block when it is one of the mod's own chests, told by its name alone; else null. */
    @Nullable
    public static ChestRole fixedRole(ResourceLocation block) {
        if (!block.getNamespace().equals("wrights") || !block.getPath().endsWith("_chest")) {
            return null;
        }
        ChestRole role = ChestRole.byId(block.getPath().substring(0, block.getPath().length() - "_chest".length()));
        // There is no chest with the Machine role built in: that one is for furnaces and the like.
        return role != null && ChestRole.CHESTS.contains(role) ? role : null;
    }

    public record Total(ResourceLocation item, long count) {
    }

    /**
     * The owner's digital storage network as the first row of a placed port's net.
     *
     * @param pos       the network block it is bound at
     * @param block     that block, or air when its chunk is not loaded
     * @param on        hauling uses it
     * @param reachable the wrights of the port can get to it and it answers
     * @param ticked    the port may use digital storage at all. Without that it does not matter whether hauling uses it
     */
    public record Digital(GlobalPos pos, ResourceLocation block, boolean on, int priority, boolean reachable, boolean ticked) {
    }

    /** One kind of item that no chest takes, and how many of it wait in dump chests. */
    public record Stuck(ResourceLocation item, long count) {
    }

    public static int segments(int used, int slots) {
        if (slots <= 0 || used <= 0) {
            return 0;
        }
        return (int) Math.clamp((used * (long) SEGMENTS + slots - 1) / slots, 1, SEGMENTS);
    }

    /** The row of a tag, with what the index last saw in the chest. */
    public static Row row(ChestTag chest, StorageIndex.Entry seen, ResourceLocation block) {
        return new Row(chest.pos(), chest.role(), chest.filter(), chest.priority(), chest.name(), block,
                Math.max(0, seen.slots() - seen.emptySlots()), seen.slots(), seen.reachable());
    }

    /**
     * The rows in the order they are shown: the highest priority first, as the wrights fill them, then by what
     * they are for. Chests that are equal keep the order they were tagged in. No more than {@link #MAX_ROWS}.
     */
    public static List<Row> ordered(List<Row> rows) {
        List<Row> sorted = new ArrayList<>(rows);
        sorted.sort(Comparator.comparingInt(Row::priority).reversed().thenComparingInt(row -> row.role().ordinal()));
        return List.copyOf(sorted.subList(0, Math.min(MAX_ROWS, sorted.size())));
    }

    /** The most of an item first; items with the same count by name. Nothing with a count of zero. */
    public static List<Total> totals(Map<ResourceLocation, Long> counts) {
        List<Total> totals = new ArrayList<>();
        counts.forEach((item, count) -> {
            if (count > 0) {
                totals.add(new Total(item, count));
            }
        });
        totals.sort(Comparator.comparingLong(Total::count).reversed().thenComparing(total -> total.item().toString()));
        return totals;
    }

    /** How many pages that many kinds take. Always one at least, so that an empty net still has a page to send. */
    public static int pages(int kinds) {
        return Math.clamp((kinds + TOTALS_PER_PAGE - 1) / TOTALS_PER_PAGE, 1, MAX_PAGES);
    }

    /** The kinds on one page. A page that does not exist is empty. */
    public static List<Total> page(List<Total> totals, int page) {
        if (page < 0 || page >= pages(totals.size())) {
            return List.of();
        }
        int from = page * TOTALS_PER_PAGE;
        return List.copyOf(totals.subList(Math.min(from, totals.size()), Math.min(from + TOTALS_PER_PAGE, totals.size())));
    }

    /** What has nowhere to go, the most of an item first. No more than {@link #MAX_NO_ROOM} kinds. */
    public static List<Stuck> noRoom(Map<ResourceLocation, Long> waiting) {
        List<Stuck> stuck = new ArrayList<>();
        waiting.forEach((item, count) -> {
            if (count > 0) {
                stuck.add(new Stuck(item, count));
            }
        });
        stuck.sort(Comparator.comparingLong(Stuck::count).reversed().thenComparing(line -> line.item().toString()));
        return List.copyOf(stuck.subList(0, Math.min(MAX_NO_ROOM, stuck.size())));
    }
}
