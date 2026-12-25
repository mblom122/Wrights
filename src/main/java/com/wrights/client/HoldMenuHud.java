package com.wrights.client;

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
        List<HoldMenu.Entry> entries = menu.entries();
        List<HoldMenu.Level> parents = menu.parents();
        int selected = menu.selected();
        if (entries.isEmpty()) {
            return;
        }
        HoldMenuLayout layout = HoldMenuLayout.of(graphics.guiWidth(), graphics.guiHeight(), entries.size(),
                parents.stream().mapToInt(level -> level.entries().size()).toArray());
        // Hotbar items sit in front of anything drawn flat after them; the menu goes over them.
        graphics.flush();
        RenderSystem.clear(256, Minecraft.ON_OSX);
        graphics.fillGradient(0, 0, graphics.guiWidth(), graphics.guiHeight(), HoloStyle.DIM_TOP, HoloStyle.DIM_BOTTOM);
        graphics.pose().pushPose();
        graphics.pose().translate(layout.originX(), layout.originY(), 0F);
        graphics.pose().scale(layout.scale(), layout.scale(), 1F);
        HoloDraw draw = new HoloDraw(graphics);
        draw.beam(240, 28, 212, 222, 34);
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
        int titleY = parents.isEmpty() ? 16 : entries.size() > 6 ? 4 : 8;
        title(draw, parents, selected < 0 ? null : entries.get(selected), titleY);
        int main = WrightsClientState.currentMainMode();
        // The crew line only matters where a right-click starts a job. Two rows of platforms leave no room for it.
        if (said != null && Util.getMillis() - saidAt < SAID_MILLIS) {
            draw.centered(said, 240, titleY + 18, 300, 1F, HoloStyle.TEXT);
        } else if ((main == 0 || main == 4) && entries.size() <= 6) {
            draw.centered(WrightsHud.buildModesCrewLine(), 240, titleY + 18, 300, 0.8F, HoloStyle.MUTED);
        }
        hints(draw, rows(menu.level(), WrightsInput.optionsClick(), menu.act(WrightsInput::hasSettings)), menu.level());
        graphics.pose().popPose();
        graphics.flush();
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
        draw.icon(entry.icon() + (entry.locked() ? "_g" : "_c"), box.x() + 5, box.y() + 2, 17, 14, 1F);
        draw.text(Component.translatable(entry.labelKey()), box.x() + 25, box.y() + 5, box.w() - 29, 1F,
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
        float top = level == 0 ? 186 : level == 1 ? 203 : 212;
        float pitch = Math.min(15F, (268F - top) / rows.size());
        float y = 268F - pitch * rows.size();
        for (int i = 0; i < rows.size(); i++) {
            Component key = Component.translatable("hud.wrights.hold_key_" + rows.get(i)[0]);
            int width = draw.font.width(key) + 6;
            draw.rect(8, y, width, 11, i == 0 ? HoloStyle.CYAN : HoloStyle.KEY);
            draw.graphics.flush();
            draw.text(key, 11, y + 2, width, 1F, HoloStyle.DARK_TEXT);
            draw.text(Component.translatable("hud.wrights.hold_do_" + rows.get(i)[1]), 13 + width, y + 2, 172 - width, 1F, HoloStyle.TEXT);
            y += pitch;
        }
    }
}
