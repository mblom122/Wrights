package com.wrights.client;

import java.util.List;
import java.util.Locale;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import com.wrights.WrightsConfig;
import com.wrights.menu.CoalGeneratorMenu;
import com.wrights.menu.CrystalGeneratorMenu;
import com.wrights.power.StatusRoom;
import com.wrights.power.CrystalFuel;
import com.wrights.power.CrystalGeneratorBlockEntity;

/** The window of a Crystal Generator. */
public class CrystalGeneratorScreen extends PixelContainerScreen<CrystalGeneratorMenu> {
    private static final int WARNING = 0xFFFFA62B;
    private static final int FIRE = 0xFFC79BFF;
    /** Above the faint picture in the empty slot. */
    private static final float OVER_ITEMS = 60F;

    public CrystalGeneratorScreen(CrystalGeneratorMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.imageWidth = CoalGeneratorMenu.WIDTH;
        this.imageHeight = CoalGeneratorMenu.HEIGHT;
    }

    private static MutableComponent text(String key, Object... values) {
        return Component.translatable("screen.wrights.crystal_generator_" + key, values);
    }

    private static String number(int value) {
        return String.format(Locale.ROOT, "%,d", value);
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        HoloDraw draw = new HoloDraw(graphics);
        draw.framed(leftPos, topPos, imageWidth, imageHeight, 4, HoloStyle.PANEL_SOLID, HoloStyle.PANEL_SOLID, HoloStyle.CYAN);
        graphics.flush();
        for (Slot slot : menu.slots) {
            draw.framed(leftPos + slot.x - 1, topPos + slot.y - 1, 18, 18, 1, HoloStyle.PANEL_BOTTOM, HoloStyle.PANEL_BOTTOM,
                    slot == menu.fuelSlot() ? HoloStyle.CYAN : HoloStyle.INNER_EDGE);
        }
        graphics.flush();
        draw.text(title, leftPos + 9, topPos + 8, imageWidth - 18, 1F, HoloStyle.TEXT);
        fire(draw);
        power(draw);
        graphics.flush();
    }

    /** Fuel stands out in the player's inventory; everything else there is faded. */
    @Override
    protected void renderSlot(GuiGraphics graphics, Slot slot) {
        boolean own = slot == menu.fuelSlot() || !slot.hasItem();
        boolean fuel = !own && CrystalFuel.is(slot.getItem());
        if (fuel) {
            graphics.fill(slot.x, slot.y, slot.x + 16, slot.y + 16, 0x5022E0F2);
        }
        super.renderSlot(graphics, slot);
        if (!own && !fuel) {
            graphics.pose().pushPose();
            // Over the item and its count, under a carried stack.
            graphics.pose().translate(0F, 0F, 320F);
            graphics.fill(slot.x, slot.y, slot.x + 16, slot.y + 16, 0xB00A0C14);
            graphics.pose().popPose();
        }
    }

    @Override
    protected void renderTips(GuiGraphics graphics, int mouseX, int mouseY) {
        if (menu.getCarried().isEmpty() && hoveredSlot == menu.fuelSlot() && !hoveredSlot.hasItem()) {
            graphics.renderComponentTooltip(font, List.of(text("tip_fuel")), mouseX, mouseY);
        } else {
            super.renderTips(graphics, mouseX, mouseY);
        }
    }

    /** The fuel that burns now, what it makes and what it waits for. */
    private void fire(HoloDraw draw) {
        Slot slot = menu.fuelSlot();
        if (!slot.hasItem()) {
            float x = leftPos + slot.x;
            float y = topPos + slot.y;
            draw.item(new ItemStack(Items.AMETHYST_SHARD), x + 8, y + 8, 16);
            draw.graphics.flush();
            draw.graphics.pose().pushPose();
            draw.graphics.pose().translate(0F, 0F, OVER_ITEMS);
            draw.rect(x, y, 16, 16, 0xA80A0C14);
            draw.graphics.flush();
            draw.graphics.pose().popPose();
        }
        CrystalGeneratorBlockEntity.State state = menu.state();
        boolean burning = state == CrystalGeneratorBlockEntity.State.BURNING;
        float from = leftPos + CoalGeneratorMenu.FUEL_X + 24;
        float room = imageWidth - 9 - (from - leftPos);
        float y = topPos + CoalGeneratorMenu.FUEL_Y;
        boolean over = menu.overdrive();
        Component makes = text("makes", number(WrightsConfig.crystalGeneratorPerTick(over)));
        draw.text(makes, from, y, room, 1F, burning ? HoloStyle.TEXT : HoloStyle.MUTED);
        draw.bar(from, y + 10, room, 6, 10, menu.burn(), burning ? FIRE : WARNING);
        draw.graphics.flush();
        float lineY = y + StatusRoom.FIRST_LINE;
        Component says = switch (state) {
            case BURNING -> text("burning", number(WrightsConfig.crystalGeneratorPerShard(over)));
            case FULL -> text("full");
            case OFF -> text("off");
            case NO_FUEL -> text("no_fuel");
        };
        // No more lines than fit over the line that says what it holds.
        for (var line : StatusRoom.held(draw.font.getSplitter().splitLines(says, StatusRoom.WIDTH, Style.EMPTY))) {
            draw.text(Component.literal(line.getString()), leftPos + 9, lineY, imageWidth - 18, StatusRoom.SCALE, burning ? HoloStyle.LIGHT_CYAN : WARNING);
            lineY += StatusRoom.LINE_HEIGHT;
        }
    }

    /** What it holds until a block beside it takes it. */
    private void power(HoloDraw draw) {
        float y = topPos + CoalGeneratorMenu.POWER_Y;
        float room = imageWidth - 18;
        int capacity = WrightsConfig.crystalGeneratorCapacity(menu.overdrive());
        int stored = Math.min(capacity, menu.energy());
        Component research = menu.overdrive() ? Component.translatable("research.wrights.resonance_overdrive") : text("level_none");
        float wide = draw.font.width(research) * 0.8F;
        draw.text(text("stored", number(stored), number(capacity)), leftPos + 9, y, room - wide - 4, 0.8F, HoloStyle.TEXT);
        draw.text(research, leftPos + 9 + room - wide, y, wide + 1, 0.8F, HoloStyle.MUTED);
        draw.bar(leftPos + 9, y + 9, room, 5, 20, (float) stored / capacity, HoloStyle.CYAN);
    }
}
