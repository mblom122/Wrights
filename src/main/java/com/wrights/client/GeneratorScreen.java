package com.wrights.client;

import java.util.List;
import java.util.Locale;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import com.wrights.menu.GeneratorMenu;
import com.wrights.platform.client.Draw;
import com.wrights.power.StatusRoom;

/** What the windows of all machines that make power look like: their frame, their slots with a picture of what goes in, and the line of what they hold. */
abstract class GeneratorScreen<T extends GeneratorMenu> extends PixelContainerScreen<T> {
    static final int WARNING = 0xFFFFA62B;
    /** Above the faint picture in an empty slot. */
    private static final float OVER_ITEMS = 60F;
    /** The power sign in the empty charging slot, one letter for one pixel. */
    private static final String[] BOLT = {
            "    ####",
            "   #### ",
            "   ###  ",
            "  ####  ",
            "  ###   ",
            " #######",
            " ###### ",
            "    ### ",
            "   ###  ",
            "   ##   ",
            "  ##    ",
            "  #     "};
    private static final int BOLT_COLOR = 0xFF2C7F90;

    GeneratorScreen(T menu, Inventory inventory, Component title, int height) {
        super(menu, inventory, title);
        this.imageWidth = GeneratorMenu.WIDTH;
        this.imageHeight = height;
    }

    static String number(int value) {
        return String.format(Locale.ROOT, "%,d", value);
    }

    /** What the machine shows between its title and the player's inventory. */
    abstract void machine(HoloDraw draw);

    /** The colour of the edge of one of the machine's own slots. */
    int edge(Slot slot) {
        return HoloStyle.CYAN;
    }

    /** What the tooltip says over an empty slot of the machine. */
    Component emptyTip(Slot slot) {
        return Component.translatable("screen.wrights.generator_tip_charge");
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        HoloDraw draw = new HoloDraw(graphics);
        draw.framed(leftPos, topPos, imageWidth, imageHeight, 4, HoloStyle.PANEL_SOLID, HoloStyle.PANEL_SOLID, HoloStyle.CYAN);
        Draw.flush(graphics);
        for (Slot slot : menu.slots) {
            draw.framed(leftPos + slot.x - 1, topPos + slot.y - 1, 18, 18, 1, HoloStyle.PANEL_BOTTOM, HoloStyle.PANEL_BOTTOM,
                    menu.own(slot) ? edge(slot) : HoloStyle.INNER_EDGE);
        }
        Draw.flush(graphics);
        draw.text(title, leftPos + 9, topPos + 8, imageWidth - 18, 1F, HoloStyle.TEXT);
        if (!menu.chargeSlot().hasItem()) {
            bolt(draw, leftPos + menu.chargeSlot().x + 4, topPos + menu.chargeSlot().y + 2);
        }
        machine(draw);
        Draw.flush(graphics);
    }

    private static void bolt(HoloDraw draw, float x, float y) {
        for (int row = 0; row < BOLT.length; row++) {
            int from = BOLT[row].indexOf('#');
            draw.rect(x + from, y + row, BOLT[row].lastIndexOf('#') + 1 - from, 1, BOLT_COLOR);
        }
        Draw.flush(draw.graphics);
    }

    /** A faint picture of what goes into a slot, while it is empty. */
    void hint(HoloDraw draw, Slot slot, ItemStack shows) {
        if (slot.hasItem()) {
            return;
        }
        float x = leftPos + slot.x;
        float y = topPos + slot.y;
        draw.item(shows, x + 8, y + 8, 16);
        Draw.flush(draw.graphics);
        Draw.push(draw.graphics);
        Draw.move(draw.graphics, 0F, 0F, OVER_ITEMS);
        draw.rect(x, y, 16, 16, 0xA80A0C14);
        Draw.flush(draw.graphics);
        Draw.pop(draw.graphics);
    }

    /** The status over the whole width, in no more lines than fit. */
    void status(HoloDraw draw, Component says, float y, int color) {
        for (var line : StatusRoom.held(draw.font.getSplitter().splitLines(says, StatusRoom.WIDTH, Style.EMPTY))) {
            draw.text(Component.literal(line.getString()), leftPos + 9, y, imageWidth - 18, StatusRoom.SCALE, color);
            y += StatusRoom.LINE_HEIGHT;
        }
    }

    /** What it holds until a block beside it or the item in the charging slot takes it, left of that slot. */
    void stored(HoloDraw draw, Component says, int stored, int capacity, float y) {
        float room = StatusRoom.BESIDE_SLOT;
        draw.text(says, leftPos + 9, y, room, StatusRoom.SCALE, HoloStyle.TEXT);
        draw.bar(leftPos + 9, y + 9, room, 5, 20, (float) stored / Math.max(1, capacity), HoloStyle.CYAN);
    }

    /** What the machine can use stands out in the player's inventory; everything else there is faded. */
    @Override
    protected void renderSlot(GuiGraphics graphics, Slot slot) {
        boolean plain = menu.own(slot) || !slot.hasItem();
        boolean useful = !plain && menu.target(slot.getItem()) != null;
        if (useful) {
            graphics.fill(slot.x, slot.y, slot.x + 16, slot.y + 16, 0x5022E0F2);
        }
        super.renderSlot(graphics, slot);
        if (!plain && !useful) {
            Draw.push(graphics);
            // Over the item and its count, under a carried stack.
            Draw.move(graphics, 0F, 0F, 320F);
            graphics.fill(slot.x, slot.y, slot.x + 16, slot.y + 16, 0xB00A0C14);
            Draw.pop(graphics);
        }
    }

    @Override
    protected void renderTips(GuiGraphics graphics, int mouseX, int mouseY) {
        if (menu.getCarried().isEmpty() && hoveredSlot != null && menu.own(hoveredSlot) && !hoveredSlot.hasItem()) {
            graphics.renderComponentTooltip(font, List.of(emptyTip(hoveredSlot)), mouseX, mouseY);
        } else {
            super.renderTips(graphics, mouseX, mouseY);
        }
    }
}
