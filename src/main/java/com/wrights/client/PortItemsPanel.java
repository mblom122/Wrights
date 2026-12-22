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
 * The modules row of the Personal Wrightport: three module wells, the fuel well and its flame. The
 * port keeps these on the item, so they are drawn by hand and every click goes to the server.
 */
final class PortItemsPanel {
    /** Module wells (20px) in a row, then the fuel well and the flame window. Top-left of each. */
    private static final int SLOT = 20;
    private static final int MODULE_X = 176;
    private static final int MODULE_Y = 66;
    private static final int MODULE_STEP = 24;
    private static final int FUEL_X = 250;
    private static final int FUEL_Y = 66;
    private static final int FLAME_X = 273;
    private static final int FLAME_Y = 66;

    private PortItemsPanel() {
    }

    static void draw(GuiGraphics graphics, Font font, int left, int top, ItemStack port, int mouseX, int mouseY, boolean live) {
        int hover = live ? hit(left, top, mouseX, mouseY) : -1;
        NonNullList<ItemStack> items = PortItems.read(port);
        int open = PortTier.moduleSlots(port);
        for (int slot = 0; slot < PortItems.MODULE_SLOTS; slot++) {
            int x = left + moduleX(slot);
            int y = top + MODULE_Y;
            boolean shut = slot >= open;
            ItemStack stack = items.get(slot);
            if (shut && stack.isEmpty()) {
                HangarSpec.moduleCover(graphics, x + 1, y + 1);
            }
            drawSlot(graphics, font, x, y, stack, shut, hover == slot);
        }
        boolean burner = PortItems.kinds(port).contains(PortModuleItem.Kind.FUEL);
        drawSlot(graphics, font, left + FUEL_X, top + FUEL_Y, items.get(PortItems.FUEL), !burner, hover == PortItems.FUEL);
        PortBurn burn = port.getOrDefault(ModDataComponents.PORT_BURN.get(), PortBurn.NONE);
        int percent = burner && burn.burning() && burn.total() > 0 ? Math.max(1, (int) ((long) burn.left() * 100 / burn.total())) : 0;
        HangarSpec.smallFlame(graphics, left + FLAME_X + 4, top + FLAME_Y + 4, percent);
    }

    private static void drawSlot(GuiGraphics graphics, Font font, int x, int y, ItemStack stack, boolean shut, boolean hover) {
        if (!stack.isEmpty()) {
            graphics.renderItem(stack, x + 2, y + 2);
            graphics.renderItemDecorations(font, stack, x + 2, y + 2);
            if (shut) {
                graphics.pose().pushPose();
                graphics.pose().translate(0.0F, 0.0F, 250.0F);
                graphics.fill(x + 1, y + 1, x + SLOT - 1, y + SLOT - 1, 0x88060C14);
                graphics.pose().popPose();
            }
        }
        if (hover && !(shut && stack.isEmpty())) {
            graphics.pose().pushPose();
            graphics.pose().translate(0.0F, 0.0F, 250.0F);
            HangarBay.hangarHoverTint(graphics, x + 1, y + 1, SLOT - 2);
            graphics.pose().popPose();
        }
    }

    /** What the port's tier gives, for the tooltip on its MK plate. */
    static List<Component> tierLines(ItemStack port) {
        List<Component> lines = new ArrayList<>();
        int tier = PortTier.of(port);
        lines.add(Component.translatable("item.wrights.personal_wrightport").append(" ").append(PortTier.label(tier))
                .withStyle(net.minecraft.ChatFormatting.GOLD));
        Swarm swarm = Swarm.from(port);
        lines.add(row("screen.wrights.port_bays", swarm.units().size() + " / " + swarm.slots()));
        lines.add(row("screen.wrights.port_buffer", compact(PortEnergy.itemCapacity(port))));
        lines.add(row("screen.wrights.port_slots", PortItems.kinds(port).size() + " / " + PortTier.moduleSlots(port)));
        lines.add((tier >= PortTier.MK3
                ? Component.translatable("screen.wrights.port_top")
                : Component.translatable("screen.wrights.port_next", PortTier.label(tier + 1)))
                .withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
        return lines;
    }

    private static Component row(String key, String value) {
        return Component.translatable(key).withStyle(net.minecraft.ChatFormatting.GRAY)
                .append(Component.literal(": " + value).withStyle(net.minecraft.ChatFormatting.WHITE));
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

    static boolean overFlame(int left, int top, double mouseX, double mouseY) {
        return inside(mouseX, mouseY, left + FLAME_X, top + FLAME_Y, 12, 20);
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
        } else if (overFlame(left, top, mouseX, mouseY)) {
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
