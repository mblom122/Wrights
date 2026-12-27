package com.wrights.logistics;

import java.util.Comparator;

/**
 * The order wrights choose chests in. Kept apart from the world so the rules can be tested alone.
 */
public final class HaulRules {
    /** A request chest that is short of the item. */
    public static final int TARGET_REQUEST = 0;
    /** A storage chest set aside for the item by name: it remembers it, or a "Take" rule names the item itself. */
    public static final int TARGET_LOCKED = 1;
    /** A storage chest that takes the item by a rule for an item tag. */
    public static final int TARGET_TAG = 2;
    /** A storage chest with only "Not" rules, none of them for the item. */
    public static final int TARGET_REST = 3;
    /** A storage chest that takes anything and already holds the item. */
    public static final int TARGET_HOLDING = 4;
    /** A storage chest that takes anything. */
    public static final int TARGET_ANY = 5;
    public static final int NOT_USED = -1;

    private HaulRules() {
    }

    /**
     * Where an item may be delivered: lower comes first, {@link #NOT_USED} never.
     *
     * @param matches the chest's filter takes the item
     * @param holds   the chest already holds some of the item
     * @param shortOf how many more a request chest wants; ignored for other roles
     */
    public static int targetRank(ChestRole role, ChestFilter.Mode mode, boolean matches, boolean holds, int shortOf) {
        return targetRank(role, !matches ? ChestFilter.Match.NONE : mode != ChestFilter.Mode.ANY ? ChestFilter.Match.EXACT : ChestFilter.Match.ANY, holds, shortOf);
    }

    /**
     * Where an item may be delivered, by how the chest's filter takes it: the chest that names the item itself
     * comes before one that takes it by a tag, then one that only says what it does not take, then one that takes anything.
     *
     * @param match   how the chest's filter takes the item; for a request chest anything but {@link ChestFilter.Match#NONE} when it asks for it
     * @param holds   the chest already holds some of the item
     * @param shortOf how many more a request chest wants; ignored for other roles
     */
    public static int targetRank(ChestRole role, ChestFilter.Match match, boolean holds, int shortOf) {
        if (!match.taken()) {
            return NOT_USED;
        }
        return switch (role) {
            case REQUEST -> shortOf > 0 ? TARGET_REQUEST : NOT_USED;
            case STORAGE -> switch (match) {
                case EXACT -> TARGET_LOCKED;
                case TAG -> TARGET_TAG;
                case REST -> TARGET_REST;
                default -> holds ? TARGET_HOLDING : TARGET_ANY;
            };
            // A machine is fed by its own rules, never as a place to put things away.
            case DUMP, SUPPLY, MACHINE -> NOT_USED;
        };
    }

    /**
     * Where items may be fetched from: a dump chest always, and for a request also storage, then supply.
     * Lower comes first, {@link #NOT_USED} never.
     */
    public static int sourceRank(ChestRole role, boolean forRequest) {
        return switch (role) {
            case DUMP -> 0;
            case STORAGE -> forRequest ? 1 : NOT_USED;
            case SUPPLY -> forRequest ? 2 : NOT_USED;
            // What a machine has made is fetched by its own rule, from its output only.
            case REQUEST, MACHINE -> NOT_USED;
        };
    }

    /**
     * Where a machine is fed from: a dump chest first, then storage. Never a supply chest, whose items wait for
     * builds, a request chest or another machine. Lower comes first, {@link #NOT_USED} never.
     */
    public static int feedRank(ChestRole role) {
        return switch (role) {
            case DUMP -> 0;
            case STORAGE -> 1;
            case SUPPLY, REQUEST, MACHINE -> NOT_USED;
        };
    }

    /**
     * Whether a wright may carry from a chest of one role to a chest of another: what {@link #sourceRank} and
     * {@link #feedRank} allow, and from a machine only what it has made, to storage or to a request that is short of it.
     */
    public static boolean carries(ChestRole from, ChestRole to) {
        if (from == ChestRole.MACHINE) {
            return to == ChestRole.STORAGE || to == ChestRole.REQUEST;
        }
        return to == ChestRole.MACHINE ? feedRank(from) != NOT_USED : sourceRank(from, to == ChestRole.REQUEST) != NOT_USED;
    }

    /** A slot of a machine is filled again when it holds at most this part of what it takes, so that a wright does not fly for one item. */
    public static boolean refill(int held, int onTheWay, int limit) {
        return held + onTheWay <= limit / 2;
    }

    /** A build takes from storage and supply chests, never from a dump or a request chest. */
    public static boolean feedsBuilds(ChestRole role) {
        return role == ChestRole.STORAGE || role == ChestRole.SUPPLY;
    }

    /**
     * Where an item is put first. A request chest that is short comes before all storage. Then the highest priority
     * is filled first, wherever the chest stands and however its filter takes the item. Between chests of one
     * priority the best rank goes first, then the nearest, then the order the chests were tagged in.
     */
    public static <T> Comparator<T> targetOrder(java.util.function.ToIntFunction<T> rank, java.util.function.ToIntFunction<T> priority,
            java.util.function.ToDoubleFunction<T> distance) {
        return Comparator.<T>comparingInt(target -> rank.applyAsInt(target) == TARGET_REQUEST ? 0 : 1)
                .thenComparing(Comparator.comparingInt(priority).reversed()).thenComparingInt(rank).thenComparingDouble(distance);
    }

    /** Best rank first, then the higher priority, then the order the chests were tagged in. */
    public static <T> Comparator<T> order(java.util.function.ToIntFunction<T> rank, java.util.function.ToIntFunction<T> priority) {
        return Comparator.comparingInt(rank).thenComparing(Comparator.comparingInt(priority).reversed());
    }
}
