package com.wrights.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

/** Bind-mode menu: teleport (creative), highlight, or clear the bound supply chest. */
public class SupplyBindScreen extends WrightsScaledScreen {
    private static final int PAD = 12;
    private static final int ROW = 18;
    private static final int GAP = 4;
    /** Down to the first button: the title and where the chest is. */
    private static final int TOP = 44;

    private int panelX;
    private int panelY;
    private int panelW;
    private int panelH;

    public SupplyBindScreen() {
        super(Component.translatable("screen.wrights.supply_bind_title"));
    }

    @Override
    protected void init() {
        boolean bound = WrightsClientState.supplyBound && WrightsClientState.supplyPos != null;
        boolean creative = this.minecraft != null && this.minecraft.player != null
                && this.minecraft.player.getAbilities().instabuild && !this.minecraft.player.isSpectator();
        int btnW = Math.max(120, this.font.width(Component.translatable("screen.wrights.supply_teleport")) + 16);
        btnW = Math.max(btnW, this.font.width(Component.translatable("screen.wrights.supply_highlight")) + 16);
        btnW = Math.max(btnW, this.font.width(Component.translatable("screen.wrights.supply_clear")) + 16);
        btnW = Math.max(btnW, this.font.width(Component.translatable("screen.wrights.done")) + 16);
        panelW = PAD * 2 + btnW;
        int actionRows = 1 + (bound ? (creative ? 3 : 2) : 0);
        panelH = TOP + actionRows * (ROW + GAP) + PAD - GAP;
        fit(panelW, panelH, 0F);
        panelX = WrightsUi.centerX(panelW, this.width);
        panelY = WrightsUi.centerY(panelH, this.height);
        int x = panelX + PAD;
        int y = panelY + TOP;
        int w = panelW - PAD * 2;
        if (bound) {
            if (creative) {
                addRenderableWidget(new WrightsButton(x, y, w, ROW, Component.translatable("screen.wrights.supply_teleport"), button -> {
                    WrightsClientState.visitSupply();
                    this.minecraft.setScreen(null);
                }));
                y += ROW + GAP;
            }
            addRenderableWidget(new WrightsButton(x, y, w, ROW, Component.translatable("screen.wrights.supply_highlight"), button -> {
                WrightsClientState.highlightSupply();
                this.minecraft.setScreen(null);
            }));
            y += ROW + GAP;
            addRenderableWidget(new WrightsButton(x, y, w, ROW, Component.translatable("screen.wrights.supply_clear"), button -> {
                WrightsClientState.clearSupplyBind();
                this.minecraft.setScreen(null);
            }, true));
            y += ROW + GAP;
        }
        addRenderableWidget(new WrightsButton(x, y, w, ROW, Component.translatable("screen.wrights.done"), button -> onClose()));
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        WrightsUi.scrim(graphics, this.width, this.height);
        WrightsUi.panel(graphics, panelX, panelY, panelW, panelH);
    }

    @Override
    protected void renderScaled(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderScaled(graphics, mouseX, mouseY, partialTick);
        WrightsUi.titlePlate(graphics, panelX, panelY, panelW, this.title);
        boolean bound = WrightsClientState.supplyBound && WrightsClientState.supplyPos != null;
        Component status;
        if (bound) {
            BlockPos pos = WrightsClientState.supplyPos;
            status = Component.translatable("screen.wrights.supply_at", pos.getX(), pos.getY(), pos.getZ());
        } else {
            status = Component.translatable("screen.wrights.supply_none");
        }
        WrightsUi.text(graphics, status, panelX + PAD, panelY + 30, panelW - PAD * 2, HoloStyle.LIGHT_CYAN);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
