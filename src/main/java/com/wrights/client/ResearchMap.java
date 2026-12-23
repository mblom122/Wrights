package com.wrights.client;

import java.util.List;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import com.wrights.client.QuickEditLayout.Area;
import com.wrights.client.ResearchMapLayout.Box;
import com.wrights.client.ResearchMapRules.Look;
import com.wrights.client.ResearchMapRules.Wait;
import com.wrights.drone.WrightTier;
import com.wrights.research.Ages;
import com.wrights.research.Research;
import com.wrights.research.ResearchNode;
import com.wrights.research.ResearchNode.Branch;

/**
 * The map on the lab's screen: the lab in the middle, a ring for each age and a slice for each category.
 * It shows either all of it, with a small hexagon for each project, or one slice close up with names.
 */
final class ResearchMap {
    private static final int SPACE = 0xFF060C13;
    private static final int GRID = 0xFF0F2A35;
    static final int OUTLINE = 0xC0040810;
    private static final int WARNING = 0xFFFFA62B;
    private static final int READY = 0xFFF4FBFF;
    private static final int DARK = 0xFF16222E;
    /** From this zoom on projects have names and pictures. In between is only passed in a flight. */
    private static final double NEAR = 0.6;
    /** Lifts what a slice opens on above the buttons at the bottom of the map. */
    private static final double BUTTON_ROW = 24;
    private static final float R = (float) ResearchMapLayout.R;
    private static final float R_SELECTED = 24;
    /** Slices that are not looked at. */
    private static final float DIM = 0.2F;
    /** How strong a slice's colour is in each ring, in ages reached and in ages to come. */
    private static final float[] REACHED = {0.34F, 0.22F, 0.18F, 0.15F, 0.13F};
    private static final float[] TO_COME = {0.10F, 0.10F, 0.08F, 0.06F, 0.05F};
    /** Names go over the pictures, which stand up to 60 out of the screen. */
    private static final float OVER_ITEMS = 70;
    /** How far outside a slice its view can be dragged. */
    private static final double AROUND = 60;

    private static final Branch[] BRANCHES = Branch.values();
    private static final ResearchNode[] NODES = ResearchNode.values();

    private final ResearchMapLayout places = ResearchMapLayout.build(List.of(NODES));
    private final MapView view = new MapView();
    private Area area = new Area(0, 0, 1, 1);
    /** The slice looked at, or null for the whole map. */
    @Nullable
    private Branch slice;
    private double wheel;

    static int color(Branch branch) {
        return switch (branch) {
            case CONTROLLER -> 0xFF5B9DFF;
            case WRIGHTS -> 0xFF22E0F2;
            case DIGGING -> 0xFF7BE08A;
            case PORTS -> 0xFFFF8FC0;
        };
    }

    // ------------------------------------------------------------------ where it is looked at

    void place(Area map, double pixel) {
        area = map;
        view.pixel(pixel);
        view.place(map.x(), map.y(), map.w(), map.h());
        if (slice == null) {
            showAll(true);
        }
    }

    @Nullable
    Branch slice() {
        return slice;
    }

    boolean whole() {
        return slice == null;
    }

    void showAll(boolean atOnce) {
        slice = null;
        view.keepIn(places.bounds());
        go(0, 0, view.fit(places.bounds()), atOnce);
    }

    /** Close up on a slice, with that point of the map in the middle. */
    void open(Branch branch, double x, double y, boolean atOnce) {
        double zoom = slice == null || view.zoom() < NEAR ? MapView.STEPS[0] : MapView.step(view.zoom() - 0.01, true);
        slice = branch;
        var part = places.slice(branch);
        view.keepIn(new ResearchMapLayout.Bounds(part.left() - AROUND, part.top() - AROUND, part.right() + AROUND, part.bottom() + AROUND));
        go(x, y, zoom, atOnce);
    }

    /** Close up on a project, {@code aside} screen units left of the middle to make room for its card. */
    void open(ResearchNode node, double aside, boolean atOnce) {
        var at = places.at(node);
        open(node.branch(), at.x() + aside, at.y(), atOnce);
    }

    /** Close up on what there is to do in a slice, or else on what is nearest the lab. */
    void open(Branch branch, ResearchMapRules rules, boolean atOnce) {
        int age = Ages.LAST + 1;
        for (int pass = 0; pass < 2 && age > Ages.LAST; pass++) {
            for (ResearchNode node : NODES) {
                if (node.branch() == branch && (pass == 1 || rules.ready(node) || node == rules.target())) {
                    age = Math.min(age, node.age());
                }
            }
        }
        double x = 0;
        double y = 0;
        int count = 0;
        for (ResearchNode node : NODES) {
            if (node.branch() == branch && node.age() == age) {
                x += places.at(node).x();
                y += places.at(node).y();
                count++;
            }
        }
        open(branch, x / Math.max(1, count), y / Math.max(1, count) + BUTTON_ROW, atOnce);
    }

    private void go(double x, double y, double zoom, boolean atOnce) {
        if (atOnce) {
            view.jumpTo(x, y, zoom);
        } else {
            view.flyTo(x, y, zoom);
        }
    }

    void tick(double seconds) {
        view.tick(seconds);
    }

    void drag(double x, double y) {
        if (slice != null) {
            view.pan(x, y);
        }
    }

    /** One step closer or further away. The last step away shows the whole map. */
    void zoom(boolean closer, double mouseX, double mouseY) {
        if (view.flying()) {
            return;
        }
        if (slice == null) {
            if (closer) {
                open(sliceAt(mouseX, mouseY), view.toMapX(mouseX), view.toMapY(mouseY), false);
            }
            return;
        }
        double next = MapView.step(view.zoom(), closer);
        if (next != view.zoom()) {
            view.zoom(next, mouseX, mouseY);
        } else if (!closer) {
            showAll(false);
        }
    }

    void wheel(double turned, double mouseX, double mouseY) {
        // A touchpad turns it a little at a time.
        wheel = wheel * turned < 0 ? turned : wheel + turned;
        if (Math.abs(wheel) >= 1) {
            boolean closer = wheel > 0;
            wheel = 0;
            zoom(closer, mouseX, mouseY);
        }
    }

    Branch sliceAt(double mouseX, double mouseY) {
        boolean left = view.toMapX(mouseX) < 0;
        boolean up = view.toMapY(mouseY) < 0;
        for (Branch branch : BRANCHES) {
            if (ResearchMapLayout.left(branch) == left && ResearchMapLayout.up(branch) == up) {
                return branch;
            }
        }
        return Branch.CONTROLLER;
    }

    /** Whether the mouse is on the map itself and not in the dark around it. */
    boolean on(double mouseX, double mouseY) {
        return places.ring(Ages.LAST).has(view.toMapX(mouseX), view.toMapY(mouseY));
    }

    @Nullable
    ResearchNode nodeAt(double mouseX, double mouseY) {
        ResearchNode best = null;
        double nearest = Double.MAX_VALUE;
        boolean near = view.zoom() >= NEAR;
        for (ResearchNode node : NODES) {
            double dx = mouseX - sx(node);
            double dy = mouseY - sy(node);
            double away = Math.hypot(dx, dy);
            // The platform, and the picture that stands on it.
            boolean on = near ? Math.abs(dx) <= (R + 3) * view.zoom() && dy >= -30 * view.zoom() && dy <= 13 * view.zoom() : away <= 7;
            if (on && away < nearest) {
                best = node;
                nearest = away;
            }
        }
        return best;
    }

    float sx(ResearchNode node) {
        return (float) view.toScreenX(places.at(node).x());
    }

    float sy(ResearchNode node) {
        return (float) view.toScreenY(places.at(node).y());
    }

    float selectedRadius() {
        return R_SELECTED * (float) view.zoom();
    }

    // ------------------------------------------------------------------ drawing

    /** @param fresh projects that just opened, to point out */
    void draw(HoloDraw draw, ResearchLabScreen screen, ResearchMapRules rules, ItemStack lab, @Nullable ResearchNode selected,
            @Nullable ResearchNode over, @Nullable Branch overSlice, List<ResearchNode> fresh, long now) {
        GuiGraphics graphics = draw.graphics;
        screen.clip(graphics, area);
        draw.rect(area.x(), area.y(), area.w(), area.h(), SPACE);
        float x = (float) view.toScreenX(0);
        float y = (float) view.toScreenY(0);
        float zoom = (float) view.zoom();
        boolean near = zoom >= NEAR;
        if (near) {
            for (float at = area.x() + (float) Math.IEEEremainder(x - area.x(), 14); at < area.x() + area.w(); at += 14) {
                draw.rect(at, area.y(), 1, area.h(), GRID);
            }
            for (float at = area.y() + (float) Math.IEEEremainder(y - area.y(), 14); at < area.y() + area.h(); at += 14) {
                draw.rect(area.x(), at, area.w(), 1, GRID);
            }
        }
        for (Branch branch : BRANCHES) {
            draw.fade = light(branch);
            slice(draw, branch, x, y, zoom, rules.age(), slice == null && branch == overSlice);
        }
        draw.fade = 1F;
        for (var line : places.lines()) {
            line(draw, rules, ResearchNode.byId(line.from()), ResearchNode.byId(line.to()), selected, over, near, now);
        }
        draw.fade = 1F;
        graphics.flush();

        if (near) {
            draw.platform(x, y, R_SELECTED * zoom, false, false);
            draw.item(lab, x, y - 9 * zoom, 30 * zoom);
        } else {
            draw.hexagon(x, y, 6.5F, HoloStyle.PANEL_SOLID, HoloStyle.CYAN);
            draw.item(lab, x, y, 9);
        }
        for (ResearchNode node : NODES) {
            float nx = sx(node);
            float ny = sy(node);
            float reach = 60 * zoom;
            if (nx < area.x() - reach || nx > area.x() + area.w() + reach || ny < area.y() - reach || ny > area.y() + area.h() + reach) {
                continue;
            }
            draw.fade = light(node.branch());
            if (near) {
                project(draw, screen, rules, node, nx, ny, zoom, node == selected, node == over, fresh.contains(node), now);
            } else {
                hexagon(draw, rules, node, nx, ny, zoom, node == over, fresh.contains(node));
            }
        }
        draw.fade = 1F;
        graphics.flush();
        graphics.pose().pushPose();
        graphics.pose().translate(0F, 0F, OVER_ITEMS);
        ageNames(draw, rules, x, y, zoom, near);
        if (near) {
            label(draw, lab.getHoverName(), x, y + 15 * zoom, 90 * zoom, zoom, HoloStyle.LIGHT_CYAN);
            for (ResearchNode node : NODES) {
                if (light(node.branch()) == 1F && rules.look(node) != Look.UNKNOWN) {
                    name(draw, screen, rules, node, zoom);
                }
            }
        }
        graphics.flush();
        graphics.pose().popPose();
        graphics.disableScissor();
    }

    private float light(Branch branch) {
        return slice == null || slice == branch ? 1F : DIM;
    }

    private void slice(HoloDraw draw, Branch branch, float x, float y, float zoom, int age, boolean hover) {
        float sideX = ResearchMapLayout.left(branch) ? -1 : 1;
        float sideY = ResearchMapLayout.up(branch) ? -1 : 1;
        float gap = zoom >= NEAR ? 4 : 1.5F;
        float cx = x + sideX * gap;
        float cy = y + sideY * gap;
        int color = color(branch);
        float innerX = 0;
        float innerY = 0;
        for (int i = Ages.FIRST; i <= Ages.LAST; i++) {
            float rx = (float) places.ring(i).rx() * zoom - gap;
            float ry = (float) places.ring(i).ry() * zoom - gap;
            boolean reached = i <= age;
            float strength = (reached ? REACHED : TO_COME)[i - 1] * (hover ? 1.4F : 1F);
            draw.quarterBand(cx, cy, sideX * rx, sideY * ry, sideX * innerX, sideY * innerY, HoloDraw.alpha(color, strength));
            boolean edge = i == Ages.LAST;
            draw.quarterArc(cx, cy, sideX * rx, sideY * ry, edge ? 1.5F : 1F, !reached && !edge, HoloDraw.alpha(color, edge ? hover ? 1F : 0.8F : reached ? 0.6F : 0.35F));
            innerX = rx;
            innerY = ry;
        }
        int side = HoloDraw.alpha(color, hover ? 1F : 0.8F);
        draw.line(cx, cy, cx + sideX * innerX, cy, 1.5F, side);
        draw.line(cx, cy, cx, cy + sideY * innerY, 1.5F, side);
    }

    /** Thin and calm, but for the lines of the project the player looks at. */
    private void line(HoloDraw draw, ResearchMapRules rules, ResearchNode need, ResearchNode node, @Nullable ResearchNode selected,
            @Nullable ResearchNode over, boolean near, long now) {
        boolean lit = near && (node == selected || need == selected || node == over || need == over);
        boolean done = node.done(rules.mask());
        int color = HoloDraw.alpha(color(node.branch()), lit ? 1F : done ? 0.5F : 0.3F);
        draw.fade = light(node.branch());
        float width = lit ? 2F : near ? 1F : 0.7F;
        if (done || !near) {
            draw.line(sx(need), sy(need), sx(node), sy(node), width, color);
        } else {
            boolean working = lit && node == rules.target() && rules.waits() == Wait.NOTHING;
            draw.dashes(sx(need), sy(need), sx(node), sy(node), width, 5, working ? now % 1000 / 100F : 0, color);
        }
    }

    /** From far away: filled when researched, white when it can be started, dark when it comes later. */
    private static void hexagon(HoloDraw draw, ResearchMapRules rules, ResearchNode node, float x, float y, float zoom, boolean hover, boolean fresh) {
        float r = Math.clamp(R * zoom, 4F, 12F);
        int color = color(node.branch());
        boolean running = node == rules.target();
        if (fresh || running || hover) {
            draw.halo(x, y, r * 1.2F, fresh ? AgePage.GOOD : HoloStyle.LIGHT_CYAN, 0.7F);
        }
        int fill = node.done(rules.mask()) ? color : running || rules.ready(node) ? READY : DARK;
        draw.hexagon(x, y, r, fill, fill == DARK ? HoloDraw.alpha(color, 0.55F) : fill);
    }

    private void project(HoloDraw draw, ResearchLabScreen screen, ResearchMapRules rules, ResearchNode node, float x, float y, float zoom,
            boolean on, boolean hover, boolean fresh, long now) {
        Look look = rules.look(node);
        boolean unknown = look == Look.UNKNOWN;
        boolean lit = light(node.branch()) == 1F;
        float r = (on ? R_SELECTED : unknown ? R * 0.75F : R) * zoom;
        if (fresh) {
            draw.halo(x, y, r, AgePage.GOOD, 0.6F + 0.3F * (float) Math.sin(now / 180.0));
        } else if (hover && !on) {
            draw.halo(x, y, r, HoloStyle.LIGHT_CYAN, 0.45F);
        }
        draw.platform(x, y, r, on, unknown || look == Look.LATER);
        if (!on && look != Look.OPEN && !unknown) {
            int color = color(node.branch());
            draw.rim(x, y, r, look == Look.RUNNING ? HoloStyle.LIGHT_CYAN : HoloDraw.alpha(color, look == Look.FOUND ? 0.8F : 0.35F));
        }
        draw.graphics.flush();
        if (unknown) {
            over(draw, () -> draw.centered(Component.literal("?"), x, y - 6 * zoom, 30, 1.5F * zoom, on ? HoloStyle.TEXT : HoloStyle.MUTED));
            return;
        }
        if (!lit) {
            draw.graphics.setColor(DIM, DIM, DIM, 1F);
        }
        screen.picture(draw, node, x, y - r * 0.5F, r * 1.75F, on, look == Look.LATER);
        draw.graphics.flush();
        draw.graphics.setColor(1F, 1F, 1F, 1F);
        if (lit) {
            over(draw, () -> marks(draw, rules, node, look, x, y, zoom));
        }
    }

    private static void marks(HoloDraw draw, ResearchMapRules rules, ResearchNode node, Look look, float x, float y, float zoom) {
        if (look == Look.FOUND || look == Look.LATER) {
            Box at = MapMarks.state(x, y, zoom);
            float left = (float) at.left();
            float top = (float) at.top();
            float size = (float) at.w();
            draw.framed(left, top, size, size, 2, HoloStyle.PANEL_SOLID, HoloStyle.PANEL_SOLID, look == Look.FOUND ? AgePage.GOOD : HoloStyle.EDGE);
            draw.graphics.flush();
            if (look == Look.FOUND) {
                draw.tick(left + size / 2 - 4.5F, top + size / 2 - 3.5F, AgePage.GOOD);
            } else {
                draw.lock(left + size / 2 - 3.5F, top + size / 2 - 3.5F);
            }
        }
        int queued = rules.queue().indexOf(node) + 1;
        if (queued > 0) {
            Box at = MapMarks.queue(x, y, zoom);
            draw.framed((float) at.left(), (float) at.top(), (float) at.w(), (float) at.h(), 2, HoloStyle.ON_FILL, HoloStyle.ON_FILL, HoloStyle.CYAN);
            draw.graphics.flush();
            draw.centered(Component.literal(String.valueOf(queued)), (float) (at.left() + at.w() / 2), (float) at.top() + 2 * zoom, 10 * zoom, 0.85F * zoom, HoloStyle.TEXT);
        }
    }

    private void name(HoloDraw draw, ResearchLabScreen screen, ResearchMapRules rules, ResearchNode node, float zoom) {
        Component name = Research.name(node);
        Look look = rules.look(node);
        Box at = MapMarks.name(sx(node), sy(node), zoom, draw.font.width(name));
        float left = (float) at.left();
        float top = (float) at.top();
        float side = (float) MapMarks.SIDE * zoom;
        draw.box(left, top, (float) at.w(), (float) at.h(), 2, OUTLINE, OUTLINE);
        draw.graphics.flush();
        int color = look == Look.LATER ? HoloStyle.MUTED : look == Look.FOUND ? HoloStyle.LIGHT_CYAN : HoloStyle.TEXT;
        draw.text(name, left + side, top + (float) MapMarks.RIM * zoom, (float) at.w() - 2 * side + 0.01F, MapMarks.SCALE * zoom, color);
        if (look == Look.RUNNING) {
            draw.bar(sx(node) - 20 * zoom, (float) at.bottom() + 1.5F * zoom, 40 * zoom, 3 * zoom, 8, screen.progressOf(node),
                    rules.waits() == Wait.NOTHING ? HoloStyle.CYAN : WARNING);
        }
    }

    /** Down the middle on the whole map, and along the level side of a slice. */
    private void ageNames(HoloDraw draw, ResearchMapRules rules, float x, float y, float zoom, boolean near) {
        for (int age = Ages.FIRST; age <= Ages.LAST; age++) {
            int color = HoloDraw.alpha(Ages.color(age), age <= rules.age() ? 1F : 0.65F);
            float row = (float) places.row(age) * zoom;
            if (!near) {
                label(draw, Component.translatable(WrightTier.nameKey(age)), x, y + row * (float) ResearchMapLayout.FLAT - 2.5F, 2 * ageHalf(zoom) - 6, 0.6F, color);
            } else if (slice != null) {
                label(draw, Component.translatable(Ages.nameKey(age)), x + (ResearchMapLayout.left(slice) ? -row : row),
                        y + (ResearchMapLayout.up(slice) ? -14 : 6) * zoom, 60 * zoom, 0.85F * zoom, color);
            }
        }
    }

    /** Half the width of an age's name down the middle of the whole map. In a small window the names are smaller. */
    static float ageHalf(double zoom) {
        return (float) Math.min(16, ResearchMapLayout.AGE_COLUMN_HALF * zoom - 5);
    }

    /** Text on a dark strip, with its middle at x. */
    static void label(HoloDraw draw, Component text, float x, float y, float room, float scale, int color) {
        float width = Math.min(room, draw.font.width(text) * scale);
        draw.box(x - width / 2 - 3, y - 1.5F, width + 6, 8 * scale + 3, 2, OUTLINE, OUTLINE);
        draw.graphics.flush();
        draw.centered(text, x, y, room, scale, color);
    }

    private static void over(HoloDraw draw, Runnable what) {
        draw.graphics.pose().pushPose();
        draw.graphics.pose().translate(0F, 0F, OVER_ITEMS);
        what.run();
        draw.graphics.flush();
        draw.graphics.pose().popPose();
    }
}
