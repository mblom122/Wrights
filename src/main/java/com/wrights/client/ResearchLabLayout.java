package com.wrights.client;

import java.util.ArrayList;
import java.util.List;

import org.jetbrains.annotations.Nullable;

import com.wrights.client.QuickEditLayout.Area;
import com.wrights.menu.ResearchLabMenu;
import com.wrights.research.ResearchNode;
import com.wrights.research.ResearchNode.Branch;

/**
 * Where everything on the Research Lab's screen goes. Drawn for 480 x 270; a smaller screen gets a
 * smaller map, category buttons without names, and no goal bar.
 *
 * @param branches the button of each category that has projects, in the order of {@link ResearchNode#slices}
 * @param plates the name of each, in the corners of the map
 * @param open   the name of the slice that is open
 * @param more   opens the whole queue
 * @param goals the bar towards the next age, or null when there is no room for it
 */
record ResearchLabLayout(Area window, Area title, List<Area> branches, Area samples, Area map, Area zoomOut, Area zoomIn,
        List<Area> plates, Area open, Area back, Area running, List<Area> queue, Area more, QueueList queueList, @Nullable Area goals, Area seeGoals, Area card, Area samplePanel, AgePage agePage) {
    private static final int MARGIN = 4;
    static final int PLATE_H = 24;
    /** Has room for the name only. */
    private static final int SMALL_PLATE_H = 14;
    private static final int QUEUE = 3;
    private static final int ZOOM = 18;
    private static final int CARD_W = 164;
    private static final int CARD_H = 154;
    private static final int PANEL_W = 178;
    private static final int PANEL_H = 142;
    /** Space above the queue for the buttons of the project under the mouse. */
    private static final int MOVE_W = 12;
    private static final int MOVE_H = 12;
    /** The whole queue, one row for each project. {@code rows} fit at a time. */
    record QueueList(Area panel, int rows) {
        static final int ROW = 19;
        private static final int TOP = 20;

        /** A row in the window, counted from the first one shown. */
        Area row(int place) {
            return new Area(panel.x() + 5, panel.y() + TOP + place * ROW, panel.w() - 15, ROW - 1);
        }

        /** Sooner, later, and out of the queue. */
        List<Area> buttons(int place) {
            Area at = row(place);
            List<Area> buttons = new ArrayList<>();
            for (int i = 0; i < 3; i++) {
                buttons.add(new Area(at.x() + at.w() - 47 + i * 16, at.y() + 2, 14, 14));
            }
            return buttons;
        }

        Area close() {
            return new Area(panel.x() + panel.w() - 18, panel.y() + 3, 14, 14);
        }

        Area track() {
            return new Area(panel.x() + panel.w() - 8, panel.y() + TOP, 4, rows * ROW - 1);
        }
    }

    /** The page about the ages, in the same window. */
    record AgePage(Area back, Area title, Area where, List<Area> platforms, Area goals, Area price, Area button) {
    }

    static ResearchLabLayout of(int guiW, int guiH) {
        return of(guiW, guiH, ResearchNode.slices());
    }

    static ResearchLabLayout of(int guiW, int guiH, List<Branch> slices) {
        int w = Math.min(ResearchLabMenu.WIDTH, guiW - MARGIN * 2);
        int h = Math.min(ResearchLabMenu.HEIGHT, guiH - MARGIN * 2);
        int x = (guiW - w) / 2;
        int y = (guiH - h - 1) / 2;
        Area window = new Area(x, y, w, h);

        Area samples = new Area(x + w - 72, y + 7, 64, 20);
        int step = Math.min(77, (w - 72 - 78) / Math.max(1, slices.size()));
        boolean tall = BranchTab.tall(step - 4);
        List<Area> branches = new ArrayList<>();
        for (int i = 0; i < slices.size(); i++) {
            branches.add(new Area(x + 78 + i * step, tall ? y + 4 : y + 7, step - 4, tall ? BranchTab.TALL : 20));
        }
        Area map = new Area(x + 4, y + 31, w - 8, h - 64);
        Area zoomOut = new Area(x + w - 52, y + h - 58, ZOOM, ZOOM);
        Area zoomIn = new Area(x + w - 30, y + h - 58, ZOOM, ZOOM);

        int bar = y + h - 31;
        List<Area> queue = new ArrayList<>();
        for (int i = 0; i < QUEUE; i++) {
            queue.add(new Area(x + 132 + i * 26, bar + 3, 22, 22));
        }
        boolean wide = w >= 456;
        int see = wide ? x + w - 92 : x + 240;
        int cardY = y + 36;
        Area card = new Area(x + w - 10 - CARD_W, cardY, CARD_W, Math.min(CARD_H, zoomOut.y() - 4 - cardY));
        return new ResearchLabLayout(window, new Area(x + 12, y + 7, 64, 20), List.copyOf(branches), samples, map, zoomOut, zoomIn,
                plates(map, slices), new Area(map.x() + map.w() - 4 - plateW(map), map.y() + 4, plateW(map), PLATE_H), new Area(map.x() + 5, map.y() + map.h() - 23, 76, 18),
                new Area(x + 6, bar + 1, 122, 27), List.copyOf(queue), new Area(x + 132 + QUEUE * 26, bar + 3, 22, 22), queueList(map), wide ? new Area(x + 244, bar + 2, 122, 24) : null,
                new Area(see, bar + 4, x + w - 8 - see, 20), card,
                new Area(x + w - 6 - PANEL_W, y + 33, PANEL_W, PANEL_H), agePage(window));
    }

    private static int plateW(Area map) {
        return map.w() >= 440 ? 84 : 62;
    }

    /** Each in the corner its slice lies in. Slices that share a corner have their names over each other, as they lie. */
    private static List<Area> plates(Area map, List<Branch> slices) {
        int w = plateW(map);
        List<Area> plates = new ArrayList<>();
        for (int i = 0; i < slices.size(); i++) {
            Branch branch = slices.get(i);
            long before = slices.subList(0, i).stream().filter(other -> other.left() == branch.left() && other.up() == branch.up()).count();
            boolean shares = slices.stream().anyMatch(other -> other != branch && other.left() == branch.left() && other.up() == branch.up());
            // Two over each other in a small window would cover the map.
            int h = shares && map.w() < 440 ? SMALL_PLATE_H : PLATE_H;
            int in = 4 + (int) before * (h + 2);
            plates.add(new Area(branch.left() ? map.x() + 4 : map.x() + map.w() - 4 - w, branch.up() ? map.y() + in : map.y() + map.h() - in - h, w, h));
        }
        return List.copyOf(plates);
    }

    private static QueueList queueList(Area map) {
        int rows = (map.h() - 10 - QueueList.TOP - 4) / QueueList.ROW;
        int h = QueueList.TOP + rows * QueueList.ROW + 4;
        return new QueueList(new Area(map.x() + Math.min(100, map.w() - 206), map.y() + map.h() - 4 - h, 202, h), rows);
    }

    private static AgePage agePage(Area window) {
        int x = window.x() + 8;
        int y = window.y();
        int w = window.w() - 16;
        int platforms = window.h() / 3;
        int low = y + 36 + platforms + 6;
        int lowH = y + window.h() - 8 - low;
        int half = (w - 8) / 2;
        Area price = new Area(x + half + 8, low, w - half - 8, lowH);
        return new AgePage(new Area(x, y + 8, 76, 20), new Area(x + 84, y + 8, 70, 20), new Area(x + 160, y + 8, w - 160, 20),
                QuickEditLayout.split(new Area(x, y + 36, w, platforms), 5, 4), new Area(x, low, half, lowH), price,
                new Area(price.x() + 8, price.y() + price.h() - 26, price.w() - 16, 20));
    }

    /** The title when the lab's power stands under it. */
    Area titleOverPower() {
        return new Area(title.x(), title.y() - 3, title.w(), 11);
    }

    /** What the lab holds, under the title: the number and a bar. */
    Area power() {
        return new Area(title.x(), title.y() + 8, title.w(), 14);
    }

    /** What the slots' places are counted from. It is left of the window on a narrow screen, as they keep to its right side. */
    int slotsLeft() {
        return window.x() + window.w() - ResearchLabMenu.WIDTH;
    }

    /** Over a queued project: sooner, later, and out of the queue. */
    List<Area> queueButtons(int place) {
        Area at = queue.get(place);
        int left = at.x() + at.w() / 2 - MOVE_W * 3 / 2;
        List<Area> buttons = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            buttons.add(new Area(left + i * MOVE_W, at.y() - MOVE_H, MOVE_W, MOVE_H));
        }
        return buttons;
    }
}
