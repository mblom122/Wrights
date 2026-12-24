package com.wrights.client;

import com.wrights.logistics.ChestSpace;
import com.wrights.menu.RoleChestMenu;
import com.wrights.research.Research;
import com.wrights.research.ResearchNode;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

/**
 * The screen of a Dump, Storage, Supply or Request Chest: six rows of slots, drawn with vanilla's picture of a large
 * chest. The rows research has not opened are dark and show a lock, and say which project opens them.
 */
public class RoleChestScreen extends AbstractContainerScreen<RoleChestMenu> {
    private static final ResourceLocation BACKGROUND = ResourceLocation.withDefaultNamespace("textures/gui/container/generic_54.png");
    private static final int DARK = 0xFF2A2C33;
    private static final int LOCK = 0xFF7C828E;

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
        for (int index = menu.open(); index < ChestSpace.SLOTS; index++) {
            Slot slot = menu.slots.get(index);
            int x = leftPos + slot.x;
            int y = topPos + slot.y;
            graphics.fill(x, y, x + 16, y + 16, DARK);
            if (!slot.hasItem()) {
                lock(graphics, x, y);
            }
        }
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
        graphics.drawString(font, title, titleLabelX, titleLabelY, 0x404040, false);
    }

    @Override
    protected void renderTooltip(GuiGraphics graphics, int x, int y) {
        ResearchNode needs = needed();
        if (needs != null) {
            graphics.renderTooltip(font, Component.translatable("menu.wrights.chest_row_locked", Research.name(needs)), x, y);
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
