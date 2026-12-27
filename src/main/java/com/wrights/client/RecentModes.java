package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * The tools used lately by their place in the Shift menu ("dig/quarry"), the one used last first, and the one
 * that is marked while the player goes back through them. Works like Alt + Tab: nothing changes before it is let go.
 */
final class RecentModes {
    /** How many are shown and gone through: the tool in use and the four before it. */
    static final int SHOWN = 5;
    /** More are kept, so that one that cannot be used now does not leave a gap. */
    private static final int KEPT = 16;
    /** A tool picked without the menu, such as a role with the scroll wheel, counts when it has been in use for this many looks. */
    static final int SETTLED = 4;

    private final List<String> used = new ArrayList<>();
    private String marked;
    private String seen = "";
    private int looks;

    /** That tool is used now: it goes to the front, and the one that was there comes second. */
    void use(String path) {
        if (path.isEmpty()) {
            return;
        }
        used.remove(path);
        used.add(0, path);
        if (used.size() > KEPT) {
            used.remove(used.size() - 1);
        }
    }

    /** Told again and again which tool is in the hand while no menu is open. One that is only passed over does not count. */
    void watch(String path) {
        looks = path.equals(seen) ? looks + 1 : 1;
        seen = path;
        if (looks == SETTLED && (used.isEmpty() || !used.get(0).equals(path))) {
            use(path);
        }
    }

    /**
     * The tool in use first, then those before it that can be used now.
     *
     * @param now the tool in use, which the scroll wheel may have picked a moment ago, or empty for the one used last
     */
    List<String> list(String now, Predicate<String> usable) {
        List<String> list = new ArrayList<>();
        if (!now.isEmpty()) {
            list.add(now);
        }
        for (String path : used) {
            if (list.size() < SHOWN && !path.equals(now) && (list.isEmpty() || usable.test(path))) {
                list.add(path);
            }
        }
        return list;
    }

    /** Marks the one before the marked one, or with -1 the one after it. Goes round at the ends. False when there is no other. */
    boolean step(int way, String now, Predicate<String> usable) {
        List<String> list = list(now, usable);
        if (list.size() < 2) {
            marked = null;
            return false;
        }
        marked = list.get(Math.floorMod(Math.max(0, list.indexOf(marked)) + way, list.size()));
        return true;
    }

    /** The one that is marked, or null while the player is not going through them. */
    String marked() {
        return marked;
    }

    void cancel() {
        marked = null;
    }

    /** Ends going through them. The one to switch to, or null when none was marked or it cannot be used any more. */
    String take(Predicate<String> usable) {
        String path = marked;
        marked = null;
        return path != null && usable.test(path) ? path : null;
    }
}
