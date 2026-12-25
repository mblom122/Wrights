package com.wrights.ore;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** Which kinds of ore a player looks for. An empty list is all of them. No game classes, so it can be tested on its own. */
final class OreFilter {
    private OreFilter() {
    }

    /** Puts a kind last, or takes it out when it is in. When there is no room for it the oldest pick goes. */
    static List<String> toggle(List<String> picks, String kind, int most) {
        List<String> next = new ArrayList<>(picks);
        if (!next.remove(kind)) {
            next.add(kind);
        }
        return newest(next, most);
    }

    /** The saved picks that count now: those the player can tell apart, the newest when there are too many. */
    static List<String> counting(List<String> saved, Predicate<String> named, int most) {
        return newest(saved.stream().filter(named).toList(), most);
    }

    private static List<String> newest(List<String> picks, int most) {
        return List.copyOf(picks.subList(Math.max(0, picks.size() - Math.max(0, most)), picks.size()));
    }
}
