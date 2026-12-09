package com.wrights.client;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import com.wrights.WrightsConfig;
import com.wrights.drone.Swarm;
import com.wrights.energy.PortEnergy;
import com.wrights.item.ModDataComponents;
import com.wrights.item.PortBurn;
import com.wrights.item.PortItems;
import com.wrights.item.PortModuleItem;
import com.wrights.item.PortTier;

/**
 * The two panels beside the inventory in the personal hangar: the port's generator modules and
 * fuel on the left, and what its tier gives on the right. The slots here are drawn by hand and
 * every click goes to the server, which changes the port item itself.
 */
final class PortItemsPanel {
    private static final int W = 92;
    private static final int H = HangarGui.INV_H;
    private static final int TOP = HangarGui.PANEL_H + HangarGui.INV_GAP;
    private static final int LEFT_X = 6;
    private static final int RIGHT_X = HangarGui.WIDTH - LEFT_X - W;

    private static final int SLOT = 18;
    private static final int MODULE_X = LEFT_X + 9;
    private static final int MODULE_Y = TOP + 19;
    private static final int MODULE_STEP = SLOT + 4;
    private static final int FUEL_X = MODULE_X;
    private static final int FUEL_Y = TOP + 59;
    private static final int BAR_X = FUEL_X + SLOT + 6;
    private static final int BAR_Y = FUEL_Y + 6;
    private static final int BAR_W = LEFT_X + W - 8 - BAR_X;
    private static final int BAR_H = 6;

    private static final int EDGE = WrightsUi.MUTED & 0xFFFFFF | 0xFF000000;
    private static final int EDGE_OFF = 0xFF2A3642;
    private static final int SHUT = 0xC0060C14;
    private static final int FLAME = 0xFFE08A3A;

    private PortItemsPanel() {
    }

    static void draw(GuiGraphics graphics, Font font, int left, int top, ItemStack port, int mouseX, int mouseY, boolean live) {
        drawModules(graphics, font, left, top, port, live ? hit(left, top, mouseX, mouseY) : -1);
        drawTier(graphics, font, left, top, port);
    }

    private static void drawModules(GuiGraphics graphics, Font font, int left, int top, ItemStack port, int hover) {
        WrightsUi.panel(graphics, left + LEFT_X, top + TOP, W, H);
        graphics.drawString(font, Component.translatable("screen.wrights.port_modules"), left + MODULE_X, top + TOP + 7, WrightsUi.TEXT, false);
        NonNullList<ItemStack> items = PortItems.read(port);
        int open = PortTier.moduleSlots(port);
        for (int slot = 0; slot < PortItems.MODULE_SLOTS; slot++) {
            int x = left + moduleX(slot);
            int y = top + MODULE_Y;
            boolean shut = slot >= open;
            drawSlot(graphics, font, x, y, items.get(slot), shut, hover == slot);
            if (shut && items.get(slot).isEmpty()) {
                drawLock(graphics, x + SLOT / 2, y + SLOT / 2);
            }
        }
        boolean burner = PortItems.kinds(port).contains(PortModuleItem.Kind.FUEL);
        graphics.drawString(font, Component.translatable("screen.wrights.port_fuel"), left + FUEL_X, top + FUEL_Y - 11,
                burner ? WrightsUi.TEXT : WrightsUi.MUTED, false);
        drawSlot(graphics, font, left + FUEL_X, top + FUEL_Y, items.get(PortItems.FUEL), !burner, hover == PortItems.FUEL);
        drawBurn(graphics, left + BAR_X, top + BAR_Y, port.getOrDefault(ModDataComponents.PORT_BURN.get(), PortBurn.NONE), burner);
    }

    private static void drawSlot(GuiGraphics graphics, Font font, int x, int y, ItemStack stack, boolean shut, boolean hover) {
        WrightsUi.slot(graphics, x, y, shut ? EDGE_OFF : EDGE);
        if (!stack.isEmpty()) {
            graphics.renderItem(stack, x + 1, y + 1);
            graphics.renderItemDecorations(font, stack, x + 1, y + 1);
        }
        if (shut) {
            graphics.pose().pushPose();
            graphics.pose().translate(0.0F, 0.0F, 250.0F);
            graphics.fill(x + 1, y + 1, x + SLOT - 1, y + SLOT - 1, stack.isEmpty() ? SHUT : 0x88060C14);
            graphics.pose().popPose();
        } else if (hover) {
            graphics.pose().pushPose();
            graphics.pose().translate(0.0F, 0.0F, 250.0F);
            HangarBay.hangarHoverTint(graphics, x, y, SLOT);
            graphics.pose().popPose();
        }
    }

    /** A small padlock, centred on that point. */
    static void drawLock(GuiGraphics graphics, int cx, int cy) {
        int color = 0xFF5A6B7C;
        graphics.pose().pushPose();
        graphics.pose().translate(0.0F, 0.0F, 260.0F);
        graphics.fill(cx - 2, cy - 4, cx + 2, cy - 3, color);
        graphics.fill(cx - 2, cy - 3, cx - 1, cy - 1, color);
        graphics.fill(cx + 1, cy - 3, cx + 2, cy - 1, color);
        graphics.fill(cx - 3, cy - 1, cx + 3, cy + 4, color);
        graphics.pose().popPose();
    }

    private static void drawBurn(GuiGraphics graphics, int x, int y, PortBurn burn, boolean burner) {
        WrightsUi.inset(graphics, x, y, BAR_W, BAR_H);
        if (!burn.burning() || burn.total() <= 0) {
            return;
        }
        int inner = BAR_W - 2;
        int fill = Math.max(1, (int) ((long) burn.left() * inner / burn.total()));
        graphics.fill(x + 1, y + 1, x + 1 + fill, y + BAR_H - 1, burner ? FLAME : 0xFF6A5040);
    }

    private static void drawTier(GuiGraphics graphics, Font font, int left, int top, ItemStack port) {
        int x = left + RIGHT_X;
        int y = top + TOP;
        WrightsUi.panel(graphics, x, y, W, H);
        int tier = PortTier.of(port);
        int textX = x + 9;
        int right = x + W - 7;
        graphics.drawString(font, PortTier.label(tier), textX, y + 7, WrightsUi.GOLD, false);
        Swarm swarm = Swarm.from(port);
        row(graphics, font, textX, right, y + 22, "screen.wrights.port_bays", swarm.units().size() + " / " + swarm.slots());
        row(graphics, font, textX, right, y + 34, "screen.wrights.port_buffer", compact(PortEnergy.itemCapacity(port)));
        row(graphics, font, textX, right, y + 46, "screen.wrights.port_slots", PortItems.kinds(port).size() + " / " + PortTier.moduleSlots(port));
        Component next = tier >= PortTier.MK3
                ? Component.translatable("screen.wrights.port_top")
                : Component.translatable("screen.wrights.port_next", PortTier.label(tier + 1));
        WrightsUi.sectionBreak(graphics, textX, y + 61, right - textX);
        String text = font.plainSubstrByWidth(next.getString(), right - textX);
        graphics.drawString(font, text, textX, y + 69, WrightsUi.MUTED, false);
    }

    private static void row(GuiGraphics graphics, Font font, int x, int right, int y, String key, String value) {
        graphics.drawString(font, Component.translatable(key), x, y, WrightsUi.MUTED, false);
        graphics.drawString(font, value, right - font.width(value), y, WrightsUi.TEXT, false);
    }

    /** "250k FE", "1M FE": the full number is on the item tooltip and the gauge. */
    private static String compact(int fe) {
        if (fe >= 1_000_000 && fe % 100_000 == 0) {
            return trim(fe / 1_000_000.0D) + "M FE";
        }
        if (fe >= 1_000 && fe % 100 == 0) {
            return trim(fe / 1_000.0D) + "k FE";
        }
        return WrightsUi.count(fe) + " FE";
    }

    private static String trim(double value) {
        return value == Math.floor(value) ? Long.toString((long) value) : Double.toString(value);
    }

    private static int moduleX(int slot) {
        return MODULE_X + slot * MODULE_STEP;
    }

    /** The module slot (0..2) or fuel slot under the cursor, or -1. */
    static int hit(int left, int top, double mouseX, double mouseY) {
        for (int slot = 0; slot < PortItems.MODULE_SLOTS; slot++) {
            if (inside(mouseX, mouseY, left + moduleX(slot), top + MODULE_Y, SLOT, SLOT)) {
                return slot;
            }
        }
        return inside(mouseX, mouseY, left + FUEL_X, top + FUEL_Y, SLOT, SLOT) ? PortItems.FUEL : -1;
    }

    /** What to show under the cursor: the stack in a slot, or lines about an empty slot or the burn bar. */
    static ItemStack hoverStack(int left, int top, ItemStack port, double mouseX, double mouseY) {
        int slot = hit(left, top, mouseX, mouseY);
        return slot < 0 ? ItemStack.EMPTY : PortItems.read(port).get(slot);
    }

    static List<Component> hoverLines(int left, int top, ItemStack port, double mouseX, double mouseY) {
        List<Component> lines = new ArrayList<>();
        int slot = hit(left, top, mouseX, mouseY);
        if (slot == PortItems.FUEL) {
            lines.add(Component.translatable("screen.wrights.port_fuel_tip"));
            if (!PortItems.kinds(port).contains(PortModuleItem.Kind.FUEL)) {
                lines.add(Component.translatable("screen.wrights.port_fuel_needs").withStyle(net.minecraft.ChatFormatting.RED));
            }
        } else if (slot >= 0) {
            if (slot < PortTier.moduleSlots(port)) {
                lines.add(Component.translatable("screen.wrights.port_module_tip"));
                lines.add(Component.translatable("screen.wrights.port_module_kinds").withStyle(net.minecraft.ChatFormatting.GRAY));
            } else {
                int needs = tierWithSlot(slot);
                lines.add(needs > 0
                        ? Component.translatable("screen.wrights.port_module_locked", PortTier.label(needs))
                        : Component.translatable("screen.wrights.port_module_off"));
            }
        } else if (inside(mouseX, mouseY, left + BAR_X, top + BAR_Y - 2, BAR_W, BAR_H + 4)) {
            PortBurn burn = port.getOrDefault(ModDataComponents.PORT_BURN.get(), PortBurn.NONE);
            lines.add(burn.burning()
                    ? Component.translatable("screen.wrights.port_burning", WrightsHud.clock((burn.left() + 19) / 20))
                    : Component.translatable("screen.wrights.port_burn_idle"));
        }
        return lines;
    }

    /** The lowest tier that has this module slot, or 0 when the server gives it to none. */
    private static int tierWithSlot(int slot) {
        for (int tier = PortTier.MK1; tier <= PortTier.MK3; tier++) {
            if (WrightsConfig.personalModules(tier) > slot) {
                return tier;
            }
        }
        return 0;
    }

    private static boolean inside(double mouseX, double mouseY, int x, int y, int w, int h) {
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
    }
}
