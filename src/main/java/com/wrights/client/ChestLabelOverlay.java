package com.wrights.client;

import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.WrightsMod;
import com.wrights.client.ChestLabelBar.Hit;
import com.wrights.client.ChestLabelBar.Part;
import com.wrights.logistics.ChestLabel;
import com.wrights.logistics.ChestSort;
import com.wrights.logistics.ChestTag;
import com.wrights.network.StoragePayloads;

/**
 * Lays the label bar over the open screen of one of the player's tagged chests, whatever mod the chest is from.
 * The chest's own screen is not changed: the bar is drawn after it, and takes only the clicks that land on it and
 * the keys typed into its name field.
 */
@EventBusSubscriber(modid = WrightsMod.MOD_ID, value = Dist.CLIENT)
public final class ChestLabelOverlay {
    private static final int PANEL = 0xF00A0E14;
    private static final int DIM = 0xA00A0E14;
    /** The frame of the game's own text field while it is not being typed in. */
    private static final ResourceLocation FIELD = ResourceLocation.withDefaultNamespace("widget/text_field");

    /** The label the server sent for the chest that is open, or null when the open screen has no bar. */
    @Nullable
    private static StoragePayloads.OpenLabel label;
    @Nullable
    private static EditBox name;
    private static boolean colors;
    /** The bar took the last press of the mouse, so its release is not the chest's either. */
    private static boolean pressed;
    /** The open screen is a container in the world that the player could tag and has not. */
    private static boolean untagged;

    private ChestLabelOverlay() {
    }

    /** The server's word on the chest that was just opened, or on a change made from the bar. */
    public static void hear(StoragePayloads.OpenLabel heard) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!(minecraft.screen instanceof AbstractContainerScreen<?> screen) || screen.getMenu().containerId != heard.container()) {
            return;
        }
        boolean same = label != null && label.pos().equals(heard.pos()) && label.container() == heard.container();
        label = heard;
        if (!same || name == null) {
            colors = false;
            field(screen, heard.name());
        } else if (!name.isFocused()) {
            name.setValue(heard.name());
        }
    }

    static boolean showing() {
        return label != null;
    }

    @Nullable
    private static ChestLabelBar bar(Screen screen) {
        if (label == null || !(screen instanceof AbstractContainerScreen<?> chest) || chest.getMenu().containerId != label.container()) {
            return null;
        }
        return ChestLabelBar.place(chest.getGuiLeft(), chest.getGuiTop(), chest.getXSize(), chest.getYSize(), chest.height);
    }

    private static void field(Screen screen, String text) {
        ChestLabelBar bar = bar(screen);
        if (bar == null) {
            name = null;
            return;
        }
        boolean focused = name != null && name.isFocused();
        name = new EditBox(Minecraft.getInstance().font, bar.nameX() + 1, bar.y() + 1, bar.nameWidth() - 2, ChestLabelBar.HEIGHT - 2,
                Component.translatable("menu.wrights.label_name_hint"));
        name.setMaxLength(ChestTag.MAX_NAME);
        name.setHint(Component.translatable("menu.wrights.label_name_hint"));
        name.setValue(text);
        name.setFocused(focused);
    }

    /** Sends the name when it is not the one the chest has. */
    private static void save() {
        if (label != null && name != null && !name.getValue().strip().equals(label.name())) {
            PacketDistributor.sendToServer(new StoragePayloads.PageRename(label.pos(), name.getValue().strip()));
        }
    }

    private static void leave() {
        if (name != null && name.isFocused()) {
            save();
            name.setFocused(false);
        }
    }

    /** The line by the bar for the chest that is open, or null when the client has not heard of its tag. */
    @Nullable
    private static StoragePayloads.TagView tag() {
        return label == null ? null : StorageTool.tagAt(label.pos().pos());
    }

    /** The screen of the chest whose label the server sent, or null for any other screen. */
    @Nullable
    private static AbstractContainerScreen<?> labelled(Screen screen) {
        return label != null && screen instanceof AbstractContainerScreen<?> chest && chest.getMenu().containerId == label.container() ? chest : null;
    }

    /** Where the button that opens what the chest takes stands. It is wide enough for its word. */
    private static ChestLabelBar.Spot spot(AbstractContainerScreen<?> chest, @Nullable ChestLabelBar bar, ChestLabelBar.Takes takes) {
        int width = Math.max(ChestLabelBar.TAKES_BUTTON, Minecraft.getInstance().font.width(Component.translatable(takes.buttonKey())) + 8);
        return ChestLabelBar.takesSpot(bar, chest.getGuiLeft(), chest.getGuiTop(), chest.getXSize(), chest.width, chest.height, width);
    }

    /**
     * Draws the button that opens what the chest takes, and the line that says it where that has room.
     *
     * @return what to say of the button under the mouse, or an empty list when the mouse is elsewhere
     */
    private static List<Component> drawTakes(GuiGraphics graphics, AbstractContainerScreen<?> chest, @Nullable ChestLabelBar bar, int mouseX, int mouseY) {
        Minecraft minecraft = Minecraft.getInstance();
        StoragePayloads.TagView tag = tag();
        ChestLabelBar.Takes takes = takes(tag);
        ChestLabelBar.Spot spot = spot(chest, bar, takes);
        int role = StorageTool.color(label.role());
        Component line = tag == null ? null : takesText(tag, takes);
        // Work that waits with nobody doing it: the reason stands where the line says what the chest takes, and is
        // given in full to the mouse. With no line, a mark stands by the button.
        StoragePayloads.WaitView wait = StorageTool.waiting(label.pos());
        Component why = wait == null ? null : StorageTool.waitText(wait, StorageTool::itemName);
        int lineColor = 0xFFD8E4F0;
        if (wait != null) {
            line = StorageTool.waitLine(wait, StorageTool::itemName);
            lineColor = StorageTool.waitColor(wait);
        }
        if (!spot.onLine() && wait != null) {
            ChestLabelBar.Spot mark = ChestLabelBar.markSpot(spot);
            graphics.fill(mark.x(), mark.y(), mark.x() + mark.w(), mark.y() + mark.h(), 0xFF1C2430);
            graphics.renderOutline(mark.x(), mark.y(), mark.w(), mark.h(), lineColor);
            graphics.drawCenteredString(minecraft.font, wait.reason().warns() ? "!" : "\u2026", mark.x() + mark.w() / 2, mark.y() + 2, lineColor);
            if (mark.over(mouseX, mouseY)) {
                return List.of(why);
            }
        }
        if (spot.onLine() && bar != null) {
            graphics.fill(bar.x() - 2, spot.y() - 2, bar.x() + bar.w() + 2, spot.y() + spot.h() + 2, PANEL);
            graphics.renderOutline(bar.x() - 2, spot.y() - 2, bar.w() + 4, spot.h() + 4, role);
            if (line != null) {
                // A line too long for its place slides, and is given in full to the mouse.
                int textX = spot.x() + spot.w() + 4;
                int room = bar.x() + bar.w() - 2 - textX;
                Marquee.draw(graphics, minecraft.font, line, textX, spot.y() + 2, room, lineColor, net.minecraft.Util.getMillis());
                if ((why != null || Marquee.moves(minecraft.font, line, room)) && mouseX >= textX && mouseX < textX + room && mouseY >= spot.y() && mouseY < spot.y() + spot.h()) {
                    return List.of(why != null ? why : line);
                }
            }
        }
        boolean over = spot.over(mouseX, mouseY);
        graphics.fill(spot.x(), spot.y(), spot.x() + spot.w(), spot.y() + spot.h(), 0xFF1C2430);
        graphics.renderOutline(spot.x(), spot.y(), spot.w(), spot.h(), over ? 0xFFFFFFFF : role);
        graphics.drawCenteredString(minecraft.font, Component.translatable(takes.buttonKey()), spot.x() + spot.w() / 2, spot.y() + 2, over ? 0xFFFFFFFF : 0xFF9FD8E8);
        if (!over) {
            return List.of();
        }
        // In the title row there is no line: the tooltip says what the chest takes as well.
        Component takesLine = tag == null ? null : takesText(tag, takes);
        return takesLine == null || spot.onLine() && wait == null ? List.of(Component.translatable(takes.tipKey())) : List.of(takesLine, Component.translatable(takes.tipKey()));
    }

    /** What the chest takes, in a line: "Filter: anything", "Filter: all ingots, not Gold Ingot", "Wants: 64 Torch". */
    private static Component takesText(StoragePayloads.TagView tag, ChestLabelBar.Takes takes) {
        Component list = StorageTool.summary(tag);
        return Component.translatable(takes.textKey(), list == null ? Component.empty() : list);
    }

    /** @param tag the chest's tag, or null in the moment before the client has heard of it: the button is there all the same */
    private static ChestLabelBar.Takes takes(@Nullable StoragePayloads.TagView tag) {
        if (tag == null) {
            return ChestLabelBar.Takes.of(label.role(), com.wrights.logistics.ChestFilter.Mode.ANY, false);
        }
        boolean listed = tag.role() == com.wrights.logistics.ChestRole.REQUEST ? !tag.filter().wanted().isEmpty() : !tag.filter().rules().isEmpty();
        return ChestLabelBar.Takes.of(tag.role(), tag.filter().mode(), listed);
    }

    /** Whether the screen that just opened is a container in the world the player looks at, could tag and has not. */
    private static boolean untagged(Screen screen) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!(screen instanceof AbstractContainerScreen<?> chest) || minecraft.player == null || minecraft.level == null || chest.getMenu() == minecraft.player.inventoryMenu
                || !(minecraft.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit) || hit.getType() != net.minecraft.world.phys.HitResult.Type.BLOCK) {
            return false;
        }
        return ChestLabelBar.untaggedLine(StorageTool.usable(), com.wrights.item.ControllerItem.isHeld(minecraft.player),
                StorageTool.holdsItems(minecraft.level, hit.getBlockPos()), StorageTool.tagAt(hit.getBlockPos()) != null);
    }

    @SubscribeEvent
    public static void onInit(ScreenEvent.Init.Post event) {
        untagged = label == null && untagged(event.getScreen());
        if (label == null) {
            return;
        }
        if (bar(event.getScreen()) == null && !(event.getScreen() instanceof AbstractContainerScreen<?> chest && chest.getMenu().containerId == label.container())) {
            // Another screen altogether.
            clear();
            return;
        }
        // The window changed size: the bar moves with the chest's screen.
        field(event.getScreen(), name == null ? label.name() : name.getValue());
    }

    @SubscribeEvent
    public static void onClosing(ScreenEvent.Closing event) {
        if (label != null) {
            save();
            clear();
        }
    }

    private static void clear() {
        label = null;
        untagged = false;
        name = null;
        colors = false;
        pressed = false;
    }

    @SubscribeEvent
    public static void onRender(ScreenEvent.Render.Post event) {
        ChestLabelBar bar = bar(event.getScreen());
        if (bar == null && label == null && untagged && event.getScreen() instanceof AbstractContainerScreen<?> chest && chest.getGuiTop() >= 14) {
            GuiGraphics graphics = event.getGuiGraphics();
            Component line = Component.translatable("menu.wrights.chest_no_tag");
            int width = Minecraft.getInstance().font.width(line);
            int left = chest.getGuiLeft() + (chest.getXSize() - width) / 2;
            graphics.fill(left - 3, chest.getGuiTop() - 13, left + width + 3, chest.getGuiTop() - 1, PANEL);
            graphics.drawString(Minecraft.getInstance().font, line, left, chest.getGuiTop() - 11, 0xFF9FD8E8, false);
            return;
        }
        AbstractContainerScreen<?> open = labelled(event.getScreen());
        if (bar == null || name == null) {
            if (open != null) {
                // No room for the bar: the button that opens what the chest takes is there all the same.
                GuiGraphics graphics = event.getGuiGraphics();
                graphics.pose().pushPose();
                graphics.pose().translate(0.0F, 0.0F, 300.0F);
                List<Component> tips = drawTakes(graphics, open, null, event.getMouseX(), event.getMouseY());
                if (!tips.isEmpty()) {
                    graphics.renderComponentTooltip(Minecraft.getInstance().font, tips, event.getMouseX(), event.getMouseY());
                }
                graphics.pose().popPose();
            }
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        GuiGraphics graphics = event.getGuiGraphics();
        int role = StorageTool.color(label.role());
        Hit hover = bar.hit(event.getMouseX(), event.getMouseY(), colors);
        graphics.pose().pushPose();
        // Over the chest's own screen and whatever it drew, items included.
        graphics.pose().translate(0.0F, 0.0F, 300.0F);
        graphics.fill(bar.x() - 2, bar.y() - 2, bar.x() + bar.w() + 2, bar.y() + ChestLabelBar.HEIGHT + 2, PANEL);
        graphics.renderOutline(bar.x() - 2, bar.y() - 2, bar.w() + 4, ChestLabelBar.HEIGHT + 4, role);
        Component tip = null;
        if (colors) {
            for (int i = 0; i < ChestLabelBar.SWATCHES; i++) {
                int color = ChestLabel.textColor(ChestLabelBar.colorOf(i), role & 0xFFFFFF);
                int left = bar.x() + i * bar.swatchWidth();
                boolean on = label.color() == ChestLabelBar.colorOf(i);
                graphics.fill(left + 1, bar.y() + 2, left + bar.swatchWidth() - 1, bar.y() + ChestLabelBar.HEIGHT - 2, color);
                if (on || hover.part() == Part.SWATCH && hover.swatch() == i) {
                    graphics.renderOutline(left, bar.y() + 1, bar.swatchWidth(), ChestLabelBar.HEIGHT - 2, 0xFFFFFFFF);
                }
            }
            if (hover.part() == Part.SWATCH) {
                tip = hover.swatch() == 0 ? Component.translatable("menu.wrights.label_color_role")
                        : Component.translatable("color.minecraft." + DyeColor.byId(hover.swatch() - 1).getName());
            }
        } else {
            // The picture: the player's own pick, or dimmed what the chest proposes.
            graphics.fill(bar.iconX(), bar.y(), bar.iconX() + ChestLabelBar.HEIGHT, bar.y() + ChestLabelBar.HEIGHT, 0xFF1C2430);
            graphics.renderOutline(bar.iconX(), bar.y(), ChestLabelBar.HEIGHT, ChestLabelBar.HEIGHT, hover.part() == Part.ICON ? 0xFFFFFFFF : 0xFF3A4656);
            ResourceLocation shown = label.icon().or(label::proposed).orElse(null);
            if (shown != null) {
                graphics.renderItem(new ItemStack(BuiltInRegistries.ITEM.get(shown)), bar.iconX() + 1, bar.y() + 1);
                if (label.icon().isEmpty()) {
                    graphics.pose().pushPose();
                    graphics.pose().translate(0.0F, 0.0F, 200.0F);
                    graphics.fill(bar.iconX() + 1, bar.y() + 1, bar.iconX() + ChestLabelBar.HEIGHT - 1, bar.y() + ChestLabelBar.HEIGHT - 1, DIM);
                    graphics.pose().popPose();
                }
            }
            name.setTextColor(ChestLabel.textColor(label.color(), role & 0xFFFFFF) & 0xFFFFFF);
            // A name, or the hint for one, that is too long for the field slides while it is not being typed. Then only the
            // field's frame is drawn, not its own text: letters lie a little in front of a filled box, so none can cover them.
            Component nameText = name.getValue().isEmpty() ? Component.translatable("menu.wrights.label_name_hint") : Component.literal(name.getValue());
            int inner = bar.nameWidth() - 10;
            boolean slides = !name.isFocused() && Marquee.moves(minecraft.font, nameText, inner);
            if (slides) {
                graphics.blitSprite(FIELD, name.getX(), name.getY(), name.getWidth(), name.getHeight());
                Marquee.draw(graphics, minecraft.font, nameText, bar.nameX() + 5, bar.y() + (ChestLabelBar.HEIGHT - 8) / 2, inner,
                        name.getValue().isEmpty() ? 0xFF707070 : ChestLabel.textColor(label.color(), role & 0xFFFFFF) | 0xFF000000, net.minecraft.Util.getMillis());
            } else {
                name.render(graphics, event.getMouseX(), event.getMouseY(), event.getPartialTick());
            }
            sort(graphics, bar.sortX(), bar.y() + 1, hover.part() == Part.SORT);
            mode(graphics, bar.modeX(), bar.y() + 1, hover.part() == Part.MODE, label.sort());
            button(graphics, bar.colorX(), bar.y() + 1, hover.part() == Part.COLOR, ChestLabel.textColor(label.color(), role & 0xFFFFFF));
            glow(graphics, bar.glowX(), bar.y() + 1, hover.part() == Part.GLOW, label.glow());
            tip = switch (hover.part()) {
                case ICON -> Component.translatable(label.icon().isPresent() ? "menu.wrights.label_icon_picked_tip" : "menu.wrights.label_icon_tip");
                case SORT -> Component.translatable("menu.wrights.sort_tip", Component.translatable("menu.wrights.chest_sort_" + label.sort().id()));
                case MODE -> Component.translatable("menu.wrights.sort_mode_tip", Component.translatable("menu.wrights.chest_sort_" + label.sort().id()),
                        Component.translatable("menu.wrights.chest_sort_" + label.sort().next().id()));
                case COLOR -> Component.translatable("menu.wrights.label_color_tip");
                case GLOW -> Component.translatable(label.glow() ? "menu.wrights.label_glow_on_tip" : "menu.wrights.label_glow_off_tip");
                case NAME -> slides ? nameText : null;
                default -> null;
            };
        }
        // The button that opens what the chest takes, with the line that says it where that has room.
        List<Component> takesTips = open == null ? List.of() : drawTakes(graphics, open, bar, event.getMouseX(), event.getMouseY());
        if (!takesTips.isEmpty()) {
            graphics.renderComponentTooltip(minecraft.font, takesTips, event.getMouseX(), event.getMouseY());
        } else if (tip != null) {
            graphics.renderTooltip(minecraft.font, tip, event.getMouseX(), event.getMouseY());
        }
        graphics.pose().popPose();
    }

    /** A small lamp: lit with rays while the plate glows, dark without. */
    private static void glow(GuiGraphics graphics, int x, int y, boolean hover, boolean on) {
        int color = on ? 0xFFFFE9A0 : 0xFF566274;
        graphics.fill(x, y, x + ChestLabelBar.BUTTON, y + ChestLabelBar.BUTTON, 0xFF1C2430);
        graphics.fill(x + 6, y + 6, x + 10, y + 10, color);
        if (on) {
            graphics.fill(x + 7, y + 2, x + 9, y + 4, color);
            graphics.fill(x + 7, y + 12, x + 9, y + 14, color);
            graphics.fill(x + 2, y + 7, x + 4, y + 9, color);
            graphics.fill(x + 12, y + 7, x + 14, y + 9, color);
            graphics.fill(x + 3, y + 3, x + 5, y + 5, color);
            graphics.fill(x + 11, y + 3, x + 13, y + 5, color);
            graphics.fill(x + 3, y + 11, x + 5, y + 13, color);
            graphics.fill(x + 11, y + 11, x + 13, y + 13, color);
        }
        graphics.renderOutline(x, y, ChestLabelBar.BUTTON, ChestLabelBar.BUTTON, hover ? 0xFFFFFFFF : 0xFF3A4656);
    }

    /** Three bars, the longest on top: put in order. */
    private static void sort(GuiGraphics graphics, int x, int y, boolean hover) {
        int color = hover ? 0xFFFFFFFF : 0xFF9FD8E8;
        graphics.fill(x, y, x + ChestLabelBar.BUTTON, y + ChestLabelBar.BUTTON, 0xFF1C2430);
        graphics.fill(x + 3, y + 4, x + 13, y + 6, color);
        graphics.fill(x + 3, y + 7, x + 10, y + 9, color);
        graphics.fill(x + 3, y + 10, x + 7, y + 12, color);
        graphics.renderOutline(x, y, ChestLabelBar.BUTTON, ChestLabelBar.BUTTON, hover ? 0xFFFFFFFF : 0xFF3A4656);
    }

    /** The way the chest sorts, as one sign: a grid for type, "Az" for name, "9" for count. */
    private static void mode(GuiGraphics graphics, int x, int y, boolean hover, ChestSort sort) {
        int color = 0xFF9FD8E8;
        graphics.fill(x, y, x + ChestLabelBar.BUTTON, y + ChestLabelBar.BUTTON, 0xFF1C2430);
        switch (sort) {
            case TYPE -> {
                for (int i = 0; i < 4; i++) {
                    graphics.fill(x + 4 + i % 2 * 5, y + 4 + i / 2 * 5, x + 7 + i % 2 * 5, y + 7 + i / 2 * 5, color);
                }
            }
            case NAME -> graphics.drawString(Minecraft.getInstance().font, "Az", x + 3, y + 4, color, false);
            case COUNT -> graphics.drawString(Minecraft.getInstance().font, "9", x + 6, y + 4, color, false);
        }
        graphics.renderOutline(x, y, ChestLabelBar.BUTTON, ChestLabelBar.BUTTON, hover ? 0xFFFFFFFF : 0xFF3A4656);
    }

    private static void button(GuiGraphics graphics, int x, int y, boolean hover, int color) {
        graphics.fill(x, y, x + ChestLabelBar.BUTTON, y + ChestLabelBar.BUTTON, 0xFF1C2430);
        graphics.fill(x + 4, y + 4, x + ChestLabelBar.BUTTON - 4, y + ChestLabelBar.BUTTON - 4, color);
        graphics.renderOutline(x, y, ChestLabelBar.BUTTON, ChestLabelBar.BUTTON, hover ? 0xFFFFFFFF : 0xFF3A4656);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onPress(ScreenEvent.MouseButtonPressed.Pre event) {
        ChestLabelBar bar = bar(event.getScreen());
        AbstractContainerScreen<?> open = labelled(event.getScreen());
        if (open != null && spot(open, name == null ? null : bar, takes(tag())).over(event.getMouseX(), event.getMouseY())) {
            // What the chest takes is set in the tag's own screen: the chest closes, as it does for any other screen.
            event.setCanceled(true);
            leave();
            Minecraft minecraft = Minecraft.getInstance();
            net.minecraft.core.BlockPos at = label.pos().pos();
            minecraft.player.closeContainer();
            minecraft.setScreen(new StorageTweakScreen(at));
            return;
        }
        if (bar == null || name == null) {
            return;
        }
        Hit hit = bar.hit(event.getMouseX(), event.getMouseY(), colors);
        if (!bar.over(event.getMouseX(), event.getMouseY())) {
            // A click on the chest itself leaves the field, and is the chest's as always.
            leave();
            colors = false;
            return;
        }
        // Everything on the bar is the bar's: the chest's screen would take a click outside its own window for dropping the item.
        event.setCanceled(true);
        pressed = true;
        boolean wasColors = colors;
        colors = false;
        if (hit.part() == Part.NAME) {
            name.setFocused(true);
            name.mouseClicked(event.getMouseX(), event.getMouseY(), event.getButton());
            return;
        }
        leave();
        if (hit.part() == Part.COLOR) {
            colors = !wasColors;
            return;
        }
        ItemStack carried = event.getScreen() instanceof AbstractContainerScreen<?> chest ? chest.getMenu().getCarried() : ItemStack.EMPTY;
        ChestLabelBar.click(label, hit, carried.isEmpty() ? null : BuiltInRegistries.ITEM.getKey(carried.getItem())).ifPresent(PacketDistributor::sendToServer);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRelease(ScreenEvent.MouseButtonReleased.Pre event) {
        if (pressed) {
            pressed = false;
            if (bar(event.getScreen()) != null) {
                event.setCanceled(true);
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onKey(ScreenEvent.KeyPressed.Pre event) {
        if (bar(event.getScreen()) == null || name == null) {
            return;
        }
        switch (ChestLabelBar.key(event.getKeyCode(), name.isFocused())) {
            case PASS -> {
            }
            case SAVE -> {
                leave();
                event.setCanceled(true);
            }
            case TYPE -> {
                name.keyPressed(event.getKeyCode(), event.getScanCode(), event.getModifiers());
                event.setCanceled(true);
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onChar(ScreenEvent.CharacterTyped.Pre event) {
        if (bar(event.getScreen()) != null && name != null && name.isFocused()) {
            name.charTyped(event.getCodePoint(), event.getModifiers());
            event.setCanceled(true);
        }
    }
}
