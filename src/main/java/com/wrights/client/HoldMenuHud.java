package com.wrights.client;

import com.wrights.platform.client.Draw;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;

import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/** The menu shown while Shift is held: hologram platforms over the controller, drawn on the HUD. */
final class HoldMenuHud {
    /** A newly opened level fades in over four ticks. */
    private static final long FADE_MILLIS = 200L;

    private static String shownLevel = "";
    private static long shownSince;
    /** How long a line that answers a click stays. */
    private static final long SAID_MILLIS = 3000L;
    private static Component said;
    private static long saidAt;

    private HoldMenuHud() {
    }

    /** Answers a click in the menu with a short line under the title. */
    static void say(Component text) {
        said = text;
        saidAt = Util.getMillis();
    }

    static void draw(GuiGraphics graphics, HoldMenu menu) {
        List<HoldMenuTree.Recent> recent = WrightsInput.recentTools();
        if (WrightsInput.RECENT.marked() != null && recent.size() > 1) {
            quick(graphics, recent);
            return;
        }
        List<HoldMenu.Entry> entries = menu.entries();
        List<HoldMenu.Level> parents = menu.parents();
        int selected = menu.selected();
        if (entries.isEmpty()) {
            return;
        }
        HoldMenuLayout layout = HoldMenuLayout.of(graphics.guiWidth(), graphics.guiHeight(), entries.size(),
                parents.stream().mapToInt(level -> level.entries().size()).toArray(), parents.stream().mapToInt(HoldMenu.Level::selected).toArray());
        HoloDraw draw = begin(graphics, layout);
        draw.fade = fade(parents);
        // The middle of the arc is farthest away.
        int[] order = IntStream.range(0, entries.size()).boxed()
                .sorted(Comparator.comparingDouble(i -> layout.platforms().get(i).y())).mapToInt(i -> i).toArray();
        for (int i : order) {
            platform(draw, layout.platforms().get(i), entries.get(i), i == selected, i);
        }
        for (int i = 0; i < entries.size(); i++) {
            name(draw, layout, layout.platforms().get(i), entries.get(i), i == selected);
        }
        draw.fade = 1F;
        for (int level = 0; level < parents.size(); level++) {
            for (int i = 0; i < parents.get(level).entries().size(); i++) {
                parent(draw, layout.parents().get(level).get(i), parents.get(level).entries().get(i), i == parents.get(level).selected());
            }
        }
        draw.controller(layout.controller());
        boolean twoRows = HoldMenuLayout.twoRows(entries.size(), parents.size());
        int titleY = parents.isEmpty() ? 16 : twoRows ? 4 : 8;
        title(draw, parents, selected < 0 ? null : entries.get(selected), titleY);
        int main = WrightsClientState.currentMainMode();
        // The crew line only matters where a right-click starts a job. Two rows of platforms leave no room for it.
        if (said != null && Util.getMillis() - saidAt < SAID_MILLIS) {
            draw.centered(said, 240, titleY + 18, 300, 1F, HoloStyle.TEXT);
        } else if ((main == 0 || main == 4) && !twoRows) {
            draw.centered(WrightsHud.buildModesCrewLine(), 240, titleY + 18, 300, 0.8F, HoloStyle.MUTED);
        }
        if (said == null || Util.getMillis() - saidAt >= SAID_MILLIS) {
            WrightsHud.message(graphics, 240, titleY + messageDown(twoRows));
        }
        hints(draw, rows(menu.level(), WrightsInput.optionsClick(), menu.act(WrightsInput::hasSettings)), menu.level());
        recentList(draw, recent);
        Draw.pop(graphics);
        Draw.flush(graphics);
    }

    /** How far under the title the middle of the game's own message goes: under the crew line, which two rows of platforms leave out. */
    static int messageDown(boolean twoRows) {
        return twoRows ? 22 : 33;
    }

    /** Dims the screen, and sets the canvas up. The caller pops the pose. */
    private static HoloDraw begin(GuiGraphics graphics, HoldMenuLayout layout) {
        // Hotbar items sit in front of anything drawn flat after them; the menu goes over them.
        Draw.flush(graphics);
        RenderSystem.clear(256, Minecraft.ON_OSX);
        graphics.fillGradient(0, 0, graphics.guiWidth(), graphics.guiHeight(), HoloStyle.DIM_TOP, HoloStyle.DIM_BOTTOM);
        Draw.push(graphics);
        Draw.move(graphics, layout.originX(), layout.originY(), 0F);
        Draw.scale(graphics, layout.scale(), layout.scale(), 1F);
        HoloDraw draw = new HoloDraw(graphics);
        draw.beam(240, 28, 212, 222, 34);
        return draw;
    }

    /** The tools used last, in the corner across from the keys. The first is what one press of the key gives. */
    private static void recentList(HoloDraw draw, List<HoldMenuTree.Recent> recent) {
        Component key = WrightsInput.recentKey();
        if (recent.size() < 2 || key == null) {
            return;
        }
        HoldMenuLayout.Box at = HoldMenuLayout.RECENT;
        float wide = Math.min(at.w() / 2F, draw.font.width(key));
        draw.rect(at.x(), at.y(), wide + 6, 11, HoloStyle.KEY);
        Draw.flush(draw.graphics);
        draw.text(key, at.x() + 3, at.y() + 2, wide, 1F, HoloStyle.DARK_TEXT);
        draw.text(Component.translatable("hud.wrights.recent_title"), at.x() + wide + 11, at.y() + 2, at.w() - wide - 11, 1F, HoloStyle.TEXT);
        for (int i = 1; i < recent.size(); i++) {
            float y = at.y() + 1 + i * 11;
            draw.icon(recent.get(i).icon() + "_c", at.x(), y - 1, 13, 11, 1F);
            draw.text(recent.get(i).name(), at.x() + 17, y + 1, at.w() - 17, 0.9F, i == 1 ? HoloStyle.TEXT : HoloStyle.MUTED);
        }
    }

    /** While the player goes back through the tools used last: a platform for each, the one in use first. */
    private static void quick(GuiGraphics graphics, List<HoldMenuTree.Recent> recent) {
        HoldMenuLayout layout = HoldMenuLayout.of(graphics.guiWidth(), graphics.guiHeight(), recent.size(), new int[0]);
        HoloDraw draw = begin(graphics, layout);
        int marked = Math.max(0, recent.stream().map(HoldMenuTree.Recent::path).toList().indexOf(WrightsInput.RECENT.marked()));
        for (int i = 0; i < recent.size(); i++) {
            HoldMenuLayout.Spot spot = layout.platforms().get(i);
            HoldMenuTree.Recent tool = recent.get(i);
            draw.platform(spot.x(), spot.y(), spot.r(), i == marked, false);
            draw.hologram(tool.icon(), spot.x(), spot.y(), spot.iconScale(), i == marked, false, i);
            String front = recentFront(i, marked, recent.size());
            if (front != null) {
                draw.centered(Component.translatable(front), spot.x(), spot.y() + 5, spot.r() * 1.3F, 0.8F, i == marked ? HoloStyle.TEXT : HoloStyle.LIGHT_CYAN);
            }
            float y = layout.nameY(spot);
            draw.centered(Component.translatable(tool.labelKey()), spot.x(), y, layout.nameWidth(), 1F, i == marked ? HoloStyle.TEXT : HoloStyle.LIGHT_CYAN);
            if (tool.groupKey() != null) {
                draw.centered(Component.translatable(tool.groupKey()), spot.x(), y + 10, layout.nameWidth(), 0.8F, HoloStyle.MUTED);
            }
        }
        draw.controller(layout.controller());
        header(draw, Component.translatable("hud.wrights.recent_title"));
        draw.centered(recent.get(marked).name(), 240, 21, 440, 1.7F, HoloStyle.TEXT);
        draw.centered(Component.translatable("hud.wrights.recent_let_go"), 240, 37, 300, 0.9F, HoloStyle.LIGHT_CYAN);
        // Over the title: under it the marked tool stands too high.
        WrightsHud.message(graphics, 240, 5);
        hints(draw, recentRows(WrightsInput.hasSettings(recent.get(marked).path())), 0);
        Draw.pop(graphics);
        Draw.flush(graphics);
    }

    /** The small words over the title that say which row this is, with a line on each side. */
    private static void header(HoloDraw draw, Component text) {
        float wide = draw.font.width(text) * 0.9F;
        draw.rect(240 - wide / 2F - 30, 14.5F, 25, 1, HoloStyle.CYAN);
        draw.rect(240 + wide / 2F + 5, 14.5F, 25, 1, HoloStyle.CYAN);
        Draw.flush(draw.graphics);
        draw.centered(text, 240, 11, 200, 0.9F, HoloStyle.CYAN);
    }

    /** The words on the front of a platform in the row of tools used last, or null for none. */
    static String recentFront(int index, int marked, int count) {
        return index == marked ? null : index == 0 ? "hud.wrights.recent_now" : index == (marked + 1) % count ? "hud.wrights.recent_next" : null;
    }

    /** @param settings whether the marked tool has quick settings, which a left-click opens */
    static List<String[]> recentRows(boolean settings) {
        return List.of(new String[] {"recent", "recent"}, new String[] {"scroll", "pick"}, new String[] {"left_click", settings ? "settings" : "choose"},
                new String[] {"right_click", "recent_back"}, new String[] {"let_go", "use"});
    }

    private static float fade(List<HoldMenu.Level> parents) {
        StringBuilder level = new StringBuilder("/");
        for (HoldMenu.Level parent : parents) {
            level.append(parent.entries().get(parent.selected()).id()).append('/');
        }
        long now = Util.getMillis();
        if (!level.toString().equals(shownLevel)) {
            shownLevel = level.toString();
            shownSince = now;
        }
        return Math.min(1F, (now - shownSince) / (float) FADE_MILLIS);
    }

    /** The menu was closed, so its first level fades in next time. */
    static void closed() {
        shownLevel = "";
        said = null;
    }

    private static void platform(HoloDraw draw, HoldMenuLayout.Spot spot, HoldMenu.Entry entry, boolean selected, int index) {
        draw.platform(spot.x(), spot.y(), spot.r(), selected, entry.locked());
        draw.hologram(entry.icon(), spot.x(), spot.y(), spot.iconScale(), selected, entry.locked(), index);
        if (entry.locked()) {
            // What is missing, on the front of the platform.
            draw.centered(Component.translatable(entry.lockedKey()), spot.x(), spot.y() + 5, spot.r() * 1.2F, 0.65F, HoloStyle.MUTED);
        }
    }

    private static void name(HoloDraw draw, HoldMenuLayout layout, HoldMenuLayout.Spot spot, HoldMenu.Entry entry, boolean selected) {
        Component name = Component.translatable(entry.labelKey());
        float y = layout.nameY(spot);
        if (!entry.locked()) {
            draw.centered(name, spot.x(), y, layout.nameWidth(), 1F, selected ? HoloStyle.TEXT : HoloStyle.LIGHT_CYAN);
            return;
        }
        float room = layout.nameWidth() - 10;
        float width = Math.min(room, draw.font.width(name));
        float x = spot.x() - (width + 10) / 2;
        draw.lock(x, y);
        draw.text(name, x + 10, y, room, 1F, HoloStyle.MUTED);
    }

    private static void parent(HoloDraw draw, HoldMenuLayout.Box box, HoldMenu.Entry entry, boolean opened) {
        draw.button(box.x(), box.y(), box.w(), box.h(), opened, false);
        // What was opened is bigger than the buttons beside it, not only lit.
        float big = box.h() / 18F;
        // Seven in a row are narrow: a smaller picture leaves the name its room.
        boolean narrow = box.w() < 62 * big;
        float wide = narrow ? 13 : 17;
        float high = narrow ? 11 : 14;
        draw.icon(entry.icon() + (entry.locked() ? "_g" : "_c"), box.x() + (narrow ? 3 : 5), box.y() + (box.h() - high * big) / 2F, wide * big, high * big, 1F);
        float left = (narrow ? 5 : 8) + wide * big;
        draw.text(Component.translatable(entry.labelKey()), box.x() + left, box.y() + (box.h() - 8 * big) / 2F, box.w() - left - (narrow ? 3 : 4), big,
                entry.locked() ? HoloStyle.MUTED : opened ? HoloStyle.TEXT : HoloStyle.LIGHT_CYAN);
    }

    /** The whole path, so it always says which tool a mode belongs to. */
    private static void title(HoloDraw draw, List<HoldMenu.Level> parents, HoldMenu.Entry selected, int y) {
        MutableComponent path = Component.empty();
        for (HoldMenu.Level parent : parents) {
            step(path, parent.entries().get(parent.selected()));
        }
        if (selected != null) {
            step(path, selected);
        }
        draw.centered(path, 240, y, 440, 2F, HoloStyle.TEXT);
    }

    private static void step(MutableComponent path, HoldMenu.Entry entry) {
        if (!path.getSiblings().isEmpty()) {
            path.append(" > ");
        }
        path.append(Component.translatable(entry.labelKey()));
    }

    /**
     * What each button does right now, as the ends of the keys of its two texts.
     *
     * @param options whether a right-click opens the options page of the tool in use
     */
    static List<String[]> rows(int level, boolean options, HoldMenu.Act act) {
        List<String[]> rows = new ArrayList<>();
        rows.add(new String[] {"scroll", level == 0 ? "pick_tool" : "pick"});
        String left = switch (act) {
            case OPEN -> "open";
            case CHOOSE -> "choose";
            case SETTINGS -> "settings";
            case NONE, LOCKED, NO_SETTINGS -> null;
        };
        if (left != null) {
            rows.add(new String[] {"left_click", left});
        }
        if (options) {
            rows.add(new String[] {"right_click", "options"});
        }
        if (level > 0) {
            rows.add(new String[] {"right_click", "back"});
            rows.add(new String[] {"ctrl", "top"});
        }
        rows.add(new String[] {"let_go", "use"});
        return rows;
    }

    private static void hints(HoloDraw draw, List<String[]> rows, int level) {
        // Under the lowest button of each level.
        float top = level == 0 ? 186 : level == 1 ? 205 : 212;
        boolean undo = !WrightsInput.UNDO.isUnbound();
        int lines = rows.size() + (undo ? 1 : 0);
        float pitch = Math.min(15F, (268F - top) / lines);
        float size = Math.min(1F, pitch / 12F);
        float y = 268F - pitch * lines;
        // Keep the longer job title clear of the hotbar.
        if (undo) {
            UndoHistory history = UndoHistory.from(WrightsClientState.jobs);
            hint(draw, WrightsInput.UNDO.getTranslatedKeyMessage(), history.label(draw.font), y, size, history.next() != null);
            y += pitch;
        }

        for (int i = 0; i < rows.size(); i++) {
            Component key = rows.get(i)[0].equals("recent") && WrightsInput.recentKey() != null ? WrightsInput.recentKey()
                    : Component.translatable("hud.wrights.hold_key_" + rows.get(i)[0]);
            hint(draw, key, Component.translatable("hud.wrights.hold_do_" + rows.get(i)[1]), y, size, i == 0);
            y += pitch;
        }
    }

    private static void hint(HoloDraw draw, Component key, Component action, float y, float size, boolean highlighted) {
        float width = Math.min(75F, draw.font.width(key) * size + 6);
        draw.rect(8, y, width, 11 * size, highlighted ? HoloStyle.CYAN : HoloStyle.KEY);
        Draw.flush(draw.graphics);
        draw.text(key, 11, y + 2 * size, width - 6, size, HoloStyle.DARK_TEXT);
        draw.text(action, 13 + width, y + 2 * size, 172 - width, size, HoloStyle.TEXT);
    }
}
