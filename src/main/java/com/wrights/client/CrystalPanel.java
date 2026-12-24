package com.wrights.client;

import java.util.List;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import org.jetbrains.annotations.Nullable;

import com.wrights.block.CrystalGrowth;
import com.wrights.client.QuickEditLayout.Area;
import com.wrights.item.ModItems;
import com.wrights.menu.ResearchLabMenu;
import com.wrights.research.Research;
import com.wrights.research.ResearchCrafting;

/**
 * The Research Lab's crystal, as a second tab in the panel that has the player's inventory. The screen says where the
 * panel is; the slots are where {@link ResearchLabMenu} puts them. A lab that grows no crystals has no tabs.
 */
final class CrystalPanel {
    private static final int WARNING = 0xFFFFA62B;
    private static final int TAB_W = 60;
    private static final int TAB_H = 13;
    /** Above the faint pictures in the empty slots. */
    private static final float OVER_ITEMS = 60F;

    private final ResearchLabMenu menu;

    CrystalPanel(ResearchLabMenu menu) {
        this.menu = menu;
    }

    private static MutableComponent text(String key, Object... values) {
        return Component.translatable("screen.wrights.lab_crystal_" + key, values);
    }

    /** Whether the panel shows the crystal now, and not the samples. */
    boolean shown() {
        return menu.crystalShown();
    }

    void show(boolean crystal) {
        menu.showCrystal(crystal);
    }

    /** The samples' tab and the crystal's, in the panel's top row. The close button is to the right of them. */
    static List<Area> tabs(Area panel) {
        return List.of(new Area(panel.x() + 6, panel.y() + 4, TAB_W, TAB_H), new Area(panel.x() + 6 + TAB_W + 4, panel.y() + 4, TAB_W, TAB_H));
    }

    /** Instead of the panel's title. False when this lab has no crystal, and nothing was drawn. */
    boolean drawTabs(HoloDraw draw, Area panel, Component samples) {
        if (!menu.growsCrystals()) {
            return false;
        }
        List<Area> tabs = tabs(panel);
        for (int i = 0; i < 2; i++) {
            Area at = tabs.get(i);
            boolean on = shown() == (i == 1);
            draw.framed(at.x(), at.y(), at.w(), at.h(), 2, on ? HoloStyle.ON_FILL : HoloStyle.PANEL_TOP, on ? HoloStyle.ON_FILL : HoloStyle.PANEL_BOTTOM,
                    on ? HoloStyle.CYAN : HoloStyle.EDGE);
            draw.graphics.flush();
            draw.centered(i == 0 ? samples : text("title"), at.x() + at.w() / 2F, at.y() + 3, at.w() - 8, 0.9F, on ? HoloStyle.TEXT : HoloStyle.MUTED);
        }
        return true;
    }

    /** A click in the panel, outside the slots. True when it was on a tab. */
    boolean press(double mouseX, double mouseY, Area panel) {
        if (!menu.growsCrystals()) {
            return false;
        }
        List<Area> tabs = tabs(panel);
        for (int i = 0; i < 2; i++) {
            if (tabs.get(i).has(mouseX, mouseY)) {
                show(i == 1);
                return true;
            }
        }
        return false;
    }

    /** What is between the tabs and the inventory. {@code left} and {@code top} are what the slots are counted from. */
    void draw(HoloDraw draw, Area panel, int left, int top) {
        for (int i = 0; i < CrystalGrowth.SLOTS; i++) {
            Slot slot = menu.crystalSlot(i);
            if (slot.hasItem()) {
                continue;
            }
            boolean result = i == CrystalGrowth.RESULT;
            float x = left + slot.x;
            float y = top + slot.y;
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
        float from = left + menu.crystalSlot(CrystalGrowth.RESULT - 1).x + 24;
        float room = left + menu.crystalSlot(CrystalGrowth.RESULT).x - 8 - from;
        float y = top + menu.crystalSlot(0).y;
        draw.centered(Component.literal(WrightsHud.clock(menu.crystalSeconds())), from + room / 2, y, room, 1F, growing ? HoloStyle.TEXT : HoloStyle.MUTED);
        draw.bar(from, y + 10, room, 6, 10, menu.crystalProgress(), growing ? HoloStyle.CYAN : WARNING);
        draw.graphics.flush();
        draw.text(says(state), panel.x() + 8, y + 18.5F, panel.w() - 16, 0.8F, growing ? HoloStyle.LIGHT_CYAN : WARNING);
    }

    private Component says(CrystalGrowth.State state) {
        return switch (state) {
            case GROWING -> text("growing");
            case FULL -> text("full");
            case NO_POWER -> text("no_power");
            case LOCKED -> text("locked", Research.name(ResearchCrafting.materialNodes(ModItems.RESONANCE_CRYSTAL.get()).getFirst()));
            case MISSING -> {
                MutableComponent list = Component.empty();
                for (int i = 0; i < CrystalGrowth.INGREDIENTS.size(); i++) {
                    int missing = CrystalGrowth.INGREDIENTS.get(i).count() - menu.crystalSlot(i).getItem().getCount();
                    if (missing > 0) {
                        list.append(list.getSiblings().isEmpty() ? "" : ", ").append(text("part_" + i, missing));
                    }
                }
                yield text("missing", list);
            }
        };
    }

    /** Whether a thing in the player's inventory is of use in the open tab, or null to let the screen decide. */
    @Nullable
    Boolean uses(ItemStack stack) {
        return shown() ? CrystalGrowth.slotFor(stack) >= 0 : null;
    }

    /** What to say about an empty slot of the crystal's under the mouse. */
    List<Component> tip(@Nullable Slot slot) {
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
