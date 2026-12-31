package com.wrights.client;

import net.minecraft.Util;
import net.minecraft.network.chat.Component;

import com.wrights.client.QuickEditLayout.Area;
import com.wrights.platform.client.Draw;

/** The hologram of what a tool makes. It turns slowly, and by dragging it. */
final class MenuPreview {
    private float yaw = 30F;
    private long last;
    private boolean held;
    private double from;

    void add(MenuParts parts, Area area, ToolView view) {
        parts.add("preview", area, (draw, at, hover) -> paint(draw, at, view, hover)).drag((x, y, start) -> {
            if (!start) {
                yaw += (float) (x - from) * 1.5F;
            }
            held = true;
            from = x;
        }).tip(Component.translatable("menu.wrights.spin"));
    }

    void released() {
        held = false;
    }

    private void paint(HoloDraw draw, Area at, ToolView view, boolean hover) {
        long now = Util.getMillis();
        if (!held) {
            yaw += Math.min(100, now - last) / 1000F * QuickEditModel.DEGREES_PER_SECOND;
        }
        last = now;
        draw.framed(at.x(), at.y(), at.w(), at.h(), 3, HoloStyle.PANEL_TOP, HoloStyle.PANEL_BOTTOM, hover ? HoloStyle.LIGHT_CYAN : HoloStyle.INNER_EDGE);
        float x = at.x() + at.w() / 2F;
        float r = Math.min(at.w() * 0.36F, at.h() * 0.44F);
        float floor = at.y() + at.h() - r * HoldMenuLayout.SQUASH - 8;
        draw.platform(x, floor, r, false, false);
        QuickEditModel model = view.model().get();
        if (model == null) {
            draw.hologram(view.icon(), x, floor, r / 34F, true, false, 0);
        } else {
            Draw.flush(draw.graphics);
            model.draw(draw.graphics, x, floor, r * 0.92F, floor - at.y() - 16, yaw);
        }
        if (view.size() != null) {
            MenuParts.overItems(draw, () -> draw.text(view.size(), at.x() + 5, at.y() + 5, at.w() - 10, 0.85F, HoloStyle.LIGHT_CYAN));
        }
    }
}
