package com.wrights.client;

import java.util.List;
import java.util.function.Supplier;

import org.jetbrains.annotations.Nullable;

import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.ItemStack;

import com.wrights.WrightsConfig;
import com.wrights.block.ModBlocks;
import com.wrights.client.QuickEditLayout.Area;
import com.wrights.client.ResearchMapRules.Look;
import com.wrights.platform.client.Draw;
import com.wrights.research.Ages;
import com.wrights.research.LabTeam;
import com.wrights.research.Research;
import com.wrights.research.ResearchNode;
import com.wrights.research.ResearchNode.Branch;
import com.wrights.sound.ModSounds;

/** The research map for looking. Projects are chosen at a Research Lab. */
final class ResearchPage implements MenuPage, ResearchMap.Host {
    static final Area MAP = new Area(18, 34, 444, 188);
    static final Area CARD = new Area(296, 40, 160, 176);
    private static final Area ALL = new Area(24, 200, 76, 17);
    private static final Area OUT = new Area(104, 200, 17, 17);
    private static final Area IN = new Area(124, 200, 17, 17);
    private static final float OVER_MAP = 140;
    private static final int PLATE_W = 96;
    private static final int PLATE_H = 24;
    private static final int SMALL_PLATE_H = 15;

    private final ResearchMap map = new ResearchMap();
    private final Supplier<ResearchMapRules> known;
    @Nullable
    private ResearchArt art;
    @Nullable
    private ItemStack lab;
    @Nullable
    private MenuFrame frame;
    @Nullable
    private ResearchNode selected;
    private double pixel;
    /** Shown as soon as the map has its place. */
    @Nullable
    private ResearchNode first;
    private long lastFrame = Util.getMillis();
    private boolean pressed;
    private double dragged;
    private double lastX;
    private double lastY;

    ResearchPage(Supplier<ResearchMapRules> known) {
        this.known = known;
    }

    /** What this player has found, as the server last told. With research off everything is found. */
    static ResearchMapRules found() {
        return new ResearchMapRules(Research.known(), WrightsConfig.research() ? Research.clientAge() : Ages.LAST, null, List.of(), true, LabTeam.Wait.NOTHING, Ages.LAST);
    }

    @Override
    public String place() {
        ResearchNode at = selected != null ? selected : first;
        return at == null ? "research" : "research " + at.name();
    }

    @Override
    public Component title() {
        return Component.translatable("menu.wrights.front_research");
    }

    @Override
    public void opened(MenuFrame frame) {
        this.frame = frame;
        pixel = 0;
    }

    @Nullable
    ResearchNode selected() {
        return selected;
    }

    ResearchMap map() {
        return map;
    }

    // ------------------------------------------------------------------ what the map asks for

    @Override
    public void clip(GuiGraphics graphics, Area area) {
        frame.clip(graphics, area);
    }

    @Override
    public void picture(HoloDraw draw, ResearchNode node, float x, float y, float size, boolean bright, boolean grey) {
        art.picture(draw, node, x, y, size, bright, grey);
    }

    @Override
    public float progressOf(ResearchNode node) {
        return 0F;
    }

    // ------------------------------------------------------------------ the page

    @Override
    public void parts(MenuParts parts) {
        double now = frame == null ? 1 : frame.pixel();
        if (now != pixel) {
            pixel = now;
            map.place(MAP, now);
        }
        if (first != null) {
            show(first);
            first = null;
        }
        ResearchMapRules rules = known.get();
        boolean onMap = MAP.has(parts.mouseX(), parts.mouseY()) && !(selected != null && CARD.has(parts.mouseX(), parts.mouseY()));
        ResearchNode over = onMap ? map.nodeAt(parts.mouseX(), parts.mouseY()) : null;
        Branch slice = onMap && map.on(parts.mouseX(), parts.mouseY()) ? map.sliceAt(parts.mouseX(), parts.mouseY()) : null;
        MenuParts.Part shown = parts.add("map", MAP, (draw, at, hover) -> {
            long time = Util.getMillis();
            map.tick(Math.min(0.25, (time - lastFrame) / 1000.0));
            lastFrame = time;
            if (art == null) {
                art = new ResearchArt();
                lab = new ItemStack(ModBlocks.RESEARCH_LAB.get());
            }
            Draw.flush(draw.graphics);
            map.under(overMap(map.whole(), selected != null));
            map.draw(draw, this, rules, lab, selected, hover ? over : null, hover ? slice : null, List.of(), time);
        }).drag((x, y, start) -> {
            if (start) {
                pressed = true;
                dragged = 0;
            } else if (pressed) {
                dragged += Math.hypot(x - lastX, y - lastY);
                if (dragged > 3) {
                    map.drag(x - lastX, y - lastY);
                }
            }
            lastX = x;
            lastY = y;
        });
        if (over != null) {
            shown.tip(rules.look(over) == Look.UNKNOWN ? text("unknown") : Research.name(over).copy().append("\n").append(where(over)));
        } else if (slice != null && slice != map.slice() && !(pressed && dragged > 3)) {
            shown.tip(tip(slice, rules));
        }
        for (Branch branch : ResearchNode.slices()) {
            slice(parts, rules, branch);
        }
        if (!map.whole()) {
            parts.button("all", ALL, text("all_slices"), false, () -> {
                selected = null;
                map.showAll(false);
            }).onTop();
            double x = MAP.x() + MAP.w() / 2.0;
            double y = MAP.y() + MAP.h() / 2.0;
            parts.button("out", OUT, Component.literal("-"), false, () -> zoom(false, x, y)).onTop();
            parts.button("in", IN, Component.literal("+"), false, () -> zoom(true, x, y)).onTop();
        }
        if (selected != null) {
            card(parts, rules, selected);
        }
    }

    /** What lies over the map: the names of the slices in its corners or its buttons, and the card. */
    static List<Area> overMap(boolean whole, boolean card) {
        List<Area> over = new java.util.ArrayList<>(whole ? ResearchNode.slices().stream().map(branch -> plate(branch, ResearchMapLayout.today())).toList() : List.of(ALL, OUT, IN));
        if (card) {
            over.add(CARD);
        }
        return over;
    }

    /** In the corner its slice lies in. Slices that share a corner have their names over each other. */
    static Area plate(Branch branch, ResearchMapLayout places) {
        List<Branch> corner = places.corner(branch);
        var span = places.span(branch);
        // Two over each other would cover the map, so they have room for the name only.
        int h = corner.size() > 1 ? SMALL_PLATE_H : PLATE_H;
        int in = 6 + corner.indexOf(branch) * (h + 2);
        return new Area(span.left() ? MAP.x() + 6 : MAP.x() + MAP.w() - PLATE_W - 6, span.up() ? MAP.y() + in : MAP.y() + MAP.h() - h - in, PLATE_W, h);
    }

    /** In the top row, which they share. */
    static Area tab(int place, int count) {
        int step = Math.min(73, 292 / count);
        boolean tall = BranchTab.tall(step - 2);
        return new Area(166 + place * step, tall ? 8 : 13, step - 2, tall ? BranchTab.TALL : 17);
    }

    /** The name of a slice: in its corner of the whole map, and in the top row when one is open. */
    private void slice(MenuParts parts, ResearchMapRules rules, Branch branch) {
        boolean whole = map.whole();
        Area at = whole ? plate(branch, ResearchMapLayout.today()) : tab(ResearchNode.slices().indexOf(branch), ResearchNode.slices().size());
        boolean two = at.h() >= PLATE_H;
        int color = ResearchMap.color(branch);
        parts.add("slice/" + branch, at, (draw, area, hover) -> over(draw, () -> {
            boolean on = branch == map.slice();
            draw.framed(area.x(), area.y(), area.w(), area.h(), 3, on ? HoloStyle.ON_FILL : HoloStyle.PANEL_SOLID, on ? HoloStyle.ON_FILL : HoloStyle.PANEL_SOLID, hover || on ? HoloStyle.TEXT : color);
            Draw.flush(draw.graphics);
            if (!whole) {
                BranchTab.draw(draw, art, branch, area, 12, 0.85F, color);
                return;
            }
            art.branch(draw, branch, area.x() + 12, area.y() + area.h() / 2F, two ? 16 : 12);
            draw.text(Component.translatable(branch.nameKey()), area.x() + 23, area.y() + 4, area.w() - 27, 1F, color);
            if (two) {
                int ready = rules.ready(branch);
                draw.text(text("ready", ready), area.x() + 23, area.y() + 14, area.w() - 27, 0.8F, ready > 0 ? HoloStyle.TEXT : HoloStyle.MUTED);
            }
        })).click(() -> {
            selected = null;
            if (branch == map.slice()) {
                map.showAll(false);
            } else {
                map.open(branch, rules, false);
            }
        }).tip(tip(branch, rules)).onTop();
    }

    private Component tip(Branch branch, ResearchMapRules rules) {
        return ComponentUtils.formatList(ResearchMap.tip(branch, rules, branch == map.slice()), Component.literal("\n"));
    }

    private void card(MenuParts parts, ResearchMapRules rules, ResearchNode node) {
        Look look = rules.look(node);
        boolean unknown = look == Look.UNKNOWN;
        int x = CARD.x() + 8;
        int w = CARD.w() - 16;
        parts.add("card", CARD, (draw, at, hover) -> over(draw, () -> {
            draw.framed(at.x(), at.y(), at.w(), at.h(), 4, HoloStyle.PANEL_SOLID, HoloStyle.PANEL_SOLID, HoloStyle.CYAN);
            Draw.flush(draw.graphics);
            draw.platform(x + 17, at.y() + 32, 17, false, unknown || look == Look.LATER);
            if (unknown) {
                draw.centered(Component.literal("?"), x + 17, at.y() + 25, 20, 1.5F, HoloStyle.MUTED);
            } else {
                art.picture(draw, node, x + 17, at.y() + 25, 28, false, look == Look.LATER);
            }
            AgePage.lines(draw, unknown ? text("unknown") : Research.name(node), x + 40, at.y() + 10, w - 52, ProjectCard.NAME_LINES);
            ResearchLabScreen.levels(draw, rules, node, x, at.y() + 49, w);
            draw.text(where(node), x + 40, at.y() + 34, w - 40, 0.85F, Ages.color(node.age()));
            Component about = unknown ? needsFirst(rules, node) : Research.about(node, rules.mask());
            Component price = look == Look.FOUND ? null : LabPowerText.price(node);
            AgePage.lines(draw, about, x, ProjectCard.menuTop(at, node.leveled()), w, ProjectCard.menuLines(node.leveled(), price != null));
            if (price != null) {
                draw.text(price, x, at.y() + 139, w, 0.85F, HoloStyle.TEXT);
            }
            if (look != Look.FOUND) {
                draw.text(text("samples_cost", Research.cost(node, rules.mask()), Component.translatable(com.wrights.drone.WrightTier.nameKey(node.age()))), x, at.y() + (price != null ? 129 : 138), w, 0.85F, HoloStyle.TEXT);
            }
            // One that has a level can still lack something for the next.
            Component foot = look == Look.FOUND ? text("found") : look == Look.LATER ? text("later_age", Component.translatable(Ages.nameKey(node.age())))
                    : !unknown && !rules.missing(node).isEmpty() ? needsFirst(rules, node) : text("go_lab");
            draw.framed(x, at.y() + 151, w, 18, 2, HoloStyle.PANEL_TOP, HoloStyle.PANEL_BOTTOM, look == Look.FOUND ? MenuParts.GOOD : HoloStyle.INNER_EDGE);
            ResearchLabScreen.foot(draw, foot, x + w / 2F, at.y() + 156, w - 8, look == Look.FOUND ? MenuParts.GOOD : HoloStyle.LIGHT_CYAN);
        })).click(() -> {
        }).onTop();
        parts.add("close", new Area(CARD.x() + CARD.w() - 18, CARD.y() + 4, 14, 14), (draw, at, hover) -> over(draw, () -> {
            draw.button(at.x(), at.y(), at.w(), at.h(), false, hover);
            draw.centered(Component.literal("x"), at.x() + at.w() / 2F, at.y() + at.h() / 2F - 4, at.w() - 6, 1F, HoloStyle.TEXT);
        })).click(() -> selected = null).onTop();
    }

    /** Over the names on the map, which are over its pictures. */
    private static void over(HoloDraw draw, Runnable paint) {
        Draw.flush(draw.graphics);
        Draw.push(draw.graphics);
        Draw.move(draw.graphics, 0F, 0F, OVER_MAP);
        paint.run();
        Draw.flush(draw.graphics);
        Draw.pop(draw.graphics);
    }

    private static MutableComponent text(String key, Object... values) {
        return Component.translatable("screen.wrights.lab_" + key, values);
    }

    private static MutableComponent where(ResearchNode node) {
        return text("where", Component.translatable(node.branch().nameKey()), Component.translatable(Ages.nameKey(node.age())));
    }

    static Component needsFirst(ResearchMapRules rules, ResearchNode node) {
        MutableComponent needs = Component.empty();
        for (ResearchNode need : rules.missing(node)) {
            needs.append(needs.getSiblings().isEmpty() ? "" : ", ").append(Research.name(need, node.needsLevel(need)));
        }
        return text("find_first", needs);
    }

    // ------------------------------------------------------------------ the mouse

    private void zoom(boolean closer, double x, double y) {
        map.zoom(closer, x, y);
        if (map.whole()) {
            selected = null;
        }
    }

    @Override
    public boolean wheel(double x, double y, double turned) {
        if (!MAP.has(x, y) || selected != null && CARD.has(x, y)) {
            return false;
        }
        map.wheel(turned, x, y);
        if (map.whole()) {
            selected = null;
        }
        return true;
    }

    void showFirst(ResearchNode node) {
        first = node;
    }

    void show(ResearchNode node) {
        selected = node;
        map.show(node, CARD.x() - 30, CARD.w() / 2.0);
    }

    private void sound() {
        if (frame != null) {
            UiSounds.play(ModSounds.UI_CLICK);
        }
    }

    /** A press that did not drag the map is a click on what is under it. */
    @Override
    public void released(double x, double y) {
        if (!pressed) {
            return;
        }
        pressed = false;
        if (dragged > 3) {
            return;
        }
        ResearchNode node = map.nodeAt(x, y);
        if (node != null) {
            sound();
            show(node);
        } else {
            selected = null;
            if (map.on(x, y) && map.sliceAt(x, y) != null && map.sliceAt(x, y) != map.slice()) {
                sound();
                map.open(map.sliceAt(x, y), known.get(), false);
            }
        }
    }
}
