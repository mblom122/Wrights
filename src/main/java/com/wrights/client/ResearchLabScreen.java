package com.wrights.client;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;

import com.wrights.WrightsMod;
import com.wrights.block.ResearchLabBlockEntity;
import com.wrights.drone.WrightTier;
import com.wrights.menu.ResearchLabMenu;
import com.wrights.research.Research;
import com.wrights.research.ResearchNode;
import com.wrights.research.ResearchNode.Group;

/**
 * The Research Lab, as in the concept art: the owner's whole research tree on a circuit board
 * (one row per kind of thing, tiers left to right), the project under the mouse, this lab's samples
 * and progress, and its queue. Click a project to research it now, Shift+click to queue it.
 */
public class ResearchLabScreen extends PixelContainerScreen<ResearchLabMenu> {
    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "textures/gui/research_lab.png");

    private static final int CHIP = 16;
    private static final int TRACE = PixelUi.rgb(20, 70, 76);
    private static final int TRACE_ON = PixelUi.rgb(60, 200, 110);
    private static final int ROW_DIM = PixelUi.rgb(90, 150, 160);
    private static final int TIP_W = 200;
    private static final int QUEUE_X = 328;
    private static final int QUEUE_Y = 117;
    private static final int QUEUE_ROW = 14;
    private static final int QUEUE_W = 168;
    private static final int STOP_X = 364;
    private static final int STOP_Y = 192;
    private static final int STOP_W = 132;
    private static final int STOP_H = 14;

    /** One chip on the board: a project, or something known from the start ({@code node} null). */
    private record Chip(Group group, int column, ResearchNode node, String label, String icon, int tier) {
        boolean base() {
            return node == null;
        }
    }

    private static final Group[] ROWS = Group.values();
    private final List<Chip> chips = new ArrayList<>();

    public ResearchLabScreen(ResearchLabMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.imageWidth = ResearchLabMenu.WIDTH;
        this.imageHeight = ResearchLabMenu.HEIGHT;
        build();
    }

    private void build() {
        for (Group group : ROWS) {
            int column = 0;
            switch (group) {
                case CHASSIS, ROTOR, FABRICATOR, CORE ->
                        chips.add(new Chip(group, column++, null, tierLabel(WrightTier.SCOUT), partIcon(group), WrightTier.SCOUT));
                case PORT_MODULE -> {
                    chips.add(new Chip(group, column++, null, lang("screen.wrights.lab_base_slots"), "chip", 0));
                    chips.add(new Chip(group, column++, null, lang("screen.wrights.lab_base_fuel"), "flame", 0));
                }
                case WRIGHTPORT -> chips.add(new Chip(group, column++, null, "MK I", null, 1));
                default -> {
                }
            }
            for (ResearchNode node : group.nodes()) {
                String label;
                String icon;
                switch (group) {
                    case CHASSIS, ROTOR, FABRICATOR, CORE -> {
                        label = tierLabel(node.tier());
                        icon = partIcon(group);
                    }
                    case PERSONAL_PORT, WRIGHTPORT -> {
                        label = "MK " + roman(node.tier());
                        icon = null;
                    }
                    default -> {
                        label = lang(node.nameKey() + ".short");
                        icon = toolIcon(node);
                    }
                }
                chips.add(new Chip(group, column++, node, label, icon, node.tier()));
            }
        }
    }

    private static String lang(String key) {
        return Component.translatable(key).getString();
    }

    private static String tierLabel(int tier) {
        return lang(WrightTier.nameKey(tier));
    }

    private static String roman(int tier) {
        return switch (tier) {
            case 1 -> "I";
            case 2 -> "II";
            case 3 -> "III";
            default -> String.valueOf(tier);
        };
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
            case TOOLS -> "pick";
            case CHASSIS, ROTOR, FABRICATOR, CORE -> partIcon(group);
            case PERSONAL_PORT -> "port";
            case PORT_MODULE -> "chip";
            case WRIGHTPORT -> "hangar";
        };
    }

    private static String toolIcon(ResearchNode node) {
        return switch (node) {
            case MINING -> "pick";
            case MODULES -> "chip";
            case SCANNING -> "radar";
            case SOLAR -> "sun";
            case KINETIC -> "kinetic";
            default -> "chip";
        };
    }

    private static int rowY(int row) {
        return 60 + row * 26;
    }

    private static int colX(int column) {
        return 88 + column * 50;
    }

    // ------------------------------------------------------------------ drawing

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        graphics.blit(TEXTURE, leftPos, topPos, 0, 0, imageWidth, imageHeight, imageWidth, imageHeight);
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
        for (int row = 0; row < ROWS.length; row++) {
            Group group = ROWS[row];
            int cy = rowY(row);
            PixelUi.icon(graphics, rowIcon(group), 21, cy, ROW_DIM);
            PixelUi.text(graphics, 29, cy - 2, lang(group.nameKey()), PixelUi.TEXT, PixelUi.SHADOW);
            drawTraces(graphics, row, mask, target, t);
        }
        for (Chip chip : chips) {
            int queued = chip.node() == null ? 0 : queue.indexOf(chip.node()) + 1;
            drawChip(graphics, chip, mask, target, queued, chip == over);
        }

        drawProject(graphics, over != null ? over : target == null ? null : chipOf(target), mask, target);
        drawSamples(graphics, target);
        drawQueue(graphics, target, queue, mx, my);
        drawControls(graphics, target, mx, my);
        Component help = helpAt(mx, my);
        PixelUi.help(graphics, 23, 269, help.getString(), 292);
        graphics.pose().popPose();
    }

    private void drawTraces(GuiGraphics graphics, int row, long mask, ResearchNode target, float t) {
        List<Chip> line = new ArrayList<>();
        for (Chip chip : chips) {
            if (chip.group() == ROWS[row]) {
                line.add(chip);
            }
        }
        int cy = rowY(row);
        if (ROWS[row] == Group.PORT_MODULE) {
            // The module slots feed every module along one bus.
            int first = colX(0);
            int last = colX(line.size() - 1);
            graphics.fill(first + 8, cy, last - 8, cy + 1, TRACE_ON);
            for (int k = 1; k < line.size(); k++) {
                int nx = colX(k) - 11;
                graphics.fill(nx - 1, cy - 1, nx + 2, cy + 2, TRACE_ON);
            }
            return;
        }
        for (int k = 0; k + 1 < line.size(); k++) {
            Chip a = line.get(k);
            Chip b = line.get(k + 1);
            boolean aOn = a.base() || a.node().done(mask);
            boolean bOn = b.node() != null && (b.node().done(mask) || b.node() == target);
            int ax = colX(a.column()) + 8;
            int bx = colX(b.column()) - 8;
            graphics.fill(ax, cy, bx, cy + 1, aOn && bOn ? TRACE_ON : TRACE);
            if (b.node() != null && b.node() == target && menu.getSlot(ResearchLabMenu.SAMPLE_SLOT).hasItem()) {
                // Data flowing into the project the lab is on.
                int span = Math.max(1, bx - ax - 2);
                int px = ax + (int) ((t * 30.0F) % span);
                graphics.fill(px, cy - 1, px + 2, cy + 1, PixelUi.WHITE);
            }
        }
    }

    private void drawChip(GuiGraphics graphics, Chip chip, long mask, ResearchNode target, int queued, boolean hover) {
        int cx = colX(chip.column());
        int cy = rowY(ROWS_INDEX(chip.group()));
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
        if (chip.group() == Group.CHASSIS || chip.group() == Group.ROTOR || chip.group() == Group.FABRICATOR || chip.group() == Group.CORE) {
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
        if (chip.icon() == null) {
            PixelUi.centered(graphics, cx, cy - 2, roman(chip.tier()), icol, 0);
        } else if (state.equals("locked") || state.equals("base")) {
            PixelUi.icon(graphics, chip.icon(), cx, cy, icol);
        } else {
            PixelUi.litIcon(graphics, chip.icon(), cx, cy, icol);
        }
        if (state.equals("done")) {
            PixelUi.icon(graphics, "check", x + CHIP - 4, y + 4, PixelUi.GREEN);
        }
        if (state.equals("locked")) {
            PixelUi.icon(graphics, "lock", x + CHIP - 3, y + CHIP - 3, PixelUi.STEEL_5);
        }
        if (state.equals("work")) {
            drawRing(graphics, cx, cy, progressOf(chip.node()));
        }
        if (queued > 0) {
            graphics.fill(x + 1, y + 1, x + 6, y + 8, PixelUi.ORANGE);
            PixelUi.text(graphics, x + 2, y + 2, String.valueOf(queued), PixelUi.rgb(30, 16, 4));
        }
        PixelUi.centered(graphics, cx, cy + CHIP / 2 + 3, chip.label(), state.equals("locked") ? PixelUi.TEXT_D : PixelUi.TEXT, PixelUi.SHADOW);
    }

    private static int ROWS_INDEX(Group group) {
        return group.ordinal();
    }

    private static void drawRing(GuiGraphics graphics, int cx, int cy, float progress) {
        int steps = 48;
        for (int k = 0; k < steps; k++) {
            double a = Math.toRadians(-90.0D + 360.0D * k / steps);
            int px = cx + (int) Math.round(11 * Math.cos(a));
            int py = cy + (int) Math.round(11 * Math.sin(a));
            boolean on = (float) k / steps < progress;
            graphics.fill(px, py, px + 1, py + 1, on ? PixelUi.CYAN : PixelUi.CYAN_DD);
        }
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

    private void drawProject(GuiGraphics graphics, Chip chip, long mask, ResearchNode target) {
        int x = 330;
        int max = 164;
        if (chip == null) {
            int y = 34;
            for (String line : PixelUi.wrap(lang(menu.mine() ? "screen.wrights.lab_pick" : "screen.wrights.lab_watch"), max, 5)) {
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
            case WRIGHTPORT -> lang("screen.wrights.lab_base_wrightport");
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
        if (chip != null && chip.icon() != null) {
            PixelUi.icon(graphics, chip.icon(), x + 16, y + 6, icol);
        } else {
            PixelUi.centered(graphics, x + 16, y + 4, roman(node.tier()), icol, 0);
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
            int cx = colX(chip.column());
            int cy = rowY(ROWS_INDEX(chip.group()));
            if (PixelUi.in(mx, my, cx - CHIP / 2 - 1, cy - CHIP / 2 - 1, CHIP + 2, CHIP + 2)) {
                return chip;
            }
        }
        return null;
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
            return Component.translatable(node.available(mask) ? "screen.wrights.lab_help_open" : "screen.wrights.lab_help_locked");
        }
        int[] q = queueAt(mx, my);
        if (q != null && queueNode(q[0]) != null) {
            return Component.translatable(switch (q[1]) {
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
        return Component.translatable("screen.wrights.lab_help");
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
        int[] q = queueAt(mx, my);
        if (q != null) {
            ResearchNode node = queueNode(q[0]);
            if (node != null && menu.mine() && node != menu.target()) {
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
        if (node == target || node.available(mask)) {
            button(ResearchLabMenu.button(ResearchLabMenu.PICK, node));
        } else if (com.wrights.research.ResearchQueue.canQueue(node, mask, target, queue)) {
            // Not open yet, but what it needs is on the way: queue it instead.
            button(ResearchLabMenu.button(ResearchLabMenu.QUEUE, node));
        }
    }
}
