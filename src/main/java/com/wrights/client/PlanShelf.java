package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import org.jetbrains.annotations.Nullable;

import net.minecraft.Util;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.util.Mth;

import com.wrights.WrightsClientConfig;
import com.wrights.network.BlueprintPayloads;
import com.wrights.network.BlueprintPayloads.ShelfEdit;

/** What is chosen on the Blueprints page, and what is done with it. */
final class PlanShelf {
    enum View {
        ALL(BlueprintList.Tab.ALL),
        LAST(BlueprintList.Tab.LAST),
        MOST(BlueprintList.Tab.MOST),
        FAVORITES(BlueprintList.Tab.FAVORITES),
        FOLDERS(BlueprintList.Tab.ALL);

        /** The tab whose saved sort it uses. */
        private final BlueprintList.Tab tab;

        View(BlueprintList.Tab tab) {
            this.tab = tab;
        }

        int sort() {
            return tab.ordinal();
        }
    }

    /** Where something is let go on a card. */
    enum Side {
        BEFORE, INTO, AFTER
    }

    /** At the end of a folder. */
    private static final int LAST = 1_000_000;

    /** Kept while the game runs. */
    static View view = View.ALL;
    static UUID here = Util.NIL_UUID;
    static String query = "";

    private final Consumer<CustomPacketPayload> send;
    private final List<UUID> marked = new ArrayList<>();
    @Nullable
    private UUID anchor;
    private List<UUID> confirm = List.of();
    /** Asked for and not in the library yet. */
    @Nullable
    private UUID coming;
    private boolean naming;

    PlanShelf(Consumer<CustomPacketPayload> send) {
        this.send = send;
        if (WrightsClientState.selected != null) {
            marked.add(WrightsClientState.selected);
            anchor = WrightsClientState.selected;
        }
    }

    List<BlueprintList.Row> rows() {
        return switch (view) {
            case ALL -> BlueprintList.all(query);
            case FOLDERS -> BlueprintList.inside(here, query);
            default -> BlueprintList.rows(view.tab, query);
        };
    }

    // ------------------------------------------------------------------ going around

    void show(View next) {
        view = next;
        clear();
    }

    void enter(UUID folder) {
        view = View.FOLDERS;
        here = folder;
        query = "";
        clear();
    }

    /** False when this is not a folder to leave. */
    boolean up() {
        if (view != View.FOLDERS || here.equals(Util.NIL_UUID)) {
            return false;
        }
        UUID from = here;
        here = above();
        choose(from);
        return true;
    }

    /** The folder that holds this one. */
    UUID above() {
        BlueprintPayloads.FolderLine folder = BlueprintList.folder(here);
        return folder == null || folder.parent() == null ? Util.NIL_UUID : folder.parent();
    }

    void library(boolean global) {
        clear();
        here = Util.NIL_UUID;
        WrightsClientState.setLibraryScope(global);
    }

    /** Called when the library may have changed. */
    void sync() {
        if (!WrightsClientState.libraryKnown) {
            return;
        }
        if (!here.equals(Util.NIL_UUID) && BlueprintList.folder(here) == null) {
            here = Util.NIL_UUID;
        }
        if (coming != null && known(coming)) {
            choose(coming);
            coming = null;
            naming = true;
        }
        marked.removeIf(id -> !known(id));
        if (!marked.contains(WrightsClientState.selected)) {
            WrightsClientState.selected = marked.isEmpty() ? null : marked.getLast();
        }
    }

    /** True once after something new came, which then wants a name. */
    boolean takeNaming() {
        boolean now = naming;
        naming = false;
        return now;
    }

    private static boolean known(UUID id) {
        return BlueprintList.folder(id) != null || WrightsClientState.library.stream().anyMatch(plan -> plan.id().equals(id));
    }

    // ------------------------------------------------------------------ choosing

    List<UUID> marked() {
        return List.copyOf(marked);
    }

    boolean marked(UUID id) {
        return marked.contains(id);
    }

    private void clear() {
        marked.clear();
        anchor = null;
        confirm = List.of();
        WrightsClientState.selected = null;
    }

    private void choose(UUID id) {
        clear();
        marked.add(id);
        anchor = id;
        WrightsClientState.selected = id;
    }

    /**
     * @param add   to what is chosen already, or away from it
     * @param range everything from the one chosen first
     */
    void select(UUID id, boolean add, boolean range) {
        List<UUID> order = rows().stream().map(BlueprintList.Row::id).toList();
        int to = order.indexOf(id);
        int from = order.indexOf(anchor);
        confirm = List.of();
        if (range && to >= 0 && from >= 0) {
            if (!add) {
                marked.clear();
            }
            for (UUID between : order.subList(Math.min(from, to), Math.max(from, to) + 1)) {
                if (!marked.contains(between)) {
                    marked.add(between);
                }
            }
            WrightsClientState.selected = id;
        } else if (add) {
            if (!marked.remove(id)) {
                marked.add(id);
            }
            if (anchor == null) {
                anchor = id;
            }
            WrightsClientState.selected = marked.isEmpty() ? null : marked.getLast();
        } else {
            choose(id);
        }
    }

    /** What is chosen, folders too, in the order it is shown. */
    List<BlueprintList.Row> chosen() {
        List<BlueprintList.Row> rows = rows();
        List<BlueprintList.Row> chosen = new ArrayList<>(rows.stream().filter(row -> marked.contains(row.id())).toList());
        for (UUID id : marked) {
            // Chosen before a search or another folder hid it.
            if (rows.stream().noneMatch(row -> row.id().equals(id))) {
                BlueprintList.Row row = BlueprintList.row(id);
                if (row != null) {
                    chosen.add(row);
                }
            }
        }
        return chosen;
    }

    /** The only one chosen, or null. */
    @Nullable
    BlueprintList.Row one() {
        return marked.size() == 1 ? BlueprintList.row(marked.getFirst()) : null;
    }

    /** The one blueprint chosen, or null. */
    @Nullable
    BlueprintPayloads.Summary blueprint() {
        BlueprintList.Row row = one();
        return row == null ? null : row.summary();
    }

    // ------------------------------------------------------------------ sorting

    int sorted() {
        return WrightsClientConfig.sortKey(view.sort());
    }

    /** The same way again turns it around. */
    void sort(int key) {
        int tab = view.sort();
        int manual = BlueprintList.SortKey.MANUAL.ordinal();
        boolean same = sorted() == key;
        if (key != manual) {
            WrightsClientConfig.setListSort(tab, key, same ? !WrightsClientConfig.sortAscending(tab) : key == BlueprintList.SortKey.NAME.ordinal());
        } else if (!same) {
            if (view.tab != BlueprintList.Tab.ALL && WrightsClientConfig.manualOrder(tab).isEmpty()) {
                WrightsClientConfig.setManualOrder(tab, BlueprintList.rows(view.tab, "").stream().map(BlueprintList.Row::id).toList());
            }
            WrightsClientConfig.setListSort(tab, key, true);
        }
    }

    /** Cards can be moved between each other: the order is made by hand and all of it shows. */
    boolean canArrange() {
        return sorted() == BlueprintList.SortKey.MANUAL.ordinal() && query.isBlank();
    }

    // ------------------------------------------------------------------ moving

    /** What moves when this one is dragged: everything chosen, if it is part of it. */
    List<UUID> dragged(UUID pressed) {
        return marked.contains(pressed) && marked.size() > 1 ? chosen().stream().map(BlueprintList.Row::id).toList() : List.of(pressed);
    }

    void drop(UUID pressed, UUID target, Side side) {
        if (side == Side.INTO) {
            moveTo(dragged(pressed), target);
            return;
        }
        List<BlueprintList.Row> rows = rows();
        BlueprintList.Row from = rows.stream().filter(row -> row.id().equals(pressed)).findFirst().orElse(null);
        BlueprintList.Row to = rows.stream().filter(row -> row.id().equals(target)).findFirst().orElse(null);
        if (!canArrange() || from == null || to == null || pressed.equals(target)) {
            return;
        }
        if (view.tab != BlueprintList.Tab.ALL) {
            arrange(rows, pressed, place(rows.indexOf(from), rows.indexOf(to), side));
        } else if (from.parent().equals(to.parent())) {
            send.accept(new ShelfEdit(ShelfEdit.MOVE, pressed, from.folder(), to.parent(), place(from.index(), to.index(), side), ""));
        }
    }

    private static int place(int from, int to, Side side) {
        int index = side == Side.AFTER ? to + 1 : to;
        return from < index ? index - 1 : index;
    }

    /** Puts everything chosen in a folder, or outside all folders. */
    void moveTo(UUID folder) {
        moveTo(chosen().stream().map(BlueprintList.Row::id).toList(), folder);
    }

    private void moveTo(List<UUID> moving, UUID folder) {
        for (UUID id : moving) {
            BlueprintList.Row row = BlueprintList.row(id);
            if (row == null || row.parent().equals(folder) || row.folder() && (id.equals(folder) || BlueprintList.holds(id, folder))
                    || BlueprintList.chain(row.parent()).stream().anyMatch(moving::contains)) {
                continue;
            }
            send.accept(new ShelfEdit(ShelfEdit.MOVE, id, row.folder(), folder, LAST, ""));
        }
    }

    /** The order made by hand on a tab that is no folder. What the tab does not show now keeps its place. */
    private void arrange(List<BlueprintList.Row> rows, UUID id, int index) {
        List<UUID> shown = new ArrayList<>(rows.stream().map(BlueprintList.Row::id).toList());
        shown.remove(id);
        shown.add(Mth.clamp(index, 0, shown.size()), id);
        List<UUID> order = new ArrayList<>();
        int next = 0;
        for (UUID old : WrightsClientConfig.manualOrder(view.sort())) {
            if (!shown.contains(old)) {
                if (known(old) && !order.contains(old)) {
                    order.add(old);
                }
            } else if (next < shown.size()) {
                order.add(shown.get(next++));
            }
        }
        order.addAll(shown.subList(next, shown.size()));
        WrightsClientConfig.setManualOrder(view.sort(), order);
    }

    // ------------------------------------------------------------------ changing

    void favorite(UUID id) {
        WrightsClientState.toggleFavoriteLocal(id);
        send.accept(new ShelfEdit(ShelfEdit.FAVORITE, id, false, Util.NIL_UUID, 0, ""));
    }

    void rename(String name) {
        BlueprintList.Row row = one();
        if (row == null || name.isBlank() || name.equals(row.name())) {
            return;
        }
        send.accept(row.folder() ? new ShelfEdit(ShelfEdit.RENAME, row.id(), true, Util.NIL_UUID, 0, name) : new BlueprintPayloads.RenameBlueprint(row.id(), name));
    }

    void duplicate() {
        BlueprintList.Row row = one();
        if (row != null) {
            coming = UUID.randomUUID();
            query = "";
            send.accept(new BlueprintPayloads.DuplicateBlueprint(row.id(), coming));
        }
    }

    void newFolder(String name) {
        coming = UUID.randomUUID();
        send.accept(new ShelfEdit(ShelfEdit.CREATE, coming, true, view == View.FOLDERS ? here : Util.NIL_UUID, 0, name));
        view = View.FOLDERS;
        query = "";
    }

    void toOtherLibrary() {
        for (BlueprintList.Row row : chosen()) {
            if (!row.folder()) {
                send.accept(new BlueprintPayloads.LibraryMove(row.id(), !WrightsClientState.libraryGlobal));
            }
        }
    }

    boolean confirming() {
        return !confirm.isEmpty() && confirm.equals(marked);
    }

    /** Asks the first time, deletes the second. */
    void delete() {
        if (marked.isEmpty()) {
            return;
        }
        if (!confirming()) {
            confirm = marked();
            return;
        }
        List<BlueprintList.Row> rows = rows();
        UUID next = null;
        int last = -1;
        for (BlueprintList.Row row : chosen()) {
            send.accept(row.folder() ? new ShelfEdit(ShelfEdit.DELETE, row.id(), true, Util.NIL_UUID, 0, "") : new BlueprintPayloads.DeleteBlueprint(row.id()));
            last = Math.max(last, rows.indexOf(row));
        }
        for (int i = last + 1; i < rows.size() && next == null; i++) {
            next = rows.get(i).id();
        }
        for (int i = last; i >= 0 && next == null; i--) {
            next = marked.contains(rows.get(i).id()) ? null : rows.get(i).id();
        }
        clear();
        if (next != null) {
            choose(next);
        }
    }
}
