package com.wrights.client;

import javax.annotation.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.network.chat.Component;

import com.wrights.learn.Lesson;
import com.wrights.platform.client.Draw;

/** The lesson going on, at the top left while playing. */
final class LessonCard {
    static final int W = 152;
    static final int H = 86;
    private static final int X = 4;
    private static final int Y = 4;

    private LessonCard() {
    }

    /** Out of the way of the Shift menu, the chat, the debug text and every other menu of the mod. */
    static boolean shows(boolean lesson, boolean shiftMenu, boolean chat, boolean debug, boolean menu) {
        return lesson && !shiftMenu && !chat && !debug && !menu;
    }

    @Nullable
    private static Lesson lesson() {
        return LearnState.active != null ? LearnState.active : LearnState.praising() ? LearnState.finished : null;
    }

    /** Whether it is on the screen now, so that nothing else is drawn there. */
    static boolean shown(Minecraft minecraft) {
        return shows(lesson() != null, WrightsInput.HOLD_MENU.isOpen(), minecraft.screen instanceof ChatScreen, minecraft.getDebugOverlay().showDebugScreen(),
                minecraft.screen instanceof MenuFrame);
    }

    static void draw(GuiGraphics graphics, Minecraft minecraft) {
        Lesson lesson = lesson();
        if (lesson == null || !shown(minecraft)) {
            return;
        }
        boolean over = LearnState.active == null;
        int now = over ? Lesson.STEPS : LearnState.step;
        HoloDraw draw = new HoloDraw(graphics);
        draw.framed(X, Y, W, H, 4, HoloStyle.PANEL_TOP, HoloStyle.PANEL_BOTTOM, over ? MenuParts.GOOD : HoloStyle.CYAN);
        Draw.flush(graphics);
        draw.text(Component.translatable(lesson.key("name")), X + 8, Y + 7, W - 16, 1F, HoloStyle.CYAN);
        for (int i = 0; i < Lesson.STEPS; i++) {
            float y = Y + 20 + i * 12;
            if (i < now) {
                draw.tick(X + 8, y, MenuParts.GOOD);
            } else {
                draw.rect(X + 10, y + 2, 4, 4, i == now ? HoloStyle.TEXT : HoloStyle.INNER_EDGE);
            }
            Draw.flush(graphics);
            draw.text(Component.translatable(lesson.key("step" + (i + 1))), X + 22, y, W - 30, 0.85F, i < now ? MenuParts.GOOD : i == now ? HoloStyle.TEXT : HoloStyle.MUTED);
        }
        draw.rect(X + 8, Y + 57, W - 16, 1, HoloStyle.INNER_EDGE);
        Draw.flush(graphics);
        Component line = !over ? Component.translatable(lesson.key("now" + (now + 1)))
                : LearnState.got > 0 ? Component.translatable("menu.wrights.learn_got", LearnState.got) : Component.translatable("menu.wrights.learn_well_done");
        float y = Y + 61;
        for (var part : draw.font.split(line, (int) ((W - 16) / 0.75F))) {
            if (y < Y + H - 7) {
                draw.line(part, X + 8, y, 0.75F, HoloStyle.LIGHT_CYAN);
            }
            y += 8;
        }
    }
}
