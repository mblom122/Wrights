package com.wrights.client;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import org.jetbrains.annotations.Nullable;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import com.wrights.WrightsClientConfig;
import com.wrights.client.QuickEditLayout.Area;
import com.wrights.client.ResearchMapLayout.Box;
import com.wrights.client.ResearchMapRules.Look;
import com.wrights.drone.WrightTier;
import com.wrights.platform.client.Draw;
import com.wrights.research.Ages;
import com.wrights.research.Research;
import com.wrights.research.LabTeam.Wait;
import com.wrights.research.ResearchNode;
import com.wrights.research.ResearchNode.Branch;

/**
 * The map on the lab's screen: the lab in the middle, a ring for each age and a slice for each category.
 * It can be seen at any size. From far away a project is a small hexagon that grows into a platform with its
 * picture, and close up all of them have names. Which of it shows depends on the zoom alone.
 */
final class ResearchMap {
    /** The screen or page the map is on. */
    interface Host {
        /** Draws only inside the area until the scissor is taken off. */
        void clip(GuiGraphics graphics, Area area);

        /** What a project unlocks, with its middle at x, y. */
        void picture(HoloDraw draw, ResearchNode node, float x, float y, float size, boolean bright, boolean grey);

        /** How far a project is, 0 to 1. */
        float progressOf(ResearchNode node);
    }

    private static final int SPACE = 0xFF060C13;
    private static final int GRID = 0xFF0F2A35;
    private static final String DRAG = "screen.wrights.lab_drag";
    static final int OUTLINE = 0xC0040810;
    private static final int WARNING = 0xFFFFA62B;
    private static final int READY = 0xFFF4FBFF;
    private static final int DARK = 0xFF16222E;
    /** Between these the hexagons turn into platforms with pictures. */
    private static final double FAR = 0.25;
    private static final double NEAR = 0.33;
    /** The closest look at the map, and at a slice that opens. */
    private static final double CLOSEST = 2;
    /** From the zoom where names begin to show to where they are all there. */
    private static final double NAMES_IN = 1.08;
    private static final double SLICE_CLOSEST = 1.25;
    /** For the buttons at the bottom of the map. */
    static final double BUTTON_ROW = 24;
    /** How near the bottom a name may come when a slice opens. */
    static final double NAMES_TO = 23;
    private static final double SLICE_RIM = 8;
    private static final float R = (float) ResearchMapLayout.R;
    private static final float R_SELECTED = 24;
    /** Slices that are not looked at. */
    private static final float DIM = 0.2F;
    /** How strong a slice's colour is in each ring, in ages reached and in ages to come. */
    private static final float[] REACHED = {0.34F, 0.22F, 0.18F, 0.15F, 0.13F};
    private static final float[] TO_COME = {0.10F, 0.10F, 0.08F, 0.06F, 0.05F};
    /** Names go over the pictures, which stand up to 60 out of the screen. */
    private static final float OVER_ITEMS = 70;
    /** How fast slices light up and go dim, per second. */
    private static final double LIGHT_SPEED = 9;

    private static final List<Branch> BRANCHES = ResearchNode.slices();
    private static final ResearchNode[] NODES = ResearchNode.values();

    private final ResearchMapLayout places = ResearchMapLayout.today();
    private final double namesFrom = places.namesFrom();
    private final MapView view = new MapView();
    private final float[] lights = new float[Branch.values().length];
    private Area area = new Area(0, 0, 1, 1);
    /** What lies over the map now: its buttons, the card and the like. Text that would come out from under them is left out. */
    private List<Area> covers = List.of();

    ResearchMap() {
        Arrays.fill(lights, 1F);
    }

    /** The slice that was chosen with a click, or null when all of them are lit. */
    @Nullable
    private Branch slice;
    private boolean placed;
    /** The open slice goes on outside the window. */
    private boolean more;

    static int color(Branch branch) {
        return switch (branch) {
            case CONTROLLER -> 0xFF5B9DFF;
            case WRIGHTS -> 0xFF22E0F2;
            case DIGGING -> 0xFF7BE08A;
            case PORTS -> 0xFFFF8FC0;
            case POWER -> 0xFFFFC24A;
            case STORAGE -> 0xFFB79BFF;
        };
    }

    // ------------------------------------------------------------------ where it is looked at

    void place(Area map, double pixel) {
        boolean whole = !placed || view.whole();
        placed = true;
        area = map;
        view.pixel(pixel);
        view.place(map.x(), map.y(), map.w(), map.h());
        double least = view.fit(places.bounds());
        view.keepIn(places.bounds(), least, Math.max(CLOSEST, least * 2));
        if (whole) {
            showAll(true);
        }
    }

    @Nullable
    Branch slice() {
        return slice;
    }

    boolean whole() {
        return view.whole();
    }

    void showAll(boolean atOnce) {
        slice = null;
        go(0, 0, view.fit(places.bounds()), atOnce);
    }

    /** Close up on a project, {@code aside} screen units left of the middle to make room for its card. */
    void open(ResearchNode node, double aside, boolean atOnce) {
        var at = places.at(node);
        double zoom = Math.max(view.whole() ? 0 : view.zoom(), Math.max(1, namesFrom * NAMES_IN));
        slice = node.branch();
        go(at.x() + aside / zoom, at.y(), zoom, atOnce);
    }

    /** Goes to a project only when it cannot be seen well from here, as when it is behind its card. */
    void show(ResearchNode node, double right, double aside) {
        boolean seen = view.zoom() >= NEAR && sx(node) < right && area.has(sx(node), sy(node));
        if (!seen || slice != null && slice != node.branch()) {
            open(node, aside, false);
        }
    }

    /**
     * Close up on a slice, where the names of its projects show: on all of it when it fits, and else on the
     * part with most to do now, with the side nearest the lab at the edge.
     */
    void open(Branch branch, ResearchMapRules rules, boolean atOnce) {
        slice = branch;
        double wide = area.w() - 2 * SLICE_RIM;
        double high = area.h() - SLICE_RIM - BUTTON_ROW;
        double close = namesFrom * NAMES_IN;
        var all = places.projects(branch);
        double fits = Math.min(wide / (all.right() - all.left()), high / (all.bottom() - all.top()));
        double zoom = Math.max(close, Math.min(SLICE_CLOSEST, fits));
        more = fits < zoom;
        if (more) {
            List<ResearchNode> wanted = now(branch, rules);
            all = places.part(branch, wanted, wide / zoom, high / zoom);
            var part = all;
            double[] better = readable(wanted.stream().map(places::at).toList(), zoom, area,
                    (int) wanted.stream().filter(node -> part.has(places.at(node))).count());
            if (better != null) {
                go(better[0], better[1], zoom, atOnce);
                return;
            }
        }
        go((all.left() + all.right()) / 2, (all.top() + all.bottom()) / 2 + (BUTTON_ROW - SLICE_RIM) / 2 / zoom, zoom, atOnce);
    }

    /**
     * The middle of a view at that zoom in which more of the wanted projects can be read than {@code atLeast}, or null when
     * there is none. A name is smaller on the screen than the room the map keeps for it, so now and then one more project fits
     * than {@link ResearchMapLayout#part} counts. Its sides lie along the projects, as there.
     */
    @Nullable
    static double[] readable(List<ResearchMapLayout.Spot> wanted, double zoom, Area area, int atLeast) {
        // What a project needs on the screen round its place: its name's width, its picture above and its name below.
        double aside = (MapMarks.ROOM + 2 * MapMarks.SIDE) / 2 / zoom;
        double over = (Math.max(32, ResearchMapLayout.OVER * zoom) + 0.1) / zoom;
        double under = (Math.ceil(ResearchMapLayout.UNDER * zoom + MapMarks.GAP) + MapMarks.HIGH + 0.5) / zoom;
        // The window names can be read in: all of the map's width, and its height but for the row of buttons.
        double w = area.w() / zoom;
        double top = 2 / zoom;
        double h = (area.h() - NAMES_TO) / zoom + top;
        double[] best = null;
        int most = atLeast;
        double nearest = 0;
        for (ResearchMapLayout.Spot a : wanted) {
            for (ResearchMapLayout.Spot b : wanted) {
                for (double x : new double[] {a.x() - aside, a.x() + aside - w}) {
                    for (double y : new double[] {b.y() - over, b.y() + under - h}) {
                        int count = 0;
                        for (ResearchMapLayout.Spot at : wanted) {
                            if (at.x() - aside >= x - 1E-6 && at.x() + aside <= x + w + 1E-6 && at.y() - over >= y - 1E-6 && at.y() + under <= y + h + 1E-6) {
                                count++;
                            }
                        }
                        double away = Math.hypot(x + w / 2, y + h / 2);
                        if (count > most || best != null && count == most && away < nearest) {
                            best = new double[] {x + w / 2, y + top + area.h() / 2 / zoom};
                            most = count;
                            nearest = away;
                        }
                    }
                }
            }
        }
        return best;
    }

    /** What the player can do in a slice now, or else the first of what is left, or else all of it. */
    private static List<ResearchNode> now(Branch branch, ResearchMapRules rules) {
        List<ResearchNode> here = Arrays.stream(NODES).filter(node -> node.branch() == branch && rules.shown(node)).toList();
        List<ResearchNode> now = here.stream().filter(node -> rules.ready(node) || node == rules.target()).toList();
        if (now.isEmpty()) {
            List<ResearchNode> left = here.stream().filter(node -> !node.done(rules.mask())).toList();
            int first = left.stream().mapToInt(ResearchNode::age).min().orElse(Ages.LAST);
            now = left.stream().filter(node -> node.age() == first).toList();
        }
        return now.isEmpty() ? here : now;
    }

    /** Where it says that the map can be dragged. */
    static Area hint(Area map, int width) {
        // On a narrow screen the buttons take the whole row, and it stands over them.
        return new Area(map.x() + (map.w() - width) / 2, map.y() + map.h() - (map.w() < 404 ? 41 : 19), width, 15);
    }

    private Area hintArea() {
        return hint(area, Math.min(140, net.minecraft.client.Minecraft.getInstance().font.width(Component.translatable(DRAG))) + 12);
    }

    /** A slice is open that goes on outside the window, and the player has never moved the map. */
    private boolean hint() {
        return more && slice != null && !WrightsClientConfig.mapMoved();
    }

    private void moved() {
        if (more) {
            more = false;
            WrightsClientConfig.setMapMoved(true);
        }
    }

    private void go(double x, double y, double zoom, boolean atOnce) {
        if (atOnce) {
            view.jumpTo(x, y, zoom);
            light(1);
        } else {
            view.flyTo(x, y, zoom);
        }
    }

    void tick(double seconds) {
        view.tick(seconds);
        light(1 - Math.exp(-LIGHT_SPEED * seconds));
    }

    private void light(double part) {
        for (Branch branch : BRANCHES) {
            float to = slice == null || slice == branch ? 1F : DIM;
            lights[branch.ordinal()] += (float) ((to - lights[branch.ordinal()]) * part);
        }
    }

    void drag(double x, double y) {
        moved();
        view.pan(x, y);
    }

    /** One notch closer or further away. */
    void zoom(boolean closer, double mouseX, double mouseY) {
        wheel(closer ? 1 : -1, mouseX, mouseY);
    }

    /** Zooms freely, with no slice chosen. A touchpad turns it a little at a time. */
    void wheel(double turned, double mouseX, double mouseY) {
        moved();
        slice = null;
        view.zoomBy(turned, mouseX, mouseY);
    }

    /** How much of the names shows, 0 to 1. They all come at once, where there is room for every one of them. */
    float names() {
        return part(namesFrom, namesFrom * NAMES_IN);
    }

    private float part(double from, double to) {
        return (float) Math.clamp((view.zoom() - from) / (to - from), 0, 1);
    }

    /** What a slice is for and what there is to do in it. */
    static List<Component> tip(Branch branch, ResearchMapRules rules, boolean chosen) {
        int ready = rules.ready(branch);
        boolean all = Arrays.stream(NODES).filter(node -> node.branch() == branch && rules.shown(node)).allMatch(node -> node.done(rules.mask()));
        return List.of(Component.translatable(branch.nameKey()).withColor(color(branch) & 0xFFFFFF),
                Component.translatable("screen.wrights.lab_about_" + branch.name().toLowerCase(Locale.ROOT)),
                (all ? Component.translatable("screen.wrights.lab_ready_all") : ready == 0 ? Component.translatable("screen.wrights.lab_ready_none")
                        : Component.translatable("screen.wrights.lab_ready_tip", ready)).withStyle(ChatFormatting.GRAY),
                Component.translatable(chosen ? "screen.wrights.lab_click_all" : "screen.wrights.lab_click_open").withStyle(ChatFormatting.GRAY));
    }

    /** The slice there, or null outside all of them. */
    @Nullable
    Branch sliceAt(double mouseX, double mouseY) {
        return places.branchAt(view.toMapX(mouseX), view.toMapY(mouseY));
    }

    /** Whether the mouse is on the map itself and not in the dark around it. */
    boolean on(double mouseX, double mouseY) {
        return places.ring(Ages.LAST).has(view.toMapX(mouseX), view.toMapY(mouseY));
    }

    @Nullable
    ResearchNode nodeAt(double mouseX, double mouseY) {
        ResearchNode best = null;
        double nearest = Double.MAX_VALUE;
        boolean near = part(FAR, NEAR) >= 0.5F;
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
        return (float) view.dotX(places.at(node).x());
    }

    float sy(ResearchNode node) {
        return (float) view.dotY(places.at(node).y());
    }

    float selectedRadius() {
        return R_SELECTED * (float) view.zoom();
    }

    // ------------------------------------------------------------------ drawing

    /** What the screen draws over the map after it. Told before each {@link #draw}. */
    void under(List<Area> covers) {
        this.covers = hint() ? java.util.stream.Stream.concat(covers.stream(), java.util.stream.Stream.of(hintArea())).toList() : covers;
    }

    static boolean covered(List<Area> covers, Box text) {
        return covers.stream().anyMatch(at -> text.left() < at.x() + at.w() && text.right() > at.x() && text.top() < at.y() + at.h() && text.bottom() > at.y());
    }

    /** @param fresh projects that just opened, to point out */
    void draw(HoloDraw draw, Host screen, ResearchMapRules rules, ItemStack lab, @Nullable ResearchNode selected,
            @Nullable ResearchNode over, @Nullable Branch overSlice, List<ResearchNode> fresh, long now) {
        GuiGraphics graphics = draw.graphics;
        screen.clip(graphics, area);
        draw.rect(area.x(), area.y(), area.w(), area.h(), SPACE);
        float x = (float) view.toScreenX(0);
        float y = (float) view.toScreenY(0);
        float zoom = (float) view.zoom();
        float near = part(FAR, NEAR);
        float names = names();
        if (near > 0F) {
            draw.fade = near;
            for (float at = area.x() + (float) Math.IEEEremainder(x - area.x(), 14); at < area.x() + area.w(); at += 14) {
                draw.rect(at, area.y(), 1, area.h(), GRID);
            }
            for (float at = area.y() + (float) Math.IEEEremainder(y - area.y(), 14); at < area.y() + area.h(); at += 14) {
                draw.rect(area.x(), at, area.w(), 1, GRID);
            }
        }
        for (Branch branch : BRANCHES) {
            draw.fade = light(branch);
            slice(draw, branch, x, y, zoom, rules.age(), near, branch != slice && branch == overSlice);
        }
        draw.fade = 1F;
        for (var line : places.lines()) {
            line(draw, rules, line, ResearchNode.byId(line.from()), ResearchNode.byId(line.to()), selected, over, near, now);
        }
        draw.fade = 1F;
        Draw.flush(graphics);

        if (near < 1F) {
            draw.fade = 1F - near;
            draw.hexagon(x, y, R_SELECTED * zoom, HoloStyle.PANEL_SOLID, HoloStyle.CYAN);
        }
        if (near > 0F) {
            draw.fade = near;
            draw.platform(x, y, R_SELECTED * zoom, false, false);
        }
        draw.fade = 1F;
        draw.item(lab, x, y - 9 * zoom * near, 30 * zoom);
        for (ResearchNode node : NODES) {
            if (!rules.shown(node)) {
                continue;
            }
            float nx = sx(node);
            float ny = sy(node);
            float reach = 60 * zoom;
            if (nx < area.x() - reach || nx > area.x() + area.w() + reach || ny < area.y() - reach || ny > area.y() + area.h() + reach) {
                continue;
            }
            if (near < 1F) {
                draw.fade = light(node.branch()) * (1F - near);
                hexagon(draw, rules, node, nx, ny, zoom, node == over, fresh.contains(node));
            }
            if (near > 0F) {
                draw.fade = light(node.branch()) * near;
                project(draw, screen, rules, node, nx, ny, zoom, near, node == selected, node == over, fresh.contains(node), now);
            }
        }
        draw.fade = 1F;
        Draw.flush(graphics);
        Draw.push(graphics);
        Draw.move(graphics, 0F, 0F, OVER_ITEMS);
        ageNames(draw, rules, x, y, zoom, near);
        if (names > 0F) {
            draw.fade = names;
            onMap(draw, lab.getHoverName(), x, y + 15 * zoom, 84, 1F, HoloStyle.LIGHT_CYAN);
            for (ResearchNode node : NODES) {
                if (rules.shown(node) && rules.look(node) != Look.UNKNOWN) {
                    draw.fade = names * light(node.branch());
                    name(draw, screen, rules, node, zoom);
                }
            }
            draw.fade = 1F;
        }
        if (hint()) {
            Component text = Component.translatable(DRAG);
            Area at = hintArea();
            // Solid, so a name under it does not shine through.
            draw.framed(at.x(), at.y(), at.w(), at.h(), 3, 0xFF0B1622, 0xFF0B1622, HoloStyle.TEXT);
            Draw.flush(draw.graphics);
            draw.centered(text, at.x() + at.w() / 2F, at.y() + 4, 140, 1F, HoloStyle.TEXT);
        }
        Draw.flush(graphics);
        Draw.pop(graphics);
        graphics.disableScissor();
    }

    private float light(Branch branch) {
        return lights[branch.ordinal()];
    }

    private void slice(HoloDraw draw, Branch branch, float x, float y, float zoom, int age, float near, boolean hover) {
        float gap = 1.5F + 2.5F * near;
        var span = places.span(branch);
        int color = color(branch);
        int side = HoloDraw.alpha(color, hover ? 1F : 0.8F);
        // Its point is a little out from the lab, so there is a gap along both sides.
        double inner = 0;
        double from = span.middle();
        double to = span.middle();
        for (int i = Ages.FIRST; i <= Ages.LAST; i++) {
            double outer = places.ring(i).rx() * zoom;
            double start = Math.min(span.middle(), span.from() + inset(gap, outer, span.from()));
            double end = Math.max(span.middle(), span.to() - inset(gap, outer, span.to()));
            if (i == Ages.FIRST) {
                double turn = Math.min(span.size() / 2, Math.PI / 2);
                inner = Math.min(outer, gap / (ResearchMapLayout.FLAT * Math.sin(turn)));
            }
            float rx = (float) outer;
            float ry = rx * (float) ResearchMapLayout.FLAT;
            float innerX = (float) inner;
            float innerY = innerX * (float) ResearchMapLayout.FLAT;
            boolean reached = i <= age;
            float strength = (reached ? REACHED : TO_COME)[i - 1] * (hover ? 1.4F : 1F);
            draw.band(x, y, rx, ry, innerX, innerY, start, end, from, to, HoloDraw.alpha(color, strength));
            boolean edge = i == Ages.LAST;
            draw.arc(x, y, rx, ry, edge ? 1.5F : 1F, !reached && !edge, start, end, HoloDraw.alpha(color, edge ? hover ? 1F : 0.8F : reached ? 0.6F : 0.35F));
            for (double[] line : new double[][] {{from, start}, {to, end}}) {
                draw.line(x + innerX * (float) Math.cos(line[0]), y + innerY * (float) Math.sin(line[0]),
                        x + rx * (float) Math.cos(line[1]), y + ry * (float) Math.sin(line[1]), 1.5F, side);
            }
            inner = outer;
            from = start;
            to = end;
        }
    }

    /** How far round the ring it is from a line out from the lab to where it is {@code gap} away from it. */
    private static double inset(double gap, double ring, double line) {
        double length = Math.hypot(Math.cos(line), Math.sin(line) * ResearchMapLayout.FLAT);
        return Math.asin(Math.min(1, gap * length / (ring * ResearchMapLayout.FLAT)));
    }

    /** Thin and calm, but for the lines of the project the player looks at. */
    private void line(HoloDraw draw, ResearchMapRules rules, ResearchMapLayout.Line line, ResearchNode need, ResearchNode node, @Nullable ResearchNode selected,
            @Nullable ResearchNode over, float near, long now) {
        boolean lit = near > 0F && (node == selected || need == selected || node == over || need == over);
        boolean done = rules.level(node) > 0;
        int color = HoloDraw.alpha(color(node.branch()), lit ? 1F : done ? 0.5F : 0.3F);
        draw.fade = light(node.branch());
        float width = lit ? 2F : 0.7F + 0.3F * near;
        boolean working = lit && node == rules.target() && rules.waits() == Wait.NOTHING;
        float x = sx(need);
        float y = sy(need);
        for (int i = 0; i <= line.by().size(); i++) {
            boolean last = i == line.by().size();
            float toX = last ? sx(node) : (float) view.dotX(line.by().get(i).x());
            float toY = last ? sy(node) : (float) view.dotY(line.by().get(i).y());
            if (done || near < 0.5F) {
                draw.line(x, y, toX, toY, width, color);
            } else {
                draw.dashes(x, y, toX, toY, width, 5, working ? now % 1000 / 100F : 0, color);
            }
            if (last && near > 0F && node.needsLevel(need) < need.levels()) {
                needed(draw, rules, need, node, x, y, toX, toY, near);
            }
            x = toX;
            y = toY;
        }
    }

    /** On a line from a project that does not have to have all its levels: how many are enough. */
    private void needed(HoloDraw draw, ResearchMapRules rules, ResearchNode need, ResearchNode node, float x, float y, float toX, float toY, float near) {
        float zoom = (float) view.zoom();
        float length = (float) Math.hypot(toX - x, toY - y);
        // Clear of the project and its picture. On a short last piece it sits on the bend.
        float part = 1 - Math.min(1F, (R + 34) * zoom / Math.max(1F, length));
        Component text = levels(need, node.needsLevel(need));
        float w = (draw.font.width(text) * MapMarks.LEVEL_SCALE + 5) * zoom;
        float h = (float) MapMarks.SIZE * zoom;
        float left = x + (toX - x) * part - w / 2;
        float top = y + (toY - y) * part - h / 2;
        if (covered(covers, new Box(left, top, w, h))) {
            return;
        }
        draw.fade = light(node.branch()) * near;
        boolean met = node.met(need, rules.mask());
        Draw.flush(draw.graphics);
        draw.framed(left, top, w, h, 2, HoloStyle.PANEL_SOLID, HoloStyle.PANEL_SOLID, met ? AgePage.GOOD : color(node.branch()));
        Draw.flush(draw.graphics);
        draw.text(text, left + 3 * zoom, top + 2 * zoom, 60 * zoom, MapMarks.LEVEL_SCALE * zoom, met ? AgePage.GOOD : HoloStyle.TEXT);
        Draw.flush(draw.graphics);
        draw.fade = light(node.branch());
    }

    /** From far away: filled when researched, white when it can be started, dark when it comes later. */
    private static void hexagon(HoloDraw draw, ResearchMapRules rules, ResearchNode node, float x, float y, float zoom, boolean hover, boolean fresh) {
        float r = Math.max(R * zoom, 4F);
        int color = color(node.branch());
        boolean running = node == rules.target();
        if (fresh || running || hover) {
            draw.halo(x, y, r * 1.2F, fresh ? AgePage.GOOD : HoloStyle.LIGHT_CYAN, 0.7F);
        }
        int fill = node.done(rules.mask()) ? color : running || rules.ready(node) ? READY : DARK;
        draw.hexagon(x, y, r, fill, fill == DARK ? HoloDraw.alpha(color, 0.55F) : fill);
    }

    private void project(HoloDraw draw, Host screen, ResearchMapRules rules, ResearchNode node, float x, float y, float zoom,
            float near, boolean on, boolean hover, boolean fresh, long now) {
        Look look = rules.look(node);
        boolean unknown = look == Look.UNKNOWN;
        float light = light(node.branch());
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
        Draw.flush(draw.graphics);
        if (unknown) {
            over(draw, () -> {
                draw.centered(Component.literal("?"), x, y - 6 * zoom, 30, 1.5F * zoom, on ? HoloStyle.TEXT : HoloStyle.MUTED);
                Draw.move(draw.graphics, x, y, 0F);
                Draw.scale(draw.graphics, zoom, zoom, 1F);
                level(draw, rules, node);
            });
            return;
        }
        if (light < 1F) {
            draw.graphics.setColor(light, light, light, 1F);
        }
        // Items cannot be seen through, so they grow out of the platform instead of fading in.
        screen.picture(draw, node, x, y - r * 0.5F * near, r * 1.75F * near, on, look == Look.LATER);
        Draw.flush(draw.graphics);
        draw.graphics.setColor(1F, 1F, 1F, 1F);
        over(draw, () -> {
            // Drawn at zoom 1 and scaled as one, so a sign stays in the middle of its box.
            Draw.move(draw.graphics, x, y, 0F);
            Draw.scale(draw.graphics, zoom, zoom, 1F);
            marks(draw, rules, node, look);
        });
    }

    /** "3/11": how many levels are done of those there are. */
    static Component levels(ResearchNode node, int level) {
        return Component.literal(level + "/" + node.levels());
    }

    private void level(HoloDraw draw, ResearchMapRules rules, ResearchNode node) {
        if (!node.leveled()) {
            return;
        }
        Component text = levels(node, rules.level(node));
        if (covered(covers, MapMarks.level(sx(node), sy(node), view.zoom(), draw.font.width(text)))) {
            return;
        }
        Box at = MapMarks.level(0, 0, 1, draw.font.width(text));
        boolean all = node.done(rules.mask());
        draw.framed((float) at.left(), (float) at.top(), (float) at.w(), (float) at.h(), 2, HoloStyle.PANEL_SOLID, HoloStyle.PANEL_SOLID,
                all ? AgePage.GOOD : rules.level(node) > 0 ? HoloStyle.CYAN : HoloStyle.EDGE);
        Draw.flush(draw.graphics);
        draw.text(text, (float) at.left() + 3, (float) at.top() + 2, 60, MapMarks.LEVEL_SCALE, all ? AgePage.GOOD : HoloStyle.TEXT);
    }

    private void marks(HoloDraw draw, ResearchMapRules rules, ResearchNode node, Look look) {
        level(draw, rules, node);
        if (look == Look.FOUND || look == Look.LATER) {
            Box at = MapMarks.state(0, 0, 1);
            float left = (float) at.left();
            float top = (float) at.top();
            float size = (float) at.w();
            draw.framed(left, top, size, size, 2, HoloStyle.PANEL_SOLID, HoloStyle.PANEL_SOLID, look == Look.FOUND ? AgePage.GOOD : HoloStyle.EDGE);
            Draw.flush(draw.graphics);
            if (look == Look.FOUND) {
                draw.tick(left + size / 2 - 4.5F, top + size / 2 - 3.5F, AgePage.GOOD);
            } else {
                draw.lock(left + size / 2 - 3.5F, top + size / 2 - 3.5F);
            }
        }
        int queued = rules.queue().indexOf(node) + 1;
        if (queued > 0) {
            Box at = MapMarks.queue(0, 0, 1);
            draw.framed((float) at.left(), (float) at.top(), (float) at.w(), (float) at.h(), 2, HoloStyle.ON_FILL, HoloStyle.ON_FILL, HoloStyle.CYAN);
            Draw.flush(draw.graphics);
            draw.centered(Component.literal(String.valueOf(queued)), (float) (at.left() + at.w() / 2), (float) at.top() + 2, 10, 0.85F, HoloStyle.TEXT);
        }
    }

    private void name(HoloDraw draw, Host screen, ResearchMapRules rules, ResearchNode node, float zoom) {
        Component name = Research.name(node);
        Look look = rules.look(node);
        Box at = MapMarks.name(sx(node), sy(node), zoom, view.pixel(), draw.font.width(name));
        if (covered(covers, at)) {
            // Half a name is no use. Pointing at the project tells it, and so does moving the map.
            return;
        }
        float left = (float) at.left();
        float top = (float) at.top();
        float side = (float) MapMarks.SIDE;
        draw.box(left, top, (float) at.w(), (float) at.h(), 2, OUTLINE, OUTLINE);
        Draw.flush(draw.graphics);
        int color = look == Look.LATER ? HoloStyle.MUTED : look == Look.FOUND ? HoloStyle.LIGHT_CYAN : HoloStyle.TEXT;
        draw.text(name, left + side, top + (float) MapMarks.RIM, (float) at.w() - 2 * side + 0.01F, MapMarks.SCALE, color);
        if (look == Look.RUNNING) {
            draw.bar(sx(node) - 20, (float) at.bottom() + 1.5F, 40, 3, 8, screen.progressOf(node),
                    rules.waits() == Wait.NOTHING ? HoloStyle.CYAN : WARNING);
        }
    }

    /** Down the middle, and close up along the most level side between two slices too. They keep their size. */
    private void ageNames(HoloDraw draw, ResearchMapRules rules, float x, float y, float zoom, float near) {
        for (int age = Ages.FIRST; age <= Ages.LAST; age++) {
            int color = HoloDraw.alpha(Ages.color(age), age <= rules.age() ? 1F : 0.65F);
            float row = (float) places.row(age) * zoom;
            draw.fade = 1F;
            onMap(draw, Component.translatable(WrightTier.nameKey(age)), x, y + row * (float) ResearchMapLayout.FLAT - 2.5F, 2 * ageHalf(places, zoom) - 6, 0.6F, color);
            if (near > 0F) {
                draw.fade = near;
                for (int side = 0; side < places.named().size(); side++) {
                    onMap(draw, Component.translatable(Ages.nameKey(age)), ageX(age, side), ageY(age, side) - 3F, 60 * zoom, 0.75F, color);
                }
            }
        }
        draw.fade = 1F;
    }

    /** Where the name of an age stands close up, on that one of {@link ResearchMapLayout#named}. */
    float ageX(int age, int side) {
        return (float) (view.toScreenX(0) + Math.cos(places.named().get(side)) * places.row(age) * view.zoom());
    }

    float ageY(int age, int side) {
        return (float) (view.toScreenY(0) + Math.sin(places.named().get(side)) * ResearchMapLayout.FLAT * places.row(age) * view.zoom());
    }

    /** Half the width of an age's name down the middle of the whole map. In a small window the names are smaller. */
    static float ageHalf(ResearchMapLayout places, double zoom) {
        return (float) Math.min(ResearchMapLayout.AGE_HALF, places.column() * zoom - ResearchMapLayout.AGE_ASIDE);
    }

    /** A label of the map itself, or nothing when a button or the card lies over some of it. */
    private void onMap(HoloDraw draw, Component text, float x, float y, float room, float scale, int color) {
        if (!covered(covers, strip(draw.font.width(text), x, y, room, scale))) {
            label(draw, text, x, y, room, scale, color);
        }
    }

    /** The dark strip of {@link #label}. {@code width}: of the text at scale 1. */
    static Box strip(int width, float x, float y, float room, float scale) {
        float w = Math.min(room, width * scale);
        return new Box(x - w / 2 - 3, y - 1.5F, w + 6, 8 * scale + 3);
    }

    /** Text on a dark strip, with its middle at x. */
    static void label(HoloDraw draw, Component text, float x, float y, float room, float scale, int color) {
        Box at = strip(draw.font.width(text), x, y, room, scale);
        draw.box((float) at.left(), (float) at.top(), (float) at.w(), (float) at.h(), 2, OUTLINE, OUTLINE);
        Draw.flush(draw.graphics);
        draw.centered(text, x, y, room, scale, color);
    }

    private static void over(HoloDraw draw, Runnable what) {
        Draw.push(draw.graphics);
        Draw.move(draw.graphics, 0F, 0F, OVER_ITEMS);
        what.run();
        Draw.flush(draw.graphics);
        Draw.pop(draw.graphics);
    }
}
