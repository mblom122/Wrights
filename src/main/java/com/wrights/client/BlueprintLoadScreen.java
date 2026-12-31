package com.wrights.client;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

import com.wrights.blueprint.BlueprintActions;
import com.wrights.item.BlueprintItem;
import com.wrights.item.BlueprintSlips;
import com.wrights.network.BlueprintPayloads;
import com.wrights.platform.client.Draw;
import com.wrights.platform.client.ToServer;

public class BlueprintLoadScreen extends WrightsScaledScreen {
    private static final int ROW = 24;
    private static final int HEADER = 16;

    private final Screen parent;
    private final List<BlueprintPayloads.BlueprintItemLine> lines = new ArrayList<>();
    private final List<View> views = new ArrayList<>();
    private boolean received;
    private int selectedSlot = -1;
    private int scroll;
    private int panelX;
    private int panelY;
    private int panelW;
    private int panelH;
    private int listX;
    private int listY;
    private int listW;
    private int listH;
    private int detailX;
    private int detailW;
    private EditBox nameBox;
    private WrightsButton loadButton;
    private WrightsButton replaceButton;
    private WrightsButton nextButton;
    private WrightsButton useNameButton;

    public BlueprintLoadScreen(Screen parent) {
        super(Component.translatable("screen.wrights.slip_title"));
        this.parent = parent;
    }

    public void apply(List<BlueprintPayloads.BlueprintItemLine> incoming) {
        lines.clear();
        lines.addAll(incoming);
        received = true;
        rebuild();
        if (selected() == null) {
            selectedSlot = -1;
        }
        applySelection();
    }

    @Override
    protected void init() {
        fit(480, 300, 0F);
        panelW = 480;
        panelH = 300;
        panelX = WrightsUi.centerX(panelW, this.width);
        panelY = WrightsUi.centerY(panelH, this.height);
        listX = panelX + 12;
        listY = panelY + 32;
        listW = Math.min(210, panelW / 2);
        listH = panelH - 64;
        detailX = listX + listW + 10;
        detailW = panelX + panelW - 12 - detailX;

        int actionY = panelY + panelH - 108;
        int nextY = actionY + 20;
        int nameY = nextY + 20;
        loadButton = addRenderableWidget(new WrightsButton(detailX, actionY, detailW, 18, Component.translatable("screen.wrights.slip_load"), button -> send(BlueprintSlips.LOAD)).setPrimary(true));
        replaceButton = addRenderableWidget(new WrightsButton(detailX, actionY, detailW, 18, Component.translatable("screen.wrights.slip_replace"), button -> send(BlueprintSlips.REPLACE), true));
        nextButton = addRenderableWidget(new WrightsButton(detailX, nextY, detailW, 18, Component.translatable("screen.wrights.slip_as", ""), button -> send(BlueprintSlips.NEXT_NUMBER)));
        nameBox = new HoloBox(this.font, detailX, nameY, Math.max(40, detailW - 78), 18, Component.translatable("screen.wrights.slip_name_hint"));
        nameBox.setMaxLength(48);
        nameBox.setHint(Component.translatable("screen.wrights.slip_name_hint"));
        nameBox.setResponder(value -> refreshNameButton());
        addRenderableWidget(nameBox);
        useNameButton = addRenderableWidget(new WrightsButton(detailX + detailW - 74, nameY, 74, 18, Component.translatable("screen.wrights.slip_use_name"), button -> send(BlueprintSlips.NAMED)));
        addRenderableWidget(new WrightsButton(panelX + panelW - 78, panelY + panelH - 24, 66, 16, Component.translatable("menu.wrights.close"), button -> onClose()));
        rebuild();
        applySelection();
    }

    private void rebuild() {
        views.clear();
        views.add(new View(Component.translatable("screen.wrights.slip_section_new").getString()));
        boolean anyNew = false;
        for (BlueprintPayloads.BlueprintItemLine line : lines) {
            if (line.kind() != BlueprintSlips.EXACT) {
                views.add(new View(line));
                anyNew = true;
            }
        }
        if (!anyNew) {
            views.add(View.none());
        }
        views.add(new View(Component.translatable("screen.wrights.slip_section_exact").getString()));
        boolean anyExact = false;
        for (BlueprintPayloads.BlueprintItemLine line : lines) {
            if (line.kind() == BlueprintSlips.EXACT) {
                views.add(new View(line));
                anyExact = true;
            }
        }
        if (!anyExact) {
            views.add(View.none());
        }
        int max = Math.max(0, contentHeight() - listH);
        scroll = Mth.clamp(scroll, 0, max);
    }

    private void applySelection() {
        BlueprintPayloads.BlueprintItemLine line = selected();
        if (loadButton == null) {
            return;
        }
        loadButton.visible = line != null && line.kind() == BlueprintSlips.NEW;
        replaceButton.visible = line != null && line.kind() == BlueprintSlips.DIFFERENT;
        boolean conflict = line != null && line.kind() != BlueprintSlips.NEW;
        nextButton.visible = conflict;
        nameBox.visible = conflict;
        useNameButton.visible = conflict;
        if (conflict) {
            nextButton.setMessage(Component.translatable("screen.wrights.slip_as", line.nextName()));
        }
        refreshNameButton();
    }

    private void refreshNameButton() {
        if (useNameButton == null) {
            return;
        }
        String typed = nameBox == null ? "" : nameBox.getValue().trim();
        boolean free = !typed.isEmpty();
        if (free) {
            String clean = BlueprintActions.cleanName(typed);
            List<String> taken = new ArrayList<>();
            for (BlueprintPayloads.Summary summary : WrightsClientState.library) {
                taken.add(summary.name());
            }
            free = BlueprintActions.uniqueName(clean, taken).equals(clean);
        }
        useNameButton.active = free;
    }

    private CompoundTag selectedTag() {
        BlueprintPayloads.BlueprintItemLine line = selected();
        if (line == null || this.minecraft.player == null) {
            return null;
        }
        ItemStack stack = this.minecraft.player.getInventory().getItem(line.slot());
        return BlueprintItem.hasData(stack) ? BlueprintItem.data(stack) : null;
    }

    private BlueprintPayloads.BlueprintItemLine selected() {
        for (BlueprintPayloads.BlueprintItemLine line : lines) {
            if (line.slot() == selectedSlot) {
                return line;
            }
        }
        return null;
    }

    private void send(int mode) {
        BlueprintPayloads.BlueprintItemLine line = selected();
        if (line == null) {
            return;
        }
        String name = mode == BlueprintSlips.NAMED && nameBox != null ? nameBox.getValue() : "";
        ToServer.send(new BlueprintPayloads.LoadBlueprintItem(line.slot(), mode, name));
    }

    @Override
    public void onClose() {
        this.minecraft.setScreen(parent);
    }

    @Override
    protected boolean mouseClickedScaled(double mouseX, double mouseY, int button) {
        if (button == 0 && insideList(mouseX, mouseY)) {
            int y = listY - scroll;
            for (View view : views) {
                int height = view.height();
                if (mouseY >= y && mouseY < y + height && view.line != null) {
                    selectedSlot = view.line.slot();
                    if (nameBox != null) {
                        nameBox.setValue("");
                    }
                    applySelection();
                    return true;
                }
                y += height;
            }
        }
        return super.mouseClickedScaled(mouseX, mouseY, button);
    }

    @Override
    protected boolean mouseScrolledScaled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (insideList(mouseX, mouseY)) {
            scroll = Mth.clamp(scroll - (int) Math.signum(scrollY) * 16, 0, Math.max(0, contentHeight() - listH));
            return true;
        }
        return super.mouseScrolledScaled(mouseX, mouseY, scrollX, scrollY);
    }

    private boolean insideList(double mouseX, double mouseY) {
        return mouseX >= listX && mouseX < listX + listW && mouseY >= listY && mouseY < listY + listH;
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        WrightsUi.scrim(graphics, this.width, this.height);
        WrightsUi.panel(graphics, panelX, panelY, panelW, panelH);
        WrightsUi.inset(graphics, listX - 2, listY - 2, listW + 4, listH + 4);
        WrightsUi.inset(graphics, detailX - 2, listY - 2, detailW + 4, listH + 4);
    }

    @Override
    protected void renderScaled(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderScaled(graphics, mouseX, mouseY, partialTick);
        WrightsUi.titlePlate(graphics, panelX, panelY, panelW, this.title);
        renderList(graphics, mouseX, mouseY);
        renderDetail(graphics);
    }

    private void renderList(GuiGraphics graphics, int mouseX, int mouseY) {
        if (!received) {
            Draw.text(graphics, this.font, Component.translatable("screen.wrights.slip_loading"), listX + 6, listY + 8, HoloStyle.MUTED, false);
            return;
        }
        if (lines.isEmpty()) {
            int emptyY = listY + 8;
            for (var line : this.font.split(Component.translatable("screen.wrights.slip_empty"), listW - 12)) {
                Draw.text(graphics, this.font, line, listX + 6, emptyY, HoloStyle.MUTED, false);
                emptyY += 10;
            }
            return;
        }
        WrightsUi.clip(graphics, listX, listY, listX + listW, listY + listH);
        int y = listY - scroll;
        for (View view : views) {
            int height = view.height();
            if (y + height >= listY && y <= listY + listH) {
                if (view.header != null) {
                    Draw.text(graphics, this.font, view.header, listX + 4, y + 4, HoloStyle.CYAN, false);
                } else if (view.line == null) {
                    Draw.text(graphics, this.font, Component.translatable("screen.wrights.slip_none"), listX + 8, y + 2, HoloStyle.MUTED, false);
                } else {
                    boolean on = view.line.slot() == selectedSlot;
                    boolean hover = mouseX >= listX && mouseX < listX + listW && mouseY >= y && mouseY < y + height;
                    if (on || hover) {
                        WrightsUi.row(graphics, listX + 2, y, listW - 4, height - 1, on);
                    }
                    int color = view.line.kind() == BlueprintSlips.EXACT ? HoloStyle.MUTED : HoloStyle.TEXT;
                    WrightsUi.text(graphics, Component.literal(view.line.name()), listX + 7, y + 3, listW - 14, color);
                    Component tag = Component.translatable(tagKey(view.line.kind()));
                    int tagW = this.font.width(tag);
                    Draw.text(graphics, this.font, tag, listX + listW - 7 - tagW, y + 13, tagColor(view.line.kind()), false);
                    WrightsUi.text(graphics, Component.translatable("screen.wrights.slip_row", view.line.sizeX(), view.line.sizeY(), view.line.sizeZ(), WrightsUi.count(view.line.blocks())), listX + 7, y + 13, listW - 20 - tagW, HoloStyle.MUTED);
                }
            }
            y += height;
        }
        graphics.disableScissor();
        WrightsUi.scrollBar(graphics, listX + listW - 3, listY, listH, scroll, contentHeight());
    }

    private void renderDetail(GuiGraphics graphics) {
        BlueprintPayloads.BlueprintItemLine line = selected();
        int y = listY + 8;
        if (!received || line == null) {
            Component text = Component.translatable(received ? "screen.wrights.slip_pick" : "screen.wrights.slip_loading");
            for (var split : this.font.split(text, detailW - 12)) {
                Draw.text(graphics, this.font, split, detailX + 6, y, HoloStyle.MUTED, false);
                y += 10;
            }
            return;
        }
        Component body = switch (line.kind()) {
            case BlueprintSlips.DIFFERENT -> Component.translatable("screen.wrights.slip_different", line.name(), WrightsUi.count(line.libraryBlocks()), WrightsUi.count(line.blocks()));
            case BlueprintSlips.EXACT -> Component.translatable("screen.wrights.slip_exact", line.name());
            default -> Component.translatable("screen.wrights.slip_new");
        };
        List<net.minecraft.util.FormattedCharSequence> about = this.font.split(body, detailW - 12);
        CompoundTag tag = selectedTag();
        if (tag != null) {
            SchematicViews.Shot shot = SchematicViews.fromTag(tag);
            // The lines under it are never cut.
            int modelH = Math.min(108, panelY + panelH - 108 - y - 24 - about.size() * 10);
            if (shot.visible() && modelH >= 36) {
                SchematicViews.draw(graphics, this.font, detailX + 4, y, detailW - 8, modelH, shot);
                y += modelH + 6;
            }
        }
        WrightsUi.text(graphics, Component.literal(line.name()), detailX + 6, y, detailW - 12, line.kind() == BlueprintSlips.EXACT ? HoloStyle.MUTED : HoloStyle.TEXT);
        y += 14;
        int color = line.kind() == BlueprintSlips.DIFFERENT ? HoloStyle.NOTE : line.kind() == BlueprintSlips.EXACT ? MenuParts.GOOD : HoloStyle.TEXT;
        for (var split : about) {
            Draw.text(graphics, this.font, split, detailX + 6, y, color, false);
            y += 10;
        }
    }

    private int contentHeight() {
        int height = 0;
        for (View view : views) {
            height += view.height();
        }
        return height;
    }

    private static String tagKey(int kind) {
        return switch (kind) {
            case BlueprintSlips.DIFFERENT -> "screen.wrights.slip_tag_different";
            case BlueprintSlips.EXACT -> "screen.wrights.slip_tag_exact";
            default -> "screen.wrights.slip_tag_new";
        };
    }

    private static int tagColor(int kind) {
        return switch (kind) {
            case BlueprintSlips.DIFFERENT -> HoloStyle.NOTE;
            case BlueprintSlips.EXACT -> MenuParts.GOOD;
            default -> WrightsUi.BLUE;
        };
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private static final class View {
        private final String header;
        private final BlueprintPayloads.BlueprintItemLine line;

        private static View none() {
            return new View();
        }

        private View() {
            this.header = null;
            this.line = null;
        }

        private View(String header) {
            this.header = header;
            this.line = null;
        }

        private View(BlueprintPayloads.BlueprintItemLine line) {
            this.header = null;
            this.line = line;
        }

        private int height() {
            if (header != null) {
                return HEADER;
            }
            return line == null ? 14 : ROW;
        }
    }
}
