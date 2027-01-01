package com.wrights.client;

import java.util.function.Consumer;
import java.util.function.Function;

import org.jetbrains.annotations.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import com.wrights.client.QuickEditLayout.Area;
import com.wrights.learn.Lesson;
import com.wrights.network.LearnPayloads;

/** The lessons on a path, and the chosen one at the right. */
final class LearnPage implements MenuPage {
    /** The path runs to the right and comes back below. */
    private static final int[][] PLACES = {{62, 92}, {138, 92}, {214, 92}, {214, 178}, {138, 178}, {62, 178}};
    private static final int R = 32;
    private static final Area PANEL = new Area(268, 38, 188, 180);

    private final Consumer<CustomPacketPayload> send;
    /** Why a lesson cannot be taken now, or null. */
    private final Function<Lesson, Component> lock;
    private final Runnable close;
    private Lesson chosen;
    /** What was new when the page was opened. It says so until the page is closed. */
    private final int news;
    @Nullable
    private MenuFrame frame;

    LearnPage(Consumer<CustomPacketPayload> send, Function<Lesson, Component> lock, Runnable close) {
        this.send = send;
        this.lock = lock;
        this.close = close;
        news = LearnState.news(lock);
        chosen = LearnState.active != null ? LearnState.active : next();
    }

    /** The first lesson that is not finished and can be taken. */
    private Lesson next() {
        for (Lesson lesson : Lesson.values()) {
            if (!LearnState.done(lesson) && lock.apply(lesson) == null) {
                return lesson;
            }
        }
        return Lesson.WAKE;
    }

    @Override
    public String place() {
        return "learn";
    }

    @Override
    public Component title() {
        return Component.translatable("menu.wrights.front_learn");
    }

    @Override
    public Component corner() {
        return Component.translatable("menu.wrights.learn_done", Integer.bitCount(LearnState.done), Lesson.values().length);
    }

    @Override
    public void opened(MenuFrame frame) {
        this.frame = frame;
        if (news != 0) {
            send.accept(new LearnPayloads.LessonsSeen());
        }
    }

    private boolean going() {
        return LearnState.active == chosen;
    }

    @Override
    public Action action() {
        if (going()) {
            return null;
        }
        return new Action(Component.translatable(LearnState.done(chosen) ? "menu.wrights.learn_again" : "menu.wrights.learn_start"), lock.apply(chosen), () -> {
            send.accept(new LearnPayloads.LessonStart(chosen.ordinal()));
            close.run();
        });
    }

    @Override
    public void parts(MenuParts parts) {
        parts.add("path", new Area(24, 38, 228, 184), (draw, at, hover) -> {
            for (int i = 1; i < PLACES.length; i++) {
                boolean walked = LearnState.done(Lesson.values()[i - 1]);
                // The way down starts under the name.
                int from = PLACES[i - 1][1] + (PLACES[i][1] > PLACES[i - 1][1] ? 34 : 0);
                draw.dashes(PLACES[i - 1][0], from, PLACES[i][0], PLACES[i][1], 1.5F, 4, 0, walked ? MenuParts.GOOD : HoloStyle.EDGE);
            }
        });
        for (Lesson lesson : Lesson.values()) {
            int[] at = PLACES[lesson.ordinal()];
            Component why = lock.apply(lesson);
            // A locked one can still be chosen, to read what it is about.
            parts.add("lesson/" + lesson, new Area(at[0] - 36, at[1] - 40, 72, 66), (draw, area, hover) -> {
                boolean lit = lesson == chosen || hover;
                draw.platform(at[0], at[1], R, false, why != null);
                if (lesson == chosen) {
                    draw.halo(at[0], at[1], R, HoloStyle.CYAN, 0.6F);
                    draw.rim(at[0], at[1], R, HoloStyle.CYAN);
                }
                draw.hologram(lesson.icon(), at[0], at[1], 0.62F, false, why != null, lesson.ordinal());
                Component name = Component.translatable(lesson.key("name"));
                float y = at[1] + R * HoldMenuLayout.SQUASH + 7;
                if (why != null) {
                    draw.lock(at[0] - Math.min(61, draw.font.width(name) * 0.9F) / 2 - 6, y);
                }
                draw.centered(name, at[0] + (why != null ? 5 : 0), y, why != null ? 61 : 72, 0.9F, why != null ? HoloStyle.MUTED : lit ? HoloStyle.TEXT : HoloStyle.LIGHT_CYAN);
                if (LearnState.done(lesson)) {
                    draw.tick(at[0] + 24, at[1] - 34, MenuParts.GOOD);
                } else if ((news & 1 << lesson.ordinal()) != 0) {
                    draw.centered(Component.translatable("menu.wrights.learn_new"), at[0] + 24, at[1] - 36, 22, 0.8F, FrontPage.NEWS);
                }
            }).click(() -> chosen = lesson).tip(why);
        }
        panel(parts);
        if (HelpPage.GUIDE) {
            parts.button("watch", new Area(116, 228, 110, 22), Component.translatable("guide.wrights.watch"), false,
                    () -> frame.open(new GuidePage(GuideScene.lesson(chosen))));
        }
        parts.button("look_up", HelpPage.GUIDE ? new Area(232, 228, 68, 22) : new Area(116, 228, 184, 22), Component.translatable("menu.wrights.learn_look_up"), false, () -> {
            if (frame != null) {
                frame.open(new HelpPage(key -> Component.translatable(key).getString()));
            }
        });
        if (going()) {
            parts.button("stop", new Area(312, 228, 144, 22), Component.translatable("menu.wrights.learn_stop"), false, () -> send.accept(new LearnPayloads.LessonStart(-1)));
        }
    }

    private void panel(MenuParts parts) {
        int x = PANEL.x() + 9;
        int w = PANEL.w() - 18;
        Component why = lock.apply(chosen);
        boolean locked = why != null;
        parts.panel(PANEL, HoloStyle.INNER_EDGE);
        parts.text(new Area(x, 45, w, 16), Component.translatable(chosen.key("name")), 2F, HoloStyle.TEXT);
        parts.wrapped(new Area(x, 66, 104, 48), Component.translatable(chosen.key("about")), 0.9F, HoloStyle.LIGHT_CYAN);
        parts.add("picture", new Area(384, 60, 66, 60), (draw, at, hover) -> {
            draw.platform(418, 104, 26, false, locked);
            draw.hologram(chosen.icon(), 418, 104, 0.65F, true, locked, 0);
        });
        for (int i = 0; i < Lesson.STEPS; i++) {
            int step = i;
            int y = 128 + i * 20;
            boolean ticked = going() ? step < LearnState.step : LearnState.done(chosen);
            parts.add("step/" + i, new Area(x, y, 12, 12), (draw, at, hover) -> {
                draw.framed(at.x(), at.y(), 12, 12, 2, HoloStyle.PANEL_BOTTOM, HoloStyle.PANEL_BOTTOM, ticked ? MenuParts.GOOD : HoloStyle.CYAN);
                if (ticked) {
                    draw.tick(at.x() + 1.5F, at.y() + 2.5F, MenuParts.GOOD);
                } else {
                    draw.centered(Component.literal(Integer.toString(step + 1)), at.x() + 6.3F, at.y() + 2, 10, 1F, HoloStyle.TEXT);
                }
            });
            parts.text(new Area(x + 17, y + 2, w - 17, 9), Component.translatable(chosen.key("step" + (i + 1))), 0.9F, HoloStyle.TEXT);
        }
        if (locked) {
            parts.wrapped(new Area(x, 190, w, 22), why, 0.9F, HoloStyle.MUTED);
        } else if (LearnState.done(chosen)) {
            parts.text(new Area(x, 199, w, 9), Component.translatable("menu.wrights.learn_finished"), 0.9F, MenuParts.GOOD);
        } else if (chosen.experience(LearnState.percent) > 0) {
            parts.add("reward", new Area(x, 192, 18, 18), (draw, at, hover) -> draw.experience(at.x(), at.y() + 1, 16));
            parts.text(new Area(x + 22, 198, w - 22, 9), Component.translatable("menu.wrights.learn_reward", chosen.experience(LearnState.percent)), 0.9F, 0xFF9CF23C);
        }
    }
}
