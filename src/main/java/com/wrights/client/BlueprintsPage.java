package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;

import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;

import com.wrights.WrightsConfig;
import com.wrights.client.PlanShelf.Side;
import com.wrights.client.PlanShelf.View;
import com.wrights.client.QuickEditLayout.Area;
import com.wrights.network.BlueprintPayloads;
import com.wrights.platform.client.Draw;
import com.wrights.platform.client.ToServer;

/** Every saved blueprint as a card with its picture. The chosen one stands at the right. */
final class BlueprintsPage implements MenuPage {
    enum Copying {
        NO, OPEN, SAVING
    }

    /** What the page does to the game. */
    interface Doing {
        void build(BlueprintPayloads.Summary plan);

        void edit(BlueprintPayloads.Summary plan);

        void copyNew();

        /** Import and export; the row is what to export, or null. */
        void files(@Nullable BlueprintList.Row row);

        void materials(UUID plan);

        /** True when a new job waits, because no wright is free. */
        default boolean waits() {
            return false;
        }

        @Nullable
        default Component editLock() {
            return null;
        }

        default boolean canCopy() {
            return true;
        }

        default Copying copying() {
            return Copying.NO;
        }

        default void goOnCopying() {
        }

        default void dropCopy() {
        }

        default boolean canTransfer() {
            return true;
        }

        default void chosen(UUID plan) {
        }
    }

    /** One place in the list: a card, the way up, or a new folder. */
    private record Slot(String id, @Nullable BlueprintList.Row row, Area area) {
    }

    private static final Area SEARCH = new Area(24, 34, 120, 18);
    private static final Area LIST = new Area(24, 58, 312, 164);
    private static final Area SIDE = new Area(342, 34, 114, 184);
    private static final Area MODEL = new Area(346, 38, 106, 74);
    private static final int ACROSS = 3;
    private static final int CARD_W = 102;
    private static final int CARD_H = 76;
    private static final int STEP_X = 105;
    private static final int STEP_Y = 80;
    private static final int DOUBLE_CLICK = 350;
    private static final String UP = "up";
    private static final String NEW_FOLDER = "new_folder";

    private final PlanShelf shelf;
    private final Supplier<Component> lock;
    private final Doing doing;
    @Nullable
    private MenuFrame frame;
    @Nullable
    private EditBox search;
    private static int scroll;

    @Nullable
    private UUID pressed;
    private boolean dragging;
    private double fromX;
    private double fromY;
    private double atX;
    private double atY;
    @Nullable
    private UUID clicked;
    private long clickedAt;
    /** What tells two clicks apart from a double click. A test has its own. */
    java.util.function.LongSupplier clock = Util::getMillis;
    @Nullable
    private UUID shown;

    private float yaw = 30F;
    private long lastPaint;
    private boolean turning;
    private double turnFrom;

    /** @param lock why nothing can be built or copied now, or null */
    BlueprintsPage(PlanShelf shelf, Supplier<Component> lock, Doing doing) {
        this.shelf = shelf;
        this.lock = lock;
        this.doing = doing;
    }

    PlanShelf shelf() {
        return shelf;
    }

    Doing doing() {
        return doing;
    }

    @Override
    public String place() {
        return "blueprints";
    }

    @Override
    public Component title() {
        return Component.translatable("menu.wrights.front_blueprints");
    }

    @Override
    public void opened(MenuFrame frame) {
        boolean first = this.frame == null;
        this.frame = frame;
        if (first) {
            if (!WrightsConfig.allowGlobal() && WrightsClientState.libraryGlobal) {
                shelf.library(false);
            } else {
                ToServer.send(new BlueprintPayloads.LibraryRequest(WrightsClientState.libraryGlobal));
            }
        }
        shelf.sync();
        shown = null;
        PlanNeeds.forget();
        search = frame.field(SEARCH, Component.translatable("menu.wrights.search"), 48);
        search.setValue(PlanShelf.query);
        search.setResponder(text -> {
            if (!text.equals(PlanShelf.query)) {
                PlanShelf.query = text;
                scroll = 0;
            }
        });
    }

    @Override
    public void tick() {
        shelf.sync();
        if (search != null && !search.getValue().equals(PlanShelf.query)) {
            search.setValue(PlanShelf.query);
        }
        if (shelf.takeNaming() && frame != null) {
            frame.open(new BlueprintMorePage(shelf, doing).naming());
            return;
        }
        BlueprintPayloads.Summary plan = shelf.blueprint();
        UUID id = plan == null ? null : plan.id();
        if (id != null && !id.equals(shown)) {
            doing.chosen(id);
        }
        shown = id;
        PlanNeeds.tick(id);
        List<BlueprintPayloads.Summary> visible = new ArrayList<>();
        if (plan != null) {
            visible.add(plan);
        }
        slots().stream().filter(slot -> slot.row != null && slot.row.summary() != null && shows(slot.area)).forEach(slot -> visible.add(slot.row.summary()));
        PlanPictures.tick(visible);
    }

    @Override
    public boolean key(int key, int modifiers) {
        return key == GLFW.GLFW_KEY_BACKSPACE && shelf.up();
    }

    // ------------------------------------------------------------------ what can be done

    @Override
    public Action action() {
        BlueprintPayloads.Summary plan = shelf.blueprint();
        return new Action(Component.translatable("menu.wrights.tool_build"), buildLock(), Component.translatable(doing.waits() ? "menu.wrights.plans_wait_tip" : "menu.wrights.tool_use_tip"),
                () -> doing.build(plan));
    }

    @Nullable
    private Component buildLock() {
        if (shelf.blueprint() == null) {
            return Component.translatable(shelf.marked().size() > 1 ? "menu.wrights.plans_one" : "menu.wrights.plans_choose");
        }
        return lock.get();
    }

    private void choose(UUID id) {
        long now = clock.getAsLong();
        boolean again = id.equals(clicked) && now - clickedAt < DOUBLE_CLICK;
        boolean add = held(true);
        boolean range = held(false);
        clicked = again ? null : id;
        clickedAt = now;
        if (!again || add || range) {
            shelf.select(id, add, range);
            return;
        }
        if (BlueprintList.folder(id) != null) {
            scroll = 0;
            shelf.enter(id);
        } else if (shelf.blueprint() != null && buildLock() == null) {
            doing.build(shelf.blueprint());
        } else if (frame != null && buildLock() != null) {
            frame.say(buildLock());
        }
    }

    private static boolean held(boolean control) {
        return Minecraft.getInstance() != null && (control ? Screen.hasControlDown() : Screen.hasShiftDown());
    }

    // ------------------------------------------------------------------ the page

    @Override
    public void parts(MenuParts parts) {
        library(parts);
        tabs(parts);
        List<Slot> slots = slots();
        cards(parts, slots);
        side(parts);
        buttons(parts);
        if (dragging && pressed != null) {
            dragged(parts);
        }
    }

    private void library(MenuParts parts) {
        if (!WrightsConfig.allowGlobal()) {
            return;
        }
        boolean global = WrightsClientState.libraryGlobal;
        parts.button("library/world", new Area(350, 13, 51, 16), Component.translatable("menu.wrights.scope_world"), !global, () -> library(false))
                .tip(Component.translatable("menu.wrights.plans_world_tip"));
        parts.button("library/global", new Area(405, 13, 51, 16), Component.translatable("menu.wrights.scope_global"), global, () -> library(true))
                .tip(Component.translatable("menu.wrights.plans_global_tip"));
    }

    private void library(boolean global) {
        if (WrightsClientState.libraryGlobal != global) {
            scroll = 0;
            shelf.library(global);
        }
    }

    private void tabs(MenuParts parts) {
        View now = PlanShelf.view;
        tab(parts, 0, "all", "menu.wrights.tab_all", now == View.ALL, View.ALL).tip(Component.translatable("menu.wrights.plans_all_tip"));
        tab(parts, 1, "last", now == View.MOST ? "menu.wrights.tab_most" : "menu.wrights.tab_last", now == View.LAST || now == View.MOST, now == View.LAST ? View.MOST : View.LAST)
                .tip(Component.translatable(now == View.LAST ? "menu.wrights.plans_most_tip" : "menu.wrights.plans_last_tip"));
        tab(parts, 2, "favorites", "menu.wrights.tab_fav", now == View.FAVORITES, View.FAVORITES).tip(Component.translatable("menu.wrights.plans_star_tip"));
        tab(parts, 3, "folders", "menu.wrights.plans_folders", now == View.FOLDERS, View.FOLDERS);
    }

    private MenuParts.Part tab(MenuParts parts, int place, String id, String label, boolean on, View next) {
        return parts.button("tab/" + id, new Area(148 + place * 47, 34, 45, 18), Component.translatable(label), on, () -> {
            scroll = 0;
            shelf.show(next);
        });
    }

    private List<Slot> slots() {
        List<Slot> slots = new ArrayList<>();
        if (!WrightsClientState.libraryKnown) {
            return slots;
        }
        boolean folder = PlanShelf.view == View.FOLDERS && PlanShelf.query.isBlank();
        List<BlueprintList.Row> rows = shelf.rows();
        int extra = folder ? 1 : 0;
        boolean inside = folder && !PlanShelf.here.equals(Util.NIL_UUID);
        int count = rows.size() + extra + (inside ? 1 : 0);
        scroll = Mth.clamp(scroll, 0, Math.max(0, height(count) - LIST.h()));
        int at = 0;
        if (inside) {
            slots.add(new Slot(UP, null, place(at++)));
        }
        for (BlueprintList.Row row : rows) {
            slots.add(new Slot("card/" + row.id(), row, place(at++)));
        }
        if (folder) {
            slots.add(new Slot(NEW_FOLDER, null, place(at)));
        }
        return slots;
    }

    private static int height(int cards) {
        return Math.max(0, Mth.positiveCeilDiv(cards, ACROSS) * STEP_Y - (STEP_Y - CARD_H));
    }

    private static Area place(int index) {
        return new Area(LIST.x() + index % ACROSS * STEP_X, LIST.y() + index / ACROSS * STEP_Y - scroll, CARD_W, CARD_H);
    }

    private static boolean shows(Area card) {
        return card.y() + card.h() > LIST.y() && card.y() < LIST.y() + LIST.h();
    }

    static String nothing(View view, String query) {
        if (!query.isBlank()) {
            return "menu.wrights.no_match";
        }
        return switch (view) {
            case LAST, MOST -> "menu.wrights.no_used";
            case FAVORITES -> "menu.wrights.no_favorites";
            default -> "menu.wrights.empty";
        };
    }

    private void cards(MenuParts parts, List<Slot> slots) {
        boolean empty = slots.stream().noneMatch(slot -> slot.row != null);
        if (empty) {
            Component why = Component.translatable(WrightsClientState.libraryKnown ? nothing(PlanShelf.view, PlanShelf.query) : "menu.wrights.loading");
            int y = slots.isEmpty() ? 128 : 170;
            parts.centered(new Area(LIST.x(), y, LIST.w(), 10), why, 1F, HoloStyle.MUTED);
        }
        parts.scroll(LIST, height(slots.size()), scroll, STEP_Y / 2, value -> scroll = value);
        Slot target = dragging ? target(slots) : null;
        Side side = target == null ? null : side(target);
        for (Slot slot : slots) {
            if (!shows(slot.area)) {
                continue;
            }
            boolean into = slot == target && side == Side.INTO;
            if (slot.row != null) {
                card(parts, slot, into);
            } else if (slot.id.equals(UP)) {
                parts.add(UP, slot.area, (draw, at, hover) -> {
                    draw.button(at.x(), at.y(), at.w(), at.h(), into, hover);
                    draw.centered(Component.literal("<"), at.x() + at.w() / 2F, at.y() + 22, 20, 2F, HoloStyle.CYAN);
                    draw.centered(Component.translatable("menu.wrights.plans_up"), at.x() + at.w() / 2F, at.y() + 58, at.w() - 8, 0.9F, HoloStyle.TEXT);
                }).click(() -> {
                    scroll = 0;
                    shelf.up();
                });
            } else {
                parts.add(NEW_FOLDER, slot.area, (draw, at, hover) -> {
                    draw.button(at.x(), at.y(), at.w(), at.h(), false, hover);
                    draw.centered(Component.literal("+"), at.x() + at.w() / 2F, at.y() + 22, 20, 2F, HoloStyle.CYAN);
                    draw.centered(Component.translatable("menu.wrights.new_folder"), at.x() + at.w() / 2F, at.y() + 58, at.w() - 8, 0.9F, HoloStyle.TEXT);
                }).click(this::newFolder);
            }
        }
        if (target != null && side != null && side != Side.INTO) {
            int x = side == Side.BEFORE ? target.area.x() - 2 : target.area.x() + CARD_W;
            parts.add("line", new Area(Math.max(LIST.x(), x), target.area.y(), 2, CARD_H), (draw, at, hover) -> draw.rect(at.x(), at.y(), at.w(), at.h(), HoloStyle.TEXT));
        }
        parts.clip(null);
    }

    private void newFolder() {
        shelf.newFolder(Component.translatable("menu.wrights.new_folder").getString());
    }

    private void card(MenuParts parts, Slot slot, boolean into) {
        BlueprintList.Row row = slot.row;
        boolean on = shelf.marked(row.id());
        parts.add(slot.id, slot.area, (draw, at, hover) -> {
            draw.button(at.x(), at.y(), at.w(), at.h(), on || into, hover);
            float x = at.x() + at.w() / 2F;
            if (row.folder()) {
                folder(draw, x - 20, at.y() + 18, on || into || hover);
                MenuParts.overItems(draw, () -> draw.centered(Component.literal(Integer.toString(BlueprintList.childCount(row.id()))), x, at.y() + 31, 30, 1F, HoloStyle.TEXT));
            } else {
                model(draw, row.id(), x, at.y() + 50, 34, 38, 30F, hover || on);
            }
            draw.centered(draw.cut(row.name(), at.w() - 8, 0.9F), x, at.y() + at.h() - 11, at.w() - 8, 0.9F, HoloStyle.TEXT);
        }).drag((x, y, start) -> drag(row.id(), x, y, start)).click(() -> {
        }).tip(about(row));
        if (!row.folder()) {
            parts.add("star/" + row.id(), new Area(slot.area.x() + CARD_W - 13, slot.area.y() + 3, 10, 10), (draw, at, hover) ->
                    star(draw, at.x() + 1, at.y() + 1, row.favorite() ? 0xFFFFC83D : hover ? HoloStyle.LIGHT_CYAN : HoloStyle.EDGE))
                    .click(() -> shelf.favorite(row.id())).tip(Component.translatable(row.favorite() ? "menu.wrights.plans_unstar" : "menu.wrights.plans_star")).onTop();
        }
    }

    private static Component about(BlueprintList.Row row) {
        if (row.folder()) {
            return Component.literal(row.name()).append("\n").append(Component.translatable("menu.wrights.folder_count", BlueprintList.childCount(row.id())));
        }
        BlueprintPayloads.Summary plan = row.summary();
        MutableComponent text = Component.literal(row.name()).append("\n").append(Component.translatable("menu.wrights.size", plan.sizeX(), plan.sizeY(), plan.sizeZ()));
        BlueprintPayloads.FolderLine folder = BlueprintList.folder(plan.folder());
        if (folder != null) {
            text.append("\n").append(Component.translatable("menu.wrights.plans_in", folder.name()));
        }
        if (plan.uses() > 0) {
            text.append("\n").append(Component.translatable("menu.wrights.plans_used", plan.uses()));
        }
        return text;
    }

    private static void star(HoloDraw draw, float x, float y, int color) {
        // Row by row: a tip, wide arms, two feet.
        draw.rect(x + 4, y, 1, 1, color);
        draw.rect(x + 3, y + 1, 3, 2, color);
        draw.rect(x, y + 3, 9, 1, color);
        draw.rect(x + 1, y + 4, 7, 1, color);
        draw.rect(x + 2, y + 5, 5, 1, color);
        draw.rect(x + 2, y + 6, 2, 1, color);
        draw.rect(x + 5, y + 6, 2, 1, color);
        draw.rect(x + 1, y + 7, 2, 1, color);
        draw.rect(x + 6, y + 7, 2, 1, color);
    }

    private static void folder(HoloDraw draw, float x, float y, boolean lit) {
        int edge = lit ? HoloStyle.LIGHT_CYAN : HoloStyle.CYAN;
        draw.framed(x, y, 18, 10, 2, HoloStyle.ON_FILL, HoloStyle.ON_FILL, edge);
        draw.framed(x, y + 5, 40, 28, 2, HoloStyle.ON_FILL, HoloStyle.PANEL_BOTTOM, edge);
    }

    private static void model(HoloDraw draw, UUID id, float x, float floor, float radius, float room, float yaw, boolean lit) {
        QuickEditModel model = PlanPictures.model(id);
        if (model != null) {
            Draw.flush(draw.graphics);
            model.draw(draw.graphics, x, floor, radius, room, yaw);
        } else if (PlanPictures.waiting(id)) {
            draw.centered(Component.literal("..."), x, floor - room / 2, 30, 1F, HoloStyle.MUTED);
        } else {
            draw.icon("house_c", x - room * 0.6F, floor - room, room * 1.2F, room, lit ? 1.3F : 1F);
        }
    }

    // ------------------------------------------------------------------ the chosen one

    private void side(MenuParts parts) {
        parts.panel(SIDE, HoloStyle.INNER_EDGE);
        BlueprintList.Row row = shelf.one();
        int x = SIDE.x() + 6;
        int w = SIDE.w() - 12;
        if (row == null) {
            int many = shelf.marked().size();
            parts.wrapped(new Area(x, 100, w, 40), many > 1 ? Component.translatable("menu.wrights.plans_many", many) : Component.translatable("menu.wrights.plans_choose"), 1F, HoloStyle.MUTED);
        } else if (row.folder()) {
            parts.add("folder", MODEL, (draw, at, hover) -> folder(draw, at.x() + 33, at.y() + 20, true));
            parts.name(new Area(x, 116, w, 10), row.name(), 1.1F, HoloStyle.TEXT);
            parts.text(new Area(x, 129, w, 9), Component.translatable("menu.wrights.folder_count", BlueprintList.childCount(row.id())), 0.9F, HoloStyle.LIGHT_CYAN);
            parts.wrapped(new Area(x, 146, w, 40), Component.translatable("menu.wrights.folder_keep"), 0.8F, HoloStyle.MUTED);
        } else {
            plan(parts, row.summary(), x, w);
        }
        boolean folder = row != null && row.folder();
        Component edit = Component.translatable(folder ? "menu.wrights.plans_open" : "menu.wrights.edit");
        parts.button("edit", new Area(346, 197, 51, 17), edit, false, () -> {
            if (folder) {
                scroll = 0;
                shelf.enter(row.id());
            } else {
                doing.edit(row.summary());
            }
        }).lock(row == null ? Component.translatable(shelf.marked().size() > 1 ? "menu.wrights.plans_one" : "menu.wrights.plans_choose") : folder ? null : doing.editLock());
        parts.button("more", new Area(401, 197, 51, 17), Component.translatable("menu.wrights.plans_more"), false, () -> {
            if (frame != null) {
                frame.open(new BlueprintMorePage(shelf, doing));
            }
        }).tip(Component.translatable("menu.wrights.plans_more_tip"));
    }

    private void plan(MenuParts parts, BlueprintPayloads.Summary plan, int x, int w) {
        parts.add("model", MODEL, (draw, at, hover) -> {
            long now = Util.getMillis();
            if (!turning) {
                yaw += Math.min(100, now - lastPaint) / 1000F * QuickEditModel.DEGREES_PER_SECOND;
            }
            lastPaint = now;
            draw.platform(at.x() + at.w() / 2F, at.y() + at.h() - 20, 40, false, false);
            model(draw, plan.id(), at.x() + at.w() / 2F, at.y() + at.h() - 18, 44, 52, yaw, true);
        }).drag((mouseX, mouseY, start) -> {
            if (!start) {
                yaw += (float) (mouseX - turnFrom) * 1.5F;
            }
            turning = true;
            turnFrom = mouseX;
        }).tip(Component.translatable("menu.wrights.spin"));
        MutableComponent tip = Component.translatable("menu.wrights.blocks", WrightsUi.count((long) plan.sizeX() * plan.sizeY() * plan.sizeZ()), WrightsUi.count(plan.blocks()));
        if (!plan.source().isEmpty()) {
            tip.append("\n").append(Component.translatable("menu.wrights.source", plan.source()));
        }
        parts.name(new Area(x, 116, w, 10), plan.name(), 1.1F, HoloStyle.TEXT).tip(Component.literal(plan.name()));
        parts.text(new Area(x, 129, w, 9), Component.translatable("menu.wrights.plans_blocks", WrightsUi.count(plan.blocks())), 0.9F, HoloStyle.LIGHT_CYAN).tip(tip);
        needs(parts, plan, x, w);
        if (doing.waits()) {
            parts.text(new Area(x, 187, w, 8), Component.translatable("menu.wrights.plans_wait"), 0.8F, 0xFFFFA62B).tip(Component.translatable("menu.wrights.plans_wait_tip"));
        }
    }

    private void needs(MenuParts parts, BlueprintPayloads.Summary plan, int x, int w) {
        List<PlanNeeds.Line> lines = Objects.requireNonNullElse(PlanNeeds.most(3), List.of());
        for (int i = 0; i < lines.size(); i++) {
            PlanNeeds.Line line = lines.get(i);
            parts.add("need/" + i, new Area(x, 141 + i * 15, w, 14), (draw, at, hover) -> {
                draw.item(Item.byId(line.itemId()).getDefaultInstance(), at.x() + 7, at.y() + 7, 13);
                draw.text(Component.literal(WrightsUi.count(line.have()) + " / " + WrightsUi.count(line.need())), at.x() + 18, at.y() + 3, at.w() - 18, 0.9F,
                        line.missing() == 0 ? MenuParts.GOOD : MenuParts.BAD);
            }).click(() -> doing.materials(plan.id())).tip(needTip(line));
        }
    }

    private static Component needTip(PlanNeeds.Line line) {
        Component name = Item.byId(line.itemId()).getDefaultInstance().getHoverName();
        return (line.missing() == 0 ? Component.translatable("menu.wrights.plans_enough", name) : Component.translatable("menu.wrights.plans_missing", WrightsUi.count(line.missing()), name))
                .append("\n").append(Component.translatable("menu.wrights.plans_full_tip"));
    }

    private void buttons(MenuParts parts) {
        Area left = new Area(112, 228, 96, 22);
        Area right = new Area(212, 228, 96, 22);
        switch (doing.copying()) {
            case OPEN -> {
                parts.button("go_on", left, Component.translatable("menu.wrights.plans_go_on"), false, doing::goOnCopying).lock(lock.get()).tip(Component.translatable("menu.wrights.plans_go_on_tip"));
                parts.button("drop", right, Component.translatable("menu.wrights.plans_drop"), false, doing::dropCopy).lock(lock.get());
                return;
            }
            case SAVING -> {
                parts.button("drop", right, Component.translatable("menu.wrights.plans_drop"), false, doing::dropCopy).lock(lock.get());
                return;
            }
            default -> {
            }
        }
        if (doing.canCopy()) {
            parts.button("copy_new", left, Component.translatable("menu.wrights.plans_copy_new"), false, doing::copyNew).lock(lock.get()).tip(Component.translatable("menu.wrights.plans_copy_new_tip"));
        }
        if (doing.canTransfer()) {
            parts.button("import", right, Component.translatable("menu.wrights.plans_import"), false, () -> doing.files(null)).tip(Component.translatable("menu.wrights.plans_import_tip"));
        }
    }

    // ------------------------------------------------------------------ dragging

    private void drag(UUID id, double x, double y, boolean start) {
        atX = x;
        atY = y;
        if (start) {
            pressed = id;
            dragging = false;
            fromX = x;
            fromY = y;
        } else if (!dragging && Math.max(Math.abs(x - fromX), Math.abs(y - fromY)) > 4) {
            dragging = true;
            if (!shelf.marked(id)) {
                shelf.select(id, false, false);
            }
        }
    }

    @Override
    public void released(double x, double y) {
        turning = false;
        UUID id = pressed;
        boolean moved = dragging;
        pressed = null;
        dragging = false;
        if (id == null) {
            return;
        }
        if (!moved) {
            choose(id);
            return;
        }
        atX = x;
        atY = y;
        Slot target = target(slots());
        Side side = target == null ? null : side(target, id);
        if (side != null) {
            shelf.drop(id, target.row == null ? shelf.above() : target.row.id(), side);
        }
    }

    @Nullable
    private Slot target(List<Slot> slots) {
        if (!LIST.has(atX, atY)) {
            return null;
        }
        return slots.stream().filter(slot -> !slot.id.equals(NEW_FOLDER) && slot.area.has(atX, atY)).findFirst().orElse(null);
    }

    @Nullable
    private Side side(Slot target) {
        return pressed == null ? null : side(target, pressed);
    }

    /** What letting go here does, or null for nothing. */
    @Nullable
    private Side side(Slot target, UUID moving) {
        if (target.row == null) {
            return Side.INTO;
        }
        if (target.row.id().equals(moving)) {
            return null;
        }
        double along = (atX - target.area.x()) / CARD_W;
        if (target.row.folder() && (!shelf.canArrange() || along > 0.25 && along < 0.75)) {
            return Side.INTO;
        }
        return shelf.canArrange() ? along < 0.5 ? Side.BEFORE : Side.AFTER : null;
    }

    private void dragged(MenuParts parts) {
        List<UUID> moving = shelf.dragged(pressed);
        BlueprintList.Row row = BlueprintList.row(pressed);
        if (row == null) {
            return;
        }
        Component text = moving.size() > 1 ? Component.translatable("menu.wrights.drag_many", moving.size()) : Component.literal(row.name());
        Area at = new Area((int) Mth.clamp(atX + 6, 14, 366), (int) Mth.clamp(atY - 6, 10, 246), 98, 14);
        parts.add("dragged", at, (draw, area, hover) -> {
            Draw.flush(draw.graphics);
            Draw.push(draw.graphics);
            Draw.move(draw.graphics, 0F, 0F, 400F);
            draw.framed(area.x(), area.y(), area.w(), area.h(), 2, HoloStyle.PANEL_SOLID, HoloStyle.PANEL_SOLID, HoloStyle.CYAN);
            draw.text(text, area.x() + 4, area.y() + 3, area.w() - 8, 0.9F, HoloStyle.TEXT);
            Draw.flush(draw.graphics);
            Draw.pop(draw.graphics);
        });
    }
}
