package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Where the player is in the menu shown while Shift is held: up to three levels of entries.
 * The tree is read again on every call, because research, modules and the mode in use can change
 * while the menu is open. Only the ids of the opened entries and of the selection are kept.
 */
final class HoldMenu {
    /**
     * @param lockedKey what is missing before this can be picked, or null when it can
     * @param on        true for the entry in use right now
     * @param select    switches to this entry
     */
    record Entry(String id, String labelKey, String icon, String lockedKey, boolean on, Runnable select, List<Entry> children) {
        boolean locked() {
            return lockedKey != null;
        }
    }

    /** One level; {@code selected} is -1 when nothing in it is selected. */
    record Level(List<Entry> entries, int selected) {
    }

    /** What a left-click does with the entry that is marked. A right-click always goes back one level. */
    enum Act {
        NONE,
        /** It cannot be used yet. */
        LOCKED,
        /** Shows what is inside it. */
        OPEN,
        /** Confirms that it is the tool in use now, for one without quick settings. */
        CHOOSE,
        /** Its quick settings open. The scroll that marked it switched to it already. */
        SETTINGS,
        /** It is the tool in use, and has no quick settings. */
        NO_SETTINGS
    }

    private final Supplier<List<Entry>> tree;
    /** Ids of the opened entries, outermost first. */
    private final List<String> path = new ArrayList<>();
    /** Id of the selection in the current level, or null for the entry in use. */
    private String pick;
    private boolean open;
    /** Path of the tool the player stands on. A click on another one without quick settings confirms it before it says there are none. */
    private String chosen = "";

    HoldMenu(Supplier<List<Entry>> tree) {
        this.tree = tree;
    }

    /** Opens at the level of the tool in use, as far in as nothing on the way is locked. */
    void open() {
        openTop();
        List<Entry> entries = tree.get();
        int at = inUse(entries);
        while (at >= 0 && !entries.get(at).locked() && !entries.get(at).children().isEmpty()) {
            path.add(entries.get(at).id());
            entries = entries.get(at).children();
            at = inUse(entries);
        }
        chosen = path();
    }

    /** Opens at the first level, or goes out to it. */
    void openTop() {
        reset();
        open = true;
        chosen = path();
    }

    /** Whether the selection cannot be used yet. */
    boolean selectionLocked() {
        Level level = current();
        return level.selected() >= 0 && level.entries().get(level.selected()).locked();
    }

    /** @param settings whether the tool at a path has quick settings */
    Act act(Predicate<String> settings) {
        Level level = current();
        if (level.selected() < 0) {
            return Act.NONE;
        }
        Entry entry = level.entries().get(level.selected());
        if (entry.locked()) {
            return Act.LOCKED;
        }
        if (!entry.children().isEmpty()) {
            return Act.OPEN;
        }
        String path = path();
        return settings.test(path) ? Act.SETTINGS : path.equals(chosen) ? Act.NO_SETTINGS : Act.CHOOSE;
    }

    /** Takes the step a left-click takes, and says which it was. Opening the settings is left to the caller. */
    Act click(Predicate<String> settings) {
        Act act = act(settings);
        if (act == Act.OPEN) {
            enter();
        } else if (act == Act.CHOOSE) {
            chosen = path();
        }
        return act;
    }

    /** The ids from the first level to the selection: "build/shape/box". Empty when nothing is selected at the first level. */
    String path() {
        StringBuilder ids = new StringBuilder();
        for (Level level : levels()) {
            if (level.selected() >= 0) {
                ids.append(ids.isEmpty() ? "" : "/").append(level.entries().get(level.selected()).id());
            }
        }
        return ids.toString();
    }

    /** The names from the first level to the selection, as the menu shows them. */
    List<String> names() {
        List<String> names = new ArrayList<>();
        for (Level level : levels()) {
            if (level.selected() >= 0) {
                names.add(level.entries().get(level.selected()).labelKey());
            }
        }
        return names;
    }

    void close() {
        reset();
        open = false;
    }

    private void reset() {
        path.clear();
        pick = null;
    }

    boolean isOpen() {
        return open;
    }

    /** 0 for the tools, 1 or 2 inside them. */
    int level() {
        return levels().size() - 1;
    }

    List<Entry> entries() {
        return current().entries();
    }

    int selected() {
        return current().selected();
    }

    /** The levels above the current one, outermost first, each with the opened entry selected. */
    List<Level> parents() {
        List<Level> levels = levels();
        return List.copyOf(levels.subList(0, levels.size() - 1));
    }

    /** Moves to the next entry that is not locked, past the ends of the row, and switches to it. False when there is none. */
    boolean scroll(int direction) {
        Level level = settle();
        int size = level.entries().size();
        int step = Integer.signum(direction);
        if (size == 0 || step == 0) {
            return false;
        }
        int at = level.selected() < 0 && step < 0 ? 0 : level.selected();
        for (int i = 1; i <= size; i++) {
            int next = Math.floorMod(at + step * i, size);
            Entry entry = level.entries().get(next);
            if (next != level.selected() && !entry.locked()) {
                pick = entry.id();
                entry.select().run();
                return true;
            }
        }
        return false;
    }

    /** Opens the entries inside the selection. False when it has none. */
    boolean enter() {
        Level level = settle();
        if (level.selected() < 0) {
            return false;
        }
        Entry entry = level.entries().get(level.selected());
        if (entry.locked() || entry.children().isEmpty()) {
            return false;
        }
        path.add(entry.id());
        pick = null;
        // The tool in use inside it is marked now.
        chosen = path();
        return true;
    }

    /** Back to the level above. False at the first level. */
    boolean back() {
        settle();
        if (path.isEmpty()) {
            return false;
        }
        pick = path.remove(path.size() - 1);
        return true;
    }

    private Level current() {
        List<Level> levels = levels();
        return levels.get(levels.size() - 1);
    }

    /** Forgets opened entries that are gone, and returns the current level. */
    private Level settle() {
        List<Level> levels = levels();
        Level last = levels.get(levels.size() - 1);
        while (path.size() > levels.size() - 1) {
            path.remove(path.size() - 1);
            pick = last.selected() < 0 ? null : last.entries().get(last.selected()).id();
        }
        return last;
    }

    private List<Level> levels() {
        List<Level> levels = new ArrayList<>();
        List<Entry> entries = tree.get();
        for (String id : path) {
            int at = indexOf(entries, id);
            if (at < 0 || entries.get(at).locked() || entries.get(at).children().isEmpty()) {
                levels.add(new Level(entries, at < 0 ? inUse(entries) : at));
                return levels;
            }
            levels.add(new Level(entries, at));
            entries = entries.get(at).children();
        }
        int at = indexOf(entries, pick);
        levels.add(new Level(entries, at < 0 ? inUse(entries) : at));
        return levels;
    }

    private static int indexOf(List<Entry> entries, String id) {
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).id().equals(id)) {
                return i;
            }
        }
        return -1;
    }

    private static int inUse(List<Entry> entries) {
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).on()) {
                return i;
            }
        }
        return -1;
    }
}
