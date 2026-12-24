package com.wrights.client;

import java.util.List;

import com.wrights.client.QuickEditLayout.Area;

import static org.junit.jupiter.api.Assertions.*;

/** What must hold for every page of the main menu. */
final class MenuChecks {
    private MenuChecks() {
    }

    static boolean overlap(Area a, Area b) {
        return a.x() < b.x() + b.w() && b.x() < a.x() + a.w() && a.y() < b.y() + b.h() && b.y() < a.y() + a.h();
    }

    static void inside(Area inner, Area outer) {
        assertTrue(inner.w() > 0 && inner.h() > 0, "empty " + inner);
        assertTrue(inner.x() >= outer.x() && inner.y() >= outer.y() && inner.x() + inner.w() <= outer.x() + outer.w()
                && inner.y() + inner.h() <= outer.y() + outer.h(), inner + " in " + outer);
    }

    /** The part of {@code area} that shows, or null. */
    private static Area shown(MenuParts.Part part) {
        if (part.clip() == null) {
            return part.area();
        }
        Area a = part.area();
        Area c = part.clip();
        int x = Math.max(a.x(), c.x());
        int y = Math.max(a.y(), c.y());
        int w = Math.min(a.x() + a.w(), c.x() + c.w()) - x;
        int h = Math.min(a.y() + a.h(), c.y() + c.h()) - y;
        return w > 0 && h > 0 ? new Area(x, y, w, h) : null;
    }

    /** Everything is in the window, nothing that can be clicked lies on another such thing, and one button at most is bright. */
    static void page(List<MenuParts.Part> parts) {
        page(parts, MenuLayout.WINDOW);
    }

    static void page(List<MenuParts.Part> parts, Area window) {
        assertTrue(parts.stream().filter(MenuParts.Part::bright).count() <= 1, "more than one bright button");
        for (int i = 0; i < parts.size(); i++) {
            Area a = shown(parts.get(i));
            if (a == null) {
                continue;
            }
            inside(a, window);
            for (int j = i + 1; j < parts.size(); j++) {
                Area b = shown(parts.get(j));
                if (b != null && parts.get(i).live() && parts.get(j).live() && !parts.get(j).over()) {
                    assertFalse(overlap(a, b), parts.get(i).id() + " " + a + " on " + parts.get(j).id() + " " + b);
                }
            }
        }
    }
}
