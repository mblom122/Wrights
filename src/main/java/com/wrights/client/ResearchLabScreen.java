package com.wrights.client;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import com.wrights.item.ModItems;
import com.wrights.item.PortTier;
import com.wrights.menu.ResearchLabMenu;
import com.wrights.research.Research;
import com.wrights.research.ResearchNode;

/**
 * The Research Lab: the owner's research tree on top, this lab's sample slot and progress under
 * it. Everything is drawn in code, in the same style as the other Wrights screens.
 */
public class ResearchLabScreen extends AbstractContainerScreen<ResearchLabMenu> {
    private static final int TILE = 22;
    private static final int ROW_TOP = 24;
    private static final int ROW_LOW = 62;
    /** Lines from a project down to what it unlocks turn sideways at this height. */
    private static final int BEND = 55;
    private static final int TREE_X = 8;
    private static final int TREE_Y = 20;
    private static final int TREE_W = ResearchLabMenu.WIDTH - 16;
    private static final int TREE_H = 72;
    private static final int DETAIL_Y = 97;
    private static final int BAR_X = 44;
    private static final int BAR_Y = 137;
    private static final int BAR_W = 150;
    private static final int BAR_H = 6;
    private static final int TIP_W = 190;

    private static final int EDGE = 0xFF5A6B7C;
    private static final int EDGE_OFF = 0xFF2A3642;

    /** Where each project sits in the tree, as the left and top of its tile. */
    private static final Map<ResearchNode, int[]> PLACES = new EnumMap<>(ResearchNode.class);

    static {
        PLACES.put(ResearchNode.MINING, new int[] {24, ROW_TOP});
        PLACES.put(ResearchNode.MODULES, new int[] {64, ROW_TOP});
        PLACES.put(ResearchNode.SCANNING, new int[] {44, ROW_LOW});
        PLACES.put(ResearchNode.PORT_MODULES, new int[] {128, ROW_TOP});
        PLACES.put(ResearchNode.SOLAR, new int[] {102, ROW_LOW});
        PLACES.put(ResearchNode.KINETIC, new int[] {128, ROW_LOW});
        PLACES.put(ResearchNode.FUEL, new int[] {154, ROW_LOW});
        PLACES.put(ResearchNode.PORT_MK2, new int[] {210, ROW_TOP});
        PLACES.put(ResearchNode.PORT_MK3, new int[] {210, ROW_LOW});
    }

    private final Map<ResearchNode, ItemStack> icons = new EnumMap<>(ResearchNode.class);

    public ResearchLabScreen(ResearchLabMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.imageWidth = ResearchLabMenu.WIDTH;
        this.imageHeight = ResearchLabMenu.HEIGHT;
    }

    private ItemStack icon(ResearchNode node) {
        return icons.computeIfAbsent(node, key -> switch (key) {
            case MINING -> new ItemStack(Items.IRON_PICKAXE);
            case MODULES -> new ItemStack(ModItems.CONTROLLER.get());
            case SCANNING -> new ItemStack(ModItems.SCANNING_MODULE.get());
            case PORT_MODULES -> PortTier.stack(PortTier.MK1);
            case SOLAR -> new ItemStack(ModItems.SOLAR_MODULE.get());
            case KINETIC -> new ItemStack(ModItems.KINETIC_MODULE.get());
            case FUEL -> new ItemStack(ModItems.FUEL_MODULE.get());
            case PORT_MK2 -> new ItemStack(ModItems.PORT_KIT_MK2.get());
            case PORT_MK3 -> new ItemStack(ModItems.PORT_KIT_MK3.get());
        });
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        ResearchNode over = nodeAt(mouseX, mouseY);
        if (over != null && menu.getCarried().isEmpty()) {
            graphics.renderTooltip(font, tip(over), mouseX, mouseY);
            return;
        }
        if (hoveredSlot != null && hoveredSlot.index == ResearchLabMenu.SAMPLE_SLOT && !hoveredSlot.hasItem() && menu.getCarried().isEmpty()) {
            graphics.renderTooltip(font, Component.translatable("screen.wrights.lab_sample_slot"), mouseX, mouseY);
            return;
        }
        renderTooltip(graphics, mouseX, mouseY);
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        // The title and the owner are drawn with the background, so nothing here.
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        int left = leftPos;
        int top = topPos;
        WrightsUi.panel(graphics, left, top, imageWidth, imageHeight);
        graphics.drawString(font, title, left + 10, top + 8, WrightsUi.TEXT, false);
        Component whose = menu.mine()
                ? Component.translatable("screen.wrights.lab_mine")
                : Component.translatable("screen.wrights.lab_other", menu.ownerName());
        graphics.drawString(font, whose, left + imageWidth - 10 - font.width(whose), top + 8, menu.mine() ? WrightsUi.MUTED : WrightsUi.YELLOW, false);

        WrightsUi.inset(graphics, left + TREE_X, top + TREE_Y, TREE_W, TREE_H);
        int mask = menu.doneMask();
        ResearchNode target = menu.target();
        ResearchNode over = nodeAt(mouseX, mouseY);
        for (ResearchNode node : PLACES.keySet()) {
            drawLinks(graphics, left, top, node, mask);
        }
        for (ResearchNode node : PLACES.keySet()) {
            drawTile(graphics, left, top, node, mask, node == target, node == over);
        }
        drawDetail(graphics, left, top, over != null ? over : target, mask, target);
        drawLab(graphics, left, top, target);

        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                WrightsUi.slot(graphics, left + ResearchLabMenu.INV_X - 1 + col * 18, top + ResearchLabMenu.INV_Y - 1 + row * 18, EDGE_OFF);
            }
        }
        for (int col = 0; col < 9; col++) {
            WrightsUi.slot(graphics, left + ResearchLabMenu.INV_X - 1 + col * 18, top + ResearchLabMenu.HOTBAR_Y - 1, EDGE_OFF);
        }
    }

    /** The lines from what a project builds on down to it. Their colour is the project's own state. */
    private void drawLinks(GuiGraphics graphics, int left, int top, ResearchNode node, int mask) {
        int[] place = PLACES.get(node);
        int color = node.done(mask) ? WrightsUi.GREEN : node.available(mask) ? WrightsUi.COPPER : EDGE_OFF;
        int childX = left + place[0] + TILE / 2;
        int childY = top + place[1];
        for (ResearchNode need : node.needs()) {
            int[] from = PLACES.get(need);
            int parentX = left + from[0] + TILE / 2;
            // Under the parent's progress strip.
            int parentY = top + from[1] + TILE + 4;
            int bend = top + BEND;
            graphics.fill(parentX, parentY, parentX + 1, bend + 1, color);
            graphics.fill(Math.min(parentX, childX), bend, Math.max(parentX, childX) + 1, bend + 1, color);
            graphics.fill(childX, bend, childX + 1, childY, color);
        }
    }

    private void drawTile(GuiGraphics graphics, int left, int top, ResearchNode node, int mask, boolean target, boolean hover) {
        int[] place = PLACES.get(node);
        int x = left + place[0];
        int y = top + place[1];
        boolean done = node.done(mask);
        boolean open = node.available(mask);
        boolean locked = !done && !open;
        int edge = done ? WrightsUi.GREEN : target ? WrightsUi.YELLOW : open ? WrightsUi.COPPER : EDGE_OFF;
        graphics.fill(x, y, x + TILE, y + TILE, hover && !locked ? WrightsUi.CARD_HOVER : target ? WrightsUi.CARD_ON : WrightsUi.CARD);
        WrightsUi.border(graphics, x, y, TILE, TILE, edge);
        if (target) {
            WrightsUi.border(graphics, x - 1, y - 1, TILE + 2, TILE + 2, WrightsUi.YELLOW);
        }
        graphics.renderItem(icon(node), x + 3, y + 3);
        if (locked) {
            graphics.pose().pushPose();
            graphics.pose().translate(0.0F, 0.0F, 250.0F);
            graphics.fill(x + 1, y + 1, x + TILE - 1, y + TILE - 1, 0xB0060C14);
            graphics.pose().popPose();
            PortItemsPanel.drawLock(graphics, x + TILE - 6, y + TILE - 6);
        } else if (done) {
            drawCheck(graphics, x + TILE - 8, y + TILE - 7);
        }

        // A thin strip under the tile: how many of its samples are in.
        int stripY = y + TILE + 1;
        graphics.fill(x, stripY, x + TILE, stripY + 2, 0xFF050A10);
        int cost = Research.cost(node);
        int fill = done ? TILE : (int) Math.min(TILE, (long) menu.points(node) * TILE / Math.max(1, cost));
        if (fill > 0) {
            graphics.fill(x, stripY, x + fill, stripY + 2, done ? WrightsUi.GREEN : WrightsUi.YELLOW);
        }
    }

    private static void drawCheck(GuiGraphics graphics, int x, int y) {
        int[][] dots = {{0, 2}, {1, 3}, {2, 2}, {3, 1}, {4, 0}};
        graphics.pose().pushPose();
        graphics.pose().translate(0.0F, 0.0F, 260.0F);
        for (int[] dot : dots) {
            graphics.fill(x + dot[0], y + dot[1], x + dot[0] + 1, y + dot[1] + 2, WrightsUi.GREEN);
        }
        graphics.pose().popPose();
    }

    /** Two lines about the project under the cursor, or the one this lab is working on. */
    private void drawDetail(GuiGraphics graphics, int left, int top, ResearchNode node, int mask, ResearchNode target) {
        int x = left + 10;
        int right = left + imageWidth - 10;
        int y = top + DETAIL_Y;
        if (node == null) {
            Component pick = Component.translatable(menu.mine() ? "screen.wrights.lab_pick" : "screen.wrights.lab_watch");
            graphics.drawString(font, pick, x, y, WrightsUi.MUTED, false);
            return;
        }
        Component state = state(node, mask, node == target);
        graphics.drawString(font, state, right - font.width(state), y, stateColor(node, mask, node == target), false);
        String name = font.plainSubstrByWidth(Component.translatable(node.nameKey()).getString(), right - x - font.width(state) - 8);
        graphics.drawString(font, name, x, y, WrightsUi.TEXT, false);
        String text = Component.translatable(node.textKey()).getString();
        String clipped = font.plainSubstrByWidth(text, right - x);
        if (clipped.length() < text.length()) {
            clipped = font.plainSubstrByWidth(text, right - x - font.width("...")) + "...";
        }
        graphics.drawString(font, clipped, x, y + 11, WrightsUi.MUTED, false);
    }

    private Component state(ResearchNode node, int mask, boolean target) {
        if (node.done(mask)) {
            return Component.translatable("screen.wrights.lab_state_done");
        }
        if (!node.available(mask)) {
            return Component.translatable("screen.wrights.lab_state_locked");
        }
        return Component.translatable("screen.wrights.lab_samples", menu.points(node), Research.cost(node));
    }

    private static int stateColor(ResearchNode node, int mask, boolean target) {
        if (node.done(mask)) {
            return WrightsUi.GREEN;
        }
        if (!node.available(mask)) {
            return WrightsUi.RED;
        }
        return target ? WrightsUi.YELLOW : WrightsUi.GOLD;
    }

    /** The sample slot, what the lab is doing, and how far it is through the sample in hand. */
    private void drawLab(GuiGraphics graphics, int left, int top, ResearchNode target) {
        WrightsUi.sectionBreak(graphics, left + 10, top + DETAIL_Y + 23, imageWidth - 20);
        WrightsUi.slot(graphics, left + ResearchLabMenu.SAMPLE_X - 1, top + ResearchLabMenu.SAMPLE_Y - 1, EDGE);
        boolean loaded = menu.getSlot(ResearchLabMenu.SAMPLE_SLOT).hasItem();
        Component line;
        int color;
        if (target == null) {
            line = Component.translatable(menu.mine() ? "screen.wrights.lab_idle" : "screen.wrights.lab_idle_other");
            color = WrightsUi.MUTED;
        } else if (!loaded) {
            line = Component.translatable("screen.wrights.lab_no_samples", Component.translatable(target.nameKey()));
            color = WrightsUi.YELLOW;
        } else {
            line = Component.translatable("screen.wrights.lab_working", Component.translatable(target.nameKey()));
            color = WrightsUi.TEXT;
        }
        int x = left + BAR_X;
        String text = font.plainSubstrByWidth(line.getString(), left + imageWidth - 10 - x);
        graphics.drawString(font, text, x, top + ResearchLabMenu.SAMPLE_Y, color, false);

        int y = top + BAR_Y;
        WrightsUi.inset(graphics, x, y, BAR_W, BAR_H);
        boolean working = target != null && loaded;
        if (working) {
            int fill = (int) (menu.progress() * (BAR_W - 2));
            if (fill > 0) {
                graphics.fill(x + 1, y + 1, x + 1 + fill, y + BAR_H - 1, WrightsUi.TEAL);
            }
            Component seconds = Component.translatable("screen.wrights.lab_seconds", WrightsHud.clock(menu.secondsLeft()));
            graphics.drawString(font, seconds, x + BAR_W + 6, y - 1, WrightsUi.MUTED, false);
        }
    }

    private List<FormattedCharSequence> tip(ResearchNode node) {
        int mask = menu.doneMask();
        boolean target = node == menu.target();
        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable(node.nameKey()));
        lines.add(Component.translatable(node.textKey()).withStyle(ChatFormatting.GRAY));
        if (node.done(mask)) {
            lines.add(Component.translatable("screen.wrights.lab_state_done").withStyle(ChatFormatting.GREEN));
        } else {
            lines.add(Component.translatable("screen.wrights.lab_samples", menu.points(node), Research.cost(node)).withStyle(ChatFormatting.GOLD));
            if (!node.available(mask)) {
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
                lines.add(Component.translatable("screen.wrights.lab_needs", needs).withStyle(ChatFormatting.RED));
            } else if (!menu.mine()) {
                lines.add(Component.translatable("screen.wrights.lab_not_yours", menu.ownerName()).withStyle(ChatFormatting.DARK_GRAY));
            } else {
                lines.add(Component.translatable(target ? "screen.wrights.lab_stop" : "screen.wrights.lab_click").withStyle(ChatFormatting.YELLOW));
            }
        }
        List<FormattedCharSequence> wrapped = new ArrayList<>();
        for (Component line : lines) {
            wrapped.addAll(font.split(line, TIP_W));
        }
        return wrapped;
    }

    private ResearchNode nodeAt(double mouseX, double mouseY) {
        for (Map.Entry<ResearchNode, int[]> place : PLACES.entrySet()) {
            int x = leftPos + place.getValue()[0];
            int y = topPos + place.getValue()[1];
            if (mouseX >= x && mouseX < x + TILE && mouseY >= y && mouseY < y + TILE) {
                return place.getKey();
            }
        }
        return null;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        ResearchNode node = button == 0 ? nodeAt(mouseX, mouseY) : null;
        if (node == null) {
            return super.mouseClicked(mouseX, mouseY, button);
        }
        // A project that is open can be picked; the one in hand can be put down again.
        boolean can = menu.mine() && (node == menu.target() || node.available(menu.doneMask()));
        if (can && minecraft != null && minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, node.ordinal());
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
        }
        return true;
    }
}
