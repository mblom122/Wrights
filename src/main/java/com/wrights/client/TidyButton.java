package com.wrights.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.screens.recipebook.RecipeBookComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;

import com.wrights.WrightsClientConfig;
import com.wrights.WrightsMod;
import com.wrights.drone.WrightportPlaces;
import com.wrights.platform.client.Draw;
import com.wrights.platform.client.Widgets;

/** The small button in the player's own inventory that opens the Tidy page of their Personal Wrightport. It shows while they wear or carry one. */
final class TidyButton extends Widgets.Plain {
    static final int SIZE = 16;
    /** Below the square the crafted item lies in, and right of the button of the recipe book. */
    static final int X = 154;
    static final int Y = 61;
    /** On the Creative screen right of the armor, over the row of the hotbar and left of the bin. */
    static final int CREATIVE_X = 146;
    static final int CREATIVE_Y = 20;
    /** On a narrower screen the recipe book lies over the inventory. The game's own number. */
    private static final int NARROW = 379;

    /** Adds the button. */
    @EventBusSubscriber(modid = WrightsMod.MOD_ID, value = Dist.CLIENT)
    static final class Adds {
        private Adds() {
        }

        @SubscribeEvent
        public static void onInit(ScreenEvent.Init.Post event) {
            if ((event.getScreen() instanceof InventoryScreen || event.getScreen() instanceof CreativeModeInventoryScreen) && WrightsClientConfig.TIDY_BUTTON.get()) {
                event.addListener(new TidyButton((AbstractContainerScreen<?>) event.getScreen()));
            }
        }
    }

    private final AbstractContainerScreen<?> inventory;
    private final Tooltip tip = Tooltip.create(Component.translatable("screen.wrights.tidy_title"));
    private ItemStack port = ItemStack.EMPTY;
    private int looked = -1;

    private TidyButton(AbstractContainerScreen<?> inventory) {
        super(0, 0, SIZE, SIZE, Component.translatable("screen.wrights.tidy_title"));
        this.inventory = inventory;
        place();
    }

    /** The inventory moves aside for the recipe book, and the Creative screen has other pages. */
    private void place() {
        Minecraft game = Minecraft.getInstance();
        boolean creative = inventory instanceof CreativeModeInventoryScreen;
        setX(inventory.getGuiLeft() + (creative ? CREATIVE_X : X));
        setY(inventory.getGuiTop() + (creative ? CREATIVE_Y : Y));
        if (game.player != null && game.player.tickCount != looked) {
            looked = game.player.tickCount;
            var spots = WrightportPlaces.list(game.player);
            port = spots.isEmpty() ? ItemStack.EMPTY : WrightportPlaces.stack(game.player, spots.getFirst().kind(), spots.getFirst().index());
        }
        active = !port.isEmpty() && (inventory instanceof CreativeModeInventoryScreen page ? page.isInventoryOpen()
                : !(inventory instanceof InventoryScreen own && own.width < NARROW && book(own).filter(RecipeBookComponent::isVisible).isPresent()));
        setTooltip(active ? tip : null);
    }

    /** The recipe book of the player's own inventory. */
    static java.util.Optional<RecipeBookComponent> book(InventoryScreen inventory) {
        return inventory.children().stream().filter(RecipeBookComponent.class::isInstance).map(RecipeBookComponent.class::cast).findFirst();
    }

    @Override
    protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        place();
        if (!active) {
            return;
        }
        boolean over = isHoveredOrFocused();
        graphics.fill(getX(), getY(), getX() + SIZE, getY() + SIZE, HoloStyle.PANEL_SOLID);
        Draw.outline(graphics, getX(), getY(), SIZE, SIZE, over ? HoloStyle.TEXT : HoloStyle.CYAN);
        Draw.push(graphics);
        Draw.move(graphics, getX() + 2F, getY() + 2F, 0F);
        Draw.scale(graphics, 0.75F, 0.75F, 1F);
        Draw.picture(graphics, port, 0, 0);
        Draw.pop(graphics);
    }

    @Override
    public void onPress() {
        Minecraft game = Minecraft.getInstance();
        // What hangs on the pointer would be left behind.
        if (game.player != null && game.player.containerMenu.getCarried().isEmpty()) {
            PersonalHangarScreen.tidyNext();
            WrightsInput.openPersonalPort(game.player);
        }
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput narration) {
        defaultButtonNarrationText(narration);
    }
}
