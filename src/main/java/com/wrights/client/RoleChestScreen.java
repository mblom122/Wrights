package com.wrights.client;

import java.util.List;

import com.wrights.logistics.ChestSpace;
import com.wrights.logistics.StackUpgrades;
import com.wrights.menu.RoleChestMenu;
import com.wrights.platform.client.Draw;
import com.wrights.research.Research;
import com.wrights.research.ResearchNode;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * The screen of a Dump, Storage, Supply or Request Chest: six rows of slots, drawn with vanilla's picture of a large
 * chest. The rows research has not opened are dark and show a lock, and say which project opens them. On a tab to
 * the right is the slot for a Stack Upgrade. A slot that holds more than a stack writes its count short, as 1.0k.
 */
public class RoleChestScreen extends AbstractContainerScreen<RoleChestMenu> {
    private static final ResourceLocation BACKGROUND = ResourceLocation.withDefaultNamespace("textures/gui/container/generic_54.png");
    private static final int DARK = 0xFF2A2C33;
    private static final int LOCK = 0xFF7C828E;
    /** The tab of the upgrade slot, from the screen's own left and top. */
    private static final int TAB_X = RoleChestLayout.WIDTH - 3;
    private static final int TAB_Y = RoleChestMenu.UPGRADE_Y - 7;
    private static final int TAB_W = 31;
    private static final int TAB_H = 30;

    public RoleChestScreen(RoleChestMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = RoleChestLayout.WIDTH;
        imageHeight = RoleChestLayout.HEIGHT;
    }

    @Override
    protected void init() {
        super.init();
        topPos = RoleChestLayout.top(height);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        renderTooltip(graphics, mouseX, mouseY);
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        graphics.blit(BACKGROUND, leftPos, topPos, 0, 0, imageWidth, RoleChestLayout.CUT_FROM);
        graphics.blit(BACKGROUND, leftPos, topPos + RoleChestLayout.CUT_FROM, 0, RoleChestLayout.CUT_FROM + RoleChestLayout.CUT, imageWidth,
                imageHeight - RoleChestLayout.CUT_FROM);
        tab(graphics);
        for (int index = 0; index < ChestSpace.SLOTS; index++) {
            if (menu.blocked(index)) {
                // Something the game cannot read lies here and is kept: a dark slot with a question mark.
                Slot slot = menu.slots.get(index);
                graphics.fill(leftPos + slot.x, topPos + slot.y, leftPos + slot.x + 16, topPos + slot.y + 16, DARK);
                Draw.centered(graphics, font, "?", leftPos + slot.x + 8, topPos + slot.y + 4, 0xFFE0B040);
            }
        }
        for (int index = menu.open(); index < ChestSpace.SLOTS; index++) {
            if (menu.blocked(index)) {
                continue;
            }
            Slot slot = menu.slots.get(index);
            int x = leftPos + slot.x;
            int y = topPos + slot.y;
            graphics.fill(x, y, x + 16, y + 16, DARK);
            if (!slot.hasItem()) {
                lock(graphics, x, y);
            }
        }
    }

    /** The tab of the upgrade slot, as seen on the whole screen. JEI is told to keep clear of it. */
    public net.minecraft.client.renderer.Rect2i upgradeTab() {
        return new net.minecraft.client.renderer.Rect2i(leftPos + TAB_X, topPos + TAB_Y, TAB_W, TAB_H);
    }

    /** A tab in the colours of the chest's own frame, with one slot on it and, while that is empty, a faint mark. */
    private void tab(GuiGraphics graphics) {
        int x = leftPos + TAB_X;
        int y = topPos + TAB_Y;
        graphics.fill(x, y, x + TAB_W, y + TAB_H, 0xFF000000);
        graphics.fill(x, y + 1, x + TAB_W - 1, y + TAB_H - 1, 0xFFC6C6C6);
        graphics.fill(x, y + 1, x + TAB_W - 2, y + 3, 0xFFFFFFFF);
        graphics.fill(x + TAB_W - 3, y + 3, x + TAB_W - 1, y + TAB_H - 1, 0xFF555555);
        graphics.fill(x, y + TAB_H - 3, x + TAB_W - 1, y + TAB_H - 1, 0xFF555555);
        int sx = leftPos + RoleChestMenu.UPGRADE_X;
        int sy = topPos + RoleChestMenu.UPGRADE_Y;
        graphics.fill(sx - 1, sy - 1, sx + 17, sy + 17, 0xFFFFFFFF);
        graphics.fill(sx - 1, sy - 1, sx + 16, sy + 16, 0xFF373737);
        graphics.fill(sx, sy, sx + 16, sy + 16, 0xFF8B8B8B);
        if (!menu.slots.get(RoleChestMenu.UPGRADE).hasItem()) {
            for (int bar = 0; bar < 3; bar++) {
                graphics.fill(sx + 4, sy + 4 + bar * 3, sx + 12, sy + 6 + bar * 3, 0xFF737373);
            }
        }
    }

    @Override
    protected boolean hasClickedOutside(double mouseX, double mouseY, int left, int top, int button) {
        // A click on the tab is not a click beside the screen, which would throw what is in hand on the ground.
        return super.hasClickedOutside(mouseX, mouseY, left, top, button) && !upgradeTab().contains((int) mouseX, (int) mouseY);
    }

    /** A slot of the chest that holds more than a stack: the item as always, and the count written short and small. */
    @Override
    protected void renderSlot(GuiGraphics graphics, Slot slot) {
        ItemStack stack = slot.getItem();
        if (menu.slots.indexOf(slot) >= ChestSpace.SLOTS || stack.getCount() <= stack.getMaxStackSize()) {
            super.renderSlot(graphics, slot);
            return;
        }
        Draw.push(graphics);
        Draw.move(graphics, 0.0F, 0.0F, 100.0F);
        graphics.renderItem(stack, slot.x, slot.y, slot.x + slot.y * imageWidth);
        graphics.renderItemDecorations(font, stack, slot.x, slot.y, "");
        String count = StackUpgrades.text(stack.getCount());
        int width = font.width(count);
        float scale = Math.min(1.0F, 16.0F / width);
        Draw.move(graphics, slot.x + 17 - width * scale, slot.y + 17 - 8 * scale, 200.0F);
        Draw.scale(graphics, scale, scale, 1.0F);
        Draw.text(graphics, font, count, 0, 0, 0xFFFFFF, true);
        Draw.pop(graphics);
    }

    @Override
    protected List<Component> getTooltipFromContainerItem(ItemStack stack) {
        List<Component> lines = new java.util.ArrayList<>(super.getTooltipFromContainerItem(stack));
        int index = hoveredSlot == null ? -1 : menu.slots.indexOf(hoveredSlot);
        if (index >= 0 && index < ChestSpace.SLOTS && stack.getCount() > stack.getMaxStackSize()) {
            lines.add(1, Component.translatable("menu.wrights.chest_slot_count", stack.getCount(), menu.limit(stack)).withStyle(net.minecraft.ChatFormatting.AQUA));
        } else if (index == RoleChestMenu.UPGRADE && !menu.upgradeFree()) {
            lines.add(Component.translatable("menu.wrights.chest_upgrade_held").withStyle(net.minecraft.ChatFormatting.RED));
        }
        return lines;
    }

    /** A small padlock in the middle of a slot. */
    private static void lock(GuiGraphics graphics, int x, int y) {
        graphics.fill(x + 5, y + 3, x + 11, y + 4, LOCK);
        graphics.fill(x + 5, y + 4, x + 6, y + 7, LOCK);
        graphics.fill(x + 10, y + 4, x + 11, y + 7, LOCK);
        graphics.fill(x + 4, y + 7, x + 12, y + 13, LOCK);
        graphics.fill(x + 7, y + 9, x + 9, y + 11, DARK);
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        // The chest's name only: the rows of the player's own things follow closely and need no heading.
        Draw.text(graphics, font, title, titleLabelX, titleLabelY, 0x404040, false);
    }

    @Override
    protected void renderTooltip(GuiGraphics graphics, int x, int y) {
        if (hoveredSlot != null && menu.getCarried().isEmpty() && menu.blocked(menu.slots.indexOf(hoveredSlot))) {
            graphics.renderComponentTooltip(font, List.of(Component.translatable("menu.wrights.chest_slot_unreadable"),
                    Component.translatable("menu.wrights.chest_slot_unreadable.hint").withStyle(net.minecraft.ChatFormatting.GRAY)), x, y);
            return;
        }
        ResearchNode needs = needed();
        if (needs != null) {
            graphics.renderTooltip(font, Component.translatable("menu.wrights.chest_row_locked", Research.name(needs)), x, y);
            return;
        }
        if (hoveredSlot != null && !hoveredSlot.hasItem() && menu.getCarried().isEmpty() && menu.slots.indexOf(hoveredSlot) == RoleChestMenu.UPGRADE) {
            graphics.renderComponentTooltip(font, List.of(Component.translatable("menu.wrights.chest_upgrade_slot"),
                    Component.translatable("menu.wrights.chest_upgrade_slot.hint").withStyle(net.minecraft.ChatFormatting.GRAY)), x, y);
            return;
        }
        super.renderTooltip(graphics, x, y);
    }

    /** The project that opens the empty locked slot the mouse is over, while nothing is held. */
    private ResearchNode needed() {
        if (hoveredSlot == null || hoveredSlot.hasItem() || !menu.getCarried().isEmpty()) {
            return null;
        }
        int index = menu.slots.indexOf(hoveredSlot);
        return index >= 0 && index < ChestSpace.SLOTS && !menu.open(index) ? ChestSpace.needs(index) : null;
    }
}
