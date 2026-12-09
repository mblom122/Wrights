package com.wrights.client;

import java.util.UUID;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.drone.Swarm;
import com.wrights.energy.PortEnergy;
import com.wrights.menu.PersonalHangarMenu;
import com.wrights.network.BlueprintPayloads;

/** Hangar UI for a carried personal wrightport (no placed-port tools). */
public class PersonalHangarScreen extends AbstractContainerScreen<PersonalHangarMenu> implements ManageHost, JeiPreview {
    private final WrightManagePanel manage = new WrightManagePanel();

    public PersonalHangarScreen(PersonalHangarMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.imageWidth = HangarGui.WIDTH;
        this.imageHeight = HangarGui.SCREEN_H;
    }

    @Override
    protected void init() {
        this.imageWidth = HangarGui.WIDTH;
        this.imageHeight = HangarGui.SCREEN_H;
        super.init();
        this.leftPos = JeiPreview.left(this.width, this.imageWidth);
        this.topPos = Math.max(4, (this.height - this.imageHeight) / 3);
        if (WrightsClientState.dockWaiting()) {
            if (getMinecraft().player != null) {
                getMinecraft().player.displayClientMessage(Component.translatable("message.wrights.dock_wait_busy"), true);
            }
            onClose();
            return;
        }
        manage.setActive(true);
        clearWidgets();
        manage.addWidgets(this);
        PacketDistributor.sendToServer(new BlueprintPayloads.PortHold(menu.kind(), menu.index(), true));
    }

    @Override
    public void onClose() {
        PacketDistributor.sendToServer(new BlueprintPayloads.PortHold(menu.kind(), menu.index(), false));
        super.onClose();
    }

    @Override
    public void addButton(WrightsButton button) {
        addRenderableWidget(button);
    }

    @Override
    public void addField(EditBox box) {
        addRenderableWidget(box);
    }

    @Override
    public void focus(GuiEventListener listener) {
        setFocused(listener);
    }

    @Override
    public void edit(int action, int index) {
        PacketDistributor.sendToServer(new BlueprintPayloads.PortEdit(menu.kind(), menu.index(), action, index));
    }

    @Override
    public void rename(int unit, String name) {
        PacketDistributor.sendToServer(new BlueprintPayloads.RenameWright(
                1, "", net.minecraft.core.BlockPos.ZERO, menu.kind(), menu.index(), unit, name));
    }

    @Override
    public void batch(int action, int value, int[] units) {
        PacketDistributor.sendToServer(new BlueprintPayloads.PortBatch(menu.kind(), menu.index(), action, value, units));
    }

    @Override
    public Font font() {
        return this.font;
    }

    @Override
    public int screenWidth() {
        return this.width;
    }

    @Override
    public int screenHeight() {
        return this.height;
    }

    @Override
    public Minecraft minecraft() {
        return getMinecraft();
    }

    @Override
    public Swarm swarm() {
        return Swarm.from(menu.getSlot(0).getItem());
    }

    @Override
    public boolean away(UUID id) {
        return WrightsClientState.wrightAway(id);
    }

    @Override
    public void relayout() {
        manage.layoutChrome(this);
    }

    @Override
    public boolean embedded() {
        return true;
    }

    @Override
    public int areaX() {
        return leftPos;
    }

    @Override
    public int areaY() {
        return topPos;
    }

    @Override
    public int areaW() {
        return HangarGui.WIDTH;
    }

    @Override
    public int areaH() {
        return HangarGui.PANEL_H;
    }

    @Override
    public int jeiLeft() {
        return leftPos;
    }

    @Override
    public int jeiTop() {
        return topPos;
    }

    @Override
    public int jeiWidth() {
        return imageWidth;
    }

    @Override
    public int jeiHeight() {
        return imageHeight;
    }

    @Override
    public int jeiScreenWidth() {
        return width;
    }

    @Override
    public int jeiScreenHeight() {
        return height;
    }

    @Override
    public boolean toolHeld() {
        return true;
    }

    @Override
    public boolean requireTool() {
        return true;
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        HangarGui.blitPanel(graphics, leftPos, topPos);
        HangarGui.drawInventoryPanel(graphics, leftPos, topPos);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (WrightsGuiScale.active()) {
            graphics.fill(0, 0, this.width, this.height, 0xC0101010);
        }
        int localX = WrightsGuiScale.localX(mouseX, this.width);
        int localY = WrightsGuiScale.localY(mouseY, this.height);
        WrightsGuiScale.begin(graphics, this.width, this.height);
        try {
            this.renderBackground(graphics, localX, localY, partialTick);
            renderBg(graphics, partialTick, localX, localY);
            manage.render(this, graphics, localX, localY);
            ItemStack port = menu.getSlot(0).getItem();
            HangarGui.drawEnergyGauge(graphics, leftPos, topPos,
                    PortEnergy.itemStored(port), PortEnergy.itemCapacity(port));
            drawBoundaryButton(graphics, localX, localY);
            boolean modal = manage.dialogOpen();
            PortItemsPanel.draw(graphics, this.font, leftPos, topPos, port, localX, localY, !modal);
            this.hoveredSlot = null;
            if (!modal) {
                graphics.pose().pushPose();
                graphics.pose().translate(leftPos, topPos, 0.0F);
                for (var slot : this.menu.slots) {
                    if (!slot.isActive()) {
                        continue;
                    }
                    this.renderSlot(graphics, slot);
                    if (this.isHovering(slot.x, slot.y, 16, 16, localX, localY)) {
                        this.hoveredSlot = slot;
                        AbstractContainerScreen.renderSlotHighlight(graphics, slot.x, slot.y, 0);
                    }
                }
                graphics.pose().popPose();
            }
            for (Renderable widget : this.renderables) {
                widget.render(graphics, localX, localY, partialTick);
            }
            manage.renderOverlay(this, graphics, localX, localY);
            var carried = this.menu.getCarried();
            if (!carried.isEmpty()) {
                graphics.pose().pushPose();
                graphics.pose().translate(0.0F, 0.0F, 500.0F);
                graphics.renderItem(carried, localX - 8, localY - 8);
                graphics.renderItemDecorations(this.font, carried, localX - 8, localY - 8);
                graphics.pose().popPose();
            }
            Component boundaryTip = boundaryTip(localX, localY);
            if (boundaryTip != null) {
                graphics.renderTooltip(this.font, boundaryTip, localX, localY);
            }
            if (!modal && carried.isEmpty()) {
                drawPortItemTip(graphics, port, localX, localY);
            }
            this.renderTooltip(graphics, localX, localY);
        } finally {
            WrightsGuiScale.end(graphics);
        }
        // Screen coords (not localX/Y): JEI lays out beside the hangar in unscaled GUI space.
        HangarScreenEvents.postRender(this, graphics, mouseX, mouseY);
    }

    private void drawBoundaryButton(GuiGraphics graphics, int mouseX, int mouseY) {
        int size = HangarGui.BTN_SLOT;
        int x = HangarGui.buttonX(leftPos);
        int y = HangarGui.buttonY(topPos, HangarGui.BTN_BOUNDARY);
        boolean hover = mouseX >= x && mouseX < x + size && mouseY >= y && mouseY < y + size;
        boolean on = WrightportBounds.personalShowing();
        HangarGui.blitButton(graphics, leftPos, topPos, HangarGui.BTN_BOUNDARY,
                HangarGui.buttonState(true, on, hover));
    }

    /** Tooltip for the module slots, the fuel slot and the burn bar. */
    private void drawPortItemTip(GuiGraphics graphics, ItemStack port, int mouseX, int mouseY) {
        ItemStack hovered = PortItemsPanel.hoverStack(leftPos, topPos, port, mouseX, mouseY);
        if (!hovered.isEmpty()) {
            graphics.renderTooltip(this.font, hovered, mouseX, mouseY);
            return;
        }
        java.util.List<Component> lines = PortItemsPanel.hoverLines(leftPos, topPos, port, mouseX, mouseY);
        if (!lines.isEmpty()) {
            graphics.renderComponentTooltip(this.font, lines, mouseX, mouseY);
        }
    }

    /** Module and fuel slots are not menu slots: the click goes to the server, which changes the port itself. */
    private boolean clickPortItem(double mouseX, double mouseY, int button) {
        if (button != 0 && button != 1) {
            return false;
        }
        int slot = PortItemsPanel.hit(leftPos, topPos, mouseX, mouseY);
        if (slot < 0) {
            return false;
        }
        PacketDistributor.sendToServer(new BlueprintPayloads.PortItemClick(menu.kind(), menu.index(), slot, button, hasShiftDown()));
        return true;
    }

    private boolean clickBoundaryButton(double mouseX, double mouseY) {
        int hit = HangarGui.buttonHit(leftPos, topPos, mouseX, mouseY);
        if (hit != HangarGui.BTN_BOUNDARY) {
            return false;
        }
        WrightportBounds.togglePersonal();
        return true;
    }

    private Component boundaryTip(int mouseX, int mouseY) {
        int hit = HangarGui.buttonHit(leftPos, topPos, mouseX, mouseY);
        if (hit != HangarGui.BTN_BOUNDARY) {
            return null;
        }
        return Component.translatable("screen.wrights.boundary_personal");
    }

    @Override
    protected void slotClicked(Slot slot, int slotId, int mouseButton, ClickType type) {
        if (type == ClickType.QUICK_MOVE && slot != null
                && manage.tryQuickFitPart(this, slot.getItem())) {
            return;
        }
        super.slotClicked(slot, slotId, mouseButton, type);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        double localX = WrightsGuiScale.localX(mouseX, this.width);
        double localY = WrightsGuiScale.localY(mouseY, this.height);
        if (button == 0 && clickBoundaryButton(localX, localY)) {
            return true;
        }
        if (!manage.dialogOpen() && clickPortItem(localX, localY, button)) {
            return true;
        }
        if (manage.mouseClicked(this, localX, localY, button)) {
            return true;
        }
        for (GuiEventListener child : this.children()) {
            if (child.mouseClicked(localX, localY, button)) {
                setFocused(child);
                return true;
            }
        }
        return super.mouseClicked(localX, localY, button);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return super.mouseReleased(
                WrightsGuiScale.localX(mouseX, this.width),
                WrightsGuiScale.localY(mouseY, this.height),
                button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        return super.mouseDragged(
                WrightsGuiScale.localX(mouseX, this.width),
                WrightsGuiScale.localY(mouseY, this.height),
                button,
                WrightsGuiScale.localDelta(dragX),
                WrightsGuiScale.localDelta(dragY));
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        double localX = WrightsGuiScale.localX(mouseX, this.width);
        double localY = WrightsGuiScale.localY(mouseY, this.height);
        if (manage.mouseScrolled(this, localX, localY, scrollY)) {
            return true;
        }
        return super.mouseScrolled(localX, localY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (manage.keyPressed(this, keyCode, scanCode, modifiers)) {
            return true;
        }
        if (getFocused() instanceof EditBox box && box.isFocused()) {
            box.keyPressed(keyCode, scanCode, modifiers);
            return true;
        }
        if (keyCode == 256 && manage.closeTop()) {
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
}
