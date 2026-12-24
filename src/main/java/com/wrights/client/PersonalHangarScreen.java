package com.wrights.client;

import java.util.UUID;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.drone.Loadout;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightTier;
import com.wrights.energy.FusionCore;
import com.wrights.energy.PortEnergy;
import com.wrights.menu.PersonalHangarMenu;
import com.wrights.network.BlueprintPayloads;

/**
 * The Personal Wrightport: a carried steel case with a porthole. The selected wright's parts sit in the
 * porthole, the charge runs round it as a ring of cells; modules, bays and actions are on the right.
 */
public class PersonalHangarScreen extends PixelContainerScreen<PersonalHangarMenu> implements ManageHost, JeiPreview {
    private static final HangarSpec SPEC = HangarSpec.PERSONAL;
    private static final int CX = 86;
    private static final int CY = 136;
    private static final int RING_R0 = 63;
    private static final int RING_R1 = 68;
    private static final int LCD_X = CX - 16;
    private static final int LCD_Y = CY + 58;
    private static final int LCD_W = 32;
    private static final int FUSION_Y = LCD_Y + 12;
    private static final int FUSION_W = 110;
    private static final int AREA_X = 266;
    private static final int AREA_Y = 168;

    private final WrightManagePanel manage = new WrightManagePanel();

    public PersonalHangarScreen(PersonalHangarMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.imageWidth = SPEC.width;
        this.imageHeight = SPEC.screenHeight();
    }

    @Override
    protected void init() {
        this.imageWidth = SPEC.width;
        this.imageHeight = SPEC.screenHeight();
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
        PacketDistributor.sendToServer(new BlueprintPayloads.PortHold(menu.kind(), menu.index(), true));
    }

    @Override
    public void onClose() {
        PacketDistributor.sendToServer(new BlueprintPayloads.PortHold(menu.kind(), menu.index(), false));
        super.onClose();
    }

    private ItemStack port() {
        return menu.getSlot(0).getItem();
    }

    // ------------------------------------------------------------------ drawing

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        HangarScreenEvents.postRender(this, graphics, mouseX, mouseY);
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        SPEC.blit(graphics, leftPos, topPos);
        ItemStack port = port();
        double t = EnergyCell.seconds();
        float level = EnergyCell.level(PortEnergy.itemStored(port), PortEnergy.itemCapacity(port));
        drawSweep(graphics, t);
        FusionCore.State fusion = FusionCore.state(port);
        if (fusion == FusionCore.State.RUNNING) {
            EnergyCell.fusionRing(graphics, leftPos + CX, topPos + CY, RING_R0, RING_R1, t);
            EnergyCell.fusionReadout(graphics, font, leftPos + LCD_X, topPos + LCD_Y, LCD_W);
        } else {
            EnergyCell.ring(graphics, leftPos + CX, topPos + CY, RING_R0, RING_R1, level, t);
            EnergyCell.readout(graphics, font, leftPos + LCD_X, topPos + LCD_Y, LCD_W, level);
        }
        drawFusion(graphics, fusion);
        drawStatus(graphics);
        boolean live = !manage.dialogOpen();
        PortItemsPanel.draw(graphics, font, leftPos, topPos, port, mouseX, mouseY, live);
        HangarSpec.tool(graphics, leftPos + AREA_X, topPos + AREA_Y, 0, true, WrightportBounds.personalShowing(),
                live && overArea(mouseX, mouseY));
        manage.render(this, graphics, mouseX, mouseY);
    }

    /** What the Fusion Core is doing, under the charge ring. */
    private void drawFusion(GuiGraphics graphics, FusionCore.State state) {
        if (state == FusionCore.State.NONE) {
            return;
        }
        Component line = FusionCore.line(state);
        if (state == FusionCore.State.RUNNING) {
            graphics.drawString(font, line, leftPos + CX - font.width(line) / 2, topPos + FUSION_Y + 2, PixelUi.WHITE, false);
            return;
        }
        // The small letters, in two lines: there is no more room above the help line.
        int y = topPos + FUSION_Y;
        for (String part : PixelUi.wrap(line.getString(), FUSION_W, 2)) {
            PixelUi.centered(graphics, leftPos + CX, y, part, state == FusionCore.State.OFF ? PixelUi.RED : PixelUi.AMBER, PixelUi.SHADOW);
            y += 6;
        }
    }

    /** The porthole's radar sweep, a faint line turning once every four seconds. */
    private void drawSweep(GuiGraphics graphics, double t) {
        double angle = Math.toRadians((t * 90.0D) % 360.0D);
        double cos = Math.cos(angle);
        double sin = Math.sin(angle);
        for (int k = 4; k < 52; k++) {
            int x = leftPos + CX + (int) Math.round(k * cos);
            int y = topPos + CY + (int) Math.round(k * sin);
            graphics.fill(x, y, x + 1, y + 1, PixelUi.alpha(PixelUi.CYAN, 0x18 + k));
        }
    }

    /** The selected wright's chassis tier above the porthole, with a lamp: green ready, amber missing parts. */
    private void drawStatus(GuiGraphics graphics) {
        Loadout parts = manage.selectedParts(this);
        int x = leftPos + CX + 32;
        int y = topPos + 51;
        if (parts == null) {
            return;
        }
        int tier = parts.chassis();
        graphics.drawString(font, Component.translatable(WrightTier.nameKey(tier)), x, y, WrightTier.textColor(tier), false);
        int lamp = manage.selectedAway(this) ? PixelUi.RED : parts.complete() ? PixelUi.GREEN : PixelUi.AMBER;
        int lx = leftPos + CX + 27;
        int ly = topPos + 54;
        graphics.fill(lx - 2, ly - 2, lx + 3, ly + 3, PixelUi.STEEL_0);
        graphics.fill(lx - 1, ly - 1, lx + 2, ly + 2, lamp);
    }

    private boolean overArea(double mouseX, double mouseY) {
        return PixelUi.in(mouseX, mouseY, leftPos + AREA_X, topPos + AREA_Y, 22, 22);
    }

    private boolean overEnergy(double mouseX, double mouseY) {
        double dx = mouseX - (leftPos + CX);
        double dy = mouseY - (topPos + CY);
        double r = Math.sqrt(dx * dx + dy * dy);
        return (r >= RING_R0 - 2 && r <= RING_R1 + 2) || PixelUi.in(mouseX, mouseY, leftPos + LCD_X, topPos + LCD_Y, LCD_W, 11);
    }

    @Override
    protected void renderOver(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        manage.renderOverlay(this, graphics, mouseX, mouseY);
    }

    @Override
    protected void renderTips(GuiGraphics graphics, int mouseX, int mouseY) {
        if (manage.dialogOpen() || !menu.getCarried().isEmpty()) {
            return;
        }
        ItemStack port = port();
        ItemStack hovered = PortItemsPanel.hoverStack(leftPos, topPos, port, mouseX, mouseY);
        if (!hovered.isEmpty()) {
            graphics.renderTooltip(font, hovered, mouseX, mouseY);
            return;
        }
        java.util.List<Component> lines = PortItemsPanel.hoverLines(leftPos, topPos, port, mouseX, mouseY);
        if (lines.isEmpty() && overEnergy(mouseX, mouseY)) {
            lines = EnergyCell.tooltip(PortEnergy.itemStored(port), PortEnergy.itemCapacity(port));
            FusionCore.State fusion = FusionCore.state(port);
            if (fusion != FusionCore.State.NONE) {
                lines.add(FusionCore.line(fusion));
            }
        }
        if (!lines.isEmpty()) {
            graphics.renderComponentTooltip(font, lines, mouseX, mouseY);
            return;
        }
        super.renderTips(graphics, mouseX, mouseY);
    }

    @Override
    public Component helpAt(int mouseX, int mouseY) {
        if (overArea(mouseX, mouseY)) {
            return Component.translatable("screen.wrights.boundary_personal");
        }
        int slot = PortItemsPanel.hit(leftPos, topPos, mouseX, mouseY);
        if (slot == com.wrights.item.PortItems.FUEL) {
            return Component.translatable("screen.wrights.help_fuel");
        }
        if (slot >= 0 && com.wrights.item.PortItems.upgradeAt(slot) != null) {
            return Component.translatable("screen.wrights.help_upgrades");
        }
        if (slot >= 0) {
            return Component.translatable("screen.wrights.help_module");
        }
        if (overEnergy(mouseX, mouseY)) {
            return Component.translatable("screen.wrights.help_energy_personal");
        }
        return null;
    }

    // ------------------------------------------------------------------ input

    @Override
    protected boolean clicked(double mouseX, double mouseY, int button) {
        if (manage.dialogOpen()) {
            manage.mouseClicked(this, mouseX, mouseY, button);
            return true;
        }
        if (button == 0 && overArea(mouseX, mouseY)) {
            WrightportBounds.togglePersonal();
            click();
            return true;
        }
        if (clickPortItem(mouseX, mouseY, button)) {
            return true;
        }
        return manage.mouseClicked(this, mouseX, mouseY, button);
    }

    /** Module, fuel and upgrade slots are not menu slots: the click goes to the server, which changes the port itself. */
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

    @Override
    protected void slotClicked(Slot slot, int slotId, int mouseButton, ClickType type) {
        if (manage.dialogOpen()) {
            return;
        }
        if (type == ClickType.QUICK_MOVE && slot != null && manage.tryQuickFitPart(this, slot.getItem())) {
            return;
        }
        super.slotClicked(slot, slotId, mouseButton, type);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == 256 && manage.closeTop()) {
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    // ------------------------------------------------------------------ ManageHost

    @Override
    public HangarSpec spec() {
        return SPEC;
    }

    @Override
    public void edit(int action, int index) {
        PacketDistributor.sendToServer(new BlueprintPayloads.PortEdit(menu.kind(), menu.index(), action, index));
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
        return Swarm.from(port());
    }

    @Override
    public boolean away(UUID id) {
        return WrightsClientState.wrightAway(id);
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
    public boolean toolHeld() {
        return true;
    }

    @Override
    public boolean requireTool() {
        return true;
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
}
