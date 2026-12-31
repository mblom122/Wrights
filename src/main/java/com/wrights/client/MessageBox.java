package com.wrights.client;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;

import com.wrights.client.QuickEditLayout.Area;
import com.wrights.platform.client.Draw;

/** A message that shows for a few seconds. It is listed last, so it lies on top of the page, and it takes no clicks. */
final class MessageBox {
    static final String ID = "message";
    private static final float SCALE = 0.8F;
    private static final int LINE = 8;

    private MessageBox() {
    }

    /** How many lines there is room for. */
    static int lines(Area area) {
        return Math.max(1, (area.h() - 2) / LINE);
    }

    /** What does not fit is cut, and is whole where the mouse is. Call it when everything else is listed. */
    static MenuParts.Part add(MenuParts parts, Area area, Component message, int color) {
        parts.clip(null);
        return parts.add(ID, area, (draw, at, hover) -> MenuParts.overItems(draw, () -> {
            draw.framed(at.x(), at.y(), at.w(), at.h(), 2, HoloStyle.PANEL_SOLID, HoloStyle.PANEL_SOLID, color);
            Draw.flush(draw.graphics);
            int wide = (int) ((at.w() - 8) / SCALE);
            List<FormattedText> lines = new ArrayList<>(draw.font.getSplitter().splitLines(message, wide, net.minecraft.network.chat.Style.EMPTY));
            int room = lines(at);
            if (lines.size() > room) {
                String last = draw.font.plainSubstrByWidth(lines.get(room - 1).getString(), wide - draw.font.width("..."));
                lines = new ArrayList<>(lines.subList(0, room - 1));
                lines.add(Component.literal(last.stripTrailing() + "..."));
            }
            float y = at.y() + (at.h() - lines.size() * LINE) / 2F + 0.5F;
            for (FormattedText line : lines) {
                draw.line(Language.getInstance().getVisualOrder(line), at.x() + (at.w() - draw.font.width(line) * SCALE) / 2F, y, SCALE, HoloStyle.TEXT);
                y += LINE;
            }
        })).tip(message).onTop();
    }
}
