package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import com.wrights.network.BlueprintPayloads;
import com.wrights.platform.client.Draw;
import com.wrights.platform.client.ToServer;

public class FolderSaveScreen extends WrightsScaledScreen {
    private static final int ROW = 22;

    private final int slot;
    private final Screen parent;
    private int scroll;
    private int panelX;
    private int panelY;
    private int panelW;
    private int panelH;
    private int listX;
    private int listY;
    private int listW;
    private int listH;

    public FolderSaveScreen(int slot, Screen parent) {
        super(Component.translatable("screen.wrights.folder_save_title"));
        this.slot = slot;
        this.parent = parent;
    }

    @Override
    protected void init() {
        fit(360, 280, 0F);
        panelW = 360;
        panelH = 280;
        panelX = WrightsUi.centerX(panelW, this.width);
        panelY = WrightsUi.centerY(panelH, this.height);
        listX = panelX + 12;
        listY = panelY + 54;
        listW = panelW - 24;
        listH = panelH - 86;
        addRenderableWidget(new WrightsButton(panelX + panelW - 78, panelY + panelH - 24, 66, 16, Component.translatable("menu.wrights.close"), button -> onClose()));
    }

    private List<BlueprintPayloads.FolderLine> folders() {
        List<BlueprintPayloads.FolderLine> found = new ArrayList<>(WrightsClientState.folders);
        found.sort((left, right) -> String.CASE_INSENSITIVE_ORDER.compare(left.name(), right.name()));
        return found;
    }

    private int blueprints(UUID folder) {
        int count = 0;
        for (BlueprintPayloads.Summary summary : WrightsClientState.library) {
            if (folder.equals(summary.folder())) {
                count++;
            }
        }
        for (BlueprintPayloads.FolderLine child : WrightsClientState.folders) {
            if (folder.equals(child.parent())) {
                count += blueprints(child.id());
            }
        }
        return count;
    }

    private int nested(UUID folder) {
        int count = 1;
        for (BlueprintPayloads.FolderLine child : WrightsClientState.folders) {
            if (folder.equals(child.parent())) {
                count += nested(child.id());
            }
        }
        return count;
    }

    @Override
    protected boolean mouseClickedScaled(double mouseX, double mouseY, int button) {
        if (button == 0 && mouseX >= listX && mouseX < listX + listW && mouseY >= listY && mouseY < listY + listH) {
            List<BlueprintPayloads.FolderLine> found = folders();
            int index = ((int) mouseY - listY + scroll) / ROW;
            if (index >= 0 && index < found.size()) {
                ToServer.send(new BlueprintPayloads.WriteFolderItem(slot, found.get(index).id()));
                onClose();
                return true;
            }
        }
        return super.mouseClickedScaled(mouseX, mouseY, button);
    }

    @Override
    protected boolean mouseScrolledScaled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (mouseX >= listX && mouseX < listX + listW && mouseY >= listY && mouseY < listY + listH) {
            scroll = Mth.clamp(scroll - (int) Math.signum(scrollY) * ROW, 0, Math.max(0, folders().size() * ROW - listH));
            return true;
        }
        return super.mouseScrolledScaled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public void onClose() {
        this.minecraft.setScreen(parent);
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        WrightsUi.scrim(graphics, this.width, this.height);
        WrightsUi.panel(graphics, panelX, panelY, panelW, panelH);
        WrightsUi.inset(graphics, listX - 2, listY - 2, listW + 4, listH + 4);
    }

    @Override
    protected void renderScaled(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderScaled(graphics, mouseX, mouseY, partialTick);
        WrightsUi.titlePlate(graphics, panelX, panelY, panelW, this.title);
        int hintY = panelY + 30;
        for (var line : this.font.split(Component.translatable("screen.wrights.folder_save_hint"), panelW - 28)) {
            Draw.text(graphics, this.font, line, panelX + 14, hintY, HoloStyle.MUTED, false);
            hintY += 10;
        }
        List<BlueprintPayloads.FolderLine> found = folders();
        if (found.isEmpty()) {
            Draw.text(graphics, this.font, Component.translatable("screen.wrights.folder_save_empty"), listX + 6, listY + 8, HoloStyle.MUTED, false);
            return;
        }
        WrightsUi.clip(graphics, listX, listY, listX + listW, listY + listH);
        int y = listY - scroll;
        for (BlueprintPayloads.FolderLine folder : found) {
            if (y + ROW >= listY && y <= listY + listH) {
                boolean hover = mouseX >= listX && mouseX < listX + listW && mouseY >= y && mouseY < y + ROW && mouseY >= listY && mouseY < listY + listH;
                if (hover) {
                    WrightsUi.row(graphics, listX + 2, y, listW - 4, ROW - 1, false);
                }
                WrightsUi.text(graphics, Component.literal(folder.name()), listX + 7, y + 2, listW - 16, HoloStyle.TEXT);
                Draw.text(graphics, this.font, Component.translatable("screen.wrights.folder_row", nested(folder.id()), blueprints(folder.id())), listX + 7, y + 12, HoloStyle.MUTED, false);
            }
            y += ROW;
        }
        graphics.disableScissor();
        WrightsUi.scrollBar(graphics, listX + listW - 3, listY, listH, scroll, found.size() * ROW);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
