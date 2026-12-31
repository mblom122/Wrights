package com.wrights.client;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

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

import com.wrights.WrightsConfig;
import com.wrights.block.ModBlocks;
import com.wrights.client.QuickEditLayout.Area;
import com.wrights.client.ResearchMapRules.Act;
import com.wrights.client.ResearchMapRules.Look;
import com.wrights.client.ResearchMapRules.Why;
import com.wrights.drone.WrightTier;
import com.wrights.item.ModItems;
import com.wrights.item.ResearchSampleItem;
import com.wrights.menu.ResearchLabMenu;
import com.wrights.platform.client.Draw;
import com.wrights.research.Ages;
import com.wrights.research.Breakthrough;
import com.wrights.research.Research;
import com.wrights.research.LabTeam;
import com.wrights.research.LabTeam.Wait;
import com.wrights.research.ResearchNode;
import com.wrights.research.ResearchNode.Branch;

/**
 * The Research Lab: a map ({@link ResearchMap}) with the lab in the middle, one ring for each age and a slice
 * for each category. Click a project for its card and the one button on it, Shift+click to queue it. The bar
 * below has what the lab is on, its queue, and the way to the next age ({@link AgePage}).
 */
public class ResearchLabScreen extends PixelContainerScreen<ResearchLabMenu> implements ResearchMap.Host {
    private static final int WARNING = 0xFFFFA62B;
    /** Windows over the map. Slots and what is in them come up to 260 by themselves. */
    private static final float WINDOW = 140;
    private static final float OVER_CARD = 70;
    private static final int FRESH_MILLIS = 6000;
    private static final int DOUBLE_CLICK = 300;
    /** Ticks a project must wait for samples before their page opens. A lab that has some needs a tick or two to start. */
    private static final int SAMPLES_AFTER = 10;
    private static final int TIP_W = 200;

    private static final List<Branch> BRANCHES = ResearchNode.slices();

    private final ResearchMap map = new ResearchMap();
    private final ResearchArt art = new ResearchArt();
    private final ItemStack labItem;
    private ResearchLabLayout layout;
    private ResearchMapRules rules;

    @Nullable
    private ResearchNode selected;
    private boolean samplesOpen;
    private boolean agesOpen;
    /** The project the sample panel last opened itself for, so it does not come back after the player closed it. */
    @Nullable
    private ResearchNode askedFor;
    /** The project that waits for samples now, and for how many ticks it has. */
    @Nullable
    private ResearchNode waitsFor;
    private int waited;
    /** The queue place whose buttons are out, or -1. */
    private int moving = -1;
    /** The list of the whole queue, and how many of its rows are scrolled past. */
    private boolean queueOpen;
    private int queueScroll;

    /** A project another screen asked for, shown when the next lab opens. */
    @Nullable
    private static ResearchNode asked;

    private boolean started;
    private com.wrights.research.ResearchSet knownMask = com.wrights.research.ResearchSet.EMPTY;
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
        labItem = new ItemStack(menu.labAge() < Ages.LAST ? ModBlocks.BASIC_RESEARCH_LAB.get() : ModBlocks.RESEARCH_LAB.get());
        this.imageWidth = ResearchLabMenu.WIDTH;
        this.imageHeight = ResearchLabMenu.HEIGHT;
        menu.showSlots(false);
        rules = read();
    }

    @Override
    protected void init() {
        super.init();
        layout = ResearchLabLayout.of(this.width, this.height);
        leftPos = layout.slotsLeft();
        topPos = layout.window().y();
        map.place(layout.map(), 1.0 / (minecraft.getWindow().getGuiScale() * WrightsGuiScale.factor()));
    }

    private static MutableComponent text(String key, Object... values) {
        return Component.translatable("screen.wrights.lab_" + key, values);
    }

    private static Component name(ResearchNode node) {
        return Research.name(node);
    }

    /** The same with the level that is next, or that the labs are on. */
    private Component nextName(ResearchNode node) {
        return Research.name(node, rules.next(node));
    }

    /** Samples the next level costs. */
    private int cost(ResearchNode node) {
        return Research.cost(node, rules.mask());
    }

    private ResearchMapRules read() {
        return new ResearchMapRules(menu.doneMask(), menu.age(), menu.target(), menu.queue(), menu.mine(), menu.waits(), menu.labAge(), menu.dark());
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
            if (rules.target() != null) {
                map.open(rules.target(), 0, true);
            }
            show(asked);
            asked = null;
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
            if (waitsFor != rules.target()) {
                waitsFor = rules.target();
                waited = 0;
            }
            if (++waited > SAMPLES_AFTER && askedFor != rules.target() && !agesOpen) {
                askedFor = rules.target();
                showSamples(true);
            }
        } else {
            askedFor = null;
            waitsFor = null;
        }
    }

    private void showSamples(boolean open) {
        samplesOpen = open;
        queueOpen &= !open;
        menu.showSlots(open && !agesOpen);
    }

    private void showAges(boolean open) {
        agesOpen = open;
        menu.showSlots(samplesOpen && !open);
    }

    /** How far the next level of a project is, 0 to 1, counting the samples the labs are working on. */
    @Override
    public float progressOf(ResearchNode node) {
        float points = menu.points(node);
        if (node == rules.target()) {
            points += menu.progress();
        }
        return Math.clamp(points / Math.max(1, cost(node)), 0F, 1F);
    }

    // ------------------------------------------------------------------ drawing

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        long now = Util.getMillis();
        map.tick(Math.min(0.25, (now - lastFrame) / 1000.0));
        lastFrame = now;
        HoloDraw draw = new HoloDraw(graphics);
        Area window = layout.window();
        draw.framed(window.x(), window.y(), window.w(), window.h(), 5, HoloStyle.PANEL_TOP, HoloStyle.PANEL_SOLID, HoloStyle.EDGE);
        draw.framed(window.x() + 2, window.y() + 2, window.w() - 4, window.h() - 4, 4, HoloStyle.PANEL_TOP, HoloStyle.PANEL_SOLID, HoloStyle.CYAN);
        Draw.flush(graphics);
        if (agesOpen) {
            AgePage.render(draw, layout.agePage(), status(), rules.mine(), mouseX, mouseY);
            return;
        }
        topBar(draw, mouseX, mouseY);
        ResearchNode over = nodeAt(mouseX, mouseY);
        map.under(overMap(now));
        map.draw(draw, this, rules, labItem, selected, over, overSlice(mouseX, mouseY), now < freshUntil ? fresh : List.of(), now);
        bottomBar(draw, mouseX, mouseY, now);
        Draw.push(graphics);
        Draw.move(graphics, 0F, 0F, WINDOW);
        overMap(draw, mouseX, mouseY, now);
        if (samplesOpen) {
            samplePanel(draw);
        } else if (selected != null) {
            card(draw, mouseX, mouseY);
        }
        if (queueOpen) {
            queueList(draw, mouseX, mouseY);
        }
        Draw.flush(graphics);
        Draw.pop(graphics);
    }

    private Breakthrough.Status status() {
        return Breakthrough.status(minecraft.player, rules.age(), menu.built(), menu.flown(), rules.mask());
    }

    private void topBar(HoloDraw draw, int mouseX, int mouseY) {
        Area title = layout.title();
        if (menu.usesPower()) {
            Area name = layout.titleOverPower();
            draw.text(text("title"), name.x(), name.y() + 1, name.w(), 1.1F, HoloStyle.TEXT);
            power(draw);
        } else {
            draw.text(text("title"), title.x(), title.y() + 6, title.w(), 1.1F, HoloStyle.TEXT);
        }
        for (Branch branch : BRANCHES) {
            Area at = layout.branches().get(BRANCHES.indexOf(branch));
            draw.button(at.x(), at.y(), at.w(), at.h(), branch == map.slice(), at.has(mouseX, mouseY));
            draw.rect(at.x() + 4, at.y() + at.h() - 2.5F, at.w() - 8, 1.5F, ResearchMap.color(branch));
            BranchTab.draw(draw, art, branch, new Area(at.x(), at.y() - 1, at.w(), at.h()), 15, 0.9F, HoloStyle.TEXT);
        }
        Area at = layout.samples();
        ResearchNode target = rules.target();
        int age = target == null ? Ages.FIRST : Math.min(menu.sampleAge(target), Ages.LAST);
        boolean asks = rules.waits() == Wait.SAMPLES;
        draw.button(at.x(), at.y(), at.w(), at.h(), samplesOpen, at.has(mouseX, mouseY));
        draw.item(new ItemStack(ModItems.sample(age)), at.x() + 13, at.y() + at.h() / 2F, 16);
        draw.text(Component.literal("x " + menu.samplesFor(target)), at.x() + 25, at.y() + 6, at.w() - 30, 1F, asks ? WARNING : HoloStyle.TEXT);
    }

    /** What this lab holds. Orange when that is less than it needs. */
    private void power(HoloDraw draw) {
        Area at = layout.power();
        int capacity = WrightsConfig.labCapacity();
        int stored = Math.min(capacity, menu.energy());
        ResearchNode node = menu.on() != null ? menu.on() : rules.target();
        boolean low = menu.dark() || node != null && node.age() <= menu.labAge() && stored < WrightsConfig.researchPerTick(node.age());
        draw.text(text("power_gauge", LabPowerText.number(stored)), at.x(), at.y(), at.w(), 0.75F, low ? WARNING : HoloStyle.LIGHT_CYAN);
        draw.bar(at.x(), at.y() + 8, at.w(), 5, 10, (float) stored / capacity, low ? WARNING : HoloStyle.CYAN);
    }

    private static ItemStack sampleFor(@Nullable ResearchNode node) {
        return new ItemStack(ModItems.sample(node == null ? Ages.FIRST : node.age()));
    }

    /** The scissor counts real GUI pixels, also when the screen is drawn smaller. */
    @Override
    public void clip(GuiGraphics graphics, Area area) {
        float factor = WrightsGuiScale.factor();
        graphics.enableScissor(
                Math.round((area.x() - this.width / 2F) * factor + this.width / 2F),
                Math.round((area.y() - this.height / 2F) * factor + this.height / 2F),
                Math.round((area.x() + area.w() - this.width / 2F) * factor + this.width / 2F),
                Math.round((area.y() + area.h() - this.height / 2F) * factor + this.height / 2F));
    }

    /** What a project unlocks, with its middle at x, y. */
    @Override
    public void picture(HoloDraw draw, ResearchNode node, float x, float y, float size, boolean bright, boolean grey) {
        art.picture(draw, node, x, y, size, bright, grey);
    }

    /** The slice the mouse points at on the whole map: its part of the map, its name plate or its button. */
    @Nullable
    private Branch overSlice(double mouseX, double mouseY) {
        for (Branch branch : BRANCHES) {
            if (layout.branches().get(BRANCHES.indexOf(branch)).has(mouseX, mouseY) || map.whole() && !queueOpen && layout.plates().get(BRANCHES.indexOf(branch)).has(mouseX, mouseY)) {
                return branch;
            }
        }
        return layout.map().has(mouseX, mouseY) && !covered(mouseX, mouseY) && map.on(mouseX, mouseY) ? map.sliceAt(mouseX, mouseY) : null;
    }

    /** The picture on a category's button, with its middle at x, y. */
    private void branchPicture(HoloDraw draw, Branch branch, float x, float y, float size) {
        art.branch(draw, branch, x, y, size);
    }

    /** Category and age of a project. */
    private static MutableComponent where(ResearchNode node) {
        return text("where", Component.translatable(node.branch().nameKey()), Component.translatable(Ages.nameKey(node.age())));
    }

    /** The small things on the map's window: the names of the slices, the way back, zoom, whose lab it is, what is new. */
    /** Where all of that lies, and the card and lists over it. */
    private List<Area> overMap(long now) {
        List<Area> over = new ArrayList<>();
        if (map.whole()) {
            over.addAll(layout.plates());
        } else {
            over.addAll(List.of(layout.zoomIn(), layout.zoomOut(), layout.back()));
            if (map.slice() != null && selected == null && !samplesOpen) {
                over.add(layout.open());
            }
        }
        if (samplesOpen) {
            over.add(layout.samplePanel());
        } else if (selected != null) {
            over.add(layout.card());
        }
        if (queueOpen) {
            over.add(layout.queueList().panel());
        }
        Area window = layout.map();
        if (!rules.mine() || now < freshUntil) {
            // The line that says whose lab it is, or that there is something new.
            over.add(new Area(window.x() + 95, window.y(), window.w() - 190, now < freshUntil ? 35 : 17));
        }
        return over;
    }

    private void overMap(HoloDraw draw, int mouseX, int mouseY, long now) {
        Area window = layout.map();
        if (map.whole()) {
            for (Branch branch : BRANCHES) {
                Area at = layout.plates().get(BRANCHES.indexOf(branch));
                Area panel = layout.samplePanel();
                // The pictures on the plates lie so high that they would show through the open samples.
                if (!samplesOpen || at.x() + at.w() <= panel.x() || at.y() >= panel.y() + panel.h()) {
                    plate(draw, branch, at, branch == overSlice(mouseX, mouseY));
                }
            }
        } else {
            // The card says what category its project is of.
            if (map.slice() != null && selected == null && !samplesOpen) {
                plate(draw, map.slice(), layout.open(), false);
            }
            Area out = layout.zoomOut();
            Area in = layout.zoomIn();
            Area back = layout.back();
            draw.button(out.x(), out.y(), out.w(), out.h(), false, out.has(mouseX, mouseY));
            draw.button(in.x(), in.y(), in.w(), in.h(), false, in.has(mouseX, mouseY));
            draw.rect(out.x() + 5, out.y() + 8, 8, 2, HoloStyle.TEXT);
            draw.rect(in.x() + 5, in.y() + 8, 8, 2, HoloStyle.TEXT);
            draw.rect(in.x() + 8, in.y() + 5, 2, 8, HoloStyle.TEXT);
            draw.button(back.x(), back.y(), back.w(), back.h(), false, back.has(mouseX, mouseY));
            draw.centered(text("all_slices"), back.x() + back.w() / 2F, back.y() + 5, back.w() - 8, 1F, HoloStyle.TEXT);
        }
        float middle = window.x() + window.w() / 2F;
        if (!rules.mine()) {
            ResearchMap.label(draw, text("read_only", menu.ownerName()), middle, window.y() + 6, window.w() - 190, 1F, WARNING);
        }
        if (now < freshUntil) {
            Component news = fresh.size() == 1 ? text("fresh_one") : text("fresh", fresh.size());
            ResearchMap.label(draw, news, middle, window.y() + 20, window.w() - 190, 1.5F, AgePage.GOOD);
        }
        Draw.flush(draw.graphics);
    }

    /** A category's picture and name, and how many of its projects can be started. */
    private void plate(HoloDraw draw, Branch branch, Area at, boolean hover) {
        int color = ResearchMap.color(branch);
        draw.framed(at.x(), at.y(), at.w(), at.h(), 3, HoloStyle.PANEL_SOLID, HoloStyle.PANEL_SOLID, hover ? HoloStyle.TEXT : color);
        Draw.flush(draw.graphics);
        boolean small = at.h() < ResearchLabLayout.OPEN_H;
        int up = at.h() < ResearchLabLayout.PLATE_H ? 2 : 0;
        branchPicture(draw, branch, at.x() + (small ? 9 : 13), at.y() + at.h() / 2F, small ? 11 : 16);
        draw.text(Component.translatable(branch.nameKey()), at.x() + (small ? 17 : 25), at.y() + (small ? 3 : 4 - up), at.w() - (small ? 20 : 29), 1F, color);
        if (small) {
            return;
        }
        int ready = rules.ready(branch);
        draw.text(text("ready", ready), at.x() + 25, at.y() + 14 - up, at.w() - 29, 0.8F, ready > 0 ? HoloStyle.TEXT : HoloStyle.MUTED);
    }

    /** Every project in the queue, with buttons to move and remove it. */
    private void queueList(HoloDraw draw, int mouseX, int mouseY) {
        ResearchLabLayout.QueueList list = layout.queueList();
        Area panel = list.panel();
        List<ResearchNode> queue = rules.queue();
        queueScroll = Math.clamp(queueScroll, 0, Math.max(0, queue.size() - list.rows()));
        Draw.push(draw.graphics);
        // Over the pictures on the card below it.
        Draw.move(draw.graphics, 0F, 0F, OVER_CARD);
        draw.framed(panel.x(), panel.y(), panel.w(), panel.h(), 4, HoloStyle.PANEL_SOLID, HoloStyle.PANEL_SOLID, HoloStyle.CYAN);
        Draw.flush(draw.graphics);
        draw.text(text("queue_title", queue.size()), panel.x() + 8, panel.y() + 7, panel.w() - 30, 1F, HoloStyle.TEXT);
        Area close = list.close();
        draw.centered(Component.literal("x"), close.x() + close.w() / 2F, close.y() + 3, 10, 1F, close.has(mouseX, mouseY) ? HoloStyle.TEXT : HoloStyle.MUTED);
        for (int i = 0; i < list.rows() && queueScroll + i < queue.size(); i++) {
            int place = queueScroll + i;
            ResearchNode node = queue.get(place);
            Area row = list.row(i);
            draw.framed(row.x(), row.y(), row.w(), row.h(), 2, HoloStyle.PANEL_TOP, HoloStyle.PANEL_BOTTOM, row.has(mouseX, mouseY) ? HoloStyle.LIGHT_CYAN : HoloStyle.INNER_EDGE);
            Draw.flush(draw.graphics);
            draw.centered(Component.literal(String.valueOf(place + 1)), row.x() + 9, row.y() + 5, 14, 0.9F, HoloStyle.MUTED);
            picture(draw, node, row.x() + 25, row.y() + row.h() / 2F, 14, false, node.age() > rules.reach());
            draw.text(Research.name(node, rules.levelAt(place)), row.x() + 36, row.y() + 5, row.w() - 38 - (rules.mine() ? 48 : 0), 0.9F, HoloStyle.TEXT);
            if (rules.mine()) {
                moveButtons(draw, place, list.buttons(i), new String[] {"^", "v", "x"}, mouseX, mouseY);
            }
        }
        if (queue.size() > list.rows()) {
            Area track = list.track();
            float size = track.h() * (float) list.rows() / queue.size();
            draw.rect(track.x() + 1, track.y(), 2, track.h(), HoloStyle.BAR_OFF);
            draw.rect(track.x() + 1, track.y() + (track.h() - size) * queueScroll / (queue.size() - list.rows()), 2, size, HoloStyle.CYAN);
        }
        Draw.flush(draw.graphics);
        Draw.pop(draw.graphics);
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
                Draw.flush(draw.graphics);
            }
            picture(draw, target, run.x() + 15, run.y() + run.h() / 2F, 20, false, false);
            float x = run.x() + 30;
            float room = run.w() - 33;
            Wait waits = rules.waits();
            // With more labs their speed gets a line of its own, so the others move closer together.
            boolean dark = rules.dark();
            boolean team = menu.labs() > 1 || dark;
            draw.text(waits == Wait.NOTHING ? nextName(target) : waits == Wait.POWER && menu.on() != null ? LabPowerText.needs(menu.on()) : waiting(), x, run.y() + (team ? 2 : 4), room, 0.85F, waits == Wait.NOTHING ? HoloStyle.TEXT : WARNING);
            int cost = cost(target);
            float bar = run.y() + (team ? 11 : 16);
            draw.bar(x, bar, 62, team ? 5 : 6, 10, progressOf(target), waits == Wait.NOTHING ? HoloStyle.CYAN : WARNING);
            draw.text(Component.literal(menu.points(target) + "/" + cost), x + 65, bar - 1, room - 65, 0.85F, HoloStyle.TEXT);
            if (team) {
                draw.text(dark ? darkLine() : speed(), x, run.y() + 19, room, 0.8F, dark ? WARNING : HoloStyle.LIGHT_CYAN);
            }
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
        Area more = layout.more();
        if (queue.size() > layout.queue().size()) {
            draw.button(more.x(), more.y(), more.w(), more.h(), queueOpen, more.has(mouseX, mouseY));
            draw.centered(Component.literal("+" + (queue.size() - layout.queue().size())), more.x() + more.w() / 2F, more.y() + 7, more.w() - 4, 1F, HoloStyle.TEXT);
        }
        Draw.flush(draw.graphics);
        if (moving >= 0) {
            Draw.push(draw.graphics);
            Draw.move(draw.graphics, 0F, 0F, WINDOW);
            moveButtons(draw, moving, layout.queueButtons(moving), new String[] {"<", ">", "x"}, mouseX, mouseY);
            Draw.pop(draw.graphics);
        }

        if (layout.goals() != null) {
            goalBar(draw, layout.goals());
        }
        Area see = layout.seeGoals();
        boolean open = rules.mine() && AgePage.ready(status());
        if (open) {
            draw.bright(see.x(), see.y(), see.w(), see.h(), see.has(mouseX, mouseY));
        } else {
            draw.button(see.x(), see.y(), see.w(), see.h(), false, see.has(mouseX, mouseY));
        }
        draw.centered(text(open ? "open_age" : "see_goals"), see.x() + see.w() / 2F, see.y() + 6, see.w() - 8, 1F, open ? HoloStyle.DARK_TEXT : HoloStyle.TEXT);
        Draw.flush(draw.graphics);
    }

    private Component waiting() {
        ResearchNode target = rules.target();
        return switch (rules.waits()) {
            case LAB -> needsLab();
            case POWER -> text("power_out");
            case AGE -> text("waits_age", Component.translatable(Ages.nameKey(target.age())));
            default -> text("put_in", Component.translatable(WrightTier.nameKey(target.age())));
        };
    }

    /** Under the project: how to get power, or that only this lab stands still while others work. */
    private Component darkLine() {
        return rules.waits() == Wait.POWER ? LabPowerText.howShort(menu.ports()) : text("power_out");
    }

    /** How many labs work together, and how fast that makes them. */
    private MutableComponent speed() {
        return text("speed", menu.labs(), String.format(java.util.Locale.ROOT, "%.1f", LabTeam.total(menu.labs())));
    }

    private static Component needsLab() {
        return text("needs_lab", name(ResearchNode.RESEARCH_LAB));
    }

    /** The next age, with a part of the bar for each of its goals. */
    private void goalBar(HoloDraw draw, Area at) {
        Breakthrough.Status status = status();
        List<Boolean> goals = AgePage.goalsMet(status);
        if (goals.isEmpty()) {
            draw.text(AgePage.bar(status), at.x(), at.y() + 8, at.w(), 1F, Ages.color(status.age()));
            return;
        }
        int met = (int) goals.stream().filter(done -> done).count();
        int color = Ages.color(status.age() + 1);
        draw.text(AgePage.bar(status), at.x(), at.y() + 3, at.w(), 0.85F, HoloStyle.TEXT);
        Component count = text("goals", met, goals.size());
        float room = Math.min(56, draw.font.width(count) * 0.75F);
        draw.bar(at.x(), at.y() + 14, at.w() - room - 6, 6, goals.size(), (float) met / goals.size(), color);
        draw.text(count, at.x() + at.w() - room, at.y() + 14, room, 0.75F, HoloStyle.TEXT);
    }

    /** Sooner, later and away, for a queued project. */
    private void moveButtons(HoloDraw draw, int place, List<Area> buttons, String[] signs, int mouseX, int mouseY) {
        boolean[] can = {rules.canUp(place), rules.canDown(place), true};
        for (int i = 0; i < 3; i++) {
            Area at = buttons.get(i);
            boolean hover = can[i] && at.has(mouseX, mouseY);
            draw.framed(at.x(), at.y(), at.w(), at.h(), 1, HoloStyle.PANEL_SOLID, HoloStyle.PANEL_SOLID, hover ? HoloStyle.LIGHT_CYAN : HoloStyle.EDGE);
            Draw.flush(draw.graphics);
            draw.centered(Component.literal(signs[i]), at.x() + at.w() / 2F + 0.5F, at.y() + at.h() / 2F - 4, 10, 1F,
                    !can[i] ? HoloStyle.INNER_EDGE : i == 2 ? AgePage.BAD : HoloStyle.TEXT);
        }
        Draw.flush(draw.graphics);
    }

    private void card(HoloDraw draw, int mouseX, int mouseY) {
        ResearchNode node = selected;
        Area card = layout.card();
        Look look = rules.look(node);
        float nx = map.sx(node);
        float ny = map.sy(node);
        if (layout.map().has(nx, ny) && nx < card.x() - 8) {
            clip(draw.graphics, layout.map());
            float r = map.selectedRadius();
            draw.line(nx + r, ny, card.x() - 8, card.y() + 24, 1.5F, HoloStyle.LIGHT_CYAN);
            draw.line(card.x() - 8, card.y() + 24, card.x(), card.y() + 24, 1.5F, HoloStyle.LIGHT_CYAN);
            Draw.flush(draw.graphics);
            draw.graphics.disableScissor();
        }
        draw.framed(card.x(), card.y(), card.w(), card.h(), 4, HoloStyle.PANEL_SOLID, HoloStyle.PANEL_SOLID, HoloStyle.CYAN);
        Draw.flush(draw.graphics);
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
        Component price = menu.paysPower() ? LabPowerText.price(node) : null;
        Component about = unknown ? needsFirst(node) : Research.about(node, rules.mask());
        List<ResearchNode> opens = node.opens();
        ProjectCard.Lab at = ProjectCard.lab(card, node.leveled(), look == Look.FOUND, price != null, AgePage.linesOf(draw, about, room), opens.size());
        if (look != Look.FOUND) {
            int cost = cost(node);
            if (price != null) {
                draw.item(new ItemStack(ModBlocks.COAL_GENERATOR.get()), x + 5, at.price() + 4, 10);
                draw.text(price, x + 14, at.price(), room - 14, 0.85F, HoloStyle.TEXT);
            }
            Component samples = look == Look.RUNNING && rules.waits() == Wait.NOTHING
                    ? text("next_sample", menu.points(node), cost, WrightsHud.clock(menu.secondsLeft()))
                    : text("samples_needed", menu.points(node), cost, Component.translatable(WrightTier.nameKey(node.age())));
            draw.item(sampleFor(node), x + 5, at.samples() + 4, 12);
            draw.text(samples, x + 14, at.samples(), room - 14, 0.85F, HoloStyle.TEXT);
        }
        levels(draw, rules, node, x, card.y() + 45, room);
        AgePage.lines(draw, about, x, at.top(), room, at.lines());
        opens(draw, node, opens, at, x, room);

        Act act = rules.act(node);
        if (rules.more(node)) {
            Area more = moreButton();
            draw.bright(more.x(), more.y(), more.w(), more.h(), more.has(mouseX, mouseY));
            draw.centered(text("add_level", rules.moreLevel(node), node.levels()), more.x() + more.w() / 2F, more.y() + 6, more.w() - 6, 1F, HoloStyle.DARK_TEXT);
            button = new Area(button.x(), button.y(), button.w() - more.w() - 4, button.h());
        }
        float middle = button.x() + button.w() / 2F;
        if (act == Act.NONE) {
            boolean found = rules.why(node) == Why.FOUND;
            draw.button(button.x(), button.y(), button.w(), button.h(), false, false);
            if (found) {
                draw.tick(button.x() + 8, button.y() + 6, AgePage.GOOD);
            }
            // What to research first stands over it already.
            Component why = unknown && rules.why(node) == Why.NEEDS ? text("needs_more") : why(node);
            foot(draw, why, middle + (found ? 6 : 0), button.y() + 6, button.w() - (found ? 34 : 10), found ? AgePage.GOOD : HoloStyle.MUTED);
        } else if (act == Act.RESEARCH || act == Act.QUEUE) {
            draw.bright(button.x(), button.y(), button.w(), button.h(), button.has(mouseX, mouseY));
            draw.centered(text(act == Act.RESEARCH ? "research" : "add"), middle, button.y() + 6, button.w() - 10, 1F, HoloStyle.DARK_TEXT);
        } else {
            draw.button(button.x(), button.y(), button.w(), button.h(), false, button.has(mouseX, mouseY));
            draw.centered(text(act == Act.STOP ? "stop_button" : "remove"), middle, button.y() + 6, button.w() - 10, 1F, HoloStyle.TEXT);
        }
    }

    /** What the project opens, under the words about it. */
    private void opens(HoloDraw draw, ResearchNode node, List<ResearchNode> opens, ProjectCard.Lab place, float x, float room) {
        float top = place.opensAt();
        switch (place.opens()) {
            case NAMES -> {
                draw.text(text("then"), x, top, room, 0.75F, HoloStyle.MUTED);
                for (int i = 0; i < place.shown(); i++) {
                    float y = top + 9 + i * place.row() + (place.row() - 15) / 2F;
                    ResearchNode next = opens.get(i);
                    picture(draw, next, x + 7, y + 6, Math.min(13, place.row()), false, false);
                    draw.text(node.leveled() && next.needsLevel(node) < node.levels() ? text("then_at", name(next), next.needsLevel(node), node.levels()) : name(next), x + 18, y + 3, room - 18, 0.85F, next.done(rules.mask()) ? HoloStyle.LIGHT_CYAN : HoloStyle.TEXT);
                }
            }
            case PICTURES -> {
                draw.text(text("then"), x, top, room, 0.75F, HoloStyle.MUTED);
                for (int i = 0; i < place.shown(); i++) {
                    ResearchNode next = opens.get(i);
                    float at = x + 9 + i * 24;
                    draw.framed(at - 9, top + 8, 19, 19, 2, HoloStyle.PANEL_TOP, HoloStyle.PANEL_BOTTOM, HoloStyle.INNER_EDGE);
                    Draw.flush(draw.graphics);
                    if (known(next)) {
                        picture(draw, next, at + 0.5F, top + 17.5F, 14, false, false);
                    } else {
                        draw.centered(Component.literal("?"), at + 0.5F, top + 14, 14, 1F, HoloStyle.MUTED);
                    }
                    if (next.needsLevel(node) < node.levels()) {
                        // Which of the levels opens it.
                        draw.text(text("at_level", next.needsLevel(node), node.levels()), at + 13, top + 14, room - i * 24 - 24, 0.75F, next.met(node, rules.mask()) ? HoloStyle.LIGHT_CYAN : HoloStyle.TEXT);
                    }
                }
            }
            case LINE -> {
                // The bar for the levels takes the room of the pictures: the same on one line.
                Component then = text("then");
                draw.text(then, x, top + 3, room, 0.75F, HoloStyle.MUTED);
                float at = x + draw.font.width(then) * 0.75F + 11;
                ResearchNode next = opens.getFirst();
                Draw.flush(draw.graphics);
                if (known(next)) {
                    picture(draw, next, at, top + 6, 12, false, false);
                } else {
                    draw.centered(Component.literal("?"), at, top + 2, 14, 1F, HoloStyle.TEXT);
                }
                if (next.needsLevel(node) < node.levels()) {
                    draw.text(text("at_level", next.needsLevel(node), node.levels()), at + 10, top + 3, x + room - at - 10, 0.75F, next.met(node, rules.mask()) ? HoloStyle.LIGHT_CYAN : HoloStyle.TEXT);
                }
            }
            case NONE -> {
            }
        }
    }

    /** Words on a wide button that cannot be pressed: on two lines when one would make them too small to read. {@code y}: of one line. */
    static void foot(HoloDraw draw, Component text, float x, float y, float room, int color) {
        if (draw.font.width(text) * 0.8F <= room) {
            draw.centered(text, x, y, room, 0.9F, color);
            return;
        }
        List<FormattedCharSequence> lines = draw.font.split(text, (int) (room / 0.75F));
        if (lines.size() > 2) {
            foot(draw, text("needs_more"), x, y, room, color);
            return;
        }
        for (int i = 0; i < lines.size(); i++) {
            draw.line(lines.get(i), x - draw.font.width(lines.get(i)) * 0.75F / 2, y - 3.5F + i * 8, 0.75F, color);
        }
    }

    /** The bar with a part for each level, and "3/11" beside it. Nothing for a project without levels. Returns the height it takes. */
    static float levels(HoloDraw draw, ResearchMapRules rules, ResearchNode node, float x, float y, float room) {
        if (!node.leveled()) {
            return 0;
        }
        int level = rules.level(node);
        int color = level == node.levels() ? AgePage.GOOD : HoloStyle.CYAN;
        Component count = text("levels", level, node.levels());
        float w = Math.min(room / 2, draw.font.width(count) * 0.85F);
        draw.bar(x, y + 1, room - w - 6, 6, node.levels(), (float) level / node.levels(), color);
        draw.text(count, x + room - w, y, w + 0.01F, 0.85F, level == node.levels() ? AgePage.GOOD : HoloStyle.TEXT);
        return 12;
    }

    /** A name in double size, on two lines when that lets it be bigger. */
    private static void title(HoloDraw draw, Component name, float x, float y, float room) {
        if (draw.font.width(name) * ProjectCard.TITLE <= room) {
            draw.text(name, x, y + 5, room, 2F, HoloStyle.TEXT);
            return;
        }
        List<FormattedCharSequence> lines = draw.font.split(name, (int) (room / ProjectCard.TITLE));
        for (int i = 0; i < Math.min(ProjectCard.NAME_LINES, lines.size()); i++) {
            draw.line(lines.get(i), x, y + i * 12, lines.size() > ProjectCard.NAME_LINES ? 0.9F : ProjectCard.TITLE, HoloStyle.TEXT);
        }
    }

    private boolean known(ResearchNode node) {
        return node == selected || rules.level(node) > 0 || node.needs(1).stream().allMatch(need -> node.met(need, rules.mask()) || need == selected
                && rules.look(selected) != Look.UNKNOWN);
    }

    private Area cardButton() {
        Area card = layout.card();
        return new Area(card.x() + 8, card.y() + card.h() - 27, card.w() - 16, 20);
    }

    /** Beside the button of a project with levels that is on or waits: one more level into the queue. */
    private Area moreButton() {
        Area all = cardButton();
        int w = all.w() * 2 / 5;
        return new Area(all.x() + all.w() - w, all.y(), w, all.h());
    }

    private Component why(ResearchNode node) {
        return switch (rules.why(node)) {
            case FOUND -> text("found");
            case NOT_YOURS -> text("not_yours", menu.ownerName());
            case LAB -> needsLab();
            case LATER -> text("later_age", Component.translatable(Ages.nameKey(node.age())));
            case NEEDS -> needsFirst(node);
            case NONE -> Component.empty();
        };
    }

    private Component needsFirst(ResearchNode node) {
        return ResearchPage.needsFirst(rules, node);
    }

    private void samplePanel(HoloDraw draw) {
        Area panel = layout.samplePanel();
        draw.framed(panel.x(), panel.y(), panel.w(), panel.h(), 4, HoloStyle.PANEL_SOLID, HoloStyle.PANEL_SOLID, HoloStyle.CYAN);
        Draw.flush(draw.graphics);
        for (Slot slot : menu.slots) {
            if (!slot.isActive()) {
                continue;
            }
            if (isSample(slot)) {
                sampleSlot(draw, slot);
            } else {
                draw.framed(leftPos + slot.x - 1, topPos + slot.y - 1, 18, 18, 1, HoloStyle.PANEL_BOTTOM, HoloStyle.PANEL_BOTTOM, HoloStyle.INNER_EDGE);
            }
        }
        Draw.flush(draw.graphics);
        draw.text(text("samples_title"), panel.x() + 8, panel.y() + 6, panel.w() - 30, 1F, HoloStyle.TEXT);
        draw.centered(Component.literal("x"), panel.x() + panel.w() - 10, panel.y() + 5, 10, 1F, HoloStyle.MUTED);
        float x = panel.x() + 8;
        float y = panel.y() + 46;
        float room = panel.w() - 16;
        ResearchNode target = rules.target();
        if (target == null) {
            draw.text(text("samples_any"), x, y + 5, room, 0.85F, HoloStyle.LIGHT_CYAN);
        } else if (rules.waits() == Wait.NOTHING) {
            int left = Math.max(1, cost(target) - menu.points(target));
            draw.text(nextName(target), x, y, room, 0.85F, HoloStyle.TEXT);
            draw.text(text("samples_left", left), x, y + 9, menu.labs() > 1 ? 60 : room, 0.85F, HoloStyle.LIGHT_CYAN);
            if (menu.labs() > 1) {
                draw.text(speed(), x + 64, y + 9, room - 64, 0.8F, HoloStyle.LIGHT_CYAN);
            }
        } else {
            boolean dark = rules.waits() == Wait.POWER && menu.on() != null;
            draw.text(dark ? LabPowerText.needs(menu.on()) : waiting(), x, y, room, 0.85F, WARNING);
            draw.text(dark ? LabPowerText.how(menu.ports()) : text("samples_for", nextName(target)), x, y + 9, room, 0.75F, dark ? WARNING : HoloStyle.LIGHT_CYAN);
        }
    }

    private boolean isSample(Slot slot) {
        return slot.index < menu.inventoryStart();
    }

    /** One slot for each kind, with its name. The one the project takes from is lit, and orange while it is empty. */
    private void sampleSlot(HoloDraw draw, Slot slot) {
        int age = slot.index + 1;
        ResearchNode target = rules.target();
        boolean used = target != null && menu.sampleAge(target) == age;
        boolean empty = !slot.hasItem();
        int color = Ages.color(age);
        float x = leftPos + slot.x;
        float y = topPos + slot.y;
        if (used) {
            int light = empty ? WARNING : HoloStyle.TEXT;
            draw.framed(x - 3, y - 3, 22, 22, 2, light, light, light);
            Draw.flush(draw.graphics);
        }
        draw.framed(x - 1, y - 1, 18, 18, 1, HoloStyle.PANEL_BOTTOM, HoloStyle.PANEL_BOTTOM, age > rules.age() ? HoloStyle.INNER_EDGE : color);
        Draw.flush(draw.graphics);
        draw.centered(Component.translatable(WrightTier.nameKey(age)), x + 8, y + 20, ResearchLabMenu.SAMPLE_STEP - 2, 0.75F,
                age > rules.age() ? HoloStyle.MUTED : used && empty ? WARNING : color);
    }

    /** Samples stand out in the player's inventory; everything else there is faded, as the lab has no use for it. */
    @Override
    protected void renderSlot(GuiGraphics graphics, Slot slot) {
        if (isSample(slot) && !slot.hasItem()) {
            // A faint picture of what goes here.
            graphics.renderFakeItem(new ItemStack(ModItems.sample(slot.index + 1)), slot.x, slot.y);
            Draw.push(graphics);
            Draw.move(graphics, 0F, 0F, 320F);
            graphics.fill(slot.x, slot.y, slot.x + 16, slot.y + 16, slot.index + 1 > rules.age() ? 0xD80A0C14 : 0xA80A0C14);
            Draw.pop(graphics);
        }
        if (isSample(slot) || !slot.hasItem()) {
            super.renderSlot(graphics, slot);
            return;
        }
        int x = slot.x;
        int y = slot.y;
        if (slot.getItem().getItem() instanceof ResearchSampleItem) {
            ResearchNode target = rules.target();
            boolean works = target == null || ResearchSampleItem.ageOf(slot.getItem()) >= target.age();
            graphics.fill(x, y, x + 16, y + 16, works ? 0x5022E0F2 : 0x50FFA62B);
            super.renderSlot(graphics, slot);
            return;
        }
        super.renderSlot(graphics, slot);
        Draw.push(graphics);
        // Over the item and its count, under a carried stack.
        Draw.move(graphics, 0F, 0F, 320F);
        graphics.fill(x, y, x + 16, y + 16, 0xB00A0C14);
        Draw.pop(graphics);
    }

    // ------------------------------------------------------------------ what is under the mouse

    /** Whether something lies over the map there. */
    private boolean covered(double mouseX, double mouseY) {
        return queueOpen && layout.queueList().panel().has(mouseX, mouseY)
                || map.whole() && layout.plates().stream().anyMatch(at -> at.has(mouseX, mouseY))
                || !map.whole() && List.of(layout.zoomIn(), layout.zoomOut(), layout.back()).stream().anyMatch(at -> at.has(mouseX, mouseY))
                || samplesOpen && layout.samplePanel().has(mouseX, mouseY)
                || !samplesOpen && selected != null && layout.card().has(mouseX, mouseY)
                || queuePlace(mouseX, mouseY) >= 0;
    }

    @Nullable
    private ResearchNode nodeAt(double mouseX, double mouseY) {
        if (agesOpen || !layout.map().has(mouseX, mouseY) || covered(mouseX, mouseY)) {
            return null;
        }
        return map.nodeAt(mouseX, mouseY);
    }

    /** The queued project the mouse is on, or on the buttons of. */
    private int queuePlace(double mouseX, double mouseY) {
        int size = Math.min(layout.queue().size(), rules.queue().size());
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
        ResearchNode node = nodeAt(mouseX, mouseY);
        // The open card already tells about its project.
        if (node != null && (node != selected || samplesOpen)) {
            return tip(node);
        }
        int row = queueRow(mouseX, mouseY);
        if (row >= 0) {
            return List.of(Research.name(rules.queue().get(row), rules.levelAt(row)), where(rules.queue().get(row)).withStyle(ChatFormatting.GRAY));
        }
        if (layout.more().has(mouseX, mouseY) && rules.queue().size() > layout.queue().size()) {
            return List.of(text("queue_more"));
        }
        for (Branch branch : BRANCHES) {
            if (layout.branches().get(BRANCHES.indexOf(branch)).has(mouseX, mouseY) || map.whole() && !queueOpen && layout.plates().get(BRANCHES.indexOf(branch)).has(mouseX, mouseY)) {
                return ResearchMap.tip(branch, rules, branch == map.slice());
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
                return i < queue.size() ? List.of(Research.name(queue.get(i), rules.levelAt(i)), text("queue_place", i + 1).withStyle(ChatFormatting.GRAY)) : List.of(text("queue_empty"));
            }
        }
        ResearchNode target = rules.target();
        if (target != null && layout.running().has(mouseX, mouseY)) {
            int cost = cost(target);
            List<Component> lines = new ArrayList<>(List.of(nextName(target), (rules.waits() == Wait.NOTHING ? text("next_sample", menu.points(target), cost, WrightsHud.clock(menu.secondsLeft()))
                    : waiting().copy()).withStyle(ChatFormatting.GRAY)));
            if (rules.dark() && menu.on() != null) {
                if (rules.waits() == Wait.NOTHING) {
                    lines.add(text("power_out").withStyle(ChatFormatting.GOLD));
                }
                lines.add(LabPowerText.needs(menu.on()).withStyle(ChatFormatting.GOLD));
                lines.add(LabPowerText.how(menu.ports()).withStyle(ChatFormatting.GOLD));
            }
            if (menu.labs() > 1) {
                lines.add(speed().withStyle(ChatFormatting.AQUA));
            }
            lines.add(text("speed_tip").withStyle(ChatFormatting.GRAY));
            return lines;
        }
        if (layout.samples().has(mouseX, mouseY)) {
            return List.of(text("samples_tip"));
        }
        if (samplesOpen && hoveredSlot != null && isSample(hoveredSlot) && !hoveredSlot.hasItem()) {
            return List.of(new ItemStack(ModItems.sample(hoveredSlot.index + 1)).getHoverName());
        }
        if (menu.usesPower() && layout.power().has(mouseX, mouseY)) {
            ResearchNode next = target != null && target.age() <= menu.labAge() ? target : null;
            return LabPowerText.gauge(menu.energy(), WrightsConfig.labCapacity(), menu.on(), menu.dark(), next, menu.ports());
        }
        if (layout.title().has(mouseX, mouseY) || menu.usesPower() && layout.titleOverPower().has(mouseX, mouseY)) {
            return List.of(text("home_tip"));
        }
        Branch slice = overSlice(mouseX, mouseY);
        return slice == null || slice == map.slice() || pressed && dragged > 3 ? List.of() : ResearchMap.tip(slice, rules, false);
    }

    private List<Component> tip(ResearchNode node) {
        Look look = rules.look(node);
        if (look == Look.UNKNOWN) {
            return List.of(needsFirst(node), where(node).withStyle(ChatFormatting.GRAY));
        }
        List<Component> lines = new ArrayList<>();
        lines.add(node.leveled() ? Research.name(node, rules.level(node)) : name(node));
        lines.add(where(node).withStyle(style -> style.withColor(Ages.color(node.age()) & 0xFFFFFF)));
        lines.add(Research.about(node, rules.mask()).copy().withStyle(ChatFormatting.GRAY));
        if (look != Look.FOUND) {
            lines.add(text("samples_needed", menu.points(node), cost(node), Component.translatable(WrightTier.nameKey(node.age())))
                    .withStyle(ChatFormatting.GOLD));
            Component price = menu.paysPower() ? LabPowerText.price(node) : null;
            if (price != null) {
                lines.add(price.copy().withStyle(ChatFormatting.GOLD));
            }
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
        if (queueOpen && pressList(mouseX, mouseY)) {
            return;
        }
        if (layout.more().has(mouseX, mouseY) && rules.queue().size() > layout.queue().size()) {
            if (menu.getCarried().isEmpty()) {
                boolean open = !queueOpen;
                showSamples(false);
                queueOpen = open;
                click();
            }
            return;
        }
        for (Branch branch : BRANCHES) {
            if (layout.branches().get(BRANCHES.indexOf(branch)).has(mouseX, mouseY)) {
                if (map.slice() == branch) {
                    home();
                } else {
                    openSlice(branch);
                }
                return;
            }
            if (map.whole() && layout.plates().get(BRANCHES.indexOf(branch)).has(mouseX, mouseY)) {
                openSlice(branch);
                return;
            }
        }
        if (menu.usesPower() && layout.power().has(mouseX, mouseY)) {
            return;
        }
        if (layout.title().has(mouseX, mouseY) || menu.usesPower() && layout.titleOverPower().has(mouseX, mouseY)) {
            home();
            return;
        }
        if (!map.whole() && layout.back().has(mouseX, mouseY)) {
            home();
            return;
        }
        if (!map.whole() && (layout.zoomIn().has(mouseX, mouseY) || layout.zoomOut().has(mouseX, mouseY))) {
            Area window = layout.map();
            map.zoom(layout.zoomIn().has(mouseX, mouseY), window.x() + window.w() / 2.0, window.y() + window.h() / 2.0);
            closeWhenWhole();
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
            if (rules.more(selected) && moreButton().has(mouseX, mouseY)) {
                send(ResearchLabMenu.button(ResearchLabMenu.QUEUE, selected));
            } else if (cardButton().has(mouseX, mouseY)) {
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
        if (rules.mine() && moving >= 0 && moving < queue.size() && pressMove(moving, layout.queueButtons(moving), mouseX, mouseY)) {
            return true;
        }
        for (int i = 0; i < Math.min(queue.size(), layout.queue().size()); i++) {
            if (layout.queue().get(i).has(mouseX, mouseY)) {
                show(queue.get(i));
                return true;
            }
        }
        return false;
    }

    /** Sooner, later or away, for the project at that place in the queue. */
    private boolean pressMove(int place, List<Area> buttons, double mouseX, double mouseY) {
        ResearchNode node = rules.queue().get(place);
        int nth = rules.nth(place);
        if (buttons.get(0).has(mouseX, mouseY)) {
            if (rules.canUp(place)) {
                if (place == 0) {
                    send(ResearchLabMenu.button(ResearchLabMenu.PICK, node));
                } else {
                    button(ResearchLabMenu.button(ResearchLabMenu.UP, node, nth));
                }
            }
            return true;
        }
        if (buttons.get(1).has(mouseX, mouseY)) {
            if (rules.canDown(place)) {
                button(ResearchLabMenu.button(ResearchLabMenu.DOWN, node, nth));
            }
            return true;
        }
        if (buttons.get(2).has(mouseX, mouseY)) {
            button(ResearchLabMenu.button(ResearchLabMenu.REMOVE, node, nth));
            return true;
        }
        return false;
    }

    /** The place in the queue whose row in its list the mouse is on, or -1. */
    private int queueRow(double mouseX, double mouseY) {
        for (int i = 0; queueOpen && i < layout.queueList().rows() && queueScroll + i < rules.queue().size(); i++) {
            if (layout.queueList().row(i).has(mouseX, mouseY)) {
                return queueScroll + i;
            }
        }
        return -1;
    }

    private boolean pressList(double mouseX, double mouseY) {
        ResearchLabLayout.QueueList list = layout.queueList();
        if (!list.panel().has(mouseX, mouseY)) {
            return false;
        }
        if (list.close().has(mouseX, mouseY)) {
            queueOpen = false;
            click();
            return true;
        }
        int place = queueRow(mouseX, mouseY);
        if (place >= 0) {
            if (!rules.mine() || !pressMove(place, list.buttons(place - queueScroll), mouseX, mouseY)) {
                show(rules.queue().get(place));
            }
        }
        return true;
    }

    private void closeSamples() {
        // Not with something in the hand: there would be no slot left to put it in.
        if (menu.getCarried().isEmpty()) {
            showSamples(false);
            click();
        }
    }

    static void openAt(@Nullable ResearchNode node) {
        asked = node;
    }

    /** Goes to a project and opens its card. */
    private void show(@Nullable ResearchNode node) {
        if (node == null || !menu.getCarried().isEmpty()) {
            return;
        }
        selected = node;
        showSamples(false);
        queueOpen = false;
        // A little to the right of it, so it is not under the card.
        map.open(node, layout.card().w() / 2.0, false);
        click();
    }

    private void openSlice(Branch branch) {
        selected = selected != null && selected.branch() == branch ? selected : null;
        map.open(branch, rules, false);
        click();
    }

    /** The whole map has no cards. */
    private void closeWhenWhole() {
        if (map.whole()) {
            selected = null;
        }
    }

    private void home() {
        map.showAll(false);
        closeWhenWhole();
        click();
    }

    /** What the button on a project's card does. Starting and queueing have their own sound from the server, so they do not click too. */
    private void act(ResearchNode node) {
        switch (rules.act(node)) {
            case RESEARCH -> send(ResearchLabMenu.button(ResearchLabMenu.PICK, node));
            case STOP -> button(ResearchLabMenu.button(ResearchLabMenu.PICK, node));
            case QUEUE -> send(ResearchLabMenu.button(ResearchLabMenu.QUEUE, node));
            case REMOVE -> remove(node);
            case NONE -> {
            }
        }
    }

    /** Out of the queue. Of a project with levels the last one that waits. */
    private void remove(ResearchNode node) {
        button(ResearchLabMenu.button(ResearchLabMenu.REMOVE, node, Collections.frequency(rules.queue(), node) - 1));
    }

    private void clickMap(double mouseX, double mouseY) {
        ResearchNode node = nodeAt(mouseX, mouseY);
        if (node != null) {
            lastEmptyClick = 0;
            if (Screen.hasShiftDown()) {
                if (rules.canQueue(node)) {
                    send(ResearchLabMenu.button(ResearchLabMenu.QUEUE, node));
                } else if (rules.act(node) == Act.REMOVE) {
                    remove(node);
                }
                return;
            }
            if (menu.getCarried().isEmpty()) {
                showSamples(false);
                selected = node;
                click();
                map.show(node, layout.card().x() - 30, layout.card().w() / 2.0);
            }
            return;
        }
        if (map.on(mouseX, mouseY) && map.sliceAt(mouseX, mouseY) != null && map.sliceAt(mouseX, mouseY) != map.slice()) {
            openSlice(map.sliceAt(mouseX, mouseY));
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
                map.drag(x, y);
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
        if (!agesOpen && queueOpen && layout.queueList().panel().has(x, y)) {
            // It is kept inside the list when it is drawn.
            queueScroll -= (int) Math.signum(scrollY);
            return true;
        }
        if (!agesOpen && layout.map().has(x, y) && !(samplesOpen && layout.samplePanel().has(x, y))) {
            map.wheel(scrollY, x, y);
            closeWhenWhole();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    protected boolean hasClickedOutside(double mouseX, double mouseY, int left, int top, int button) {
        return !layout.window().has(mouseX, mouseY);
    }

    // ------------------------------------------------------------------ for development pictures

    ResearchMap map() {
        return map;
    }

    /** Opens the screen the way a picture of it needs (see {@link DevShotSteps}). */
    void pose(@Nullable ResearchNode node, @Nullable Branch slice, boolean samples, boolean ages, boolean queue) {
        selected = node;
        askedFor = rules.target();
        showSamples(samples);
        showAges(ages);
        queueOpen = queue;
        if (node != null) {
            map.open(node, layout.card().w() / 2.0, true);
        } else if (slice != null) {
            map.open(slice, rules, true);
        } else {
            map.showAll(true);
        }
    }
}
