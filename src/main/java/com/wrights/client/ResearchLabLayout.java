package com.wrights.client;

import java.util.ArrayList;
import java.util.List;

import org.jetbrains.annotations.Nullable;

import com.wrights.client.QuickEditLayout.Area;
import com.wrights.menu.ResearchLabMenu;

/**
 * Where everything on the Research Lab's screen goes. Drawn for 480 x 270; a smaller screen gets a
 * smaller map, branch buttons without names, and no goal bar.
 *
 * @param goals the bar towards the next age, or null when there is no room for it
 */
record ResearchLabLayout(Area window, Area title, List<Area> branches, Area samples, Area map, Area zoomOut, Area zoomIn,
        Area running, List<Area> queue, @Nullable Area goals, Area seeGoals, Area card, Area samplePanel, AgePage agePage) {
    private static final int MARGIN = 4;
    private static final int BRANCHES = 4;
    private static final int QUEUE = 4;
    private static final int ZOOM = 18;
    private static final int CARD_W = 164;
    private static final int CARD_H = 154;
    private static final int PANEL_W = 178;
    private static final int PANEL_H = 126;
    /** Space above the queue for the buttons of the project under the mouse. */
    private static final int MOVE_W = 12;
    private static final int MOVE_H = 12;
    /** Narrower branch buttons show their picture only. */
    static final int NAMED_BRANCH = 60;

    /** The page about the ages, in the same window. */
    record AgePage(Area back, Area title, Area where, List<Area> platforms, Area goals, Area price, Area button) {
    }

    static ResearchLabLayout of(int guiW, int guiH) {
        int w = Math.min(ResearchLabMenu.WIDTH, guiW - MARGIN * 2);
        int h = Math.min(ResearchLabMenu.HEIGHT, guiH - MARGIN * 2);
        int x = (guiW - w) / 2;
        int y = (guiH - h - 1) / 2;
        Area window = new Area(x, y, w, h);

        Area samples = new Area(x + w - 72, y + 7, 64, 20);
        int step = Math.min(77, (w - 72 - 78) / BRANCHES);
        List<Area> branches = new ArrayList<>();
        for (int i = 0; i < BRANCHES; i++) {
            branches.add(new Area(x + 78 + i * step, y + 7, step - 4, 20));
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
                new Area(x + 6, bar + 1, 122, 27), List.copyOf(queue), wide ? new Area(x + 244, bar + 2, 122, 24) : null,
                new Area(see, bar + 4, x + w - 8 - see, 20), card,
                new Area(x + w - 6 - PANEL_W, y + 33, PANEL_W, PANEL_H), agePage(window));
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
