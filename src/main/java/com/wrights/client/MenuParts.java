package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

import org.jetbrains.annotations.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.Mth;

import com.wrights.client.QuickEditLayout.Area;
import com.wrights.platform.client.Draw;

/**
 * Everything on a page of the main menu, in the order it is drawn. The same list decides what a click hits,
 * so a button is always where it is seen.
 */
final class MenuParts {
    /** Height of {@link #number}. */
    static final int NUMBER_H = 26;
    static final int ROW_H = 16;
    static final int GOOD = 0xFF6BE58A;
    static final int BAD = 0xFFFF6B6B;
    private static final int STEP = 14;
    /** Item pictures stand out of the flat drawing; text on top of them goes higher. */
    private static final float OVER_ITEMS = 60F;

    interface Painter {
        void paint(HoloDraw draw, Area at, boolean hover);
    }

    /** The mouse on a bar or a picture. {@code start} is true for the press itself. */
    interface Drag {
        void to(double x, double y, boolean start);
    }

    /** A list that can be scrolled. */
    record Scroll(Area view, int content, int now, int step, IntConsumer set) {
    }

    static final class Part {
        private final String id;
        private final Area area;
        @Nullable
        private final Area clip;
        private final Painter painter;
        @Nullable
        private Runnable click;
        @Nullable
        private Drag drag;
        @Nullable
        private Component tip;
        private boolean locked;
        private boolean bright;
        private boolean over;

        private Part(String id, Area area, @Nullable Area clip, Painter painter) {
            this.id = id;
            this.area = area;
            this.clip = clip;
            this.painter = painter;
        }

        String id() {
            return id;
        }

        Area area() {
            return area;
        }

        @Nullable
        Area clip() {
            return clip;
        }

        Painter painter() {
            return painter;
        }

        @Nullable
        Runnable click() {
            return locked ? null : click;
        }

        @Nullable
        Drag drag() {
            return locked ? null : drag;
        }

        @Nullable
        Component tip() {
            return tip;
        }

        boolean locked() {
            return locked;
        }

        boolean bright() {
            return bright;
        }

        /** Lies on another part on purpose, such as a star on a card. */
        boolean over() {
            return over;
        }

        /** It takes the mouse. */
        boolean live() {
            return locked || click != null || drag != null;
        }

        boolean has(double x, double y) {
            return area.has(x, y) && (clip == null || clip.has(x, y));
        }

        Part click(@Nullable Runnable click) {
            this.click = click;
            return this;
        }

        Part drag(Drag drag) {
            this.drag = drag;
            return this;
        }

        Part tip(@Nullable Component tip) {
            if (!locked) {
                this.tip = tip;
            }
            return this;
        }

        /** With a reason it cannot be used, and says why. Null leaves it open. */
        Part lock(@Nullable Component why) {
            if (why != null) {
                locked = true;
                tip = why;
            }
            return this;
        }

        Part onTop() {
            over = true;
            return this;
        }
    }

    private final List<Part> parts = new ArrayList<>();
    private final List<Scroll> scrolls = new ArrayList<>();
    @Nullable
    private Area clip;

    /** The number being typed, or null. It stays while the page is listed again. */
    @Nullable
    private String typing;
    private String text = "";
    @Nullable
    private MenuNumber typed;

    private double mouseX = -1;
    private double mouseY = -1;

    /** Where the mouse is on the canvas, for pages that show something about what is under it. */
    double mouseX() {
        return mouseX;
    }

    double mouseY() {
        return mouseY;
    }

    void mouse(double x, double y) {
        mouseX = x;
        mouseY = y;
    }

    boolean over(Part part) {
        return part.has(mouseX, mouseY);
    }

    List<Part> all() {
        return parts;
    }

    List<Scroll> scrolls() {
        return scrolls;
    }

    void clear() {
        parts.clear();
        scrolls.clear();
        clip = null;
    }

    /** Whether any of it is inside the other. */
    static boolean shows(Area part, Area inside) {
        return part.x() < inside.x() + inside.w() && inside.x() < part.x() + part.w() && part.y() < inside.y() + inside.h() && inside.y() < part.y() + part.h();
    }

    /** What comes after this shows only inside {@code area}. Null shows everything again. */
    void clip(@Nullable Area area) {
        clip = area;
    }

    /** The topmost part that takes the mouse here, or null. */
    @Nullable
    Part at(double x, double y) {
        for (int i = parts.size() - 1; i >= 0; i--) {
            Part part = parts.get(i);
            if (part.live() && part.has(x, y)) {
                return part;
            }
        }
        return null;
    }

    /** What the topmost part here has to say, also when it cannot be clicked. */
    @Nullable
    Component tipAt(double x, double y) {
        for (int i = parts.size() - 1; i >= 0; i--) {
            Part part = parts.get(i);
            if (part.has(x, y) && (part.tip() != null || part.live())) {
                return part.tip();
            }
        }
        return null;
    }

    Part add(String id, Area area, Painter painter) {
        Part part = new Part(id, area, clip, painter);
        parts.add(part);
        return part;
    }

    /** Takes over what is listed in {@code over}, and draws it that much nearer. It lies on top of what is here. */
    void lifted(MenuParts over, float up) {
        scrolls.addAll(over.scrolls);
        for (Part part : over.parts) {
            clip = part.clip;
            Part here = add(part.id, part.area, (draw, at, hover) -> {
                Draw.flush(draw.graphics);
                Draw.push(draw.graphics);
                Draw.move(draw.graphics, 0F, 0F, up);
                part.painter.paint(draw, at, hover);
                Draw.flush(draw.graphics);
                Draw.pop(draw.graphics);
            });
            here.click = part.click;
            here.tip = part.tip;
            here.locked = part.locked;
            here.bright = part.bright;
            here.over = true;
        }
        clip = null;
    }

    Part text(Area area, Component text, float scale, int color) {
        return add("text", area, (draw, at, hover) -> draw.text(text, at.x(), at.y(), at.w(), scale, color));
    }

    /** A name of any length. A long one is cut instead of getting too small to read. */
    Part name(Area area, String text, float scale, int color) {
        return name(area, Component.literal(text), scale, color);
    }

    Part name(Area area, Component text, float scale, int color) {
        return add("text", area, (draw, at, hover) -> draw.text(draw.cut(text.getString(), at.w(), scale), at.x(), at.y(), at.w(), scale, color));
    }

    Part centered(Area area, Component text, float scale, int color) {
        return add("text", area, (draw, at, hover) -> draw.centered(text, at.x() + at.w() / 2F, at.y(), at.w(), scale, color));
    }

    /** Text over as many lines as fit in the area. */
    Part wrapped(Area area, Component text, float scale, int color) {
        return wrapped(area, List.of(text), scale, color);
    }

    /** The first of these that there is room for. When even the last one is too long it ends with dots. */
    Part wrapped(Area area, List<Component> texts, float scale, int color) {
        return add("text", area, (draw, at, hover) -> {
            int wide = Math.max(10, (int) (at.w() / scale));
            int most = Math.max(1, 1 + (int) ((at.h() + 0.5F - 8 * scale) / (10 * scale)));
            Component text = texts.stream().filter(one -> draw.font.split(one, wide).size() <= most).findFirst().orElse(texts.getLast());
            var lines = draw.font.split(text, wide);
            for (int i = 0; i < Math.min(most, lines.size()); i++) {
                var line = lines.get(i);
                float y = at.y() + i * 10 * scale;
                if (i == most - 1 && lines.size() > most) {
                    int dots = draw.font.width("...");
                    line = shorter(draw.font, line, wide - dots);
                    draw.line(Component.literal("...").getVisualOrderText(), at.x() + Math.min(draw.font.width(line), wide - dots) * scale, y, scale, color);
                }
                draw.line(line, at.x(), y, scale, color);
            }
        });
    }

    /** As much of the line as is so wide. */
    private static net.minecraft.util.FormattedCharSequence shorter(net.minecraft.client.gui.Font font, net.minecraft.util.FormattedCharSequence line, int wide) {
        return out -> {
            float[] used = new float[1];
            return line.accept((place, style, letter) -> {
                used[0] += font.width(net.minecraft.util.FormattedCharSequence.codepoint(letter, style));
                return used[0] > wide || out.accept(place, style, letter);
            });
        };
    }

    Part panel(Area area, int edge) {
        return add("panel", area, (draw, at, hover) -> draw.framed(at.x(), at.y(), at.w(), at.h(), 3,
                HoloStyle.PANEL_TOP, HoloStyle.PANEL_BOTTOM, edge));
    }

    /** A dark button; {@code on} lights it. A locked one is grey with a padlock. */
    Part button(String id, Area area, Component label, boolean on, Runnable click) {
        Part[] self = new Part[1];
        self[0] = add(id, area, (draw, at, hover) -> {
            boolean locked = self[0].locked();
            draw.button(at.x(), at.y(), at.w(), at.h(), on && !locked, hover && !locked);
            int side = locked ? 11 : 0;
            if (locked) {
                draw.lock(at.x() + 4, at.y() + at.h() / 2F - 4);
            }
            draw.centered(label, at.x() + (at.w() + side) / 2F, at.y() + at.h() / 2F - 4, at.w() - 6 - side, 1F,
                    locked ? HoloStyle.MUTED : HoloStyle.TEXT);
        }).click(click);
        return self[0];
    }

    /** The bright button. A page has one at most. */
    Part bright(String id, Area area, Component label, Runnable click) {
        Part[] self = new Part[1];
        self[0] = add(id, area, (draw, at, hover) -> {
            if (self[0].locked()) {
                draw.button(at.x(), at.y(), at.w(), at.h(), false, false);
                draw.lock(at.x() + 6, at.y() + at.h() / 2F - 4);
                draw.centered(label, at.x() + at.w() / 2F + 6, at.y() + at.h() / 2F - 5, at.w() - 26, 1.25F, HoloStyle.MUTED);
                return;
            }
            draw.bright(at.x(), at.y(), at.w(), at.h(), hover);
            draw.centered(label, at.x() + at.w() / 2F, at.y() + at.h() / 2F - 5, at.w() - 10, 1.25F, HoloStyle.DARK_TEXT);
        }).click(click);
        self[0].bright = true;
        return self[0];
    }

    /** A small button with a hologram picture over its name. */
    Part tile(String id, Area area, String icon, Component label, boolean on, Runnable click) {
        Part[] self = new Part[1];
        self[0] = add(id, area, (draw, at, hover) -> {
            boolean locked = self[0].locked();
            draw.button(at.x(), at.y(), at.w(), at.h(), on && !locked, hover && !locked);
            float w = Math.min(at.w() - 6, (at.h() - 14) * 112F / 92F);
            float h = w * 92F / 112F;
            draw.icon(icon + (locked ? "_g" : "_c"), at.x() + (at.w() - w) / 2F, at.y() + 2 + (at.h() - 13 - h) / 2F, w, h, on ? 1.3F : 1F);
            if (locked) {
                draw.lock(at.x() + at.w() - 10, at.y() + 4);
            }
            draw.centered(label, at.x() + at.w() / 2F, at.y() + at.h() - 10, at.w() - 4, 0.8F, locked ? HoloStyle.MUTED : HoloStyle.TEXT);
        }).click(click);
        return self[0];
    }

    /** A platform with its hologram and its name below, like in the Shift menu. {@code phase} keeps neighbours from moving as one. */
    Part platform(String id, int x, int y, int r, float iconScale, String icon, Component label, float nameScale, int room, boolean on,
            int phase, Runnable click) {
        int up = Math.round(56 * iconScale);
        int down = Math.round(r * HoldMenuLayout.SQUASH) + 7 + Math.round(9 * nameScale);
        int half = Math.max(r, room / 2);
        Part[] self = new Part[1];
        self[0] = add(id, new Area(x - half, y - up, half * 2, up + down), (draw, at, hover) -> {
            boolean locked = self[0].locked();
            boolean lit = !locked && (on || hover);
            draw.platform(x, y, r, lit, locked);
            draw.hologram(icon, x, y, iconScale, lit, locked, phase);
            float nameY = y + r * HoldMenuLayout.SQUASH + 7;
            if (locked) {
                float wide = Math.min(room - 11, draw.font.width(label) * nameScale);
                draw.lock(x - (wide + 11) / 2, nameY);
                draw.text(label, x - (wide + 11) / 2 + 11, nameY, wide, nameScale, HoloStyle.MUTED);
            } else {
                draw.centered(label, x, nameY, room, nameScale, lit ? HoloStyle.TEXT : HoloStyle.LIGHT_CYAN);
            }
        }).click(click);
        return self[0];
    }

    /** A line that turns something on and off. */
    Part toggle(String id, Area area, Component label, boolean on, Runnable click) {
        Part[] self = new Part[1];
        self[0] = add(id, area, (draw, at, hover) -> {
            boolean locked = self[0].locked();
            float y = at.y() + (at.h() - 10) / 2F;
            draw.framed(at.x(), y, 20, 10, 2, on && !locked ? HoloStyle.ON_FILL : HoloStyle.PANEL_TOP,
                    on && !locked ? HoloStyle.ON_FILL : HoloStyle.PANEL_BOTTOM, hover && !locked ? HoloStyle.LIGHT_CYAN : on && !locked ? HoloStyle.CYAN : HoloStyle.EDGE);
            draw.rect(on ? at.x() + 11 : at.x() + 2, y + 2, 7, 6, locked ? HoloStyle.INNER_EDGE : on ? HoloStyle.CYAN : HoloStyle.MUTED);
            if (locked) {
                draw.lock(at.x() + at.w() - 9, y + 1);
            }
            draw.text(label, at.x() + 25, y + 1, at.w() - (locked ? 36 : 25), 0.9F, locked ? HoloStyle.MUTED : HoloStyle.TEXT);
        }).click(click);
        return self[0];
    }

    /** Buttons side by side, one of them on. */
    void choice(String id, Area area, int on, IntConsumer pick, Component... labels) {
        List<Area> places = QuickEditLayout.split(area, labels.length, 3);
        for (int i = 0; i < labels.length; i++) {
            int index = i;
            button(id + "/" + i, places.get(i), labels[i], i == on, () -> pick.accept(index));
        }
    }

    /** Name and value over a line with minus, a bar and plus. */
    void number(int x, int y, int w, MenuNumber number) {
        boolean open = number.id().equals(typing);
        MutableComponent label = Component.translatable(number.labelKey());
        Component tip = number.tipKey() == null ? null : Component.translatable(number.tipKey());
        int wide = number.shown() == null ? 38 : Math.min(100, w / 2);
        text(new Area(x, y, w - wide - 4, 9), label, 0.9F, HoloStyle.LIGHT_CYAN).tip(tip);
        if (number.shown() != null) {
            Component value = number.shown().apply(number.value().getAsInt());
            add(number.id() + "/value", new Area(x + w - wide, y - 2, wide, 11), (draw, at, hover) -> {
                float room = Math.min(at.w() - 3, draw.font.width(value));
                draw.text(value, at.x() + at.w() - 3 - room, at.y() + 2, room, 1F, HoloStyle.TEXT);
            }).tip(tip);
        } else {
            typed(number, new Area(x + w - 38, y - 2, 38, 11), open);
        }
        int line = y + 11;
        button(number.id() + "/less", new Area(x, line, STEP, STEP), Component.literal("-"), false,
                () -> number.put(number.value().getAsInt() - WrightsUi.nudgeStep())).tip(tip);
        Area bar = new Area(x + STEP + 4, line, w - STEP * 2 - 8, STEP);
        add(number.id() + "/bar", bar, (draw, at, hover) -> {
            int segments = Math.max(8, at.w() / 6);
            float value = number.max() == number.min() ? 1F
                    : (number.value().getAsInt() - number.min()) / (float) (number.max() - number.min());
            draw.bar(at.x(), at.y() + 3, at.w(), 8, segments, Math.max(value, 0.5F / segments), hover ? HoloStyle.LIGHT_CYAN : HoloStyle.CYAN);
        }).drag((mouseX, mouseY, start) -> number.put(valueAt(bar, mouseX, number.min(), number.max()))).tip(tip);
        button(number.id() + "/more", new Area(x + w - STEP, line, STEP, STEP), Component.literal("+"), false,
                () -> number.put(number.value().getAsInt() + WrightsUi.nudgeStep())).tip(tip);
    }

    /** The number itself. A click starts typing. */
    private void typed(MenuNumber number, Area place, boolean open) {
        add(number.id() + "/value", place, (draw, at, hover) -> {
            String shown = open ? text + "_" : WrightsUi.count(number.value().getAsInt());
            if (open || hover) {
                draw.framed(at.x(), at.y(), at.w(), at.h(), 2, HoloStyle.PANEL_BOTTOM, HoloStyle.PANEL_BOTTOM, open ? HoloStyle.CYAN : HoloStyle.EDGE);
            }
            Component value = Component.literal(shown);
            float wide = Math.min(at.w() - 6, draw.font.width(value));
            draw.text(value, at.x() + at.w() - 3 - wide, at.y() + 2, wide, 1F, HoloStyle.TEXT);
        }).click(() -> type(number)).tip(Component.translatable("menu.wrights.type_number"));
    }

    /** A number alone in a row, to type or to step with minus and plus beside it. It is 94 wide and 20 high. */
    void count(int x, int y, MenuNumber number, int step) {
        boolean open = number.id().equals(typing);
        button(number.id() + "/less", new Area(x, y, 20, 20), Component.literal("-"), false, () -> number.put(number.value().getAsInt() - step));
        add(number.id() + "/value", new Area(x + 22, y, 50, 20), (draw, at, hover) -> {
            draw.framed(at.x(), at.y(), at.w(), at.h(), 2, HoloStyle.PANEL_BOTTOM, HoloStyle.PANEL_BOTTOM, open ? HoloStyle.CYAN : hover ? HoloStyle.LIGHT_CYAN : HoloStyle.EDGE);
            draw.centered(Component.literal(open ? text + "_" : WrightsUi.count(number.value().getAsInt())), at.x() + at.w() / 2F, at.y() + 6, at.w() - 4, 1F, HoloStyle.TEXT);
        }).click(() -> type(number)).tip(Component.translatable("menu.wrights.type_number"));
        button(number.id() + "/more", new Area(x + 74, y, 20, 20), Component.literal("+"), false, () -> number.put(number.value().getAsInt() + step));
    }

    /** The same for a line in a list: as high and wide as {@code at}, with the number in {@code color}. */
    void small(Area at, MenuNumber number, int step, int color, @Nullable Component tip) {
        boolean open = number.id().equals(typing);
        int side = at.h();
        button(number.id() + "/less", new Area(at.x(), at.y(), side, at.h()), Component.literal("-"), false, () -> number.put(number.value().getAsInt() - step)).tip(tip);
        add(number.id() + "/value", new Area(at.x() + side + 1, at.y(), at.w() - 2 * side - 2, at.h()), (draw, place, hover) -> {
            draw.framed(place.x(), place.y(), place.w(), place.h(), 2, HoloStyle.PANEL_BOTTOM, HoloStyle.PANEL_BOTTOM, open ? HoloStyle.CYAN : hover ? HoloStyle.LIGHT_CYAN : HoloStyle.EDGE);
            draw.centered(Component.literal(open ? text + "_" : Integer.toString(number.value().getAsInt())), place.x() + place.w() / 2F, place.y() + place.h() / 2F - 3.5F, place.w() - 4, 0.9F, open ? HoloStyle.TEXT : color);
        }).click(() -> type(number)).tip(tip == null ? Component.translatable("menu.wrights.type_number") : tip.copy().append("\n").append(Component.translatable("menu.wrights.type_number")));
        button(number.id() + "/more", new Area(at.x() + at.w() - side, at.y(), side, at.h()), Component.literal("+"), false, () -> number.put(number.value().getAsInt() + step)).tip(tip);
    }

    /** A list that can be longer than its place: call this, then add what is in it, then {@code clip(null)}. */
    void scroll(Area view, int content, int now, int step, IntConsumer set) {
        scrolls.add(new Scroll(view, content, now, step, set));
        if (content > view.h()) {
            Area track = new Area(view.x() + view.w() + 1, view.y(), 5, view.h());
            int most = content - view.h();
            int thumb = Math.max(10, view.h() * view.h() / content);
            add("scroll", track, (draw, at, hover) -> {
                draw.rect(at.x() + 1, at.y(), 2, at.h(), HoloStyle.BAR_OFF);
                draw.rect(at.x() + 1, at.y() + (at.h() - thumb) * Math.min(now, most) / (float) most, 2, thumb, hover ? HoloStyle.LIGHT_CYAN : HoloStyle.CYAN);
            }).drag((x, y, start) -> set.accept(Mth.clamp(
                    (int) Math.round((y - track.y() - thumb / 2.0) * most / Math.max(1, track.h() - thumb)), 0, most)));
        }
        clip = view;
    }

    // ------------------------------------------------------------------ typing a number

    boolean typing() {
        return typing != null;
    }

    private void type(MenuNumber number) {
        finishTyping();
        typing = number.id();
        typed = number;
        text = "";
    }

    void finishTyping() {
        if (typed != null) {
            typed.put(typed(text, typed.min(), typed.max(), typed.value().getAsInt()));
        }
        dropTyping();
    }

    void dropTyping() {
        typing = null;
        typed = null;
        text = "";
    }

    void erase() {
        if (!text.isEmpty()) {
            text = text.substring(0, text.length() - 1);
        }
    }

    void write(char letter) {
        if (text.length() < 6 && (letter >= '0' && letter <= '9' || letter == '-' && text.isEmpty() && typed != null && typed.min() < 0)) {
            text += letter;
        }
    }

    /** How wide a text is. A unit test has no game and no font, and gets a usual width. */
    static int wide(Component text) {
        net.minecraft.client.Minecraft game = net.minecraft.client.Minecraft.getInstance();
        return game == null ? 50 : game.font.width(text);
    }

    static int typed(String text, int min, int max, int old) {
        try {
            return Mth.clamp(Integer.parseInt(text), min, max);
        } catch (NumberFormatException nothing) {
            return old;
        }
    }

    /** The value of the place under the mouse on a bar. */
    static int valueAt(Area bar, double x, int min, int max) {
        return Mth.clamp(min + (int) Math.round((x - bar.x()) * (max - min) / Math.max(1, bar.w() - 1)), min, max);
    }

    static int scrolled(int now, double wheel, int step, int content, int view) {
        return Mth.clamp(now - (int) Math.signum(wheel) * step, 0, Math.max(0, content - view));
    }

    /** Draws on top of item pictures. */
    static void overItems(HoloDraw draw, Runnable paint) {
        Draw.flush(draw.graphics);
        Draw.push(draw.graphics);
        Draw.move(draw.graphics, 0F, 0F, OVER_ITEMS);
        paint.run();
        Draw.flush(draw.graphics);
        Draw.pop(draw.graphics);
    }
}
