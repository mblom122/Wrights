package com.wrights.client;

import java.util.List;
import java.util.Locale;
import java.util.function.IntUnaryOperator;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import com.wrights.WrightsConfig;
import com.wrights.block.CrystalGrowth;
import com.wrights.block.GrowerPrice;
import com.wrights.block.PortPower;
import com.wrights.client.QuickEditLayout.Area;
import com.wrights.item.ModItems;
import com.wrights.menu.CrystalGrowerMenu;
import com.wrights.research.Research;
import com.wrights.research.ResearchCrafting;

/** The window of a Crystal Grower. */
public class CrystalGrowerScreen extends PixelContainerScreen<CrystalGrowerMenu> {
    private static final int WARNING = 0xFFFFA62B;
    /** Above the faint pictures in the empty slots. */
    private static final float OVER_ITEMS = 60F;

    public CrystalGrowerScreen(CrystalGrowerMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.imageWidth = CrystalGrowerMenu.WIDTH;
        this.imageHeight = CrystalGrowerMenu.HEIGHT;
    }

    private static MutableComponent text(String key, Object... values) {
        return Component.translatable("screen.wrights.lab_crystal_" + key, values);
    }

    /** The growth bar and the time over it, on the screen as the player sees it. A click there shows the recipe in JEI. */
    public Rect2i recipeArea() {
        Area bar = growth(leftPos, topPos, menu.leftover());
        float factor = WrightsGuiScale.factor();
        float midX = width / 2F;
        float midY = height / 2F;
        return new Rect2i(Math.round(midX + (bar.x() - midX) * factor), Math.round(midY + (bar.y() - midY) * factor),
                Math.round(bar.w() * factor), Math.round(bar.h() * factor));
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        HoloDraw draw = new HoloDraw(graphics);
        draw.framed(leftPos, topPos, imageWidth, imageHeight, 4, HoloStyle.PANEL_SOLID, HoloStyle.PANEL_SOLID, HoloStyle.CYAN);
        graphics.flush();
        for (Slot slot : menu.slots) {
            if (!slot.isActive()) {
                continue;
            }
            draw.framed(leftPos + slot.x - 1, topPos + slot.y - 1, 18, 18, 1, HoloStyle.PANEL_BOTTOM, HoloStyle.PANEL_BOTTOM,
                    menu.isCrystalSlot(slot) ? HoloStyle.CYAN : HoloStyle.INNER_EDGE);
        }
        graphics.flush();
        draw.text(title, leftPos + 9, topPos + 8, imageWidth - 18, 1F, HoloStyle.TEXT);
        crystal(draw);
        graphics.flush();
    }

    /** What a crystal is made of stands out in the player's inventory; everything else there is faded. */
    @Override
    protected void renderSlot(GuiGraphics graphics, Slot slot) {
        boolean own = menu.isCrystalSlot(slot) || !slot.hasItem();
        boolean uses = !own && uses(slot.getItem());
        if (uses) {
            graphics.fill(slot.x, slot.y, slot.x + 16, slot.y + 16, 0x5022E0F2);
        }
        super.renderSlot(graphics, slot);
        if (!own && !uses) {
            graphics.pose().pushPose();
            // Over the item and its count, under a carried stack.
            graphics.pose().translate(0F, 0F, 320F);
            graphics.fill(slot.x, slot.y, slot.x + 16, slot.y + 16, 0xB00A0C14);
            graphics.pose().popPose();
        }
    }

    @Override
    protected void renderTips(GuiGraphics graphics, int mouseX, int mouseY) {
        List<Component> tip = menu.getCarried().isEmpty() ? tip(hoveredSlot) : List.of();
        if (tip.isEmpty()) {
            super.renderTips(graphics, mouseX, mouseY);
        } else {
            graphics.renderComponentTooltip(font, tip, mouseX, mouseY);
        }
    }

    /** The time left and the bar under it, after the last slot that is shown. */
    static Area growth(int left, int top, boolean leftover) {
        int from = left + CrystalGrowerMenu.crystalX(leftover ? CrystalGrowth.LEFTOVER : CrystalGrowth.INGREDIENTS.size() - 1) + 24;
        return new Area(from, top + CrystalGrowerMenu.CRYSTAL_Y, left + CrystalGrowerMenu.crystalX(CrystalGrowth.RESULT) - 8 - from, 16);
    }

    /** What is between the title and the inventory. */
    private void crystal(HoloDraw draw) {
        for (int i = 0; i < CrystalGrowth.SLOTS; i++) {
            Slot slot = menu.crystalSlot(i);
            if (slot.hasItem() || !slot.isActive()) {
                continue;
            }
            boolean result = i == CrystalGrowth.RESULT;
            float x = leftPos + slot.x;
            float y = topPos + slot.y;
            draw.item(result ? new ItemStack(ModItems.RESONANCE_CRYSTAL.get()) : new ItemStack(CrystalGrowth.INGREDIENTS.get(i).item().get()), x + 8, y + 8, 16);
            draw.graphics.flush();
            draw.graphics.pose().pushPose();
            draw.graphics.pose().translate(0F, 0F, OVER_ITEMS);
            draw.rect(x, y, 16, 16, 0xA80A0C14);
            draw.graphics.flush();
            if (!result) {
                Component need = Component.literal(String.valueOf(CrystalGrowth.INGREDIENTS.get(i).count()));
                draw.text(need, x + 17 - draw.font.width(need), y + 9, 16, 1F, HoloStyle.TEXT);
            }
            draw.graphics.flush();
            draw.graphics.pose().popPose();
        }
        CrystalGrowth.State state = menu.crystalState();
        boolean growing = state == CrystalGrowth.State.GROWING;
        Area at = growth(leftPos, topPos, menu.leftover());
        float from = at.x();
        float room = at.w();
        float y = at.y();
        draw.centered(Component.literal(WrightsHud.clock(menu.crystalSeconds())), from + room / 2, y, room, 1F, growing ? HoloStyle.TEXT : HoloStyle.MUTED);
        draw.bar(from, y + 10, room, 6, 10, menu.crystalProgress(), growing ? HoloStyle.CYAN : WARNING);
        draw.graphics.flush();
        float lineY = y + 21F;
        for (var line : draw.font.getSplitter().splitLines(says(state), (int) ((imageWidth - 18) / 0.8F), Style.EMPTY)) {
            draw.text(Component.literal(line.getString()), leftPos + 9, lineY, imageWidth - 18, 0.8F, growing ? HoloStyle.LIGHT_CYAN : WARNING);
            lineY += 9F;
        }
        if (menu.ports() == PortPower.Ports.POWERING && state != CrystalGrowth.State.NO_POWER) {
            draw.text(text("port"), leftPos + 9, y + 30F, imageWidth - 18, 0.8F, HoloStyle.MUTED);
        }
        power(draw, state == CrystalGrowth.State.NO_POWER);
    }

    /** What it holds and uses. Nothing is said when it needs no power. */
    private void power(HoloDraw draw, boolean empty) {
        int use = GrowerPrice.shown();
        if (use <= 0) {
            return;
        }
        float y = topPos + CrystalGrowerMenu.POWER_Y;
        float room = imageWidth - 18;
        int capacity = WrightsConfig.crystalGrowerCapacity();
        int stored = Math.min(capacity, menu.energy());
        Component each = text("per_tick", String.format(Locale.ROOT, "%,d", use));
        float eachWide = draw.font.width(each) * 0.8F;
        draw.text(text("stored", String.format(Locale.ROOT, "%,d", stored), String.format(Locale.ROOT, "%,d", capacity)), leftPos + 9, y, room - eachWide - 4, 0.8F, empty ? WARNING : HoloStyle.TEXT);
        draw.text(each, leftPos + 9 + room - eachWide, y, eachWide + 1, 0.8F, HoloStyle.MUTED);
        draw.bar(leftPos + 9, y + 9, room, 5, 20, (float) stored / capacity, empty ? WARNING : HoloStyle.CYAN);
    }

    private Component says(CrystalGrowth.State state) {
        return says(state, menu.ports(), slot -> CrystalGrowth.INGREDIENTS.get(slot).count() - menu.crystalSlot(slot).getItem().getCount());
    }

    /** What it does or waits for, in words. {@code needs} is how many of each ingredient are still missing. */
    static Component says(CrystalGrowth.State state, PortPower.Ports ports, IntUnaryOperator needs) {
        return switch (state) {
            case GROWING -> text("growing");
            case FULL -> text("full");
            case NO_POWER -> text(ports == PortPower.Ports.NONE ? "no_power" : "port_low");
            case LOCKED -> text("locked", Research.name(ResearchCrafting.materialNodes(ModItems.RESONANCE_CRYSTAL.get()).getFirst()));
            case MISSING -> {
                MutableComponent list = Component.empty();
                for (int i = 0; i < CrystalGrowth.INGREDIENTS.size(); i++) {
                    int missing = needs.applyAsInt(i);
                    if (missing > 0) {
                        list.append(list.getSiblings().isEmpty() ? "" : ", ").append(text("part_" + i, missing));
                    }
                }
                yield text("missing", list);
            }
        };
    }

    /** Whether a thing in the player's inventory is something a crystal is made of. */
    private static boolean uses(ItemStack stack) {
        return CrystalGrowth.slotFor(stack) >= 0;
    }

    /** What to say about an empty slot of the crystal's under the mouse. */
    private List<Component> tip(@Nullable Slot slot) {
        if (slot != null && slot == menu.crystalSlot(CrystalGrowth.LEFTOVER) && slot.hasItem()) {
            return List.of(slot.getItem().getHoverName(), text("tip_leftover"));
        }
        if (slot == null || !menu.isCrystalSlot(slot) || slot.hasItem()) {
            return List.of();
        }
        for (int i = 0; i < CrystalGrowth.RESULT; i++) {
            if (slot == menu.crystalSlot(i)) {
                var part = CrystalGrowth.INGREDIENTS.get(i);
                return List.of(text("tip_part", part.count(), part.item().get().getDescription()));
            }
        }
        return List.of(text("tip_result"));
    }
}
