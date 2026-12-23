package com.wrights.client;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import org.jetbrains.annotations.Nullable;

import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import com.wrights.block.ModBlocks;
import com.wrights.client.QuickEditLayout.Area;
import com.wrights.client.ResearchMapRules.Act;
import com.wrights.client.ResearchMapRules.Look;
import com.wrights.client.ResearchMapRules.Wait;
import com.wrights.client.ResearchMapRules.Why;
import com.wrights.drone.WrightTier;
import com.wrights.item.ModItems;
import com.wrights.item.ResearchSampleItem;
import com.wrights.menu.ResearchLabMenu;
import com.wrights.research.Ages;
import com.wrights.research.Breakthrough;
import com.wrights.research.Research;
import com.wrights.research.ResearchNode;
import com.wrights.research.ResearchNode.Branch;

/**
 * The Research Lab: a map with the lab in the middle, one ring for each age and a quarter for each
 * branch. Click a project for its card and the one button on it, Shift+click to queue it. The bar
 * below has what the lab is on, its queue, and the way to the next age ({@link AgePage}).
 */
public class ResearchLabScreen extends PixelContainerScreen<ResearchLabMenu> {
    private static final int SPACE = 0xFF060C13;
    private static final int GRID = 0xFF0F2A35;
    private static final int OUTLINE = 0xC0040810;
    private static final int WARNING = 0xFFFFA62B;
    /** From this zoom on projects have names and pictures. */
    private static final double NEAR = 0.6;
    private static final double START_ZOOM = MapNames.OPEN_ZOOM;
    private static final double HOME_ZOOM = 0.7;
    private static final float R = 21;
    private static final float R_SELECTED = 27;
    private static final float BRANCH_NAME = 1.4F;
    /** Names go over the pictures, which stand up to 60 out of the screen. */
    private static final float OVER_ITEMS = 70;
    /** Windows over the map. Slots and what is in them come up to 260 by themselves. */
    private static final float WINDOW = 140;
    private static final int FRESH_MILLIS = 6000;
    private static final int DOUBLE_CLICK = 300;
    private static final int TIP_W = 200;

    private static final Branch[] BRANCHES = Branch.values();
    private static final ResearchNode[] NODES = ResearchNode.values();

    private final ResearchMapLayout places = ResearchMapLayout.build(List.of(NODES));
    private final MapView view = new MapView(places.bounds());
    private final Map<ResearchNode, ResearchPicture> pictures = new EnumMap<>(ResearchNode.class);
    private final Map<ResearchNode, ItemStack> items = new EnumMap<>(ResearchNode.class);
    private final Map<Branch, ItemStack> branchItems = new EnumMap<>(Branch.class);
    private final ItemStack labItem;
    private final CrystalPanel crystal;
    private ResearchLabLayout layout;
    private ResearchMapRules rules;

    @Nullable
    private ResearchNode selected;
    private boolean samplesOpen;
    private boolean agesOpen;
    /** The project the sample panel last opened itself for, so it does not come back after the player closed it. */
    @Nullable
    private ResearchNode askedFor;
    /** The queue place whose buttons are out, or -1. */
    private int moving = -1;

    private boolean started;
    private long knownMask;
    private int knownAge;
    private List<ResearchNode> fresh = List.of();
    private long freshUntil;

    private boolean pressed;
    /** A press that began on this screen's own things. The slots hear nothing of it. */
    private boolean ownPress;
    private double dragged;
    private long lastEmptyClick;
    private long lastFrame = Util.getMillis();

    public ResearchLabScreen(ResearchLabMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        crystal = new CrystalPanel(menu);
        labItem = new ItemStack(menu.labAge() < Ages.LAST ? ModBlocks.BASIC_RESEARCH_LAB.get() : ModBlocks.RESEARCH_LAB.get());
        this.imageWidth = ResearchLabMenu.WIDTH;
        this.imageHeight = ResearchLabMenu.HEIGHT;
        for (ResearchNode node : NODES) {
            ResearchPicture picture = ResearchPicture.of(node);
            pictures.put(node, picture);
            items.put(node, picture.stack());
        }
        branchItems.put(Branch.CONTROLLER, new ItemStack(ModItems.CONTROLLER.get()));
        branchItems.put(Branch.WRIGHTS, com.wrights.item.WrightItem.tierStack(WrightTier.APEX));
        branchItems.put(Branch.PORTS, new ItemStack(ModBlocks.WRIGHTPORT_ITEM.get()));
        menu.showSlots(false);
        rules = read();
    }

    @Override
    protected void init() {
        super.init();
        layout = ResearchLabLayout.of(this.width, this.height);
        leftPos = layout.slotsLeft();
        topPos = layout.window().y();
        view.place(layout.map().x(), layout.map().y(), layout.map().w(), layout.map().h());
    }

    private static MutableComponent text(String key, Object... values) {
        return Component.translatable("screen.wrights.lab_" + key, values);
    }

    private static Component name(ResearchNode node) {
        return Research.name(node);
    }

    private ResearchMapRules read() {
        return new ResearchMapRules(menu.doneMask(), menu.age(), menu.target(), menu.queue(), menu.mine(), menu.sampleAge(), menu.labAge());
    }

    // ------------------------------------------------------------------ what changes by itself

    @Override
    protected void containerTick() {
        super.containerTick();
        rules = read();
        if (!menu.ready()) {
            return;
        }
        if (!started) {
            started = true;
            ResearchNode start = rules.start();
            if (start == null) {
                view.jumpTo(0, 0, START_ZOOM);
            } else if (rules.target() != null) {
                view.jumpTo(places.at(start).x(), places.at(start).y(), START_ZOOM);
            } else {
                double[] middle = middle(start.branch());
                view.jumpTo(middle[0], middle[1], START_ZOOM);
            }
        } else {
            List<ResearchNode> found = ResearchMapRules.fresh(knownMask, knownAge, rules.mask(), rules.reach());
            if (!found.isEmpty()) {
                fresh = found;
                freshUntil = Util.getMillis() + FRESH_MILLIS;
            }
        }
        knownMask = rules.mask();
        knownAge = rules.reach();

        if (rules.mine() && rules.waits() == Wait.SAMPLES) {
            if (askedFor != rules.target() && !agesOpen) {
                askedFor = rules.target();
                crystal.show(false);
                showSamples(true);
            }
        } else {
            askedFor = null;
        }
    }

    private void showSamples(boolean open) {
        samplesOpen = open;
        menu.showSlots(open && !agesOpen);
    }

    private void showAges(boolean open) {
        agesOpen = open;
        menu.showSlots(samplesOpen && !open);
    }

    /** The middle of what the player can see of a branch. */
    private double[] middle(Branch branch) {
        for (int pass = 0; pass < 2; pass++) {
            double x = 0;
            double y = 0;
            int count = 0;
            for (ResearchNode node : NODES) {
                Look look = rules.look(node);
                boolean use = pass == 1 || look == Look.OPEN || look == Look.RUNNING;
                if (node.branch() == branch && use) {
                    x += places.at(node).x();
                    y += places.at(node).y();
                    count++;
                }
            }
            if (count > 0) {
                return new double[] {x / count, y / count};
            }
        }
        return new double[] {0, 0};
    }

    /** How far a project is, 0 to 1, counting the sample the lab is working on. */
    private float progressOf(ResearchNode node) {
        float points = menu.points(node);
        if (node == rules.target() && rules.waits() == Wait.NOTHING) {
            points += menu.progress();
        }
        return Math.clamp(points / Math.max(1, Research.cost(node)), 0F, 1F);
    }

    // ------------------------------------------------------------------ drawing

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        long now = Util.getMillis();
        view.tick(Math.min(0.25, (now - lastFrame) / 1000.0));
        lastFrame = now;
        HoloDraw draw = new HoloDraw(graphics);
        Area window = layout.window();
        draw.framed(window.x(), window.y(), window.w(), window.h(), 5, HoloStyle.PANEL_TOP, HoloStyle.PANEL_SOLID, HoloStyle.EDGE);
        draw.framed(window.x() + 2, window.y() + 2, window.w() - 4, window.h() - 4, 4, HoloStyle.PANEL_TOP, HoloStyle.PANEL_SOLID, HoloStyle.CYAN);
        graphics.flush();
        if (agesOpen) {
            AgePage.render(draw, layout.agePage(), status(), rules.mine(), mouseX, mouseY);
            return;
        }
        topBar(draw, mouseX, mouseY);
        map(draw, mouseX, mouseY, now);
        bottomBar(draw, mouseX, mouseY, now);
        graphics.pose().pushPose();
        graphics.pose().translate(0F, 0F, WINDOW);
        overMap(draw, mouseX, mouseY, now);
        if (samplesOpen) {
            samplePanel(draw);
        } else if (selected != null) {
            card(draw, mouseX, mouseY);
        }
        graphics.flush();
        graphics.pose().popPose();
    }

    private Breakthrough.Status status() {
        return Breakthrough.status(minecraft.player, rules.age(), menu.built(), menu.flown(), rules.mask());
    }

    private void topBar(HoloDraw draw, int mouseX, int mouseY) {
        Area title = layout.title();
        draw.text(text("title"), title.x(), title.y() + 6, title.w(), 1.1F, HoloStyle.TEXT);
        Branch inView = branchInView();
        for (Branch branch : BRANCHES) {
            Area at = layout.branches().get(branch.ordinal());
            draw.button(at.x(), at.y(), at.w(), at.h(), branch == inView, at.has(mouseX, mouseY));
            boolean named = at.w() >= ResearchLabLayout.NAMED_BRANCH;
            float x = named ? at.x() + 12 : at.x() + at.w() / 2F;
            branchPicture(draw, branch, x, at.y() + at.h() / 2F, 16);
            if (named) {
                draw.text(Component.translatable(branch.nameKey()), at.x() + 23, at.y() + 6, at.w() - 27, 0.9F, HoloStyle.TEXT);
            }
        }
        Area at = layout.samples();
        ItemStack stack = menu.getSlot(ResearchLabMenu.SAMPLE_SLOT).getItem();
        boolean asks = rules.waits() == Wait.SAMPLES;
        draw.button(at.x(), at.y(), at.w(), at.h(), samplesOpen, at.has(mouseX, mouseY));
        draw.item(stack.isEmpty() ? sampleFor(rules.target()) : stack, at.x() + 13, at.y() + at.h() / 2F, 16);
        draw.text(Component.literal("x " + stack.getCount()), at.x() + 25, at.y() + 6, at.w() - 30, 1F, asks ? WARNING : HoloStyle.TEXT);
    }

    private static ItemStack sampleFor(@Nullable ResearchNode node) {
        return new ItemStack(ModItems.sample(node == null ? Ages.FIRST : node.age()));
    }

    /** The scissor counts real GUI pixels, also when the screen is drawn smaller. */
    private void clip(GuiGraphics graphics, Area area) {
        float factor = WrightsGuiScale.factor();
        graphics.enableScissor(
                Math.round((area.x() - this.width / 2F) * factor + this.width / 2F),
                Math.round((area.y() - this.height / 2F) * factor + this.height / 2F),
                Math.round((area.x() + area.w() - this.width / 2F) * factor + this.width / 2F),
                Math.round((area.y() + area.h() - this.height / 2F) * factor + this.height / 2F));
    }

    private float sx(ResearchNode node) {
        return (float) view.toScreenX(places.at(node).x());
    }

    private float sy(ResearchNode node) {
        return (float) view.toScreenY(places.at(node).y());
    }

    private void map(HoloDraw draw, int mouseX, int mouseY, long now) {
        GuiGraphics graphics = draw.graphics;
        Area map = layout.map();
        clip(graphics, map);
        draw.rect(map.x(), map.y(), map.w(), map.h(), SPACE);
        float left = (float) view.toScreenX(0);
        float top = (float) view.toScreenY(0);
        for (float x = map.x() + Math.floorMod(Math.round(left) - map.x(), 14); x < map.x() + map.w(); x += 14) {
            draw.rect(x, map.y(), 1, map.h(), GRID);
        }
        for (float y = map.y() + Math.floorMod(Math.round(top) - map.y(), 14); y < map.y() + map.h(); y += 14) {
            draw.rect(map.x(), y, map.w(), 1, GRID);
        }
        rings(draw, left, top);
        lines(draw, now);
        graphics.flush();

        float zoom = (float) view.zoom();
        boolean near = zoom >= NEAR;
        draw.platform(left, top, R_SELECTED * zoom, false, false);
        if (near) {
            draw.item(labItem, left, top - 9 * zoom, 30 * zoom);
        }
        ResearchNode over = nodeAt(mouseX, mouseY);
        for (ResearchNode node : NODES) {
            if (node != selected) {
                project(draw, node, zoom, node == over, now);
            }
        }
        if (selected != null) {
            project(draw, selected, zoom, selected == over, now);
        }
        graphics.pose().pushPose();
        graphics.pose().translate(0F, 0F, OVER_ITEMS);
        ringNames(draw, left, top, zoom);
        if (near) {
            label(draw, labItem.getHoverName(), left, top + 15 * zoom, 90 * zoom, zoom, HoloStyle.LIGHT_CYAN);
        } else {
            branchNames(draw);
        }
        names(left, top, zoom, near).forEach((node, at) -> caption(draw, node, at, zoom));
        graphics.flush();
        graphics.pose().popPose();
        graphics.disableScissor();
    }

    private void rings(HoloDraw draw, float x, float y) {
        float zoom = (float) view.zoom();
        float innerX = 0;
        float innerY = 0;
        for (int age = Ages.FIRST; age <= Ages.LAST; age++) {
            float rx = (float) places.ring(age).rx() * zoom;
            float ry = (float) places.ring(age).ry() * zoom;
            boolean reached = age <= rules.age();
            int color = Ages.color(age);
            if (reached) {
                draw.band(x, y, rx, ry, innerX, innerY, HoloDraw.alpha(color, 0.07F));
            }
            draw.ellipse(x, y, rx, ry, reached ? 1.6F : 1.2F, !reached, HoloDraw.alpha(color, reached ? 0.85F : 0.4F));
            innerX = rx;
            innerY = ry;
        }
    }

    private float ringNameY(int age, float y, float zoom) {
        return y + (float) places.ring(age).ry() * zoom - 4;
    }

    private void ringNames(HoloDraw draw, float x, float y, float zoom) {
        for (int age = Ages.FIRST; age <= Ages.LAST; age++) {
            label(draw, Component.translatable(Ages.nameKey(age)), x, ringNameY(age, y, zoom), 80, 1F,
                    HoloDraw.alpha(Ages.color(age), age <= rules.age() ? 1F : 0.65F));
        }
    }

    /** Seen from far away: each branch's name out in its quarter, kept inside the window. */
    private void branchNames(HoloDraw draw) {
        for (Branch branch : BRANCHES) {
            var at = branchName(branch);
            label(draw, Component.translatable(branch.nameKey()), (float) at.x(), (float) at.y(), 90, BRANCH_NAME, HoloStyle.TEXT);
        }
    }

    private ResearchMapLayout.Spot branchName(Branch branch) {
        Area map = layout.map();
        var ring = places.ring(Ages.LAST);
        boolean left = branch == Branch.CONTROLLER || branch == Branch.PORTS;
        boolean up = branch == Branch.CONTROLLER || branch == Branch.WRIGHTS;
        double x = view.toScreenX((left ? -0.72 : 0.72) * ring.rx());
        double y = view.toScreenY((up ? -0.72 : 0.72) * ring.ry());
        // The zoom buttons are in the corner below to the right.
        return new ResearchMapLayout.Spot(Math.clamp(x, map.x() + 40, map.x() + map.w() - 52), Math.clamp(y, map.y() + 12, map.y() + map.h() - 44));
    }

    /** Text on a dark strip, with its middle at x. */
    private static void label(HoloDraw draw, Component text, float x, float y, float room, float scale, int color) {
        float width = Math.min(room, draw.font.width(text) * scale);
        draw.box(x - width / 2 - 3, y - 1.5F, width + 6, 8 * scale + 3, 2, OUTLINE, OUTLINE);
        draw.graphics.flush();
        draw.centered(text, x, y, room, scale, color);
    }

    private void lines(HoloDraw draw, long now) {
        // The brightest go last, so they lie on top where two cross.
        for (Look pass : new Look[] {Look.UNKNOWN, Look.LATER, Look.OPEN, Look.RUNNING, Look.FOUND}) {
            for (ResearchNode node : NODES) {
                if (rules.look(node) != pass) {
                    continue;
                }
                for (ResearchNode need : node.needs()) {
                    float x1 = sx(need);
                    float y1 = sy(need);
                    float x2 = sx(node);
                    float y2 = sy(node);
                    draw.line(x1, y1, x2, y2, 4, OUTLINE);
                    boolean working = pass == Look.RUNNING && rules.waits() == Wait.NOTHING;
                    switch (pass) {
                        case FOUND -> draw.line(x1, y1, x2, y2, 2, HoloStyle.CYAN);
                        case OPEN, RUNNING -> draw.dashes(x1, y1, x2, y2, 2, 5, working ? now % 1000 / 100F : 0, HoloStyle.CYAN);
                        case LATER -> draw.dashes(x1, y1, x2, y2, 2, 5, 0, Ages.color(node.age()));
                        case UNKNOWN -> draw.dashes(x1, y1, x2, y2, 2, 5, 0, HoloStyle.EDGE);
                    }
                }
            }
        }
    }

    private void project(HoloDraw draw, ResearchNode node, float zoom, boolean hover, long now) {
        float x = sx(node);
        float y = sy(node);
        Area map = layout.map();
        float reach = 60 * zoom;
        if (x < map.x() - reach || x > map.x() + map.w() + reach || y < map.y() - reach || y > map.y() + map.h() + reach) {
            return;
        }
        Look look = rules.look(node);
        boolean unknown = look == Look.UNKNOWN;
        boolean on = node == selected;
        float r = (on ? R_SELECTED : unknown ? R * 0.75F : R) * zoom;
        if (now < freshUntil && fresh.contains(node)) {
            draw.halo(x, y, r, AgePage.GOOD, 0.6F + 0.3F * (float) Math.sin(now / 180.0));
        } else if (hover && !on) {
            draw.halo(x, y, r, HoloStyle.LIGHT_CYAN, 0.45F);
        }
        draw.platform(x, y, r, on, unknown || look == Look.LATER);
        if (look == Look.LATER && !on) {
            draw.rim(x, y, r, Ages.color(node.age()));
        } else if (look == Look.FOUND && !on) {
            draw.rim(x, y, r, HoloDraw.alpha(HoloStyle.CYAN, 0.6F));
        } else if (look == Look.RUNNING && !on) {
            draw.rim(x, y, r, HoloStyle.LIGHT_CYAN);
        }
        draw.graphics.flush();
        if (zoom < NEAR) {
            return;
        }
        if (unknown) {
            over(draw, () -> draw.centered(Component.literal("?"), x, y - 6 * zoom, 30, 1.5F * zoom, on ? HoloStyle.TEXT : HoloStyle.MUTED));
            over(draw, () -> corners(draw, node, x, y, r, zoom));
            return;
        }
        picture(draw, node, x, y - r * 0.5F, r * 1.75F, on, look == Look.LATER);
        over(draw, () -> corners(draw, node, x, y, r, zoom));
    }

    private static void over(HoloDraw draw, Runnable what) {
        draw.graphics.pose().pushPose();
        draw.graphics.pose().translate(0F, 0F, OVER_ITEMS);
        what.run();
        draw.graphics.flush();
        draw.graphics.pose().popPose();
    }

    /** What a project unlocks, with its middle at x, y. */
    private void picture(HoloDraw draw, ResearchNode node, float x, float y, float size, boolean bright, boolean grey) {
        String tool = pictures.get(node).tool();
        if (tool != null) {
            float w = size * 1.2F;
            float h = w * 92F / 112F;
            draw.icon(tool + (grey ? "_g" : "_c"), x - w / 2, y - h / 2, w, h, bright ? HoloStyle.SELECTED_BRIGHT : 1F);
        } else {
            draw.item(items.get(node), x, y, size);
        }
    }

    /** The strips of the names, and of the other words on the map, at this moment. */
    private Map<ResearchNode, MapNames.Box> names(float left, float top, float zoom, boolean near) {
        List<MapNames.Box> taken = new ArrayList<>();
        for (int age = Ages.FIRST; age <= Ages.LAST; age++) {
            taken.add(strip(Component.translatable(Ages.nameKey(age)), left, ringNameY(age, top, zoom), 80, 1F));
        }
        if (near) {
            taken.add(strip(labItem.getHoverName(), left, top + 15 * zoom, 90 * zoom, zoom));
        } else {
            for (Branch branch : BRANCHES) {
                var at = branchName(branch);
                taken.add(strip(Component.translatable(branch.nameKey()), (float) at.x(), (float) at.y(), 90, BRANCH_NAME));
            }
        }
        for (Area at : List.of(layout.zoomIn(), layout.zoomOut())) {
            taken.add(new MapNames.Box(at.x(), at.y(), at.w(), at.h()));
        }
        taken.add(hintStrip());
        List<MapNames.Wish<ResearchNode>> wishes = new ArrayList<>();
        for (ResearchNode node : NODES) {
            Look look = rules.look(node);
            if (look == Look.UNKNOWN || look == Look.LATER && !near && node != selected) {
                continue;
            }
            int rank = node == selected ? 0 : switch (look) {
                case RUNNING -> 1;
                case OPEN -> 2;
                case FOUND -> 3;
                default -> 4;
            };
            wishes.add(MapNames.wish(node, sx(node), sy(node), (node == selected ? R_SELECTED : R) * zoom, zoom, font.width(name(node)), mark(look), look == Look.RUNNING, rank));
        }
        return MapNames.place(wishes, taken);
    }

    private MapNames.Box strip(Component text, float x, float y, float room, float scale) {
        float width = Math.min(room, font.width(text) * scale);
        return new MapNames.Box(x - width / 2 - 3, y - 1.5F, width + 6, 8 * scale + 3);
    }

    /** Room for the tick or the lock before a name. */
    private static float mark(Look look) {
        return look == Look.LATER || look == Look.FOUND ? 11 : 0;
    }

    /** Name and state of a project. */
    private void caption(HoloDraw draw, ResearchNode node, MapNames.Box at, float zoom) {
        Look look = rules.look(node);
        float scale = MapNames.scale(zoom);
        int color = look == Look.LATER ? Ages.color(node.age()) : look == Look.FOUND ? HoloStyle.LIGHT_CYAN : HoloStyle.TEXT;
        float side = mark(look);
        float left = (float) at.x() + MapNames.SIDE;
        float y = (float) at.y() + MapNames.RIM;
        draw.box((float) at.x(), (float) at.y(), (float) at.w(), 8 * scale + 2 * MapNames.RIM, 2, OUTLINE, OUTLINE);
        draw.graphics.flush();
        if (look == Look.FOUND) {
            draw.tick(left, y, AgePage.GOOD);
        } else if (look == Look.LATER) {
            draw.lock(left + 1, y);
        }
        draw.text(name(node), left + side, y, MapNames.room(zoom, side), scale, color);
        if (look == Look.RUNNING) {
            float middle = (float) (at.x() + at.w() / 2);
            draw.bar(middle - 20, y + 8 * scale + 3, 40, 3, 8, progressOf(node), rules.waits() == Wait.NOTHING ? HoloStyle.CYAN : WARNING);
        }
    }

    /** On a platform's corners, close up: its category, and its place in the queue. */
    private void corners(HoloDraw draw, ResearchNode node, float x, float y, float r, float zoom) {
        float size = 12 * zoom;
        float left = x - r * 1.05F;
        float up = y - r * 1.2F;
        draw.framed(left, up, size, size, 2, HoloStyle.PANEL_SOLID, HoloStyle.PANEL_SOLID, HoloStyle.EDGE);
        draw.graphics.flush();
        branchPicture(draw, node.branch(), left + size / 2, up + size / 2, 10 * zoom);
        int queued = rules.queue().indexOf(node) + 1;
        if (queued > 0) {
            draw.framed(x + 14 * zoom, y - 27 * zoom, 11, 11, 2, HoloStyle.ON_FILL, HoloStyle.ON_FILL, HoloStyle.CYAN);
            draw.graphics.flush();
            draw.centered(Component.literal(String.valueOf(queued)), x + 14 * zoom + 5.5F, y - 27 * zoom + 2, 10, 0.9F, HoloStyle.TEXT);
        }
    }

    /** The picture on a category's button, with its middle at x, y. */
    private void branchPicture(HoloDraw draw, Branch branch, float x, float y, float size) {
        if (branchItems.containsKey(branch)) {
            draw.item(branchItems.get(branch), x, y, size);
        } else {
            float w = size * 17 / 16;
            draw.icon("pit_c", x - w / 2, y - w * 14 / 34, w, w * 14 / 17, 1F);
        }
    }

    /** The category the map shows now: the open project's, or the quarter in the middle. None from far away or over the lab. */
    @Nullable
    private Branch branchInView() {
        if (view.zoom() < NEAR) {
            return null;
        }
        if (selected != null) {
            return selected.branch();
        }
        Area map = layout.map();
        double x = view.toMapX(map.x() + map.w() / 2.0);
        double y = view.toMapY(map.y() + map.h() / 2.0);
        if (Math.hypot(x, y) < 2 * R) {
            return null;
        }
        return y < 0 ? x < 0 ? Branch.CONTROLLER : Branch.WRIGHTS : x < 0 ? Branch.PORTS : Branch.DIGGING;
    }

    /** Category and age of a project. */
    private static MutableComponent where(ResearchNode node) {
        return text("where", Component.translatable(node.branch().nameKey()), Component.translatable(Ages.nameKey(node.age())));
    }

    /** The small things on the map's window: zoom, whose lab it is, what is new. */
    private void overMap(HoloDraw draw, int mouseX, int mouseY, long now) {
        Area map = layout.map();
        Area out = layout.zoomOut();
        Area in = layout.zoomIn();
        draw.button(out.x(), out.y(), out.w(), out.h(), false, out.has(mouseX, mouseY));
        draw.button(in.x(), in.y(), in.w(), in.h(), false, in.has(mouseX, mouseY));
        draw.rect(out.x() + 5, out.y() + 8, 8, 2, HoloStyle.TEXT);
        draw.rect(in.x() + 5, in.y() + 8, 8, 2, HoloStyle.TEXT);
        draw.rect(in.x() + 8, in.y() + 5, 2, 8, HoloStyle.TEXT);
        if (!rules.mine()) {
            Component whose = text("read_only", menu.ownerName());
            float room = map.w() - 20;
            label(draw, whose, map.x() + 8 + Math.min(room, draw.font.width(whose)) / 2F, map.y() + 6, room, 1F, WARNING);
        }
        if (now < freshUntil) {
            Component news = fresh.size() == 1 ? text("fresh_one") : text("fresh", fresh.size());
            label(draw, news, map.x() + map.w() / 2F, map.y() + 20, map.w() - 40, 1.5F, AgePage.GOOD);
        }
        Component hint = text("hint");
        label(draw, hint, map.x() + 8 + draw.font.width(hint) * 0.375F, map.y() + map.h() - 10, map.w() - 70, 0.75F, HoloStyle.MUTED);
        draw.graphics.flush();
    }

    private MapNames.Box hintStrip() {
        Component hint = text("hint");
        Area map = layout.map();
        return strip(hint, map.x() + 8 + font.width(hint) * 0.375F, map.y() + map.h() - 10, map.w() - 70, 0.75F);
    }

    private void bottomBar(HoloDraw draw, int mouseX, int mouseY, long now) {
        Area run = layout.running();
        ResearchNode target = rules.target();
        if (target == null) {
            draw.text(text("nothing"), run.x() + 6, run.y() + 5, run.w() - 10, 0.9F, HoloStyle.TEXT);
            if (rules.mine()) {
                draw.text(text("nothing_hint"), run.x() + 6, run.y() + 15, run.w() - 10, 0.75F, HoloStyle.MUTED);
            }
        } else {
            if (run.has(mouseX, mouseY)) {
                draw.framed(run.x(), run.y(), run.w(), run.h(), 3, HoloStyle.ON_FILL, HoloStyle.ON_FILL, HoloStyle.CYAN);
                draw.graphics.flush();
            }
            picture(draw, target, run.x() + 15, run.y() + run.h() / 2F, 20, false, false);
            float x = run.x() + 30;
            float room = run.w() - 33;
            Wait waits = rules.waits();
            draw.text(waits == Wait.NOTHING ? name(target) : waiting(), x, run.y() + 4, room, 0.85F, waits == Wait.NOTHING ? HoloStyle.TEXT : WARNING);
            int cost = Research.cost(target);
            draw.bar(x, run.y() + 16, 62, 6, 10, progressOf(target), waits == Wait.NOTHING ? HoloStyle.CYAN : WARNING);
            draw.text(Component.literal(menu.points(target) + "/" + cost), x + 65, run.y() + 15, room - 65, 0.85F, HoloStyle.TEXT);
        }

        List<ResearchNode> queue = rules.queue();
        moving = queuePlace(mouseX, mouseY);
        for (int i = 0; i < layout.queue().size(); i++) {
            Area at = layout.queue().get(i);
            if (i < queue.size()) {
                draw.button(at.x(), at.y(), at.w(), at.h(), false, moving == i || at.has(mouseX, mouseY));
                picture(draw, queue.get(i), at.x() + at.w() / 2F, at.y() + at.h() / 2F, 16, false, queue.get(i).age() > rules.reach());
            } else {
                int color = HoloStyle.EDGE;
                draw.dashes(at.x(), at.y() + 0.5F, at.x() + at.w(), at.y() + 0.5F, 1, 2, 0, color);
                draw.dashes(at.x(), at.y() + at.h() - 0.5F, at.x() + at.w(), at.y() + at.h() - 0.5F, 1, 2, 0, color);
                draw.dashes(at.x() + 0.5F, at.y(), at.x() + 0.5F, at.y() + at.h(), 1, 2, 0, color);
                draw.dashes(at.x() + at.w() - 0.5F, at.y(), at.x() + at.w() - 0.5F, at.y() + at.h(), 1, 2, 0, color);
                draw.rect(at.x() + 8, at.y() + 10.5F, 6, 1, color);
                draw.rect(at.x() + 10.5F, at.y() + 8, 1, 6, color);
            }
        }
        draw.graphics.flush();
        if (moving >= 0) {
            moveButtons(draw, queue.get(moving), mouseX, mouseY);
        }

        if (layout.goals() != null) {
            goalBar(draw, layout.goals());
        }
        Area see = layout.seeGoals();
        draw.button(see.x(), see.y(), see.w(), see.h(), false, see.has(mouseX, mouseY));
        draw.centered(text("see_goals"), see.x() + see.w() / 2F, see.y() + 6, see.w() - 8, 1F, HoloStyle.TEXT);
        draw.graphics.flush();
    }

    private Component waiting() {
        ResearchNode target = rules.target();
        return switch (rules.waits()) {
            case LAB -> needsLab();
            case AGE -> text("waits_age", Component.translatable(Ages.nameKey(target.age())));
            default -> text("put_in", Component.translatable(WrightTier.nameKey(target.age())));
        };
    }

    private static Component needsLab() {
        return text("needs_lab", name(ResearchNode.RESEARCH_LAB));
    }

    /** How many of the age's projects are found, with a mark where there are enough. */
    private void goalBar(HoloDraw draw, Area at) {
        int age = rules.age();
        int all = ResearchNode.ofAge(age).size();
        int found = Ages.found(age, rules.mask());
        int goal = status().goals().foundGoal();
        boolean last = age >= Ages.LAST;
        Component line = last ? text("age_count", Component.translatable(Ages.nameKey(age)), found, all)
                : text("age_count", Component.translatable(Ages.nameKey(age)), found, goal);
        draw.text(line, at.x(), at.y() + 3, at.w(), 0.85F, HoloStyle.TEXT);
        float width = 120;
        draw.bar(at.x(), at.y() + 14, width, 6, all, (float) found / Math.max(1, all), Ages.color(age));
        if (!last) {
            float mark = at.x() + (width + 1) * goal / Math.max(1, all) - 1;
            draw.rect(mark - 0.5F, at.y() + 12, 1.5F, 10, HoloStyle.TEXT);
        }
    }

    /** Sooner, later and away, over the queued project under the mouse. */
    private void moveButtons(HoloDraw draw, ResearchNode node, int mouseX, int mouseY) {
        draw.graphics.pose().pushPose();
        draw.graphics.pose().translate(0F, 0F, WINDOW);
        List<Area> buttons = layout.queueButtons(moving);
        boolean[] can = {rules.canUp(node), rules.canDown(node), true};
        String[] signs = {"<", ">", "x"};
        for (int i = 0; i < 3; i++) {
            Area at = buttons.get(i);
            boolean hover = can[i] && at.has(mouseX, mouseY);
            draw.framed(at.x(), at.y(), at.w(), at.h(), 1, HoloStyle.PANEL_SOLID, HoloStyle.PANEL_SOLID, hover ? HoloStyle.LIGHT_CYAN : HoloStyle.EDGE);
            draw.graphics.flush();
            draw.centered(Component.literal(signs[i]), at.x() + at.w() / 2F + 0.5F, at.y() + 2, 10, 1F,
                    !can[i] ? HoloStyle.INNER_EDGE : i == 2 ? AgePage.BAD : HoloStyle.TEXT);
        }
        draw.graphics.flush();
        draw.graphics.pose().popPose();
    }

    private void card(HoloDraw draw, int mouseX, int mouseY) {
        ResearchNode node = selected;
        Area card = layout.card();
        Look look = rules.look(node);
        Area map = layout.map();
        float nx = sx(node);
        float ny = sy(node);
        if (map.has(nx, ny) && nx < card.x() - 8) {
            clip(draw.graphics, map);
            float r = R_SELECTED * (float) view.zoom();
            draw.line(nx + r, ny, card.x() - 8, card.y() + 24, 1.5F, HoloStyle.LIGHT_CYAN);
            draw.line(card.x() - 8, card.y() + 24, card.x(), card.y() + 24, 1.5F, HoloStyle.LIGHT_CYAN);
            draw.graphics.flush();
            draw.graphics.disableScissor();
        }
        draw.framed(card.x(), card.y(), card.w(), card.h(), 4, HoloStyle.PANEL_SOLID, HoloStyle.PANEL_SOLID, HoloStyle.CYAN);
        draw.graphics.flush();
        float x = card.x() + 8;
        float room = card.w() - 16;
        boolean unknown = look == Look.UNKNOWN;
        if (unknown) {
            draw.platform(x + 17, card.y() + 28, 17, false, true);
            draw.centered(Component.literal("?"), x + 17, card.y() + 21, 20, 1.5F, HoloStyle.MUTED);
        } else {
            draw.platform(x + 17, card.y() + 28, 17, false, look == Look.LATER);
            picture(draw, node, x + 17, card.y() + 21, 28, false, look == Look.LATER);
        }
        title(draw, unknown ? text("unknown") : name(node), x + 40, card.y() + 7, room - 40);
        draw.text(where(node), x + 40, card.y() + 33, room - 40, 0.85F, Ages.color(node.age()));

        Area button = cardButton();
        float bottom = button.y() - 4;
        if (look != Look.FOUND) {
            int cost = Research.cost(node);
            bottom -= 11;
            Component samples = look == Look.RUNNING && rules.waits() == Wait.NOTHING
                    ? text("next_sample", menu.points(node), cost, WrightsHud.clock(menu.secondsLeft()))
                    : text("samples_needed", menu.points(node), cost, Component.translatable(WrightTier.nameKey(node.age())));
            draw.item(sampleFor(node), x + 5, bottom + 4, 12);
            draw.text(samples, x + 14, bottom, room - 14, 0.85F, HoloStyle.TEXT);
        }
        float top = card.y() + 46;
        Component about = unknown ? needsFirst(node) : Component.translatable(node.textKey());
        List<ResearchNode> opens = node.opens();
        // On a small screen the words about it go before the pictures.
        if (!opens.isEmpty() && AgePage.linesOf(draw, about, room) * 8 <= bottom - 32 - top) {
            bottom -= 30;
            draw.text(text("then"), x, bottom, room, 0.75F, HoloStyle.MUTED);
            for (int i = 0; i < Math.min(5, opens.size()); i++) {
                ResearchNode next = opens.get(i);
                float at = x + 9 + i * 24;
                draw.framed(at - 9, bottom + 8, 19, 19, 2, HoloStyle.PANEL_TOP, HoloStyle.PANEL_BOTTOM, HoloStyle.INNER_EDGE);
                draw.graphics.flush();
                if (known(next)) {
                    picture(draw, next, at + 0.5F, bottom + 17.5F, 14, false, false);
                } else {
                    draw.centered(Component.literal("?"), at + 0.5F, bottom + 14, 14, 1F, HoloStyle.MUTED);
                }
            }
        }
        AgePage.lines(draw, about, x, top, room, (int) ((bottom - 2 - top) / 8));

        Act act = rules.act(node);
        float middle = button.x() + button.w() / 2F;
        if (act == Act.NONE) {
            boolean found = rules.why(node) == Why.FOUND;
            draw.button(button.x(), button.y(), button.w(), button.h(), false, false);
            if (found) {
                draw.tick(button.x() + 8, button.y() + 6, AgePage.GOOD);
            }
            draw.centered(why(node), middle + (found ? 6 : 0), button.y() + 6, button.w() - (found ? 34 : 10), 0.9F, found ? AgePage.GOOD : HoloStyle.MUTED);
        } else if (act == Act.RESEARCH || act == Act.QUEUE) {
            draw.bright(button.x(), button.y(), button.w(), button.h(), button.has(mouseX, mouseY));
            draw.centered(text(act == Act.RESEARCH ? "research" : "add"), middle, button.y() + 6, button.w() - 10, 1F, HoloStyle.DARK_TEXT);
        } else {
            draw.button(button.x(), button.y(), button.w(), button.h(), false, button.has(mouseX, mouseY));
            draw.centered(text(act == Act.STOP ? "stop_button" : "remove"), middle, button.y() + 6, button.w() - 10, 1F, HoloStyle.TEXT);
        }
    }

    /** A name in double size, on two lines when that lets it be bigger. */
    private static void title(HoloDraw draw, Component name, float x, float y, float room) {
        if (draw.font.width(name) * 1.1F <= room) {
            draw.text(name, x, y + 5, room, 2F, HoloStyle.TEXT);
            return;
        }
        List<FormattedCharSequence> lines = draw.font.split(name, (int) (room / 1.1F));
        for (int i = 0; i < Math.min(2, lines.size()); i++) {
            draw.line(lines.get(i), x, y + i * 12, lines.size() > 2 ? 0.9F : 1.1F, HoloStyle.TEXT);
        }
    }

    private boolean known(ResearchNode node) {
        return node == selected || node.done(rules.mask()) || node.needs().stream().allMatch(need -> need.done(rules.mask()) || need == selected
                && rules.look(selected) != Look.UNKNOWN);
    }

    private Area cardButton() {
        Area card = layout.card();
        return new Area(card.x() + 8, card.y() + card.h() - 27, card.w() - 16, 20);
    }

    private Component why(ResearchNode node) {
        return switch (rules.why(node)) {
            case FOUND -> text("found");
            case NOT_YOURS -> text("not_yours", menu.ownerName());
            case LAB -> needsLab();
            case LATER -> text("later_age", Component.translatable(Ages.nameKey(node.age())));
            case NEEDS -> needsFirst(node);
            case FULL -> text("queue_full");
            case NONE -> Component.empty();
        };
    }

    private Component needsFirst(ResearchNode node) {
        MutableComponent needs = Component.empty();
        List<ResearchNode> missing = rules.missing(node);
        for (int i = 0; i < missing.size(); i++) {
            if (i > 0) {
                needs.append(", ");
            }
            needs.append(name(missing.get(i)));
        }
        return text("find_first", needs);
    }

    private void samplePanel(HoloDraw draw) {
        Area panel = layout.samplePanel();
        draw.framed(panel.x(), panel.y(), panel.w(), panel.h(), 4, HoloStyle.PANEL_SOLID, HoloStyle.PANEL_SOLID, HoloStyle.CYAN);
        draw.graphics.flush();
        for (Slot slot : menu.slots) {
            if (!slot.isActive()) {
                continue;
            }
            boolean lab = slot.index == ResearchLabMenu.SAMPLE_SLOT || menu.isCrystalSlot(slot);
            draw.framed(leftPos + slot.x - 1, topPos + slot.y - 1, 18, 18, 1, HoloStyle.PANEL_BOTTOM, HoloStyle.PANEL_BOTTOM,
                    lab ? HoloStyle.CYAN : HoloStyle.INNER_EDGE);
        }
        draw.graphics.flush();
        if (!crystal.drawTabs(draw, panel, text("samples_title"))) {
            draw.text(text("samples_title"), panel.x() + 8, panel.y() + 6, panel.w() - 30, 1F, HoloStyle.TEXT);
        }
        draw.centered(Component.literal("x"), panel.x() + panel.w() - 10, panel.y() + 5, 10, 1F, HoloStyle.MUTED);
        if (crystal.shown()) {
            crystal.draw(draw, panel, leftPos, topPos);
            return;
        }
        float x = panel.x() + 30;
        float y = panel.y() + 21;
        float room = panel.w() - 38;
        ResearchNode target = rules.target();
        if (target == null) {
            draw.text(text("samples_any"), x, y + 4, room, 0.85F, HoloStyle.LIGHT_CYAN);
        } else if (rules.waits() == Wait.NOTHING) {
            int left = Math.max(1, Research.cost(target) - menu.points(target));
            draw.text(name(target), x, y, room, 0.85F, HoloStyle.TEXT);
            draw.text(text("samples_left", left), x, y + 10, room, 0.85F, HoloStyle.LIGHT_CYAN);
        } else {
            draw.text(waiting(), x, y, room, 0.85F, WARNING);
            draw.text(text(rules.sampleAge() > 0 && rules.waits() == Wait.SAMPLES ? "samples_weak" : "samples_for", name(target)),
                    x, y + 10, room, 0.75F, HoloStyle.LIGHT_CYAN);
        }
    }

    /** Samples stand out in the player's inventory; everything else there is faded, as the lab has no use for it. */
    @Override
    protected void renderSlot(GuiGraphics graphics, Slot slot) {
        if (slot.index < ResearchLabMenu.PLAYER_INV_START || menu.isCrystalSlot(slot) || !slot.hasItem()) {
            super.renderSlot(graphics, slot);
            return;
        }
        int x = slot.x;
        int y = slot.y;
        Boolean forCrystal = crystal.uses(slot.getItem());
        if (Boolean.TRUE.equals(forCrystal)) {
            graphics.fill(x, y, x + 16, y + 16, 0x5022E0F2);
            super.renderSlot(graphics, slot);
            return;
        }
        if (forCrystal == null && slot.getItem().getItem() instanceof ResearchSampleItem) {
            ResearchNode target = rules.target();
            boolean works = target == null || ResearchSampleItem.ageOf(slot.getItem()) >= target.age();
            graphics.fill(x, y, x + 16, y + 16, works ? 0x5022E0F2 : 0x50FFA62B);
            super.renderSlot(graphics, slot);
            return;
        }
        super.renderSlot(graphics, slot);
        graphics.pose().pushPose();
        // Over the item and its count, under a carried stack.
        graphics.pose().translate(0F, 0F, 320F);
        graphics.fill(x, y, x + 16, y + 16, 0xB00A0C14);
        graphics.pose().popPose();
    }

    // ------------------------------------------------------------------ what is under the mouse

    /** Whether something lies over the map there. */
    private boolean covered(double mouseX, double mouseY) {
        return layout.zoomIn().has(mouseX, mouseY) || layout.zoomOut().has(mouseX, mouseY)
                || samplesOpen && layout.samplePanel().has(mouseX, mouseY)
                || !samplesOpen && selected != null && layout.card().has(mouseX, mouseY)
                || queuePlace(mouseX, mouseY) >= 0;
    }

    @Nullable
    private ResearchNode nodeAt(double mouseX, double mouseY) {
        if (agesOpen || !layout.map().has(mouseX, mouseY) || covered(mouseX, mouseY)) {
            return null;
        }
        ResearchNode best = null;
        double nearest = Double.MAX_VALUE;
        for (ResearchNode node : NODES) {
            double dx = (mouseX - sx(node)) / view.zoom();
            double dy = (mouseY - sy(node)) / view.zoom();
            // The platform, and the picture that stands on it.
            boolean on = Math.abs(dx) <= R + 3 && dy >= -30 && dy <= 13;
            double away = Math.hypot(dx, dy);
            if (on && away < nearest) {
                best = node;
                nearest = away;
            }
        }
        return best;
    }

    /** The queued project the mouse is on, or on the buttons of. */
    private int queuePlace(double mouseX, double mouseY) {
        int size = rules.queue().size();
        if (moving >= 0 && moving < size && rules.mine() && layout.queueButtons(moving).stream().anyMatch(at -> at.has(mouseX, mouseY))) {
            return moving;
        }
        for (int i = 0; i < size && rules.mine(); i++) {
            if (layout.queue().get(i).has(mouseX, mouseY)) {
                return i;
            }
        }
        return -1;
    }

    @Override
    protected void renderTips(GuiGraphics graphics, int mouseX, int mouseY) {
        if (!menu.getCarried().isEmpty() || agesOpen) {
            renderTooltip(graphics, mouseX, mouseY);
            return;
        }
        List<Component> tip = tip(mouseX, mouseY);
        if (tip.isEmpty()) {
            renderTooltip(graphics, mouseX, mouseY);
            return;
        }
        List<FormattedCharSequence> lines = new ArrayList<>();
        for (Component line : tip) {
            lines.addAll(font.split(line, TIP_W));
        }
        graphics.renderTooltip(font, lines, mouseX, mouseY);
    }

    private List<Component> tip(int mouseX, int mouseY) {
        List<Component> slot = crystal.tip(hoveredSlot);
        if (!slot.isEmpty()) {
            return slot;
        }
        ResearchNode node = nodeAt(mouseX, mouseY);
        // The open card already tells about its project.
        if (node != null && (node != selected || samplesOpen)) {
            return tip(node);
        }
        for (Branch branch : BRANCHES) {
            if (layout.branches().get(branch.ordinal()).has(mouseX, mouseY)) {
                int found = 0;
                int all = 0;
                for (ResearchNode each : NODES) {
                    if (each.branch() == branch) {
                        all++;
                        found += each.done(rules.mask()) ? 1 : 0;
                    }
                }
                return List.of(Component.translatable(branch.nameKey()), text("branch_tip", found, all).withStyle(ChatFormatting.GRAY));
            }
        }
        List<ResearchNode> queue = rules.queue();
        if (moving >= 0 && moving < queue.size()) {
            List<Area> buttons = layout.queueButtons(moving);
            String[] keys = {moving == 0 ? "help_now" : "help_up", "help_down", "help_remove"};
            for (int i = 0; i < 3; i++) {
                if (buttons.get(i).has(mouseX, mouseY)) {
                    return List.of(text(keys[i]));
                }
            }
        }
        for (int i = 0; i < layout.queue().size(); i++) {
            if (layout.queue().get(i).has(mouseX, mouseY)) {
                return i < queue.size() ? List.of(name(queue.get(i)), text("queue_place", i + 1).withStyle(ChatFormatting.GRAY)) : List.of(text("queue_empty"));
            }
        }
        ResearchNode target = rules.target();
        if (target != null && layout.running().has(mouseX, mouseY)) {
            int cost = Research.cost(target);
            return List.of(name(target), (rules.waits() == Wait.NOTHING ? text("next_sample", menu.points(target), cost, WrightsHud.clock(menu.secondsLeft()))
                    : waiting().copy()).withStyle(ChatFormatting.GRAY));
        }
        if (layout.samples().has(mouseX, mouseY)) {
            return List.of(text("samples_tip"));
        }
        if (layout.title().has(mouseX, mouseY)) {
            return List.of(text("home_tip"));
        }
        return List.of();
    }

    private List<Component> tip(ResearchNode node) {
        Look look = rules.look(node);
        if (look == Look.UNKNOWN) {
            return List.of(needsFirst(node), where(node).withStyle(ChatFormatting.GRAY));
        }
        List<Component> lines = new ArrayList<>();
        lines.add(name(node));
        lines.add(where(node).withStyle(style -> style.withColor(Ages.color(node.age()) & 0xFFFFFF)));
        lines.add(Component.translatable(node.textKey()).withStyle(ChatFormatting.GRAY));
        if (look != Look.FOUND) {
            lines.add(text("samples_needed", menu.points(node), Research.cost(node), Component.translatable(WrightTier.nameKey(node.age())))
                    .withStyle(ChatFormatting.GOLD));
        }
        if (rules.act(node) == Act.NONE) {
            lines.add(why(node).copy().withStyle(look == Look.FOUND ? ChatFormatting.GREEN : ChatFormatting.RED));
        }
        return lines;
    }

    // ------------------------------------------------------------------ clicks

    @Override
    protected boolean clicked(double mouseX, double mouseY, int button) {
        ownPress = false;
        pressed = false;
        boolean slots = samplesOpen && !agesOpen && layout.samplePanel().has(mouseX, mouseY);
        if (!layout.window().has(mouseX, mouseY) || slots && hoveredSlot != null) {
            return false;
        }
        ownPress = true;
        if (button == 0) {
            press(mouseX, mouseY);
        }
        return true;
    }

    private void press(double mouseX, double mouseY) {
        if (agesOpen) {
            pressAges(mouseX, mouseY);
            return;
        }
        if (samplesOpen && layout.samplePanel().has(mouseX, mouseY)) {
            Area panel = layout.samplePanel();
            if (crystal.press(mouseX, mouseY, panel)) {
                click();
                return;
            }
            if (mouseX >= panel.x() + panel.w() - 18 && mouseY < panel.y() + 16) {
                closeSamples();
            }
            return;
        }
        if (layout.samples().has(mouseX, mouseY)) {
            if (samplesOpen) {
                closeSamples();
            } else {
                showSamples(true);
                click();
            }
            return;
        }
        for (Branch branch : BRANCHES) {
            if (layout.branches().get(branch.ordinal()).has(mouseX, mouseY)) {
                double[] middle = middle(branch);
                view.flyTo(middle[0], middle[1], START_ZOOM);
                click();
                return;
            }
        }
        if (layout.title().has(mouseX, mouseY)) {
            home();
            return;
        }
        if (layout.zoomIn().has(mouseX, mouseY) || layout.zoomOut().has(mouseX, mouseY)) {
            Area map = layout.map();
            view.zoom(layout.zoomIn().has(mouseX, mouseY) ? 2 : -2, map.x() + map.w() / 2.0, map.y() + map.h() / 2.0);
            click();
            return;
        }
        if (layout.seeGoals().has(mouseX, mouseY)) {
            showAges(true);
            click();
            return;
        }
        if (pressQueue(mouseX, mouseY)) {
            return;
        }
        if (layout.running().has(mouseX, mouseY)) {
            show(rules.target());
            return;
        }
        if (!samplesOpen && selected != null && layout.card().has(mouseX, mouseY)) {
            if (cardButton().has(mouseX, mouseY)) {
                act(selected);
            }
            return;
        }
        if (layout.map().has(mouseX, mouseY)) {
            pressed = true;
            dragged = 0;
        }
    }

    private void pressAges(double mouseX, double mouseY) {
        ResearchLabLayout.AgePage at = layout.agePage();
        if (at.back().has(mouseX, mouseY)) {
            showAges(false);
            click();
        } else if (at.button().has(mouseX, mouseY)) {
            AgePage.Label button = AgePage.button(status(), rules.mine());
            if (button != null && button.on()) {
                button(ResearchLabMenu.openAge(rules.age()));
            }
        }
    }

    private boolean pressQueue(double mouseX, double mouseY) {
        List<ResearchNode> queue = rules.queue();
        if (rules.mine() && moving >= 0 && moving < queue.size()) {
            ResearchNode node = queue.get(moving);
            List<Area> buttons = layout.queueButtons(moving);
            if (buttons.get(0).has(mouseX, mouseY)) {
                if (rules.canUp(node)) {
                    button(ResearchLabMenu.button(moving == 0 ? ResearchLabMenu.PICK : ResearchLabMenu.UP, node));
                }
                return true;
            }
            if (buttons.get(1).has(mouseX, mouseY)) {
                if (rules.canDown(node)) {
                    button(ResearchLabMenu.button(ResearchLabMenu.DOWN, node));
                }
                return true;
            }
            if (buttons.get(2).has(mouseX, mouseY)) {
                button(ResearchLabMenu.button(ResearchLabMenu.QUEUE, node));
                return true;
            }
        }
        for (int i = 0; i < queue.size(); i++) {
            if (layout.queue().get(i).has(mouseX, mouseY)) {
                show(queue.get(i));
                return true;
            }
        }
        return false;
    }

    private void closeSamples() {
        // Not with something in the hand: there would be no slot left to put it in.
        if (menu.getCarried().isEmpty()) {
            showSamples(false);
            click();
        }
    }

    /** Goes to a project and opens its card. */
    private void show(@Nullable ResearchNode node) {
        if (node == null || !menu.getCarried().isEmpty()) {
            return;
        }
        selected = node;
        showSamples(false);
        // A little to the right of it, so it is not under the card.
        view.flyTo(places.at(node).x() + layout.card().w() / 2.0 / START_ZOOM, places.at(node).y(), START_ZOOM);
        click();
    }

    private void home() {
        view.flyTo(0, 0, HOME_ZOOM);
        click();
    }

    /** What the button on a project's card does. */
    private void act(ResearchNode node) {
        switch (rules.act(node)) {
            case RESEARCH, STOP -> button(ResearchLabMenu.button(ResearchLabMenu.PICK, node));
            case QUEUE, REMOVE -> button(ResearchLabMenu.button(ResearchLabMenu.QUEUE, node));
            case NONE -> {
            }
        }
    }

    private void clickMap(double mouseX, double mouseY) {
        ResearchNode node = nodeAt(mouseX, mouseY);
        if (node != null) {
            lastEmptyClick = 0;
            if (Screen.hasShiftDown()) {
                if (rules.act(node) == Act.REMOVE || rules.canQueue(node)) {
                    button(ResearchLabMenu.button(ResearchLabMenu.QUEUE, node));
                }
                return;
            }
            if (menu.getCarried().isEmpty()) {
                showSamples(false);
                selected = node;
                click();
                if (sx(node) > layout.card().x() - 30) {
                    view.flyTo(places.at(node).x() + layout.card().w() / 2.0 / view.zoom(), places.at(node).y(), view.zoom());
                }
            }
            return;
        }
        long now = Util.getMillis();
        if (now - lastEmptyClick < DOUBLE_CLICK) {
            lastEmptyClick = 0;
            home();
            return;
        }
        lastEmptyClick = now;
        if (samplesOpen) {
            closeSamples();
        } else {
            selected = null;
        }
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (!ownPress) {
            return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
        }
        if (pressed) {
            double x = WrightsGuiScale.localDelta(dragX);
            double y = WrightsGuiScale.localDelta(dragY);
            dragged += Math.hypot(x, y);
            if (dragged > 3) {
                view.pan(x, y);
            }
        }
        return true;
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (!ownPress) {
            return super.mouseReleased(mouseX, mouseY, button);
        }
        ownPress = false;
        if (pressed && dragged <= 3) {
            clickMap(WrightsGuiScale.localX(mouseX, this.width), WrightsGuiScale.localY(mouseY, this.height));
        }
        pressed = false;
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        double x = WrightsGuiScale.localX(mouseX, this.width);
        double y = WrightsGuiScale.localY(mouseY, this.height);
        if (!agesOpen && layout.map().has(x, y) && !(samplesOpen && layout.samplePanel().has(x, y))) {
            view.zoom(scrollY, x, y);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    protected boolean hasClickedOutside(double mouseX, double mouseY, int left, int top, int button) {
        return !layout.window().has(mouseX, mouseY);
    }

    // ------------------------------------------------------------------ for development pictures

    /** Opens the screen the way a picture of it needs (see {@link DevShotSteps}). */
    void pose(@Nullable ResearchNode node, double zoom, boolean samples, boolean ages) {
        selected = node;
        askedFor = rules.target();
        showSamples(samples);
        showAges(ages);
        var at = node == null ? new ResearchMapLayout.Spot(0, 0) : places.at(node);
        view.jumpTo(at.x() + (node == null ? 0 : layout.card().w() / 2.0 / zoom), at.y(), zoom);
    }
}
