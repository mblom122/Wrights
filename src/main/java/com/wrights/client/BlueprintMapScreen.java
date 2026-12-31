package com.wrights.client;

import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.BlockState;

import com.wrights.blueprint.LayerAxis;
import com.wrights.platform.client.Draw;

public class BlueprintMapScreen extends WrightsScaledScreen implements JeiPreview {
    public interface Pick {
        void selectCell(int x, int y, int z);
    }

    private final Screen parent;
    private final Pick pick;
    private final Supplier<List<WrightsClientState.Ghost>> ghosts;
    private final UUID id;
    private final StructureGrid grid = new StructureGrid();
    private final int sizeX;
    private final int sizeY;
    private final int sizeZ;
    private final int layer;
    private final int axis;
    private final int anchorX;
    private final int anchorY;
    private final int anchorZ;
    /** Room round the picture: for the letters, the title, and the sliders and buttons. */
    private static final int SIDE = 18;
    private static final int ABOVE = 42;
    private static final int BELOW = 68;

    private int panelX;
    private int panelY;
    private int panelW;
    private int panelH;
    private int gridX;
    private int gridY;
    private int pixel;
    private int window;
    private int pendingX;
    private int pendingY;
    private int pendingZ;
    private boolean chosen;
    private WrightsButton okButton;

    public BlueprintMapScreen(Screen parent, Pick pick, Supplier<List<WrightsClientState.Ghost>> ghosts, UUID id, int sizeX, int sizeY, int sizeZ, int layer, int axis, int anchorX, int anchorY, int anchorZ, int selectedX, int selectedY, int selectedZ) {
        super(Component.translatable("screen.wrights.map"));
        this.parent = parent;
        this.pick = pick;
        this.ghosts = ghosts == null ? List::of : ghosts;
        this.id = id;
        this.sizeX = Math.max(1, sizeX);
        this.sizeY = Math.max(1, sizeY);
        this.sizeZ = Math.max(1, sizeZ);
        this.layer = layer;
        this.axis = LayerAxis.clamp(axis);
        this.anchorX = anchorX;
        this.anchorY = anchorY;
        this.anchorZ = anchorZ;
        int selectedH = LayerAxis.horizontal(this.axis, selectedX, selectedY, selectedZ);
        int selectedV = LayerAxis.vertical(this.axis, selectedX, selectedY, selectedZ);
        if (LayerAxis.of(selectedX, selectedY, selectedZ, this.axis) == layer && selectedH >= 0 && selectedV >= 0 && selectedH < planeH() && selectedV < planeV()) {
            pendingX = selectedX;
            pendingY = selectedY;
            pendingZ = selectedZ;
            chosen = true;
        } else {
            pendingX = -1;
            pendingY = -1;
            pendingZ = -1;
        }
    }

    @Override
    protected void init() {
        fit(340, 330, 0F);
        int beside = this.width - Math.round(JeiPreview.JEI_LANE * (this.width / (float) windowWidth()));
        int room = beside - 8 - SIDE * 2;
        pixel = Math.min(room >= 200 ? room : this.width - 16 - SIDE * 2, this.height - 16 - ABOVE - BELOW);
        panelW = pixel + SIDE * 2;
        panelH = pixel + ABOVE + BELOW;
        panelX = besideJei(panelW);
        panelY = WrightsUi.centerY(panelH, this.height);
        gridX = panelX + SIDE;
        window = Math.max(1, pixel / 8);
        gridY = panelY + ABOVE;
        int focusH = LayerAxis.horizontal(axis, chosen ? pendingX : anchorX, chosen ? pendingY : anchorY, chosen ? pendingZ : anchorZ);
        int focusV = LayerAxis.vertical(axis, chosen ? pendingX : anchorX, chosen ? pendingY : anchorY, chosen ? pendingZ : anchorZ);
        grid.setAxis(axis);
        grid.layout(gridX, gridY, pixel, planeH(), planeV(), focusH, focusV, window);
        int sliderY = gridY + pixel + 18;
        int sliderW = Math.max(80, (pixel - 8) / 2);
        if (planeH() > grid.spanX()) {
            addRenderableWidget(new AxisSlider(gridX, sliderY, sliderW, planeH() - grid.spanX(), grid.fromX(), true));
        }
        if (planeV() > grid.spanZ()) {
            addRenderableWidget(new AxisSlider(gridX + pixel - sliderW, sliderY, sliderW, planeV() - grid.spanZ(), grid.fromZ(), false));
        }
        int buttonsY = panelY + panelH - 28;
        int middle = panelX + panelW / 2;
        okButton = new WrightsButton(middle - 104, buttonsY, 100, 18, Component.translatable("screen.wrights.map_ok"), button -> confirm()).setPrimary(true);
        okButton.active = chosen;
        addRenderableWidget(okButton);
        addRenderableWidget(new WrightsButton(middle + 4, buttonsY, 100, 18, Component.translatable("screen.wrights.cancel"), button -> close()));
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        WrightsUi.scrim(graphics, this.width, this.height);
        WrightsUi.panel(graphics, panelX, panelY, panelW, panelH);
    }

    @Override
    protected void renderScaled(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderScaled(graphics, mouseX, mouseY, partialTick);
        WrightsUi.titlePlate(graphics, panelX, panelY, panelW - 90, this.title);
        Component layerLine = Component.translatable("screen.wrights.layer", LayerAxis.letter(axis), layer + 1, LayerAxis.of(sizeX, sizeY, sizeZ, axis));
        Draw.text(graphics, this.font, layerLine, panelX + panelW - 12 - this.font.width(layerLine), panelY + 9, HoloStyle.MUTED, false);
        List<WrightsClientState.Ghost> shown = ghosts.get();
        grid.render(graphics, shown == null ? List.of() : shown, sizeX, sizeY, sizeZ, layer, axis, anchorX, anchorY, anchorZ, pendingX, pendingY, pendingZ);
    }

    @Override
    protected boolean mouseClickedScaled(double mouseX, double mouseY, int button) {
        if (super.mouseClickedScaled(mouseX, mouseY, button)) {
            return true;
        }
        if (button != 0) {
            return false;
        }
        int[] hit = grid.hit(mouseX, mouseY, sizeX, sizeY, sizeZ, layer);
        if (hit == null) {
            return false;
        }
        pendingX = hit[0];
        pendingY = hit[1];
        pendingZ = hit[2];
        chosen = true;
        if (okButton != null) {
            okButton.active = true;
        }
        return true;
    }

    @Override
    public void onClose() {
        close();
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
        return grid.spots(sizeX, sizeY, sizeZ, layer);
    }

    @Override
    public UUID blueprintId() {
        return id;
    }

    @Override
    public void acceptDrop(int x, int y, int z, BlockState state) {
        pendingX = x;
        pendingY = y;
        pendingZ = z;
        chosen = true;
        if (okButton != null) {
            okButton.active = true;
        }
        CellEdits.apply(id, x, y, z, state);
    }

    private void confirm() {
        if (!chosen || pick == null) {
            close();
            return;
        }
        pick.selectCell(pendingX, pendingY, pendingZ);
        if (this.minecraft != null) {
            this.minecraft.setScreen(parent);
        }
    }

    private int planeH() {
        return Math.max(1, LayerAxis.horizontal(axis, sizeX, sizeY, sizeZ));
    }

    private int planeV() {
        return Math.max(1, LayerAxis.vertical(axis, sizeX, sizeY, sizeZ));
    }

    private void close() {
        if (this.minecraft != null) {
            this.minecraft.setScreen(parent);
        }
    }

    private final class AxisSlider extends AbstractSliderButton {
        private final int max;
        private final boolean horizontal;

        private AxisSlider(int x, int y, int width, int max, int start, boolean horizontal) {
            super(x, y, width, 16, Component.empty(), max <= 0 ? 0.0D : start / (double) max);
            this.max = Math.max(0, max);
            this.horizontal = horizontal;
            updateMessage();
        }

        @Override
        public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            HoloDraw draw = new HoloDraw(graphics);
            draw.framed(getX(), getY(), this.width, this.height, 3, HoloStyle.PANEL_BOTTOM, HoloStyle.PANEL_BOTTOM, isHoveredOrFocused() ? HoloStyle.LIGHT_CYAN : HoloStyle.EDGE);
            float knob = getX() + 2 + (float) this.value * (this.width - 10);
            draw.rect(getX() + 2, getY() + 2, knob - getX() - 2, this.height - 4, HoloStyle.ON_FILL);
            draw.rect(knob, getY() + 2, 6, this.height - 4, HoloStyle.CYAN);
            Draw.flush(graphics);
            draw.centered(getMessage(), getX() + this.width / 2F, getY() + 4.5F, this.width - 20, 1F, HoloStyle.TEXT);
        }

        @Override
        protected void updateMessage() {
            int shown = position() + 1;
            int shownAxis = horizontal ? LayerAxis.horizontalAxis(axis) : LayerAxis.verticalAxis(axis);
            setMessage(Component.translatable("screen.wrights.map_axis", LayerAxis.letter(shownAxis), shown));
        }

        @Override
        protected void applyValue() {
            if (horizontal) {
                grid.pan(position(), grid.fromZ(), planeH(), planeV());
            } else {
                grid.pan(grid.fromX(), position(), planeH(), planeV());
            }
        }

        private int position() {
            if (max <= 0) {
                return 0;
            }
            return (int) Math.round(this.value * max);
        }
    }
}
