package com.wrights.logistics;

import java.util.Comparator;

/**
 * The order wrights choose chests in. Kept apart from the world so the rules can be tested alone.
 */
public final class HaulRules {
    /** A request chest that is short of the item. */
    public static final int TARGET_REQUEST = 0;
    /** A storage chest set aside for the item, by what it remembers or by what the player picked. */
    public static final int TARGET_LOCKED = 1;
    /** A storage chest that takes anything and already holds the item. */
    public static final int TARGET_HOLDING = 2;
    /** A storage chest that takes anything. */
    public static final int TARGET_ANY = 3;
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
        if (!matches) {
            return NOT_USED;
        }
        return switch (role) {
            case REQUEST -> shortOf > 0 ? TARGET_REQUEST : NOT_USED;
            case STORAGE -> mode != ChestFilter.Mode.ANY ? TARGET_LOCKED : holds ? TARGET_HOLDING : TARGET_ANY;
            case DUMP, SUPPLY -> NOT_USED;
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
            case REQUEST -> NOT_USED;
        };
    }

    /** A build takes from storage and supply chests, never from a dump or a request chest. */
    public static boolean feedsBuilds(ChestRole role) {
        return role == ChestRole.STORAGE || role == ChestRole.SUPPLY;
    }

    /** Best rank first, then the higher priority, then the order the chests were tagged in. */
    public static <T> Comparator<T> order(java.util.function.ToIntFunction<T> rank, java.util.function.ToIntFunction<T> priority) {
        return Comparator.comparingInt(rank).thenComparing(Comparator.comparingInt(priority).reversed());
    }
}
