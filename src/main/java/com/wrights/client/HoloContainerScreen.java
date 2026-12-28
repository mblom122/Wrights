package com.wrights.client;

import javax.annotation.Nullable;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

import com.wrights.client.QuickEditLayout.Area;
import com.wrights.sound.ModSounds;

/**
 * A screen with item places in the look of the menu: everything lies on the canvas of {@link MenuLayout}, the places too, and
 * what is on it is listed anew for each picture as {@link MenuParts}.
 */
abstract class HoloContainerScreen<T extends AbstractContainerMenu> extends AbstractContainerScreen<T> implements JeiPreview {
    protected final MenuParts parts = new MenuParts();
    protected MenuLayout layout = MenuLayout.of(HoldMenuLayout.WIDTH, HoldMenuLayout.HEIGHT);
    /** The canvas stands at the left, with room for JEI beside it. */
    private boolean beside;
    /** The press began on something of this screen, so the places hear nothing of its end. */
    private boolean ownPress;

    protected HoloContainerScreen(T menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.imageWidth = HoldMenuLayout.WIDTH;
        this.imageHeight = HoldMenuLayout.HEIGHT;
    }

    /** Lists everything that is on the canvas now. */
    protected abstract void list();

    /** A press before anything else hears of it. True when it was used. */
    protected boolean pressed(double x, double y, int button) {
        return false;
    }

    /** An item there that is not in a place of the menu. */
    protected ItemStack itemAt(double x, double y) {
        return ItemStack.EMPTY;
    }

    /** What a click outside of throws the item on the cursor away. */
    protected Area window() {
        return MenuLayout.WINDOW;
    }

    /** Whether things are dragged onto the canvas from JEI now, which needs room beside it. */
    protected boolean besideJei() {
        return false;
    }

    @Override
    protected void init() {
        super.init();
        place();
    }

    private void place() {
        beside = besideJei();
        layout = beside && net.neoforged.fml.ModList.get().isLoaded("jei") ? MenuLayout.beside(this.width, this.height, MenuFrame.JEI_ROOM) : MenuLayout.of(this.width, this.height);
        leftPos = Math.round(layout.left() / layout.scale());
        topPos = Math.round(layout.top() / layout.scale());
    }

    // ------------------------------------------------------------------ drawing

    private double local(double screen) {
        return screen / layout.scale();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (beside != besideJei()) {
            place();
        }
        renderTransparentBackground(graphics);
        double x = local(mouseX) - leftPos;
        double y = local(mouseY) - topPos;
        parts.mouse(x, y);
        parts.clear();
        list();
        parts.clip(null);
        graphics.pose().pushPose();
        graphics.pose().scale(layout.scale(), layout.scale(), 1F);
        super.render(graphics, (int) local(mouseX), (int) local(mouseY), partialTick);
        graphics.flush();
        graphics.pose().popPose();
        if (!menu.getCarried().isEmpty()) {
            return;
        }
        if (hoveredSlot != null && hoveredSlot.hasItem()) {
            renderTooltip(graphics, mouseX, mouseY);
            return;
        }
        ItemStack item = itemAt(x, y);
        if (!item.isEmpty()) {
            graphics.renderTooltip(this.font, item, mouseX, mouseY);
            return;
        }
        Component tip = parts.tipAt(x, y);
        if (tip != null && !tip.getString().isEmpty()) {
            graphics.pose().pushPose();
            graphics.pose().translate(0F, 0F, 100F);
            graphics.renderTooltip(this.font, this.font.split(tip, 200), mouseX, mouseY);
            graphics.pose().popPose();
        }
    }

    /** The world behind is dimmed before the canvas is laid over it. */
    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBg(graphics, partialTick, mouseX, mouseY);
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        graphics.pose().pushPose();
        graphics.pose().translate(leftPos, topPos, 0F);
        HoloDraw draw = new HoloDraw(graphics);
        MenuParts.Part over = parts.at(parts.mouseX(), parts.mouseY());
        for (MenuParts.Part part : parts.all()) {
            part.painter().paint(draw, part.area(), part == over);
        }
        graphics.flush();
        graphics.pose().popPose();
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
    }

    // ------------------------------------------------------------------ mouse

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        double x = local(mouseX) - leftPos;
        double y = local(mouseY) - topPos;
        ownPress = pressed(x, y, button) || button == 0 && press(parts.at(x, y));
        return ownPress || super.mouseClicked(local(mouseX), local(mouseY), button);
    }

    /** Runs what a click on it does. False when it takes no clicks. */
    boolean press(@Nullable MenuParts.Part hit) {
        if (hit == null) {
            return false;
        }
        if (hit.locked()) {
            UiSounds.play(ModSounds.UI_DENY);
        } else if (hit.click() != null) {
            hit.click().run();
            UiSounds.play(ModSounds.UI_CLICK);
        }
        return true;
    }

    /** As a click on the part of that name. */
    void press(String id) {
        parts.clear();
        list();
        press(parts.all().stream().filter(part -> part.id().equals(id)).findFirst().orElse(null));
    }

    /** Where the part of that name is in the window, or null. For the pictures. */
    @Nullable
    AdvancedAssemblerLayout.Area onScreen(String id) {
        parts.clear();
        list();
        return parts.all().stream().filter(part -> part.id().equals(id)).findFirst().map(part -> new AdvancedAssemblerLayout.Area((int) layout.toScreenX(part.area().x()),
                (int) layout.toScreenY(part.area().y()), (int) (part.area().w() * layout.scale()), (int) (part.area().h() * layout.scale()))).orElse(null);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (ownPress) {
            ownPress = false;
            return true;
        }
        return super.mouseReleased(local(mouseX), local(mouseY), button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        return ownPress || super.mouseDragged(local(mouseX), local(mouseY), button, local(dragX), local(dragY));
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        return super.mouseScrolled(local(mouseX), local(mouseY), scrollX, scrollY);
    }

    @Override
    protected boolean hasClickedOutside(double mouseX, double mouseY, int left, int top, int button) {
        return !window().has(mouseX - left, mouseY - top);
    }

    // ------------------------------------------------------------------ room for JEI

    /** What JEI leaves free. */
    protected Area jeiArea() {
        return beside ? MenuLayout.WINDOW : window();
    }

    @Override
    public float jeiFactor() {
        return 1F;
    }

    @Override
    public int jeiLeft() {
        return (int) layout.toScreenX(jeiArea().x());
    }

    @Override
    public int jeiTop() {
        return (int) layout.toScreenY(jeiArea().y());
    }

    @Override
    public int jeiWidth() {
        return Math.round(jeiArea().w() * layout.scale());
    }

    @Override
    public int jeiHeight() {
        return Math.round(jeiArea().h() * layout.scale());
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
