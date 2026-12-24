package com.wrights.crew;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Short names for wrights their player has not named. The world remembers who got which, see {@link CrewBook}. */
public final class WrightNames {
    static final List<String> NAMES = List.of("Digger", "Pip", "Bolt", "Rusty", "Sparky", "Nib", "Tock", "Widget", "Cog", "Dot", "Fizz", "Gus", "Hopper", "Iggy", "Jet", "Kit", "Lumen",
            "Moss", "Nova", "Otto", "Pebble", "Quill", "Rivet", "Sprocket", "Tink", "Umber", "Vee", "Whirl", "Axel", "Ziggy", "Buzz", "Clank", "Dusty", "Ember", "Flint", "Gizmo", "Hatch", "Juno", "Mango", "Patch");

    /** What each wright is called, on the server for all players and in a player's own game for theirs. */
    private static final Map<UUID, String> CALLED = new ConcurrentHashMap<>();

    private WrightNames() {
    }

    /** Empty for one that has got none yet. */
    public static String of(UUID wright) {
        return wright == null ? "" : CALLED.getOrDefault(wright, "");
    }

    public static void remember(Map<UUID, String> names) {
        CALLED.putAll(names);
    }

    public static void forgetAll() {
        CALLED.clear();
    }

    /** A name none of the others has. The same wright gets the same one wherever it is free. */
    public static String pick(UUID wright, Collection<String> taken) {
        int start = Math.floorMod(wright.hashCode(), NAMES.size());
        for (int round = 1;; round++) {
            for (int i = 0; i < NAMES.size(); i++) {
                String name = NAMES.get((start + i) % NAMES.size()) + (round == 1 ? "" : " " + round);
                if (taken.stream().noneMatch(name::equalsIgnoreCase)) {
                    return name;
                }
            }
        }
    }
}
