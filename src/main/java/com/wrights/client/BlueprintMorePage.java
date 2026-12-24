package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.Util;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import com.wrights.WrightsClientConfig;
import com.wrights.WrightsConfig;
import com.wrights.client.QuickEditLayout.Area;
import com.wrights.network.BlueprintPayloads;

/** The rest that can be done with what is chosen on the Blueprints page, and how the cards are sorted. */
final class BlueprintMorePage implements MenuPage {
    private static final String[] SORTS = {"manual", "name", "size", "blocks", "used", "last"};
    private static final String[][] WAYS = {{"", ""}, {"za", "az"}, {"large", "small"}, {"many", "few"}, {"most", "least"}, {"newest", "oldest"}};
    private static final Area NAME = new Area(24, 50, 140, 18);
    private static final Area FOLDERS = new Area(176, 50, 128, 148);
    private static final int LEFT_W = 140;

    private final PlanShelf shelf;
    private final BlueprintsPage.Doing doing;
    @Nullable
    private MenuFrame frame;
    @Nullable
    private EditBox name;
    /** Whose name is in the field. */
    @Nullable
    private UUID named;
    private String was = "";
    private boolean naming;
    private int scroll;

    BlueprintMorePage(PlanShelf shelf, BlueprintsPage.Doing doing) {
        this.shelf = shelf;
        this.doing = doing;
    }

    /** Opens with the name ready to be written. */
    BlueprintMorePage naming() {
        naming = true;
        return this;
    }

    @Override
    public Component title() {
        return Component.translatable("menu.wrights.plans_more");
    }

    @Override
    public Component corner() {
        BlueprintList.Row row = shelf.one();
        return row != null ? Component.literal(row.name()) : shelf.marked().isEmpty() ? null : Component.translatable("menu.wrights.plans_many_short", shelf.marked().size());
    }

    @Override
    public void opened(MenuFrame frame) {
        this.frame = frame;
        named = null;
        name = frame.field(NAME, Component.translatable("screen.wrights.name"), 48);
        fill();
    }

    @Override
    public void tick() {
        shelf.sync();
        naming |= shelf.takeNaming();
        fill();
    }

    /** Puts the name of what is chosen in the field, unless another is being written. */
    private void fill() {
        if (name == null || frame == null) {
            return;
        }
        BlueprintList.Row row = shelf.one();
        UUID id = row == null ? null : row.id();
        if (!java.util.Objects.equals(id, named) || row != null && !row.name().equals(was)) {
            named = id;
            was = row == null ? "" : row.name();
            name.setValue(was);
        }
        name.active = row != null;
        name.setEditable(row != null);
        if (naming && row != null) {
            naming = false;
            frame.write(name);
        }
    }

    @Override
    public void entered() {
        rename();
    }

    private void rename() {
        if (name != null) {
            shelf.rename(name.getValue().trim());
            if (frame != null) {
                frame.setFocused(null);
                frame.say(Component.translatable("menu.wrights.plans_renamed"));
            }
        }
    }

    // ------------------------------------------------------------------ the page

    @Override
    public void parts(MenuParts parts) {
        actions(parts);
        folders(parts);
        sorting(parts);
    }

    private void actions(MenuParts parts) {
        BlueprintList.Row one = shelf.one();
        Component none = shelf.marked().isEmpty() ? Component.translatable("menu.wrights.plans_choose") : null;
        Component notOne = one != null ? null : none != null ? none : Component.translatable("menu.wrights.plans_one");
        Component noPlan = shelf.blueprint() != null ? null : notOne != null ? notOne : Component.translatable("menu.wrights.plans_not_folder");
        heading(parts, 24, "screen.wrights.name");
        left(parts, "rename", 72, "menu.wrights.rename", this::rename).lock(notOne);
        left(parts, "copy", 98, "menu.wrights.duplicate", shelf::duplicate).lock(notOne);
        if (WrightsConfig.allowGlobal()) {
            boolean global = WrightsClientState.libraryGlobal;
            boolean plans = shelf.chosen().stream().anyMatch(row -> !row.folder());
            left(parts, "library", 118, global ? "menu.wrights.plans_to_world" : "menu.wrights.plans_to_global", shelf::toOtherLibrary)
                    .lock(none != null ? none : plans ? null : Component.translatable("menu.wrights.plans_not_folder"));
        }
        if (doing.canTransfer()) {
            left(parts, "export", 138, "menu.wrights.plans_export", () -> doing.files(one)).lock(notOne);
        }
        left(parts, "materials", 158, "menu.wrights.plans_full", () -> doing.materials(shelf.blueprint().id())).lock(noPlan);
        boolean sure = shelf.confirming();
        left(parts, "delete", 184, sure ? "menu.wrights.plans_delete_sure" : "menu.wrights.delete", shelf::delete).lock(none)
                .tip(Component.translatable(shelf.chosen().stream().anyMatch(BlueprintList.Row::folder) ? "menu.wrights.folder_keep" : "menu.wrights.plans_delete_tip"));
    }

    private static MenuParts.Part left(MenuParts parts, String id, int y, String label, Runnable click) {
        return parts.button(id, new Area(24, y, LEFT_W, 18), Component.translatable(label), id.equals("delete") && label.endsWith("sure"), click);
    }

    private static void heading(MenuParts parts, int x, String key) {
        parts.text(new Area(x, 38, 128, 9), Component.translatable(key), 0.9F, HoloStyle.LIGHT_CYAN);
    }

    /** A folder and how deep it lies. */
    private record Place(BlueprintPayloads.FolderLine folder, int depth) {
    }

    private static void below(UUID parent, int depth, List<Place> out) {
        if (depth > 16) {
            return;
        }
        for (BlueprintPayloads.FolderLine folder : WrightsClientState.folders) {
            UUID in = folder.parent() == null ? Util.NIL_UUID : folder.parent();
            if (in.equals(parent)) {
                out.add(new Place(folder, depth));
                below(folder.id(), depth + 1, out);
            }
        }
    }

    private void folders(MenuParts parts) {
        heading(parts, FOLDERS.x(), "menu.wrights.plans_move");
        List<Place> places = new ArrayList<>();
        below(Util.NIL_UUID, 0, places);
        int content = (places.size() + 1) * 19 - 1;
        scroll = Mth.clamp(scroll, 0, Math.max(0, content - FOLDERS.h()));
        List<BlueprintList.Row> chosen = shelf.chosen();
        Component none = chosen.isEmpty() ? Component.translatable("menu.wrights.plans_choose") : null;
        parts.scroll(FOLDERS, content, scroll, 19, value -> scroll = value);
        folder(parts, 0, "folder/none", Component.translatable("menu.wrights.plans_no_folder"), 0, Util.NIL_UUID, chosen, none);
        for (int i = 0; i < places.size(); i++) {
            Place place = places.get(i);
            folder(parts, i + 1, "folder/" + place.folder.id(), Component.literal(place.folder.name()), Math.min(5, place.depth), place.folder.id(), chosen, none);
        }
        parts.clip(null);
        parts.button("new_folder", new Area(FOLDERS.x(), 202, FOLDERS.w(), 18), Component.translatable("menu.wrights.new_folder"), false,
                () -> shelf.newFolder(Component.translatable("menu.wrights.new_folder").getString()));
    }

    private void folder(MenuParts parts, int index, String id, Component label, int depth, UUID folder, List<BlueprintList.Row> chosen, @Nullable Component none) {
        int x = FOLDERS.x() + depth * 8;
        boolean here = !chosen.isEmpty() && chosen.stream().allMatch(row -> row.parent().equals(folder));
        boolean itself = chosen.stream().anyMatch(row -> row.id().equals(folder) || row.folder() && BlueprintList.holds(row.id(), folder));
        parts.button(id, new Area(x, FOLDERS.y() + index * 19 - scroll, FOLDERS.w() - depth * 8, 18), label, here, () -> shelf.moveTo(folder))
                .lock(none != null ? none : itself ? Component.translatable("menu.wrights.plans_itself") : null);
    }

    private void sorting(MenuParts parts) {
        int x = 316;
        heading(parts, x, "menu.wrights.plans_sort");
        int now = shelf.sorted();
        boolean up = WrightsClientConfig.sortAscending(PlanShelf.view.sort());
        for (int i = 0; i < SORTS.length; i++) {
            int key = i;
            boolean on = now == i;
            Component label = Component.translatable("menu.wrights.sort_" + SORTS[i]);
            if (on && i > 0) {
                label = label.copy().append(": ").append(Component.translatable("menu.wrights.sort_" + WAYS[i][up ? 1 : 0]));
            }
            parts.button("sort/" + SORTS[i], new Area(x, 50 + i * 21, 140, 18), label, on, () -> shelf.sort(key))
                    .tip(Component.translatable(i == 0 ? "menu.wrights.plans_manual_tip" : "menu.wrights.plans_turn_tip"));
        }
    }
}
