package com.wrights.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

import com.wrights.WrightsClientConfig;
import com.wrights.blueprint.ShapeMaterials;
import com.wrights.client.QuickEditLayout.Area;
import com.wrights.platform.client.Draw;
import com.wrights.sound.ModSounds;
import com.wrights.util.BlockFilters;

/**
 * The shared look of the Shift+right-click quick settings, matching the Shift menu: what you are editing stands as a
 * hologram over the controller, and its settings are rows in a panel beside it. A subclass only lists its rows;
 * they are listed again after every change, so rows that depend on a setting come and go by themselves.
 */
abstract class QuickEditScreen extends WrightsScaledScreen {
    private static final int ROW = 16;
    private static final int TILE = 40;
    private static final int TILE_GAP = 4;
    private static final int ICON = 16;
    private static final int MAX_ICONS = 6;
    private static final int BAR_PARTS = 16;
    private static final float PLATE = 58F;
    private static final int ROW_GAP_ITEMS = 3;

    /** What is being edited. {@code size} may be null; without a {@code model} the {@code icon} hologram shows. */
    record Subject(Component path, Component name, String icon, Component size, QuickEditModel model) {
    }

    /** A form or mode to pick. {@code lockedKey} says why it cannot be picked, or is null. */
    record Tile(String labelKey, String icon, boolean on, String lockedKey, Runnable pick) {
    }

    record Option(String labelKey, boolean on, Runnable pick) {
    }

    /** An ordinary button. {@code tipKey} may be null. */
    record Action(String labelKey, boolean active, String tipKey, Runnable run) {
    }

    /** An item to switch on or off. */
    record ItemChoice(ItemStack stack, boolean on, Runnable pick) {
    }

    private enum Look {
        TILE, CHOICE, PLAIN, DONE, LINK, ITEM, CHIP
    }

    private interface Painter {
        void paint(HoloDraw draw, Area at, int mouseX, int mouseY);
    }

    private static final class Row {
        final int height;
        Component label;
        String tipKey;
        Painter painter;
        /** Buttons with their place counted from the left of the row and the top of the row. */
        final List<QuickButton> buttons = new ArrayList<>();
        Consumer<Area> place = area -> {
        };

        Row(int height) {
            this.height = height;
        }
    }

    private final String tipKey;
    private final List<Row> rows = new ArrayList<>();
    private QuickEditLayout layout;
    private int scroll;
    private GuiEventListener lastFocused;
    private HoloDraw draw;
    private Component tip;

    QuickEditScreen(String titleKey, String tipKey) {
        super(Component.translatable(titleKey));
        this.tipKey = tipKey;
    }

    /** Adds the rows with {@link #tiles}, {@link #stepper} and the others, top to bottom. */
    abstract void addRows();

    abstract Subject subject();

    /** A button beside Done, or null. */
    Action second() {
        return null;
    }

    @Override
    protected void init() {
        rows.clear();
        addRows();
        layout = QuickEditLayout.of(this.width, this.height, rows.stream().mapToInt(row -> row.height).toArray());
        scroll = Math.min(scroll, layout.maxScroll());
        Area view = layout.view();
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            row.place.accept(new Area(view.x(), view.y() + layout.rowTops()[i], view.w(), row.height));
            for (QuickButton button : row.buttons) {
                button.row = i;
                addWidget(button);
            }
        }
        List<Action> footer = new ArrayList<>();
        if (second() != null) {
            footer.add(second());
        }
        footer.add(new Action("screen.wrights.done", true, null, () -> this.minecraft.setScreen(null)));
        List<Area> places = QuickEditLayout.split(layout.footer(), footer.size(), 8);
        for (int i = 0; i < footer.size(); i++) {
            QuickButton button = button(footer.get(i), i == footer.size() - 1 ? Look.DONE : Look.PLAIN);
            button.at(places.get(i));
            addWidget(button);
        }
        scrollButtons();
    }

    /** Something outside the screen changed what its rows show. */
    void changed() {
        refresh();
    }

    /** A setting changed: list the rows again and keep the place in them. */
    private void refresh() {
        if (this.minecraft == null || this.minecraft.screen != this) {
            return;
        }
        int focused = children().indexOf(getFocused());
        rebuildWidgets();
        if (focused >= 0 && focused < children().size()) {
            setFocused(children().get(focused));
        }
        lastFocused = getFocused();
    }

    /** The tools in the same group of the Shift menu as the one in use. A tool that is alone there has no such row. */
    void group() {
        List<Tile> tiles = new ArrayList<>();
        for (HoldMenu.Entry entry : HoldMenuTree.siblings(HoldMenuTree.build())) {
            tiles.add(new Tile(entry.labelKey(), entry.icon(), entry.on(), entry.lockedKey(), () -> {
                ControllerAim.Settings before = ControllerAim.settings(HoldMenuTree.inUse());
                entry.select().run();
                String now = HoldMenuTree.inUse();
                if (ControllerAim.settings(now) != before) {
                    // That one has other settings, or none.
                    this.minecraft.setScreen(WrightsInput.hasSettings(now) ? WrightsInput.quickScreen(now) : null);
                }
            }));
        }
        if (!tiles.isEmpty()) {
            tiles(tiles);
        }
    }

    void tiles(List<Tile> tiles) {
        int columns = tiles.size() <= 4 ? tiles.size() : tiles.size() == 6 ? 3 : 5;
        int lines = (tiles.size() + columns - 1) / columns;
        Row row = new Row(lines * (TILE + TILE_GAP));
        for (Tile tile : tiles) {
            QuickButton button = new QuickButton(Component.translatable(tile.labelKey()), Look.TILE, tile.pick());
            button.icon = tile.icon();
            button.on = tile.on() && tile.lockedKey() == null;
            button.active = tile.lockedKey() == null;
            button.tipKey = tile.lockedKey();
            row.buttons.add(button);
        }
        row.place = area -> {
            for (int i = 0; i < row.buttons.size(); i++) {
                Area line = new Area(area.x(), area.y() + i / columns * (TILE + TILE_GAP), area.w(), TILE);
                row.buttons.get(i).at(QuickEditLayout.split(line, columns, TILE_GAP).get(i % columns));
            }
        };
        rows.add(row);
    }

    /** Minus, a bar that shows how much of the range is used, the value, and plus. */
    void stepper(String labelKey, int min, int max, IntSupplier value, IntConsumer set) {
        stepper(labelKey, min, max, value, set, 22, now -> Component.literal(Integer.toString(now)));
    }

    /**
     * @param room  how wide what it says can be
     * @param shown what it says for a number
     */
    void stepper(String labelKey, int min, int max, IntSupplier value, IntConsumer set, int room, java.util.function.IntFunction<Component> shown) {
        Row row = labelled(labelKey);
        QuickButton minus = new QuickButton(Component.literal("-"), Look.PLAIN,
                () -> set.accept(value.getAsInt() - WrightsUi.nudgeStep()));
        QuickButton plus = new QuickButton(Component.literal("+"), Look.PLAIN,
                () -> set.accept(value.getAsInt() + WrightsUi.nudgeStep()));
        minus.spoken = Component.translatable("screen.wrights.quick_edit_less", Component.translatable(labelKey));
        plus.spoken = Component.translatable("screen.wrights.quick_edit_more", Component.translatable(labelKey));
        row.buttons.add(minus);
        row.buttons.add(plus);
        row.place = area -> {
            Area control = control(area);
            minus.at(new Area(control.x(), control.y(), ROW, ROW));
            plus.at(new Area(control.x() + control.w() - ROW, control.y(), ROW, ROW));
        };
        row.painter = (draw, at, mouseX, mouseY) -> {
            Area control = control(at);
            int now = value.getAsInt();
            int lit = QuickEditLayout.barSegments(now, min, max, BAR_PARTS);
            float barX = control.x() + ROW + 5;
            int bars = QuickEditLayout.bars(min, max, BAR_PARTS);
            float part = (control.w() - ROW * 2 - 14 - room) / (float) BAR_PARTS;
            for (int i = 0; i < bars; i++) {
                draw.rect(barX + i * part, control.y() + 4, part - 1, 8, i < lit ? HoloStyle.CYAN : HoloStyle.BAR_OFF);
            }
            Component text = shown.apply(now);
            float right = control.x() + control.w() - ROW - 5;
            draw.text(text, right - Math.min(room, draw.font.width(text)), control.y() + 4, room, 1F, HoloStyle.TEXT);
        };
        rows.add(row);
    }

    /** Two or three choices side by side. Without a label they use the whole row. */
    void choice(String labelKey, String tipKey, Option... options) {
        Row row = labelled(labelKey);
        row.tipKey = tipKey;
        for (Option option : options) {
            QuickButton button = new QuickButton(Component.translatable(option.labelKey()), Look.CHOICE, option.pick());
            button.on = option.on();
            row.buttons.add(button);
        }
        row.place = area -> {
            List<Area> places = QuickEditLayout.split(labelKey == null ? area : control(area), options.length, TILE_GAP);
            for (int i = 0; i < options.length; i++) {
                row.buttons.get(i).at(places.get(i));
            }
        };
        rows.add(row);
    }

    void onOff(String labelKey, boolean on, Consumer<Boolean> set) {
        choice(labelKey, null,
                new Option("menu.wrights.off", !on, () -> {
                    if (on) {
                        set.accept(false);
                    }
                }),
                new Option("menu.wrights.on", on, () -> {
                    if (!on) {
                        set.accept(true);
                    }
                }));
    }

    /** The chosen blocks and the button that changes them. */
    void materials(String labelKey) {
        Row row = labelled(labelKey);
        QuickButton change = new QuickButton(Component.translatable("screen.wrights.shape_tweak_change"), Look.PLAIN, QuickEditScreen::pickMaterials);
        row.buttons.add(change);
        row.place = area -> change.at(new Area(area.x() + area.w() - 56, area.y(), 56, ROW));
        row.painter = (draw, at, mouseX, mouseY) -> {
            List<ShapeMaterials.Entry> entries = WrightsClientConfig.shapeMaterials();
            Area control = control(at);
            int right = control.x() + control.w() - 60;
            if (entries.isEmpty()) {
                draw.text(Component.translatable("screen.wrights.shape_tweak_materials_empty"), control.x(), control.y() + 4,
                        right - control.x(), 1F, HoloStyle.MUTED);
                return;
            }
            // Leave room for the count of those that do not fit.
            int fit = Math.min(MAX_ICONS, (right - control.x()) / (ICON + 1));
            int shown = entries.size() <= fit ? entries.size() : Math.max(1, Math.min(fit, (right - control.x() - 14) / (ICON + 1)));
            Draw.flush(draw.graphics);
            for (int i = 0; i < shown; i++) {
                ItemStack stack = entries.get(i).item().getDefaultInstance();
                int x = control.x() + i * (ICON + 1);
                draw.graphics.renderItem(stack, x, control.y());
                if (layout.view().has(mouseX, mouseY) && new Area(x, control.y(), ICON, ICON).has(mouseX, mouseY)) {
                    tip = stack.getHoverName();
                }
            }
            if (entries.size() > shown) {
                draw.text(Component.literal("+" + (entries.size() - shown)), control.x() + shown * (ICON + 1) + 1, control.y() + 4,
                        right - control.x() - shown * (ICON + 1), 1F, HoloStyle.MUTED);
            }
        };
        rows.add(row);
    }

    /** Items in a grid, each a button that is lit while it is on. */
    void items(List<ItemChoice> items) {
        int columns = 12;
        int cell = ICON + 4;
        Row row = new Row(Math.max(1, (items.size() + columns - 1) / columns) * (cell + ROW_GAP_ITEMS));
        for (ItemChoice item : items) {
            QuickButton button = new QuickButton(item.stack().getHoverName(), Look.ITEM, item.pick());
            button.stack = item.stack();
            button.on = item.on();
            row.buttons.add(button);
        }
        row.place = area -> {
            for (int i = 0; i < row.buttons.size(); i++) {
                row.buttons.get(i).at(new Area(area.x() + i % columns * (cell + ROW_GAP_ITEMS),
                        area.y() + i / columns * (cell + ROW_GAP_ITEMS), cell, cell));
            }
        };
        rows.add(row);
    }

    /** The ores to look for, in as many lines as they take. */
    void chips(List<OreChips.Chip> chips) {
        int[] widths = chips.stream().mapToInt(chip -> chip.width(this.font.width(chip.name()))).toArray();
        List<List<Integer>> lines = OreChips.lines(widths, QuickEditLayout.rowWidth(this.width), OreChips.GAP);
        Row row = new Row(lines.size() * (OreChips.H + OreChips.GAP));
        for (OreChips.Chip chip : chips) {
            QuickButton button = new QuickButton(chip.name(), Look.CHIP, chip::pick);
            button.chip = chip;
            button.active = chip.lock() == null;
            button.spoken = chip.lock();
            row.buttons.add(button);
        }
        row.place = area -> {
            for (int line = 0; line < lines.size(); line++) {
                int x = area.x();
                for (int i : lines.get(line)) {
                    int wide = Math.min(widths[i], area.w());
                    row.buttons.get(i).at(new Area(x, area.y() + line * (OreChips.H + OreChips.GAP), wide, OreChips.H));
                    x += wide + OreChips.GAP;
                }
            }
        };
        rows.add(row);
    }

    /**
     * One rule of a list that is read from the top: a button that turns it between taking and not taking, its
     * picture and name, arrows that move it, and a button that removes it. {@code tipKey} may be null.
     */
    record RuleLine(ItemStack icon, Component name, boolean take, boolean dimmed, boolean first, boolean last, String tipKey, Runnable flip, Runnable up,
            Runnable down, Runnable drop) {
    }

    void rule(RuleLine line) {
        Row row = new Row(ROW);
        row.tipKey = line.tipKey();
        QuickButton flip = new QuickButton(Component.literal(line.take() ? "+" : "-"), Look.PLAIN, line.flip());
        QuickButton up = new QuickButton(Component.literal("\u25B2"), Look.PLAIN, line.up());
        QuickButton down = new QuickButton(Component.literal("\u25BC"), Look.PLAIN, line.down());
        QuickButton drop = new QuickButton(Component.literal("x"), Look.PLAIN, line.drop());
        flip.spoken = Component.translatable(line.take() ? "menu.wrights.rule_flip_not_tip" : "menu.wrights.rule_flip_take_tip");
        flip.tipKey = line.take() ? "menu.wrights.rule_flip_not_tip" : "menu.wrights.rule_flip_take_tip";
        up.spoken = Component.translatable("menu.wrights.rule_up_tip");
        up.tipKey = "menu.wrights.rule_up_tip";
        up.active = !line.first();
        down.spoken = Component.translatable("menu.wrights.rule_down_tip");
        down.tipKey = "menu.wrights.rule_down_tip";
        down.active = !line.last();
        drop.spoken = Component.translatable("menu.wrights.rule_drop_tip", line.name());
        row.buttons.addAll(List.of(flip, up, down, drop));
        row.place = area -> {
            flip.at(new Area(area.x() + 4, area.y(), ROW, ROW));
            up.at(new Area(area.x() + area.w() - ROW * 3 - 8, area.y(), ROW, ROW));
            down.at(new Area(area.x() + area.w() - ROW * 2 - 6, area.y(), ROW, ROW));
            drop.at(new Area(area.x() + area.w() - ROW, area.y(), ROW, ROW));
        };
        row.painter = (draw, at, mouseX, mouseY) -> {
            // Green for what is taken, red for what is not.
            draw.rect(at.x(), at.y() + 1, 2, ROW - 2, line.dimmed() ? HoloStyle.MUTED : line.take() ? MenuParts.GOOD : MenuParts.BAD);
            Draw.flush(draw.graphics);
            draw.graphics.renderItem(line.icon(), at.x() + ROW + 8, at.y());
            int room = at.w() - ROW * 5 - 24;
            draw.text(draw.cut(line.name().getString(), room, 1F), at.x() + ROW * 2 + 12, at.y() + 4, room, 1F, line.dimmed() ? HoloStyle.MUTED : HoloStyle.TEXT);
        };
        rows.add(row);
    }

    /** A line of text. With {@code click} it can be clicked. */
    void info(Component text, String tipKey, Runnable click) {
        Row row = new Row(12);
        row.tipKey = tipKey;
        if (click == null) {
            row.painter = (draw, at, mouseX, mouseY) -> draw.text(text, at.x(), at.y() + 2, at.w(), 1F, HoloStyle.LIGHT_CYAN);
        } else {
            QuickButton link = new QuickButton(text, Look.LINK, click);
            row.buttons.add(link);
            row.place = area -> link.at(new Area(area.x(), area.y(), Math.min(area.w(), this.font.width(text)), 12));
        }
        rows.add(row);
    }

    /** Switches side by side, each lit while it is on. They share the lines of the row as evenly as they can. */
    void switches(int columns, List<Option> options) {
        int lines = (options.size() + columns - 1) / columns;
        Row row = new Row(lines * (ROW + TILE_GAP) - TILE_GAP);
        for (Option option : options) {
            QuickButton button = new QuickButton(Component.translatable(option.labelKey()), Look.CHOICE, option.pick());
            button.on = option.on();
            row.buttons.add(button);
        }
        row.place = area -> {
            for (int i = 0; i < options.size(); i++) {
                Area line = new Area(area.x(), area.y() + i / columns * (ROW + TILE_GAP), area.w(), ROW);
                row.buttons.get(i).at(QuickEditLayout.split(line, columns, TILE_GAP).get(i % columns));
            }
        };
        rows.add(row);
    }

    void buttons(Action... actions) {
        Row row = new Row(ROW);
        for (Action action : actions) {
            row.buttons.add(button(action, Look.PLAIN));
        }
        row.place = area -> {
            List<Area> places = QuickEditLayout.split(area, actions.length, TILE_GAP);
            for (int i = 0; i < actions.length; i++) {
                row.buttons.get(i).at(places.get(i));
            }
        };
        rows.add(row);
    }

    private QuickButton button(Action action, Look look) {
        QuickButton button = new QuickButton(Component.translatable(action.labelKey()), look, action.run());
        button.active = action.active();
        button.tipKey = action.tipKey();
        return button;
    }

    private static Row labelled(String labelKey) {
        Row row = new Row(ROW);
        row.label = labelKey == null ? null : Component.translatable(labelKey);
        return row;
    }

    /** The part of a row right of its label. */
    private static Area control(Area row) {
        int label = row.w() * 37 / 100;
        return new Area(row.x() + label, row.y(), row.w() - label, row.h());
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // A shrunk screen has already darkened everything behind it.
        if (!WrightsGuiScale.active()) {
            graphics.fillGradient(0, 0, this.width, this.height, HoloStyle.DIM_TOP, HoloStyle.DIM_BOTTOM);
        }
    }

    @Override
    protected void renderScaled(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        tip = null;
        renderBackground(graphics, mouseX, mouseY, partialTick);
        draw = new HoloDraw(graphics);
        followFocus();
        Subject subject = subject();
        if (layout.left() != null) {
            hologram(layout.left(), subject);
        }
        panel(mouseX, mouseY);
        rows(mouseX, mouseY, partialTick);
        for (GuiEventListener child : children()) {
            if (child instanceof QuickButton button && button.row < 0) {
                button.render(graphics, mouseX, mouseY, partialTick);
            }
        }
        Draw.flush(graphics);
        if (tip != null) {
            graphics.renderTooltip(this.font, this.font.split(tip, 220), mouseX, mouseY);
        }
    }

    private void hologram(Area at, Subject subject) {
        float x = at.x() + at.w() / 2F;
        float bottom = at.y() + at.h();
        float floor = bottom - 108;
        draw.centered(subject.path(), x, at.y() + 6, at.w() - 8, 1F, HoloStyle.LIGHT_CYAN);
        draw.centered(subject.name(), x, at.y() + 18, at.w() - 8, 2F, HoloStyle.TEXT);
        draw.beam(x, 18, bottom - 66, 40, floor + 10);
        draw.platform(x, floor, PLATE, true, false);
        draw.controller(new HoldMenuLayout.Box(x - 45, bottom - 70, 90, 70));
        if (subject.size() != null) {
            draw.centered(subject.size(), x, floor + PLATE * HoldMenuLayout.SQUASH + 4, at.w() - 8, 1F, HoloStyle.TEXT);
        }
        if (subject.model() != null) {
            subject.model().draw(draw.graphics, x, floor, PLATE * 0.9F, floor - at.y() - 40);
        } else {
            draw.hologram(subject.icon(), x, floor + 6, 1.7F, true, false, 0);
        }
    }

    private void panel(int mouseX, int mouseY) {
        Area at = layout.panel();
        draw.glow(at.x(), at.y(), at.w(), at.h(), 6, HoloStyle.CYAN);
        draw.framed(at.x(), at.y(), at.w(), at.h(), 6, HoloStyle.PANEL_BOTTOM, HoloStyle.PANEL_BOTTOM, HoloStyle.EDGE);
        draw.framed(at.x() + 2, at.y() + 2, at.w() - 4, at.h() - 4, 5, HoloStyle.PANEL_SOLID, HoloStyle.PANEL_SOLID, HoloStyle.CYAN);
        Draw.flush(draw.graphics);
        float x = layout.view().x();
        float right = x + layout.view().w();
        Component close = Component.translatable("screen.wrights.quick_edit_close");
        int closeW = this.font.width(close);
        draw.text(close, right - closeW, at.y() + 9, closeW, 1F, HoloStyle.MUTED);
        Component title = Component.translatable("screen.wrights.quick_edit");
        float titleW = draw.text(title, x, at.y() + 10, right - x - closeW - 20, 1F, HoloStyle.TEXT);
        if (tipKey != null) {
            draw.text(Component.literal("?"), x + titleW + 5, at.y() + 10, 6, 1F, HoloStyle.CYAN);
            if (new Area((int) x, at.y() + 7, (int) titleW + 12, 14).has(mouseX, mouseY)) {
                tip = Component.translatable(tipKey);
            }
        }
        draw.rect(x, at.y() + 22, right - x, 1, HoloDraw.alpha(HoloStyle.CYAN, 0.5F));
        draw.rect(x + titleW + 14, at.y() + 21, 3, 3, HoloStyle.CYAN);
        Draw.flush(draw.graphics);
    }

    private void rows(int mouseX, int mouseY, float partialTick) {
        Area view = layout.view();
        GuiGraphics graphics = draw.graphics;
        // The scissor counts real GUI pixels, also when the screen is drawn smaller. Selected parts glow 3 px outside.
        float factor = WrightsGuiScale.factor();
        graphics.enableScissor(
                Math.round((view.x() - 4 - this.width / 2F) * factor + this.width / 2F),
                Math.round((view.y() - 3 - this.height / 2F) * factor + this.height / 2F),
                Math.round((view.x() + view.w() + 4 - this.width / 2F) * factor + this.width / 2F),
                Math.round((view.y() + view.h() + 3 - this.height / 2F) * factor + this.height / 2F));
        try {
            for (int i = 0; i < rows.size(); i++) {
                Row row = rows.get(i);
                Area at = new Area(view.x(), view.y() + layout.rowTops()[i] - scroll, view.w(), row.height);
                if (at.y() + at.h() < view.y() || at.y() > view.y() + view.h()) {
                    continue;
                }
                if (row.label != null) {
                    draw.text(row.label, at.x(), at.y() + 4, at.w() * 0.37F - 4, 1F, HoloStyle.LIGHT_CYAN);
                }
                if (row.painter != null) {
                    row.painter.paint(draw, at, mouseX, mouseY);
                }
                for (QuickButton button : row.buttons) {
                    button.render(graphics, mouseX, mouseY, partialTick);
                }
                if (row.tipKey != null && tip == null && view.has(mouseX, mouseY) && at.has(mouseX, mouseY)) {
                    tip = Component.translatable(row.tipKey);
                }
            }
            Draw.flush(graphics);
        } finally {
            graphics.disableScissor();
        }
        if (layout.maxScroll() > 0) {
            float x = view.x() + view.w() + 4;
            float size = view.h() * (float) view.h() / layout.contentHeight();
            draw.rect(x, view.y(), 2, view.h(), HoloStyle.BAR_OFF);
            draw.rect(x, view.y() + (view.h() - size) * scroll / layout.maxScroll(), 2, size, HoloStyle.CYAN);
            Draw.flush(graphics);
        }
    }

    private void scrollButtons() {
        for (Row row : rows) {
            for (QuickButton button : row.buttons) {
                button.setY(button.top - scroll);
            }
        }
    }

    /** Tab to a button outside the view scrolls it in. */
    private void followFocus() {
        GuiEventListener focused = getFocused();
        if (focused != lastFocused) {
            lastFocused = focused;
            // After a click the focus is still on the button from before the rows were listed again.
            if (focused instanceof QuickButton button && button.row >= 0 && children().contains(button)) {
                scroll = layout.scrollTo(button.row, Math.min(rows.get(button.row).height, layout.view().h()), scroll);
            }
        }
        scrollButtons();
    }

    @Override
    protected boolean mouseScrolledScaled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (layout.maxScroll() == 0) {
            return super.mouseScrolledScaled(mouseX, mouseY, scrollX, scrollY);
        }
        scroll = Math.max(0, Math.min(layout.maxScroll(), scroll - (int) Math.round(scrollY * (ROW + QuickEditLayout.ROW_GAP))));
        scrollButtons();
        return true;
    }

    /** Opens the block picker over the open screen. */
    static void pickMaterials() {
        List<BlockState> initial = new ArrayList<>();
        for (ShapeMaterials.Entry entry : WrightsClientConfig.shapeMaterials()) {
            BlockState state = entry.state();
            if (state != null && !state.isAir()) {
                initial.add(state);
            }
        }
        // The picker comes back to this screen, which lists its rows again.
        BlockPickerScreen.openBlocks(Minecraft.getInstance().screen, initial, QuickEditScreen::applyMaterials);
    }

    private static void applyMaterials(List<BlockState> states) {
        if (states == null || states.isEmpty()) {
            return;
        }
        Map<Item, Integer> weights = new HashMap<>();
        for (ShapeMaterials.Entry entry : WrightsClientConfig.shapeMaterials()) {
            weights.put(entry.item(), entry.weight());
        }
        List<ShapeMaterials.Entry> next = new ArrayList<>();
        Set<Item> seen = new HashSet<>();
        for (BlockState state : states) {
            if (!BlockFilters.canShapeMaterial(state)) {
                continue;
            }
            Item item = state.getBlock().asItem();
            if (!(item instanceof BlockItem) || !seen.add(item)) {
                continue;
            }
            next.add(new ShapeMaterials.Entry(item, weights.getOrDefault(item, 1)));
        }
        if (!next.isEmpty()) {
            WrightsClientConfig.setShapeMaterials(next);
        }
    }

    static Component path(String... keys) {
        var path = Component.empty();
        for (String key : keys) {
            if (!path.getSiblings().isEmpty()) {
                path.append(" > ");
            }
            path.append(Component.translatable(key));
        }
        return path;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /** Every clickable part. All of them can also be reached with Tab. */
    private final class QuickButton extends AbstractButton {
        private final Look look;
        private final Runnable press;
        private String icon;
        private ItemStack stack;
        private OreChips.Chip chip;
        private String tipKey;
        private Component spoken;
        private boolean on;
        /** Index of its row, or -1 for the buttons under the rows. */
        private int row = -1;
        /** Where it is before scrolling. */
        private int top;

        private QuickButton(Component label, Look look, Runnable press) {
            super(0, 0, 0, 0, label);
            this.look = look;
            this.press = press;
        }

        private void at(Area area) {
            setX(area.x());
            setY(area.y());
            top = area.y();
            setWidth(area.w());
            setHeight(area.h());
        }

        /** Rows scrolled out of the panel cannot be clicked. */
        private boolean reachable(double mouseX, double mouseY) {
            return row < 0 || layout.view().has(mouseX, mouseY);
        }

        @Override
        protected boolean clicked(double mouseX, double mouseY) {
            return reachable(mouseX, mouseY) && super.clicked(mouseX, mouseY);
        }

        @Override
        public boolean isMouseOver(double mouseX, double mouseY) {
            return reachable(mouseX, mouseY) && super.isMouseOver(mouseX, mouseY);
        }

        /** Done is heard as the menu closing. */
        @Override
        public void playDownSound(net.minecraft.client.sounds.SoundManager sounds) {
            if (look != Look.DONE) {
                UiSounds.play(look == Look.TILE || look == Look.CHOICE || look == Look.ITEM || look == Look.CHIP ? ModSounds.UI_SELECT : ModSounds.UI_CLICK);
            }
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (!active && button == 0 && reachable(mouseX, mouseY)
                    && new Area(getX(), getY(), getWidth(), getHeight()).has((int) mouseX, (int) mouseY)) {
                UiSounds.play(ModSounds.UI_DENY);
            }
            return super.mouseClicked(mouseX, mouseY, button);
        }

        @Override
        public void onPress() {
            press.run();
            refresh();
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            int x = getX();
            int y = getY();
            int w = getWidth();
            int h = getHeight();
            boolean over = reachable(mouseX, mouseY) && new Area(x, y, w, h).has(mouseX, mouseY);
            this.isHovered = over;
            if (over && tipKey != null) {
                tip = Component.translatable(tipKey);
            }
            boolean lit = active && (over || isFocused() && minecraft.getLastInputType().isKeyboard());
            switch (look) {
                case TILE -> {
                    if (on) {
                        draw.glow(x, y, w, h, 4, HoloStyle.TILE_GLOW);
                    }
                    int edge = on ? HoloStyle.TILE_EDGE : lit ? HoloStyle.LIGHT_CYAN : active ? HoloStyle.EDGE : HoloStyle.INNER_EDGE;
                    draw.framed(x, y, w, h, 4, on ? HoloStyle.TILE_FILL : HoloStyle.PANEL_TOP,
                            on ? HoloStyle.TILE_FILL : HoloStyle.PANEL_BOTTOM, edge);
                    draw.icon(icon + (active ? "_c" : "_g"), x + (w - 30) / 2F, y + 3, 30, 30 * 92F / 112F,
                            on ? HoloStyle.SELECTED_BRIGHT : 1F);
                    if (!active) {
                        draw.lock(x + 5, y + 5);
                    }
                    draw.centered(getMessage(), x + w / 2F, y + h - 11, w - 4, 1F,
                            on ? HoloStyle.TILE_NAME : active ? HoloStyle.LIGHT_CYAN : HoloStyle.MUTED);
                }
                case CHOICE -> {
                    draw.button(x, y, w, h, on, lit);
                    label(on ? HoloStyle.TEXT : lit ? HoloStyle.LIGHT_CYAN : HoloStyle.MUTED);
                }
                case PLAIN -> {
                    draw.button(x, y, w, h, false, lit);
                    label(active ? HoloStyle.LIGHT_CYAN : HoloStyle.EDGE);
                }
                case DONE -> {
                    draw.framed(x, y, w, h, 3, HoloStyle.CYAN, HoloStyle.CYAN, lit ? HoloStyle.TEXT : HoloStyle.LIGHT_CYAN);
                    Draw.flush(graphics);
                    label(HoloStyle.DARK_TEXT);
                }
                case ITEM -> {
                    draw.button(x, y, w, h, on, lit);
                    graphics.renderItem(stack, x + (w - ICON) / 2, y + (h - ICON) / 2);
                    if (over) {
                        tip = stack.getHoverName();
                    }
                }
                case CHIP -> {
                    chip.draw(draw, new Area(x, y, w, h), lit);
                    if (over && chip.lock() != null) {
                        tip = chip.lock();
                    }
                }
                case LINK -> {
                    draw.text(getMessage(), x, y + 2, w, 1F, lit ? HoloStyle.TEXT : HoloStyle.LIGHT_CYAN);
                    draw.rect(x, y + 11, w, 1, HoloDraw.alpha(HoloStyle.CYAN, lit ? 1F : 0.4F));
                }
            }
        }

        private void label(int color) {
            draw.centered(getMessage(), getX() + getWidth() / 2F, getY() + (getHeight() - 8) / 2F, getWidth() - 6, 1F, color);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }

        @Override
        protected net.minecraft.network.chat.MutableComponent createNarrationMessage() {
            return wrapDefaultNarrationMessage(spoken != null ? spoken : getMessage());
        }
    }
}
