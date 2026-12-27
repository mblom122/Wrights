package com.wrights.client;

import java.util.List;
import java.util.UUID;

import org.lwjgl.glfw.GLFW;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.WrightsClientConfig;
import com.wrights.WrightsConfig;
import com.wrights.blueprint.BlueprintTransforms;
import com.wrights.network.BlueprintPayloads;

public class BlueprintEditScreen extends WrightsScaledScreen implements JeiPreview {
    private final LayerColumn column = new LayerColumn(LayerColumn.EDIT);
    private int panelX;
    private int panelY;
    private int panelW;
    private int panelH;
    private int controlsX;
    private int controlsW;
    private int detailY;
    private int rotateY;
    private int flipY;
    private int pasteY;
    private int footY;
    private int bodyScroll;
    private int bodyTop;
    private int bodyViewH;
    private int contentH;
    private int rowH;
    private int btnH;
    private WrightsButton placeFluidsButton;
    private WrightsButton placeNbtButton;
    private WrightsButton placeSettingsButton;
    private WrightsButton placeAllButton;
    private WrightsButton materialsButton;
    private WrightsButton saveButton;
    private WrightsButton cancelButton;
    private Component helpTip;
    private boolean leaving;
    /** Whether this is the copy in hand, which gets its name here and becomes a blueprint when it is saved. */
    private final boolean copy = WrightsClientState.copyUnsaved() && WrightsClientState.buildId.equals(WrightsClientState.editId);
    /** The choices for placing as they were, for Cancel. */
    private final boolean fluidsBefore = WrightsClientConfig.PLACE_FLUIDS.get();
    private final boolean nbtBefore = WrightsClientConfig.PLACE_NBT_BLOCKS.get();
    private final boolean settingsBefore = WrightsClientConfig.PLACE_NBT_SETTINGS.get();
    private final boolean allBefore = WrightsClientConfig.PLACE_NBT_ALL.get();
    private String name = WrightsClientState.editName;
    private EditBox nameBox;
    /** The layer picture gets the height that is left over, up to the width of the buttons under it. */
    private static final int MODEL_LEAST = 88;
    private static final int LEFT_W = 128;
    /** What the name of a copy takes over the other settings. */
    private static final int NAME_H = 32;

    public BlueprintEditScreen() {
        super(Component.translatable("screen.wrights.adjust_edit"));
    }

    @Override
    protected void init() {
        boolean map = !WrightsClientState.previewConcealed && (StructureGrid.oversized(WrightsClientState.editX, WrightsClientState.editZ)
                || StructureGrid.oversized(WrightsClientState.editX, WrightsClientState.editY)
                || StructureGrid.oversized(WrightsClientState.editZ, WrightsClientState.editY));
        rowH = 16;
        btnH = 16;
        int section = 12;
        controlsW = 240;
        int gap = 14;
        int pad = 12;
        int side = 12;
        int extraRows = (WrightsClientState.showStoredSettings() ? 1 : 0) + (WrightsClientState.showStoredAll() ? 1 : 0);
        // Down to the line that asks for a layer number.
        int leftNeed = MODEL_LEAST + 230 + (map ? 18 : 0);
        int rightNeed = 252 + extraRows * rowH + (copy ? NAME_H : 0);
        fit(pad + LEFT_W + gap + controlsW + pad, Math.max(leftNeed, rightNeed), 0.6F);
        int modelSize = Mth.clamp(this.height - 16 - leftNeed + MODEL_LEAST, MODEL_LEAST, LEFT_W);
        int leftW = LEFT_W;
        panelW = pad + leftW + gap + controlsW + pad;
        panelH = WrightsUi.fitH(Math.max(leftNeed + modelSize - MODEL_LEAST, rightNeed), this.height);
        panelX = besideJei(panelW);
        panelY = WrightsUi.centerY(panelH, this.height);
        bodyTop = panelY + 30;
        bodyViewH = Math.max(40, panelH - 36);
        bodyScroll = Mth.clamp(bodyScroll, 0, Math.max(0, contentH - bodyViewH));
        int origin = bodyTop - bodyScroll;
        int modelX = panelX + pad;
        int modelY = origin;
        controlsX = modelX + leftW + gap;
        column.place(this, this.font, modelX, modelY, modelSize, leftW, widget -> addRenderableWidget(widget), this::setFocused);

        detailY = origin + (copy ? NAME_H : 0);
        rotateY = detailY + 28 + section;
        flipY = rotateY + rowH + section + 8;
        pasteY = flipY + rowH * 2 + section + 8;
        int inner = controlsW - side;
        int row = (inner - 4) / 2;
        if (copy) {
            boolean first = nameBox == null;
            boolean typing = first || nameBox.isFocused();
            nameBox = new HoloBox(this.font, controlsX + side, origin + 11, inner, 16, Component.translatable("screen.wrights.copy_save_name"));
            nameBox.setMaxLength(48);
            nameBox.setValue(name);
            nameBox.setResponder(value -> name = value);
            addRenderableWidget(nameBox);
            if (typing) {
                setInitialFocus(nameBox);
            }
            if (first) {
                // Marked, so that it can be written over.
                nameBox.moveCursorToEnd(false);
                nameBox.setHighlightPos(0);
            }
        }
        addRenderableWidget(new WrightsButton(controlsX + side, rotateY, row, btnH, Component.translatable("screen.wrights.rotate_left"), button -> transform(BlueprintTransforms.Op.ROTATE_CCW)));
        addRenderableWidget(new WrightsButton(controlsX + side + row + 4, rotateY, row, btnH, Component.translatable("screen.wrights.rotate_right"), button -> transform(BlueprintTransforms.Op.ROTATE)));
        addRenderableWidget(new WrightsButton(controlsX + side, flipY, row, btnH, Component.translatable("screen.wrights.flip_horizontal"), button -> transform(BlueprintTransforms.Op.FLIP_X)));
        addRenderableWidget(new WrightsButton(controlsX + side + row + 4, flipY, row, btnH, Component.translatable("screen.wrights.flip_vertical"), button -> transform(BlueprintTransforms.Op.FLIP_Y)));
        addRenderableWidget(new WrightsButton(controlsX + side, flipY + rowH, row, btnH, Component.translatable("screen.wrights.center_short"), button -> transform(BlueprintTransforms.Op.CENTER)));
        addRenderableWidget(new WrightsButton(controlsX + side + row + 4, flipY + rowH, row, btnH, Component.translatable("screen.wrights.ground"), button -> transform(BlueprintTransforms.Op.GROUND)));
        placeFluidsButton = new WrightsButton(controlsX + side, pasteY, inner, btnH, Component.translatable("screen.wrights.place_fluids"), button -> togglePlaceFluids());
        placeFluidsButton.setTooltip(Tooltip.create(Component.translatable("screen.wrights.place_fluids_hint")));
        placeNbtButton = new WrightsButton(controlsX + side, pasteY + rowH, inner, btnH, Component.translatable("screen.wrights.place_nbt_blocks"), button -> togglePlaceNbt());
        placeNbtButton.setTooltip(Tooltip.create(Component.translatable("screen.wrights.place_nbt_blocks_hint")));
        placeSettingsButton = new WrightsButton(controlsX + side, pasteY + rowH * 2, inner, btnH, Component.translatable("screen.wrights.place_nbt_settings"), button -> togglePlaceSettings());
        placeSettingsButton.setTooltip(Tooltip.create(Component.translatable("screen.wrights.place_nbt_settings_hint")));
        placeAllButton = new WrightsButton(controlsX + side, pasteY + rowH * 3, inner, btnH, Component.translatable("screen.wrights.place_nbt_all"), button -> togglePlaceAll());
        placeAllButton.setTooltip(Tooltip.create(Component.translatable("screen.wrights.place_nbt_all_hint")));
        addRenderableWidget(placeFluidsButton);
        addRenderableWidget(placeNbtButton);
        addRenderableWidget(placeSettingsButton);
        addRenderableWidget(placeAllButton);

        footY = pasteY + rowH * 2 + extraRows * rowH + 12;
        materialsButton = new WrightsButton(controlsX + side, footY, inner, btnH, Component.translatable("menu.wrights.materials"), button -> MaterialsScreen.request(
                WrightsClientState.editId,
                0,
                0,
                0,
                WrightsClientConfig.PLACE_FLUIDS.get(),
                WrightsClientConfig.PLACE_NBT_BLOCKS.get(),
                WrightsClientState.placeSettingsChosen(),
                WrightsClientState.placeAllChosen(),
                this));
        int backW = 68;
        int backX = controlsW - backW;
        int footBtn = Math.max(16, btnH + 2);
        saveButton = new WrightsButton(controlsX + side, footY + rowH + 2, backX - side - 4, footBtn, Component.translatable("screen.wrights.save_changes"), button -> finish(true)).setPrimary(true);
        cancelButton = new WrightsButton(controlsX + backX, footY + rowH + 2, backW, footBtn, Component.translatable("screen.wrights.cancel"), button -> onClose());
        addRenderableWidget(materialsButton);
        addRenderableWidget(saveButton);
        addRenderableWidget(cancelButton);

        int contentBottom = Math.max(column.belowSelection() + 34, footY + rowH + 2 + footBtn + 8);
        contentH = contentBottom - (bodyTop - bodyScroll);
        bodyScroll = Mth.clamp(bodyScroll, 0, Math.max(0, contentH - bodyViewH));
        column.refresh();
        refreshOptions();
    }

    @Override
    public void onClose() {
        finish(false);
    }

    private void finish(boolean keep) {
        if (leaving || this.minecraft == null) {
            return;
        }
        if (keep && !copy && !WrightsClientState.hasUnsavedBlueprintChanges(true)) {
            keep = false;
        }
        leaving = true;
        if (copy) {
            finishCopy(keep);
            return;
        }
        if (WrightsClientState.editId != null) {
            PacketDistributor.sendToServer(new BlueprintPayloads.FinishEdit(
                    keep,
                    WrightsClientConfig.PLACE_FLUIDS.get(),
                    WrightsClientConfig.PLACE_NBT_BLOCKS.get(),
                    WrightsClientState.keepStoredSettings(),
                    WrightsClientState.keepStoredAll()));
        }
        this.minecraft.setScreen(MainMenu.at("blueprints"));
    }

    boolean forCopy() {
        return copy;
    }

    /** Back to placing the copy: as a blueprint, or as it was before this page. */
    private void finishCopy(boolean keep) {
        if (keep) {
            PacketDistributor.sendToServer(new BlueprintPayloads.SaveSession(
                    name,
                    WrightsClientConfig.PLACE_FLUIDS.get(),
                    WrightsClientConfig.VOID_BLOCKS.get(),
                    WrightsClientConfig.VOID_FLUIDS.get(),
                    WrightsClientConfig.VOID_NBT.get(),
                    WrightsClientConfig.PLACE_NBT_BLOCKS.get(),
                    WrightsClientState.keepStoredSettings(),
                    WrightsClientState.keepStoredAll()));
            WrightsClientState.markBlueprintClean(false);
        } else {
            WrightsClientConfig.setPlaceFluids(fluidsBefore);
            WrightsClientConfig.setPlaceNbtBlocks(nbtBefore);
            WrightsClientConfig.setPlaceNbtSettings(settingsBefore);
            WrightsClientConfig.setPlaceNbtAll(allBefore);
            PacketDistributor.sendToServer(new BlueprintPayloads.FinishEdit(false, false, false, false, false));
        }
        this.minecraft.setScreen(null);
    }

    public void refresh() {
        column.refresh();
        refreshOptions();
    }

    private void refreshOptions() {
        if (placeFluidsButton == null) {
            return;
        }
        placeFluidsButton.setShown(WrightsConfig.allowPlaceFluids());
        placeFluidsButton.setPicked(WrightsClientConfig.PLACE_FLUIDS.get());
        placeNbtButton.setPicked(WrightsClientConfig.PLACE_NBT_BLOCKS.get());
        boolean showSettings = WrightsClientState.showStoredSettings();
        boolean showAll = WrightsClientState.showStoredAll();
        placeSettingsButton.setShown(showSettings);
        placeSettingsButton.setPicked(showSettings && WrightsClientState.placeSettingsChosen());
        placeAllButton.setShown(showAll);
        placeAllButton.setPicked(showAll && WrightsClientState.placeAllChosen());
        int pitch = Math.max(14, rowH);
        int y = pasteY + pitch * 2;
        if (showSettings) {
            placeSettingsButton.setY(y);
            y += pitch;
        }
        if (showAll) {
            placeAllButton.setY(y);
            y += pitch;
        }
        footY = y + 12;
        int footBtn = Math.max(16, btnH + 2);
        if (materialsButton != null) {
            materialsButton.setY(footY);
            saveButton.setY(footY + pitch + 2);
            cancelButton.setY(footY + pitch + 2);
        }
        if (saveButton != null) {
            saveButton.active = copy || WrightsClientState.hasUnsavedBlueprintChanges(true);
            saveButton.setMessage(Component.translatable(copy ? "screen.wrights.save_copy" : "screen.wrights.save_changes"));
        }
        int contentBottom = Math.max(column.belowSelection() + 34, footY + pitch + 2 + footBtn + 8);
        contentH = contentBottom - (bodyTop - bodyScroll);
        bodyScroll = Mth.clamp(bodyScroll, 0, Math.max(0, contentH - bodyViewH));
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        WrightsUi.scrim(graphics, this.width, this.height);
        WrightsUi.panel(graphics, panelX, panelY, panelW, panelH);
    }

    @Override
    protected void renderScaled(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics, mouseX, mouseY, partialTick);
        WrightsUi.clip(graphics, panelX + 1, bodyTop, panelX + panelW - 1, bodyTop + bodyViewH);
        for (Renderable renderable : this.renderables) {
            renderable.render(graphics, mouseX, mouseY, partialTick);
        }
        column.render(graphics);
        int side = 12;
        int half = (controlsW - side) / 2;
        int sizeX = controlsX + side;
        int anchorX = controlsX + side + half;
        if (copy) {
            graphics.drawString(this.font, Component.translatable("screen.wrights.copy_save_name"), sizeX, detailY - NAME_H, WrightsUi.BLUE, false);
        }
        graphics.drawString(this.font, Component.translatable("screen.wrights.size_label"), sizeX, detailY, WrightsUi.BLUE, false);
        graphics.drawString(this.font, Component.literal(WrightsClientState.editX + " × " + WrightsClientState.editY + " × " + WrightsClientState.editZ), sizeX, detailY + 12, WrightsUi.SIZE, false);
        graphics.drawString(this.font, Component.translatable("screen.wrights.anchor_section"), anchorX, detailY, WrightsUi.BLUE, false);
        String pivot = WrightsClientState.editPivotX + ", " + WrightsClientState.editPivotY + ", " + WrightsClientState.editPivotZ;
        WrightsUi.text(graphics, Component.literal(pivot), anchorX, detailY + 12, controlsW - side - half, HoloStyle.TEXT);
        helpTip = null;
        int labelX = controlsX + 12;
        drawHeaderHelp(graphics, mouseX, mouseY, labelX, rotateY - 12, "screen.wrights.rotate", "screen.wrights.rotate_hint");
        drawHeaderHelp(graphics, mouseX, mouseY, labelX, flipY - 12, "screen.wrights.flip", "screen.wrights.flip_hint");
        drawHeaderHelp(graphics, mouseX, mouseY, labelX, pasteY - 12, "screen.wrights.paste_options", "screen.wrights.paste_options_hint");
        graphics.disableScissor();
        Component title = copy ? Component.translatable("screen.wrights.copy_save") : WrightsClientState.editName == null || WrightsClientState.editName.isEmpty()
                ? Component.translatable("screen.wrights.adjust_edit")
                : Component.literal(WrightsClientState.editName);
        WrightsUi.titlePlate(graphics, panelX, panelY, panelW, title);
        WrightsUi.scrollBar(graphics, panelX + panelW - 5, bodyTop, bodyViewH, bodyScroll, contentH);
        if (helpTip != null) {
            tip(helpTip);
        }
    }

    private void drawHeaderHelp(GuiGraphics graphics, int mouseX, int mouseY, int x, int y, String titleKey, String hintKey) {
        Component title = Component.translatable(titleKey);
        if (WrightsUi.tipLabel(graphics, this.font, x, y, title.getString(), HoloStyle.TEXT, mouseX, mouseY, true)) {
            helpTip = Component.translatable(hintKey);
        }
    }

    private boolean insideBody(double mouseX, double mouseY) {
        return mouseX >= panelX && mouseX < panelX + panelW && mouseY >= bodyTop && mouseY < bodyTop + bodyViewH;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (column.keyPressed(keyCode)) {
            return true;
        }
        if (nameBox != null && getFocused() == nameBox && (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER)) {
            finish(true);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    protected boolean mouseClickedScaled(double mouseX, double mouseY, int button) {
        if (!insideBody(mouseX, mouseY) && mouseY >= bodyTop) {
            return false;
        }
        if (insideBody(mouseX, mouseY) && column.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (!insideBody(mouseX, mouseY)) {
            return false;
        }
        return super.mouseClickedScaled(mouseX, mouseY, button);
    }

    @Override
    protected boolean mouseScrolledScaled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (insideBody(mouseX, mouseY) && column.mouseScrolled(mouseX, mouseY, scrollY)) {
            return true;
        }
        if (insideBody(mouseX, mouseY)) {
            int max = Math.max(0, contentH - bodyViewH);
            int next = Mth.clamp(bodyScroll - (int) Math.signum(scrollY) * 18, 0, max);
            if (next != bodyScroll) {
                bodyScroll = next;
                this.rebuildWidgets();
                return true;
            }
        }
        return super.mouseScrolledScaled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public int jeiLeft() {
        return panelX;
    }

    @Override
    public int jeiTop() {
        return panelY;
    }

    @Override
    public int jeiWidth() {
        return panelW;
    }

    @Override
    public int jeiHeight() {
        return panelH;
    }

    @Override
    public int jeiScreenWidth() {
        return windowWidth();
    }

    @Override
    public int jeiScreenHeight() {
        return windowHeight();
    }

    @Override
    public List<StructureGrid.Spot> dropSpots() {
        return column.dropSpots();
    }

    @Override
    public UUID blueprintId() {
        return WrightsClientState.editId;
    }

    @Override
    public void acceptDrop(int x, int y, int z, BlockState state) {
        column.selectCell(x, y, z);
        CellEdits.apply(WrightsClientState.editId, x, y, z, state);
    }

    private void transform(BlueprintTransforms.Op operation) {
        if (WrightsClientState.editId == null) {
            return;
        }
        column.clearSelection();
        PacketDistributor.sendToServer(new BlueprintPayloads.TransformBlueprint(WrightsClientState.editId, operation.ordinal()));
    }

    private void togglePlaceFluids() {
        WrightsClientConfig.setPlaceFluids(!WrightsClientConfig.PLACE_FLUIDS.get());
        refreshOptions();
    }

    private void togglePlaceNbt() {
        WrightsClientConfig.setPlaceNbtBlocks(!WrightsClientConfig.PLACE_NBT_BLOCKS.get());
        refreshOptions();
    }

    private void togglePlaceSettings() {
        if (!WrightsClientState.showStoredSettings()) {
            return;
        }
        WrightsClientConfig.setPlaceNbtSettings(!WrightsClientConfig.PLACE_NBT_SETTINGS.get());
        refreshOptions();
    }

    private void togglePlaceAll() {
        if (!WrightsClientState.showStoredAll()) {
            return;
        }
        WrightsClientConfig.setPlaceNbtAll(!WrightsClientConfig.PLACE_NBT_ALL.get());
        refreshOptions();
    }
}
