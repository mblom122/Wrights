package com.wrights.client;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.block.ResearchLabBlockEntity;
import com.wrights.drone.WrightTier;
import com.wrights.item.ModItems;
import com.wrights.item.WrightItem;
import com.wrights.menu.ResearchLabMenu;
import com.wrights.research.Research;
import com.wrights.research.ResearchNode;
import com.wrights.research.ResearchNode.Group;

/**
 * The Research Lab: a circuit board that opens on three category buttons, each leading to the
 * research tree of that category, with tabs to go straight from one tree to another. Beside it the
 * project under the mouse, this lab's samples and progress, and its queue. Click a project to
 * research it now, Shift+click to queue it.
 */
public class ResearchLabScreen extends PixelContainerScreen<ResearchLabMenu> {
    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "textures/gui/research_lab.png");

    /** Sizes of a category's icon: on its button and on its tab. */
    private static final int BIG = 80;
    private static final int SMALL = 16;

    private static final int CARD_X = 14;
    private static final int CARD_Y = 50;
    private static final int CARD_W = 98;
    private static final int CARD_H = 208;
    private static final int CARD_GAP = 4;

    private static final int TAB_Y = 49;
    private static final int TAB_H = 20;
    private static final int BACK_X = 14;
    private static final int BACK_W = 24;
    private static final int TAB_X = 41;
    private static final int TAB_W = 90;
    private static final int TAB_STEP = 92;

    private static final int CHIP = 24;
    private static final int TRACE = PixelUi.rgb(20, 70, 76);
    private static final int TRACE_ON = PixelUi.rgb(60, 200, 110);
    private static final int ROW_DIM = PixelUi.rgb(90, 150, 160);
    private static final int TIP_W = 200;
    /** The colour of an empty slot, laid over items the lab has no use for. */
    private static final int FADED = PixelUi.alpha(PixelUi.rgb(92, 97, 104), 0xB8);
    private static final int QUEUE_X = 328;
    private static final int QUEUE_Y = 117;
    private static final int QUEUE_ROW = 14;
    private static final int QUEUE_W = 168;
    private static final int STOP_X = 364;
    private static final int STOP_Y = 192;
    private static final int STOP_W = 132;
    private static final int STOP_H = 14;

    /** A button on the first page, and the tree it opens. */
    private enum Category {
        CONTROLLER(PixelUi.ORANGE, Group.BUILDING, Group.TOOLS),
        WRIGHTS(PixelUi.CYAN, Group.CHASSIS, Group.ROTOR, Group.FABRICATOR, Group.CORE),
        WRIGHTPORTS(PixelUi.YELLOW, Group.PORTS, Group.PORT_MODULE, Group.BAY_UPGRADE, Group.ENERGY_UPGRADE);

        final int accent;
        final List<Group> groups;
        final List<ResearchNode> nodes = new ArrayList<>();

        Category(int accent, Group... groups) {
            this.accent = accent;
            this.groups = List.of(groups);
            for (Group group : groups) {
                nodes.addAll(group.nodes());
            }
        }

        static Category of(ResearchNode node) {
            for (Category category : CATEGORIES) {
                if (category.nodes.contains(node)) {
                    return category;
                }
            }
            return CONTROLLER;
        }

        /** The item whose model is its icon. */
        ItemStack item() {
            return switch (this) {
                case CONTROLLER -> new ItemStack(ModItems.CONTROLLER.get());
                case WRIGHTS -> WrightItem.tierStack(WrightTier.APEX);
                case WRIGHTPORTS -> new ItemStack(ModBlocks.WRIGHTPORT_ITEM.get());
            };
        }

        String nameKey() {
            return "screen.wrights.lab_cat." + name().toLowerCase(Locale.ROOT);
        }

        int done(long mask) {
            int done = 0;
            for (ResearchNode node : nodes) {
                done += node.done(mask) ? 1 : 0;
            }
            return done;
        }

        /** Projects that can be started now. */
        int open(long mask) {
            int open = 0;
            for (ResearchNode node : nodes) {
                open += node.available(mask) ? 1 : 0;
            }
            return open;
        }

        int cardX() {
            return CARD_X + ordinal() * (CARD_W + CARD_GAP);
        }

        int cardY() {
            return CARD_Y;
        }

        int tabX() {
            return TAB_X + ordinal() * TAB_STEP;
        }
    }

    private static final Category[] CATEGORIES = Category.values();

    /**
     * One chip on the board, centred on (x, y): a project, or something known from the start
     * ({@code node} null). {@code from} is the known thing its first project branches off, if any.
     */
    private record Chip(Category category, Group group, int x, int y, ResearchNode node, String label, String icon, int tier, Chip from) {
        boolean base() {
            return node == null;
        }
    }

    /** The heading in front of a row of chips. */
    private record Heading(Category category, Group group, int y) {
    }

    private final Map<Category, ItemStack> icons = new EnumMap<>(Category.class);
    private final List<Chip> chips = new ArrayList<>();
    private final List<Heading> headings = new ArrayList<>();
    /** The open tree, or null on the page with the category buttons. */
    private Category open;

    public ResearchLabScreen(ResearchLabMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.imageWidth = ResearchLabMenu.WIDTH;
        this.imageHeight = ResearchLabMenu.HEIGHT;
        for (Category category : CATEGORIES) {
            icons.put(category, category.item());
        }
        buildController();
        buildWrights();
        buildWrightports();
    }

    // ------------------------------------------------------------------ the three trees

    /** The Build tools branch off Place, known from the start. Below them Mining and the module slots lead to Scanning. */
    private void buildController() {
        headings.add(new Heading(Category.CONTROLLER, Group.BUILDING, 92));
        Chip place = new Chip(Category.CONTROLLER, Group.BUILDING, portX(0), 92, null, lang("menu.wrights.sub_place"), "place", 0, null);
        chips.add(place);
        controllerChip(ResearchNode.SHAPE, 1, 92, place);
        controllerChip(ResearchNode.EXCHANGE, 2, 92, null);
        controllerChip(ResearchNode.BLUEPRINTS, 1, 137, place);
        controllerChip(ResearchNode.MIRROR, 2, 137, null);
        headings.add(new Heading(Category.CONTROLLER, Group.TOOLS, 182));
        controllerChip(ResearchNode.MINING, 0, 182, null);
        controllerChip(ResearchNode.MODULES, 0, 227, null);
        controllerChip(ResearchNode.SCANNING, 1, 204, null);
        controllerChip(ResearchNode.ASSEMBLER_FAST_1, 2, 227, null);
        controllerChip(ResearchNode.ASSEMBLER_FAST_2, 3, 227, null);
    }

    private void controllerChip(ResearchNode node, int column, int y, Chip from) {
        chips.add(new Chip(Category.CONTROLLER, node.group(), portX(column), y, node, lang(node.nameKey() + ".short"), toolIcon(node), 0, from));
    }

    /** One row per part, Scout to Apex. */
    private void buildWrights() {
        int row = 0;
        for (Group group : Category.WRIGHTS.groups) {
            int y = 92 + row++ * 45;
            headings.add(new Heading(Category.WRIGHTS, group, y));
            Chip scout = new Chip(Category.WRIGHTS, group, 104, y, null, tierLabel(WrightTier.SCOUT), partIcon(group), WrightTier.SCOUT, null);
            chips.add(scout);
            int column = 1;
            for (ResearchNode node : group.nodes()) {
                chips.add(new Chip(Category.WRIGHTS, group, 104 + column++ * 47, y, node, tierLabel(node.tier()), partIcon(group), node.tier(), scout));
            }
        }
    }

    /** The two ports, the generator modules on one bus from the module slots, and how many upgrades of each kind a port takes. */
    private void buildWrightports() {
        headings.add(new Heading(Category.WRIGHTPORTS, Group.PORTS, 92));
        chips.add(new Chip(Category.WRIGHTPORTS, Group.PORTS, portX(0), 92, null, lang("screen.wrights.lab_base_wrightport"), "hangar", 0, null));
        int column = 1;
        for (ResearchNode node : Group.PORTS.nodes()) {
            chips.add(new Chip(Category.WRIGHTPORTS, Group.PORTS, portX(column++), 92, node, lang("screen.wrights.lab_personal"), "port", 0, null));
        }
        headings.add(new Heading(Category.WRIGHTPORTS, Group.PORT_MODULE, 137));
        Chip slots = new Chip(Category.WRIGHTPORTS, Group.PORT_MODULE, portX(0), 137, null, lang("screen.wrights.lab_base_slots"), "chip", 0, null);
        chips.add(slots);
        chips.add(new Chip(Category.WRIGHTPORTS, Group.PORT_MODULE, portX(1), 137, null, lang("screen.wrights.lab_base_fuel"), "flame", 0, slots));
        column = 2;
        for (ResearchNode node : Group.PORT_MODULE.nodes()) {
            chips.add(new Chip(Category.WRIGHTPORTS, Group.PORT_MODULE, portX(column++), 137, node, lang(node.nameKey() + ".short"), toolIcon(node), 0, slots));
        }
        buildLevels(Category.WRIGHTPORTS, Group.BAY_UPGRADE, "drone", 182);
        buildLevels(Category.WRIGHTPORTS, Group.ENERGY_UPGRADE, "battery", 227);
    }

    private static int portX(int column) {
        return 110 + column * 60;
    }

    private void buildLevels(Category category, Group group, String icon, int y) {
        headings.add(new Heading(category, group, y));
        int column = 0;
        for (ResearchNode node : group.nodes()) {
            chips.add(new Chip(category, group, portX(column++), y, node, lang(node.nameKey() + ".short"), icon, 0, null));
        }
    }

    private static String lang(String key) {
        return Component.translatable(key).getString();
    }

    private static String tierLabel(int tier) {
        return lang(WrightTier.nameKey(tier));
    }

    private static String partIcon(Group group) {
        return switch (group) {
            case CHASSIS -> "chassis";
            case ROTOR -> "rotor";
            case FABRICATOR -> "fab";
            default -> "core";
        };
    }

    private static String rowIcon(Group group) {
        return switch (group) {
            case BUILDING -> "place";
            case TOOLS -> "pick";
            case CHASSIS, ROTOR, FABRICATOR, CORE -> partIcon(group);
            case PORTS -> "hangar";
            case PORT_MODULE -> "chip";
            case ENERGY_UPGRADE -> "battery";
            case BAY_UPGRADE -> "drone";
        };
    }

    private static String toolIcon(ResearchNode node) {
        return switch (node) {
            case SHAPE -> "shape";
            case BLUEPRINTS -> "plans";
            case EXCHANGE -> "exchange";
            case MIRROR -> "mirror";
            case MINING -> "pickaxe";
            case MODULES -> "chip";
            case SCANNING -> "radar";
            case ASSEMBLER_FAST_1, ASSEMBLER_FAST_2 -> "chassis";
            case SOLAR -> "sun";
            case KINETIC -> "kinetic";
            default -> "chip";
        };
    }

    // ------------------------------------------------------------------ drawing

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        graphics.blit(TEXTURE, leftPos, topPos, 0, 0, imageWidth, imageHeight, imageWidth, imageHeight);
    }

    /** Research Samples stand out in the player's inventory; everything else there is faded, as the lab has no use for it. */
    @Override
    protected void renderSlot(GuiGraphics graphics, Slot slot) {
        if (slot.index < ResearchLabMenu.PLAYER_INV_START || !slot.hasItem()) {
            super.renderSlot(graphics, slot);
            return;
        }
        int x = slot.x;
        int y = slot.y;
        if (slot.getItem().is(ModItems.RESEARCH_SAMPLE.get())) {
            graphics.fill(x, y, x + 16, y + 16, PixelUi.alpha(PixelUi.ORANGE, 0x50));
            super.renderSlot(graphics, slot);
            int glow = 0x50 + (int) (0x30 * Mth.sin(net.minecraft.Util.getMillis() / 300.0F));
            PixelUi.box(graphics, x - 2, y - 2, 20, 20, PixelUi.alpha(PixelUi.ORANGE, glow));
            PixelUi.box(graphics, x - 1, y - 1, 18, 18, PixelUi.ORANGE);
            return;
        }
        super.renderSlot(graphics, slot);
        graphics.pose().pushPose();
        // Over the item and its count (up to 300), under a carried stack (from 370).
        graphics.pose().translate(0.0F, 0.0F, 320.0F);
        graphics.fill(x, y, x + 16, y + 16, FADED);
        graphics.pose().popPose();
    }

    @Override
    protected void renderOver(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.pose().pushPose();
        graphics.pose().translate(leftPos, topPos, 0.0F);
        int mx = mouseX - leftPos;
        int my = mouseY - topPos;
        long mask = menu.doneMask();
        ResearchNode target = menu.target();
        List<ResearchNode> queue = menu.queue();
        long time = minecraft != null && minecraft.level != null ? minecraft.level.getGameTime() : 0L;
        float t = (time + partialTick) / 20.0F;

        int done = Long.bitCount(mask & ResearchNode.all());
        PixelUi.text(graphics, 98, 36, done + "/" + ResearchNode.count(), PixelUi.GREEN, PixelUi.SHADOW);
        if (!menu.mine()) {
            String whose = Component.translatable("screen.wrights.lab_other", menu.ownerName()).getString();
            PixelUi.text(graphics, 316 - PixelUi.width(PixelUi.clip(whose, 180)), 36, PixelUi.clip(whose, 180), PixelUi.TEXT_D, PixelUi.SHADOW);
        }

        Chip over = chipAt(mx, my);
        Category card = cardAt(mx, my);
        if (open == null) {
            for (Category category : CATEGORIES) {
                drawCard(graphics, category, mask, target, category == card);
            }
        } else {
            drawTabs(graphics, mask, target, mx, my);
            for (Heading heading : headings) {
                if (heading.category() == open) {
                    PixelUi.icon(graphics, rowIcon(heading.group()), 21, heading.y(), ROW_DIM);
                    PixelUi.text(graphics, 29, heading.y() - 2, lang(heading.group().nameKey()), PixelUi.TEXT, PixelUi.SHADOW);
                }
            }
            drawTraces(graphics, mask, target, t);
            for (Chip chip : chips) {
                if (chip.category() == open) {
                    int queued = chip.node() == null ? 0 : queue.indexOf(chip.node()) + 1;
                    drawChip(graphics, chip, mask, target, queued, chip == over);
                }
            }
        }

        if (card != null) {
            drawCategory(graphics, card, mask);
        } else {
            drawProject(graphics, over != null ? over : target == null ? null : chipOf(target), mask, target);
        }
        drawSamples(graphics, target);
        drawQueue(graphics, target, queue, mx, my);
        drawControls(graphics, target, mx, my);
        Component help = helpAt(mx, my);
        PixelUi.help(graphics, 23, 269, help.getString(), 292);
        graphics.pose().popPose();
    }

    /** A category button: its icon, name, what is in it, and how much of it is done. */
    private void drawCard(GuiGraphics graphics, Category category, long mask, ResearchNode target, boolean hover) {
        int x = category.cardX();
        int y = category.cardY();
        int accent = category.accent;
        graphics.fill(x, y, x + CARD_W, y + CARD_H, PixelUi.STEEL_0);
        graphics.fill(x + 1, y + 1, x + CARD_W - 1, y + CARD_H - 1, hover ? PixelUi.STEEL_3 : PixelUi.STEEL_2);
        graphics.fill(x + 1, y, x + CARD_W - 1, y + 1, accent);
        graphics.fill(x + 1, y + 1, x + CARD_W - 1, y + 2, PixelUi.dim(accent, 60));
        // the dark window the icon stands in
        graphics.fill(x + 4, y + 5, x + CARD_W - 4, y + 113, hover ? PixelUi.rgb(18, 40, 50) : PixelUi.rgb(10, 24, 30));
        PixelUi.box(graphics, x + 4, y + 5, CARD_W - 8, 108, hover ? accent : PixelUi.STEEL_0);
        int cx = x + CARD_W / 2;
        if (hover) {
            graphics.fill(cx - 36, y + 6, cx + 36, y + 112, PixelUi.alpha(accent, 0x14));
            graphics.fill(cx - 26, y + 6, cx + 26, y + 112, PixelUi.alpha(accent, 0x14));
        }
        picture(graphics, category, cx - BIG / 2, y + 24, BIG);

        int done = category.done(mask);
        int all = category.nodes.size();
        int ready = category.open(mask);
        if (target != null && category.nodes.contains(target)) {
            badge(graphics, x + 7, y + 8, lang("screen.wrights.lab_cat_working"), PixelUi.CYAN);
        } else if (ready > 0) {
            badge(graphics, x + 7, y + 8, Component.translatable("screen.wrights.lab_cat_open", ready).getString(), PixelUi.ORANGE);
        } else if (done == all) {
            badge(graphics, x + 7, y + 8, lang("screen.wrights.lab_cat_done"), PixelUi.GREEN);
        }

        String name = lang(category.nameKey());
        graphics.drawString(font, name, cx - font.width(name) / 2, y + 121, hover ? PixelUi.WHITE : PixelUi.TEXT, true);
        int line = y + 137;
        for (String text : PixelUi.wrap(lang(category.nameKey() + ".short"), CARD_W - 12, 4)) {
            PixelUi.centered(graphics, cx, line, text, hover ? PixelUi.TEXT : PixelUi.TEXT_D, PixelUi.SHADOW);
            line += 8;
        }

        String count = done + "/" + all;
        PixelUi.centered(graphics, cx, y + 185, count, done == all ? PixelUi.GREEN : PixelUi.TEXT, PixelUi.SHADOW);
        int bw = CARD_W - 12;
        graphics.fill(x + 6, y + 194, x + 6 + bw, y + 200, PixelUi.STEEL_0);
        graphics.fill(x + 7, y + 195, x + 7 + (bw - 2) * done / all, y + 199, PixelUi.GREEN);
    }

    /** A category's icon, {@link #BIG} or {@link #SMALL}: the item's own model. */
    private void picture(GuiGraphics graphics, Category category, int x, int y, int size) {
        float scale = size / 16.0F;
        graphics.pose().pushPose();
        // Items are drawn 150 up; keep them there when enlarged, below tooltips and a carried stack.
        graphics.pose().translate(x, y, 150.0F - 150.0F * scale);
        graphics.pose().scale(scale, scale, scale);
        graphics.renderFakeItem(icons.get(category), 0, 0);
        graphics.pose().popPose();
    }

    private static void badge(GuiGraphics graphics, int x, int y, String text, int color) {
        int w = PixelUi.width(text.toUpperCase(Locale.ROOT)) + 4;
        graphics.fill(x, y, x + w, y + 9, PixelUi.dim(color, 25));
        graphics.fill(x, y, x + 1, y + 9, color);
        PixelUi.text(graphics, x + 3, y + 2, text, color);
    }

    /** Over a tree: back to the categories, and one tab per category. */
    private void drawTabs(GuiGraphics graphics, long mask, ResearchNode target, int mx, int my) {
        boolean back = backAt(mx, my);
        PixelUi.button(graphics, BACK_X, TAB_Y, BACK_W, TAB_H, null, PixelUi.ORANGE, back, true);
        PixelUi.icon(graphics, "grid", BACK_X + BACK_W / 2, TAB_Y + TAB_H / 2 + 1, back ? PixelUi.WHITE : PixelUi.TEXT);
        Category over = tabAt(mx, my);
        for (Category category : CATEGORIES) {
            int x = category.tabX();
            boolean on = category == open;
            boolean hover = category == over;
            graphics.fill(x, TAB_Y, x + TAB_W, TAB_Y + TAB_H, on ? PixelUi.rgb(20, 44, 52) : hover ? PixelUi.STEEL_2 : PixelUi.STEEL_1);
            PixelUi.box(graphics, x, TAB_Y, TAB_W, TAB_H, PixelUi.STEEL_0);
            graphics.fill(x + 1, TAB_Y, x + TAB_W - 1, TAB_Y + 1, on || hover ? category.accent : PixelUi.dim(category.accent, 45));
            picture(graphics, category, x + 2, TAB_Y + 2, SMALL);
            PixelUi.text(graphics, x + 20, TAB_Y + 8, PixelUi.clip(lang(category.nameKey()), TAB_W - 21), on || hover ? PixelUi.WHITE : PixelUi.TEXT_D, PixelUi.SHADOW);
            // how much of it is done, along the bottom edge
            graphics.fill(x + 1, TAB_Y + TAB_H - 1, x + 1 + (TAB_W - 2) * category.done(mask) / category.nodes.size(), TAB_Y + TAB_H, PixelUi.GREEN);
            if (target != null && category.nodes.contains(target)) {
                graphics.fill(x + TAB_W - 5, TAB_Y + 3, x + TAB_W - 2, TAB_Y + 6, PixelUi.CYAN);
            }
        }
    }

    /** The chips a chip is wired to: the projects it needs, or else the known thing it branches off. */
    private List<Chip> sources(Chip chip) {
        List<Chip> list = new ArrayList<>();
        if (chip.node() != null) {
            for (ResearchNode need : chip.node().needs()) {
                Chip source = chipOf(need);
                if (source != null && source.category() == chip.category()) {
                    list.add(source);
                }
            }
        }
        if (list.isEmpty() && chip.from() != null) {
            list.add(chip.from());
        }
        return list;
    }

    private void drawTraces(GuiGraphics graphics, long mask, ResearchNode target, float t) {
        // Lit traces go last, so they lie on top where two share a stretch.
        for (int pass = 0; pass < 2; pass++) {
            for (Chip chip : chips) {
                if (chip.category() != open) {
                    continue;
                }
                boolean reached = chip.base() || chip.node().done(mask) || chip.node() == target;
                for (Chip source : sources(chip)) {
                    boolean lit = reached && (source.base() || source.node().done(mask));
                    if (lit == (pass == 1)) {
                        trace(graphics, source, chip, lit ? TRACE_ON : TRACE);
                    }
                }
            }
        }
        if (target == null || !menu.getSlot(ResearchLabMenu.SAMPLE_SLOT).hasItem()) {
            return;
        }
        Chip chip = chipOf(target);
        if (chip != null && chip.category() == open) {
            // Data flowing into the project the lab is on.
            for (Chip source : sources(chip)) {
                pulse(graphics, source, chip, t);
            }
        }
    }

    /** Right out of {@code a}, up or down halfway, and into the left side of {@code b}. */
    private static void trace(GuiGraphics graphics, Chip a, Chip b, int color) {
        int ax = a.x() + CHIP / 2;
        int bx = b.x() - CHIP / 2;
        int mid = (ax + bx) / 2;
        graphics.fill(ax, a.y(), mid + 1, a.y() + 1, color);
        graphics.fill(mid, Math.min(a.y(), b.y()), mid + 1, Math.max(a.y(), b.y()) + 1, color);
        graphics.fill(mid, b.y(), bx, b.y() + 1, color);
        graphics.fill(bx - 2, b.y() - 1, bx, b.y() + 2, color);
    }

    private static void pulse(GuiGraphics graphics, Chip a, Chip b, float t) {
        int ax = a.x() + CHIP / 2;
        int bx = b.x() - CHIP / 2;
        int mid = (ax + bx) / 2;
        int drop = Math.abs(b.y() - a.y());
        int along = (int) (t * 30.0F % Math.max(1, bx - ax + drop));
        int x;
        int y;
        if (along < mid - ax) {
            x = ax + along;
            y = a.y();
        } else if (along < mid - ax + drop) {
            x = mid;
            y = a.y() + Integer.signum(b.y() - a.y()) * (along - (mid - ax));
        } else {
            x = ax + along - drop;
            y = b.y();
        }
        graphics.fill(x, y - 1, x + 2, y + 1, PixelUi.WHITE);
    }

    private void drawChip(GuiGraphics graphics, Chip chip, long mask, ResearchNode target, int queued, boolean hover) {
        int cx = chip.x();
        int cy = chip.y();
        int x = cx - CHIP / 2;
        int y = cy - CHIP / 2;
        String state = state(chip, mask, target);
        int edge;
        int face;
        switch (state) {
            case "done", "base" -> {
                edge = PixelUi.GREEN;
                face = PixelUi.rgb(16, 44, 30);
            }
            case "work" -> {
                edge = PixelUi.CYAN;
                face = PixelUi.rgb(12, 40, 52);
            }
            case "open" -> {
                edge = PixelUi.ORANGE;
                face = PixelUi.rgb(40, 30, 18);
            }
            default -> {
                edge = PixelUi.STEEL_3;
                face = PixelUi.rgb(26, 30, 32);
            }
        }
        if (hover && !state.equals("locked")) {
            face = PixelUi.dim(face, 160);
        }
        // pins along the top and bottom, like a chip on a board
        for (int k = 3; k < CHIP - 2; k += 4) {
            graphics.fill(x + k, y - 1, x + k + 1, y, PixelUi.STEEL_4);
            graphics.fill(x + k, y + CHIP, x + k + 1, y + CHIP + 1, PixelUi.STEEL_4);
        }
        graphics.fill(x, y, x + CHIP, y + CHIP, face);
        PixelUi.box(graphics, x, y, CHIP, CHIP, edge);
        if (hover) {
            PixelUi.box(graphics, x - 1, y - 1, CHIP + 2, CHIP + 2, PixelUi.alpha(edge, 0x80));
        }
        int icol;
        if (isPart(chip.group())) {
            icol = PixelUi.tier(chip.tier());
        } else {
            icol = switch (state) {
                case "done" -> PixelUi.rgb(150, 240, 170);
                case "base" -> PixelUi.rgb(120, 180, 140);
                case "work" -> PixelUi.CYAN;
                case "open" -> PixelUi.rgb(240, 190, 120);
                default -> PixelUi.STEEL_4;
            };
        }
        if (state.equals("locked")) {
            icol = PixelUi.dim(icol, 50) + 0x141414;
        }
        if (!state.equals("locked") && !state.equals("base")) {
            graphics.fill(x + 2, y + 2, x + CHIP - 2, y + CHIP - 2, PixelUi.alpha(icol, 0x18));
        }
        // the mini icon at twice its size, its middle pixel on the chip's middle
        graphics.pose().pushPose();
        graphics.pose().translate(cx - 1, cy - 1, 0.0F);
        graphics.pose().scale(2.0F, 2.0F, 1.0F);
        PixelUi.icon(graphics, chip.icon(), 0, 0, icol);
        graphics.pose().popPose();
        if (state.equals("done")) {
            graphics.fill(x + CHIP - 8, y + 1, x + CHIP - 1, y + 8, face);
            PixelUi.icon(graphics, "check", x + CHIP - 5, y + 4, PixelUi.GREEN);
        }
        if (state.equals("locked")) {
            graphics.fill(x + CHIP - 8, y + CHIP - 8, x + CHIP - 1, y + CHIP - 1, face);
            PixelUi.icon(graphics, "lock", x + CHIP - 5, y + CHIP - 5, PixelUi.STEEL_5);
        }
        if (state.equals("work")) {
            drawFrame(graphics, x - 3, y - 3, CHIP + 6, progressOf(chip.node()));
        }
        if (queued > 0) {
            graphics.fill(x + 1, y + 1, x + 6, y + 8, PixelUi.ORANGE);
            PixelUi.text(graphics, x + 2, y + 2, String.valueOf(queued), PixelUi.rgb(30, 16, 4));
        }
        PixelUi.centered(graphics, cx, cy + CHIP / 2 + 3, chip.label(), state.equals("locked") ? PixelUi.TEXT_D : PixelUi.TEXT, PixelUi.SHADOW);
    }

    /** The progress of the project being researched, clockwise round its chip from the top left. */
    private static void drawFrame(GuiGraphics graphics, int x, int y, int size, float progress) {
        PixelUi.box(graphics, x, y, size, size, PixelUi.CYAN_DD);
        int side = size - 1;
        int left = Math.round(4 * side * progress);
        int run = Math.min(side, left);
        graphics.fill(x, y, x + run, y + 1, PixelUi.CYAN);
        left -= run;
        run = Math.min(side, left);
        graphics.fill(x + side, y, x + side + 1, y + run, PixelUi.CYAN);
        left -= run;
        run = Math.min(side, left);
        graphics.fill(x + size - run, y + side, x + size, y + side + 1, PixelUi.CYAN);
        left -= run;
        graphics.fill(x, y + size - left, x + 1, y + size, PixelUi.CYAN);
    }

    /** base / done / work / open / locked. */
    private String state(Chip chip, long mask, ResearchNode target) {
        ResearchNode node = chip.node();
        if (node == null) {
            return "base";
        }
        if (node.done(mask)) {
            return "done";
        }
        if (node == target) {
            return "work";
        }
        return node.available(mask) ? "open" : "locked";
    }

    /** How far a project is, 0 to 1, counting the sample the lab is working on. */
    private float progressOf(ResearchNode node) {
        if (node == null) {
            return 0.0F;
        }
        int cost = Math.max(1, Research.cost(node));
        float points = menu.points(node);
        if (node == menu.target() && menu.getSlot(ResearchLabMenu.SAMPLE_SLOT).hasItem()) {
            points += menu.progress();
        }
        return Mth.clamp(points / cost, 0.0F, 1.0F);
    }

    /** What a category holds, while the mouse is on its button. */
    private void drawCategory(GuiGraphics graphics, Category category, long mask) {
        graphics.drawString(font, lang(category.nameKey()), 330, 33, category.accent, true);
        int y = 44;
        for (String line : PixelUi.wrap(lang(category.nameKey() + ".text"), 164, 3)) {
            PixelUi.text(graphics, 330, y, line, PixelUi.TEXT_D, PixelUi.SHADOW);
            y += 7;
        }
        String status = Component.translatable("screen.wrights.lab_cat_status", category.done(mask), category.nodes.size(), category.open(mask)).getString();
        PixelUi.text(graphics, 330, 72, PixelUi.clip(status, 164), PixelUi.GREEN, PixelUi.SHADOW);
    }

    private void drawProject(GuiGraphics graphics, Chip chip, long mask, ResearchNode target) {
        int x = 330;
        int max = 164;
        if (chip == null) {
            int y = 34;
            for (String line : PixelUi.wrap(lang(open == null ? "screen.wrights.lab_cat_pick" : menu.mine() ? "screen.wrights.lab_pick" : "screen.wrights.lab_watch"), max, 5)) {
                PixelUi.text(graphics, x, y, line, PixelUi.TEXT_D, PixelUi.SHADOW);
                y += 7;
            }
            return;
        }
        ResearchNode node = chip.node();
        String name = node == null ? baseName(chip) : lang(node.nameKey());
        int color = chip.tier() >= 1 && isPart(chip.group()) ? PixelUi.tier(chip.tier()) : PixelUi.WHITE;
        graphics.drawString(font, font.plainSubstrByWidth(name, max), x, 33, color, true);
        String text = node == null ? lang("screen.wrights.lab_base_text") : lang(node.textKey());
        int y = 44;
        for (String line : PixelUi.wrap(text, max, 3)) {
            PixelUi.text(graphics, x, y, line, PixelUi.TEXT_D, PixelUi.SHADOW);
            y += 7;
        }
        String status;
        int statusColor;
        if (node == null) {
            status = lang("screen.wrights.lab_state_base");
            statusColor = PixelUi.GREEN;
        } else if (node.done(mask)) {
            status = lang("screen.wrights.lab_state_done");
            statusColor = PixelUi.GREEN;
        } else if (!node.available(mask)) {
            status = Component.translatable("screen.wrights.lab_needs", needs(node, mask)).getString();
            statusColor = PixelUi.RED;
        } else {
            status = Component.translatable("screen.wrights.lab_samples", menu.points(node), Research.cost(node)).getString();
            statusColor = node == target ? PixelUi.CYAN : PixelUi.AMBER;
        }
        PixelUi.text(graphics, x, 72, PixelUi.clip(status, max), statusColor, PixelUi.SHADOW);
    }

    private static boolean isPart(Group group) {
        return group == Group.CHASSIS || group == Group.ROTOR || group == Group.FABRICATOR || group == Group.CORE;
    }

    private String baseName(Chip chip) {
        return switch (chip.group()) {
            case PORT_MODULE -> chip.icon().equals("flame") ? lang("item.wrights.fuel_module") : lang("screen.wrights.lab_base_slots_name");
            case PORTS -> lang("screen.wrights.lab_base_wrightport");
            default -> lang(com.wrights.drone.PartSlot.valueOf(chip.group().name()).fittedKey(WrightTier.SCOUT));
        };
    }

    private void drawSamples(GuiGraphics graphics, ResearchNode target) {
        int x = 350;
        boolean loaded = menu.getSlot(ResearchLabMenu.SAMPLE_SLOT).hasItem();
        String line;
        int color;
        if (target == null) {
            line = lang(menu.mine() ? "screen.wrights.lab_idle" : "screen.wrights.lab_idle_other");
            color = PixelUi.TEXT_D;
        } else if (!loaded) {
            line = Component.translatable("screen.wrights.lab_no_samples", Component.translatable(target.nameKey())).getString();
            color = PixelUi.AMBER;
        } else {
            line = Component.translatable("screen.wrights.lab_busy", Math.min(Research.cost(target), menu.points(target) + 1), Research.cost(target)).getString();
            color = PixelUi.TEXT;
        }
        PixelUi.text(graphics, x, 85, PixelUi.clip(line, 146), color, PixelUi.SHADOW);
        if (target == null) {
            return;
        }
        float progress = progressOf(target);
        int fill = (int) (144 * progress);
        if (fill > 0) {
            graphics.fill(351, 93, 351 + fill, 98, PixelUi.CYAN_D);
            graphics.fill(351, 93, 351 + fill, 94, PixelUi.CYAN);
        }
        PixelUi.text(graphics, x, 101, Math.round(progress * 100) + "%", PixelUi.CYAN, PixelUi.SHADOW);
        if (loaded) {
            String next = Component.translatable("screen.wrights.lab_next", WrightsHud.clock(menu.secondsLeft())).getString();
            PixelUi.text(graphics, 496 - PixelUi.width(next.toUpperCase()), 101, next, PixelUi.TEXT, PixelUi.SHADOW);
        }
    }

    private void drawQueue(GuiGraphics graphics, ResearchNode target, List<ResearchNode> queue, int mx, int my) {
        String hint = lang("screen.wrights.lab_queue_hint");
        PixelUi.text(graphics, 494 - PixelUi.width(hint.toUpperCase()), 109, hint, PixelUi.TEXT_D, PixelUi.SHADOW);
        if (target == null && queue.isEmpty()) {
            PixelUi.text(graphics, QUEUE_X + 4, QUEUE_Y + 4, PixelUi.clip(lang("screen.wrights.lab_queue_empty"), 160), PixelUi.TEXT_D, PixelUi.SHADOW);
            return;
        }
        int row = 0;
        if (target != null) {
            drawQueueRow(graphics, row++, target, true, 0, mx, my);
        }
        for (int k = 0; k < queue.size(); k++) {
            drawQueueRow(graphics, row++, queue.get(k), false, k + 1, mx, my);
        }
    }

    private void drawQueueRow(GuiGraphics graphics, int row, ResearchNode node, boolean active, int place, int mx, int my) {
        int x = QUEUE_X;
        int y = QUEUE_Y + row * QUEUE_ROW;
        graphics.fill(x, y, x + QUEUE_W, y + QUEUE_ROW - 1, active ? PixelUi.rgb(20, 44, 56) : PixelUi.rgb(18, 24, 30));
        if (active) {
            graphics.fill(x, y, x + 1, y + QUEUE_ROW - 1, PixelUi.CYAN);
            int fill = (int) ((QUEUE_W - 2) * progressOf(node));
            graphics.fill(x + 1, y + QUEUE_ROW - 2, x + 1 + fill, y + QUEUE_ROW - 1, PixelUi.CYAN);
        } else {
            graphics.fill(x + 3, y + 3, x + 8, y + 10, PixelUi.ORANGE);
            PixelUi.text(graphics, x + 4, y + 4, String.valueOf(place), PixelUi.rgb(30, 16, 4));
        }
        Chip chip = chipOf(node);
        int icol = chip != null && isPart(chip.group()) ? PixelUi.tier(node.tier()) : active ? PixelUi.CYAN : PixelUi.rgb(240, 190, 120);
        if (chip != null) {
            PixelUi.icon(graphics, chip.icon(), x + 16, y + 6, icol);
        }
        int nameMax = active ? QUEUE_W - 30 : QUEUE_W - 56;
        PixelUi.text(graphics, x + 24, y + 4, PixelUi.clip(lang(node.nameKey()), nameMax), active ? PixelUi.WHITE : PixelUi.TEXT, PixelUi.SHADOW);
        if (!active && menu.mine()) {
            int bx = x + QUEUE_W - 27;
            PixelUi.tinyButton(graphics, bx, y + 3, "up", PixelUi.TEXT, PixelUi.in(mx, my, bx, y + 3, 7, 7));
            PixelUi.tinyButton(graphics, bx + 8, y + 3, "down", PixelUi.TEXT, PixelUi.in(mx, my, bx + 8, y + 3, 7, 7));
            PixelUi.tinyButton(graphics, bx + 16, y + 3, "x", PixelUi.RED, PixelUi.in(mx, my, bx + 16, y + 3, 7, 7));
        }
    }

    private void drawControls(GuiGraphics graphics, ResearchNode target, int mx, int my) {
        boolean loaded = menu.getSlot(ResearchLabMenu.SAMPLE_SLOT).hasItem();
        int lit = target == null ? 0 : loaded ? 2 : 1;
        PixelUi.lamp(graphics, 336, 198, PixelUi.RED, lit == 0);
        PixelUi.lamp(graphics, 344, 198, PixelUi.AMBER, lit == 1);
        PixelUi.lamp(graphics, 352, 198, PixelUi.GREEN, lit == 2);
        boolean can = target != null && menu.mine();
        PixelUi.button(graphics, STOP_X, STOP_Y, STOP_W, STOP_H, lang("screen.wrights.lab_stop_button"), PixelUi.RED,
                can && PixelUi.in(mx, my, STOP_X, STOP_Y, STOP_W, STOP_H), can);
    }

    // ------------------------------------------------------------------ lookup, help, tips

    private Chip chipAt(int mx, int my) {
        for (Chip chip : chips) {
            if (chip.category() == open && PixelUi.in(mx, my, chip.x() - CHIP / 2 - 1, chip.y() - CHIP / 2 - 1, CHIP + 2, CHIP + 2)) {
                return chip;
            }
        }
        return null;
    }

    private Category cardAt(int mx, int my) {
        if (open == null) {
            for (Category category : CATEGORIES) {
                if (PixelUi.in(mx, my, category.cardX(), category.cardY(), CARD_W, CARD_H)) {
                    return category;
                }
            }
        }
        return null;
    }

    private Category tabAt(int mx, int my) {
        if (open != null) {
            for (Category category : CATEGORIES) {
                if (PixelUi.in(mx, my, category.tabX(), TAB_Y, TAB_W, TAB_H)) {
                    return category;
                }
            }
        }
        return null;
    }

    private boolean backAt(int mx, int my) {
        return open != null && PixelUi.in(mx, my, BACK_X, TAB_Y, BACK_W, TAB_H);
    }

    private Chip chipOf(ResearchNode node) {
        for (Chip chip : chips) {
            if (chip.node() == node) {
                return chip;
            }
        }
        return null;
    }

    /** The queue row under the mouse: [row, button] with button 0 none, 1 up, 2 down, 3 remove; null when none. */
    private int[] queueAt(int mx, int my) {
        if (!PixelUi.in(mx, my, QUEUE_X, QUEUE_Y, QUEUE_W, QUEUE_ROW * (ResearchLabBlockEntity.QUEUE_MAX + 1))) {
            return null;
        }
        int row = (my - QUEUE_Y) / QUEUE_ROW;
        int y = QUEUE_Y + row * QUEUE_ROW + 3;
        int bx = QUEUE_X + QUEUE_W - 27;
        int button = 0;
        for (int b = 0; b < 3; b++) {
            if (PixelUi.in(mx, my, bx + b * 8, y, 7, 7)) {
                button = b + 1;
            }
        }
        return new int[] {row, button};
    }

    /** The project in a queue row: row 0 is the one the lab is on, when it is on one. */
    private ResearchNode queueNode(int row) {
        ResearchNode target = menu.target();
        List<ResearchNode> queue = menu.queue();
        int at = target != null ? row - 1 : row;
        if (target != null && row == 0) {
            return target;
        }
        return at >= 0 && at < queue.size() ? queue.get(at) : null;
    }

    @Override
    protected Component helpAt(int mx, int my) {
        Chip chip = chipAt(mx, my);
        if (chip != null) {
            if (chip.base()) {
                return Component.translatable("screen.wrights.lab_state_base");
            }
            long mask = menu.doneMask();
            ResearchNode node = chip.node();
            if (node.done(mask)) {
                return Component.translatable("screen.wrights.lab_state_done");
            }
            if (!menu.mine()) {
                return Component.translatable("screen.wrights.lab_not_yours", menu.ownerName());
            }
            if (node == menu.target()) {
                return Component.translatable("screen.wrights.lab_help_stop");
            }
            if (node.available(mask) && !com.wrights.research.ResearchQueue.canPick(node, mask, menu.target(), menu.queue())) {
                return Component.translatable("screen.wrights.lab_queue_full");
            }
            return Component.translatable(node.available(mask) ? "screen.wrights.lab_help_open" : "screen.wrights.lab_help_locked");
        }
        Category category = open == null ? cardAt(mx, my) : tabAt(mx, my);
        if (category != null) {
            return Component.translatable("screen.wrights.lab_cat_help", Component.translatable(category.nameKey()));
        }
        if (backAt(mx, my)) {
            return Component.translatable("screen.wrights.lab_cat_back");
        }
        int[] q = queueAt(mx, my);
        if (q != null && queueNode(q[0]) != null) {
            // The row the lab is on has no buttons; neither has any row in someone else's lab.
            boolean buttons = menu.mine() && queueNode(q[0]) != menu.target();
            return Component.translatable(switch (buttons ? q[1] : 0) {
                case 1 -> "screen.wrights.lab_help_up";
                case 2 -> "screen.wrights.lab_help_down";
                case 3 -> "screen.wrights.lab_help_remove";
                default -> "screen.wrights.lab_help_queue";
            });
        }
        if (PixelUi.in(mx, my, STOP_X, STOP_Y, STOP_W, STOP_H)) {
            return Component.translatable("screen.wrights.lab_help_stop");
        }
        if (hoveredSlot != null && hoveredSlot.index == ResearchLabMenu.SAMPLE_SLOT) {
            return Component.translatable("screen.wrights.lab_sample_slot");
        }
        return Component.translatable(open == null ? "screen.wrights.lab_cat_pick" : "screen.wrights.lab_help");
    }

    @Override
    protected void renderTips(GuiGraphics graphics, int mouseX, int mouseY) {
        Chip chip = chipAt(mouseX - leftPos, mouseY - topPos);
        if (chip != null && chip.node() != null && menu.getCarried().isEmpty()) {
            graphics.renderTooltip(font, tip(chip.node()), mouseX, mouseY);
            return;
        }
        renderTooltip(graphics, mouseX, mouseY);
    }

    private MutableComponent needs(ResearchNode node, long mask) {
        MutableComponent needs = Component.empty();
        boolean first = true;
        for (ResearchNode need : node.needs()) {
            if (need.done(mask)) {
                continue;
            }
            if (!first) {
                needs.append(", ");
            }
            needs.append(Component.translatable(need.nameKey()));
            first = false;
        }
        return needs;
    }

    private List<FormattedCharSequence> tip(ResearchNode node) {
        long mask = menu.doneMask();
        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable(node.nameKey()));
        lines.add(Component.translatable(node.textKey()).withStyle(ChatFormatting.GRAY));
        if (node.done(mask)) {
            lines.add(Component.translatable("screen.wrights.lab_state_done").withStyle(ChatFormatting.GREEN));
        } else {
            lines.add(Component.translatable("screen.wrights.lab_samples", menu.points(node), Research.cost(node)).withStyle(ChatFormatting.GOLD));
            if (!node.available(mask)) {
                lines.add(Component.translatable("screen.wrights.lab_needs", needs(node, mask)).withStyle(ChatFormatting.RED));
            }
        }
        List<FormattedCharSequence> wrapped = new ArrayList<>();
        for (Component line : lines) {
            wrapped.addAll(font.split(line, TIP_W));
        }
        return wrapped;
    }

    // ------------------------------------------------------------------ clicks

    @Override
    protected boolean clicked(double mouseX, double mouseY, int button) {
        if (button != 0) {
            return false;
        }
        int mx = (int) Math.floor(mouseX) - leftPos;
        int my = (int) Math.floor(mouseY) - topPos;
        Chip chip = chipAt(mx, my);
        if (chip != null) {
            if (chip.node() != null && menu.mine()) {
                pickOrQueue(chip.node(), Screen.hasShiftDown());
            }
            return true;
        }
        Category category = open == null ? cardAt(mx, my) : tabAt(mx, my);
        if (category != null) {
            show(category);
            return true;
        }
        if (backAt(mx, my)) {
            show(null);
            return true;
        }
        int[] q = queueAt(mx, my);
        if (q != null) {
            ResearchNode node = queueNode(q[0]);
            boolean buttons = node != null && menu.mine() && node != menu.target();
            if (node != null && (q[1] == 0 || !buttons)) {
                show(Category.of(node));
            } else if (buttons) {
                switch (q[1]) {
                    case 1 -> button(ResearchLabMenu.button(ResearchLabMenu.UP, node));
                    case 2 -> button(ResearchLabMenu.button(ResearchLabMenu.DOWN, node));
                    case 3 -> button(ResearchLabMenu.button(ResearchLabMenu.QUEUE, node));
                    default -> {
                    }
                }
            }
            return true;
        }
        if (PixelUi.in(mx, my, STOP_X, STOP_Y, STOP_W, STOP_H)) {
            ResearchNode target = menu.target();
            if (target != null && menu.mine()) {
                button(ResearchLabMenu.button(ResearchLabMenu.PICK, target));
            }
            return true;
        }
        return false;
    }

    /** Opens a category's tree, or the page with the category buttons for null. */
    private void show(Category category) {
        if (category != open) {
            open = category;
            click();
        }
    }

    private void pickOrQueue(ResearchNode node, boolean shift) {
        long mask = menu.doneMask();
        ResearchNode target = menu.target();
        List<ResearchNode> queue = menu.queue();
        if (shift) {
            if (queue.contains(node) || com.wrights.research.ResearchQueue.canQueue(node, mask, target, queue)) {
                button(ResearchLabMenu.button(ResearchLabMenu.QUEUE, node));
            }
            return;
        }
        if (com.wrights.research.ResearchQueue.canPick(node, mask, target, queue)) {
            button(ResearchLabMenu.button(ResearchLabMenu.PICK, node));
        } else if (com.wrights.research.ResearchQueue.canQueue(node, mask, target, queue)) {
            // Not open yet, but what it needs is on the way: queue it instead.
            button(ResearchLabMenu.button(ResearchLabMenu.QUEUE, node));
        }
    }
}
