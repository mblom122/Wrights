package com.wrights.client;

import java.util.List;

import org.jetbrains.annotations.Nullable;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import com.wrights.block.BasicAssemblerBlockEntity;
import com.wrights.drone.AssemblyPlan;
import com.wrights.drone.AssemblyText;
import com.wrights.drone.PartSlot;
import com.wrights.drone.WrightTier;
import com.wrights.item.WrightItem;
import com.wrights.menu.BasicAssemblerMenu;
import com.wrights.recipe.AssemblerRecipe;
import com.wrights.research.Research;
import com.wrights.research.ResearchCrafting;
import com.wrights.research.ResearchNode;

/**
 * The Basic Assembler's screen, in the look of the hologram menus. One page is for wrights, the other for the parts and materials
 * it can make.
 */
public class BasicAssemblerScreen extends PixelContainerScreen<BasicAssemblerMenu> {
    private static final int BUTTON_X = 14;
    private static final int BUTTON_Y = 102;
    private static final int BUTTON_W = 168;
    private static final int BUTTON_H = 18;
    private static final int WARNING = 0xFFFFA62B;
    private static final int READY = 0xFF6BE38A;
    private static final int YELLOW = 0xFFFFC83D;

    private static final int TAB_X = 108;
    private static final int TAB_Y = 5;
    private static final int TAB_W = 36;
    private static final int TAB_H = 13;
    private static final int TAB_STEP = 40;
    private static final int SHELF_X = 10;
    private static final int SHELF_Y = 23;
    private static final int SHELF_W = 98;
    private static final int SHELF_H = 88;
    /** Room for the name of a row. */
    private static final int SHELF_NAME = 27;
    private static final int PICTURE = 26;
    private static final int PICTURE_Y = 36;
    private static final int MAKE_X = 12;
    private static final int MAKE_Y = 115;
    private static final int MAKE_W = 66;
    private static final int MAKE_H = 20;
    private static final int BAR_X = 86;
    private static final int BAR_W = 98;
    private static final int SEGMENTS = 14;
    /** Ticks in which the page of a bench that already makes something comes up by itself. */
    private static final int LOOK_TICKS = 5;

    private RecipeShelf shelf;
    private int scroll;
    private int looked;

    public BasicAssemblerScreen(BasicAssemblerMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.imageWidth = BasicAssemblerMenu.WIDTH;
        this.imageHeight = BasicAssemblerMenu.HEIGHT;
        shelf = RecipeShelf.of(menu.recipes(), SHELF_W, SHELF_NAME);
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (looked < LOOK_TICKS && ++looked > 0 && menu.making()) {
            show(true);
        }
    }

    void show(boolean make) {
        looked = LOOK_TICKS;
        if (make != menu.makePage()) {
            menu.showMake(make);
            send(make ? BasicAssemblerMenu.MAKE_PAGE : BasicAssemblerMenu.BUILD_PAGE);
        }
    }

    private static Component make(String key, Object... values) {
        return Component.translatable("screen.wrights.make_" + key, values);
    }

    private static Component text(String key, Object... values) {
        return Component.translatable("screen.wrights.assembler_" + key, values);
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        HoloDraw draw = new HoloDraw(graphics);
        draw.framed(leftPos, topPos, imageWidth, imageHeight, 4, HoloStyle.PANEL_TOP, HoloStyle.PANEL_BOTTOM, HoloStyle.EDGE);
        for (Slot slot : menu.slots) {
            if (!slot.isActive()) {
                continue;
            }
            draw.framed(leftPos + slot.x - 1, topPos + slot.y - 1, 18, 18, 1, HoloStyle.PANEL_SOLID, HoloStyle.PANEL_SOLID,
                    slot.index == BasicAssemblerBlockEntity.RESULT ? HoloStyle.CYAN
                            : slot.index < BasicAssemblerBlockEntity.RESULT ? HoloStyle.EDGE : HoloStyle.INNER_EDGE);
        }
        draw.text(title, leftPos + 12, topPos + 8, TAB_X - 16, 1F, HoloStyle.TEXT);
        for (int i = 0; i < 2; i++) {
            boolean on = menu.makePage() == (i == 1);
            float x = leftPos + TAB_X + i * TAB_STEP;
            draw.framed(x, topPos + TAB_Y, TAB_W, TAB_H, 2, on ? HoloStyle.ON_FILL : HoloStyle.PANEL_TOP, on ? HoloStyle.ON_FILL : HoloStyle.PANEL_BOTTOM,
                    on ? HoloStyle.CYAN : overTab(i, mouseX, mouseY) ? HoloStyle.LIGHT_CYAN : HoloStyle.EDGE);
            draw.centered(make(i == 0 ? "tab_build" : "tab_make"), x + TAB_W / 2F, topPos + TAB_Y + 3, TAB_W - 6, 0.9F, on ? HoloStyle.TEXT : HoloStyle.MUTED);
        }
        if (menu.makePage()) {
            makePage(graphics, draw, mouseX, mouseY);
            graphics.flush();
            return;
        }
        label(draw, "wright", BasicAssemblerMenu.WRIGHT_X, BasicAssemblerMenu.TOP_Y - 9);
        for (PartSlot slot : PartSlot.values()) {
            label(draw, slot.getSerializedName(), BasicAssemblerMenu.PARTS_X + slot.ordinal() * BasicAssemblerMenu.PART_STEP, BasicAssemblerMenu.TOP_Y - 9);
        }
        label(draw, "result", BasicAssemblerMenu.RESULT_X, BasicAssemblerMenu.TOP_Y - 9);
        draw.text(text("old"), leftPos + BasicAssemblerMenu.WRIGHT_X - 1, topPos + BasicAssemblerMenu.RETURNED_Y + 5, 34, 0.75F, HoloStyle.MUTED);

        needs(graphics, draw);
        status(draw, mouseX, mouseY);

        draw.lock(leftPos + 14, topPos + 127);
        draw.text(text("later"), leftPos + 25, topPos + 128, imageWidth - 40, 0.75F, HoloStyle.MUTED);
        graphics.flush();
    }

    private void label(HoloDraw draw, String key, int x, int y) {
        draw.centered(text(key), leftPos + x + 8, topPos + y, 24, 0.75F, HoloStyle.MUTED);
    }

    /** The tier the bench works towards. */
    private int target() {
        return menu.working() > 0 ? menu.working() : BasicAssemblerBlockEntity.targetOf(menu.items());
    }

    private void ghost(GuiGraphics graphics, ItemStack stack, int x, int y) {
        graphics.renderFakeItem(stack, x, y);
        graphics.pose().pushPose();
        graphics.pose().translate(0F, 0F, 200F);
        graphics.fill(x, y, x + 16, y + 16, 0xB00A0C14);
        graphics.pose().popPose();
    }

    /** Under each part slot, how many it has of how many it takes; in an empty one, the part it wants. */
    private void needs(GuiGraphics graphics, HoloDraw draw) {
        int target = target();
        if (target <= 0) {
            return;
        }
        if (target > WrightTier.SCOUT && menu.items().getStackInSlot(BasicAssemblerBlockEntity.WRIGHT).isEmpty()) {
            ghost(graphics, WrightItem.tierStack(target - 1), leftPos + BasicAssemblerMenu.WRIGHT_X, topPos + BasicAssemblerMenu.TOP_Y);
        }
        int[] needs = AssemblyPlan.needs(BasicAssemblerBlockEntity.current(menu.items()), target);
        int[] have = BasicAssemblerBlockEntity.have(menu.items(), target);
        for (PartSlot slot : PartSlot.values()) {
            int need = needs[slot.ordinal()];
            if (need <= 0) {
                continue;
            }
            int x = leftPos + BasicAssemblerMenu.PARTS_X + slot.ordinal() * BasicAssemblerMenu.PART_STEP;
            int y = topPos + BasicAssemblerMenu.TOP_Y;
            int got = have[slot.ordinal()];
            draw.centered(Component.literal(Math.min(got, need) + "/" + need), x + 8, y + 19, 24, 0.75F, got >= need ? READY : WARNING);
            Item wanted = slot.item(target);
            if (wanted != null && menu.items().getStackInSlot(BasicAssemblerBlockEntity.PARTS + slot.ordinal()).isEmpty()) {
                ghost(graphics, new ItemStack(wanted), x, y);
            }
        }
    }

    private void status(HoloDraw draw, int mouseX, int mouseY) {
        int target = target();
        boolean working = menu.working() > 0;
        AssemblyText.Reason reason = working ? null : reason();
        Component line;
        int enough = BasicAssemblerBlockEntity.enough(menu.items(), target);
        boolean waiting = menu.waiting() != null;
        if (waiting) {
            line = Component.translatable(menu.waiting());
        } else if (menu.making()) {
            line = make("busy_making");
        } else if (working) {
            line = text("working", menu.made() + 1, menu.made() + Math.max(1, enough), menu.secondsLeft());
        } else if (reason != null) {
            line = describe(reason, target);
        } else {
            line = text("ready", enough, tier(target), seconds());
        }
        draw.centered(line, leftPos + imageWidth / 2F, topPos + 91, imageWidth - 24, 0.85F,
                working && !waiting ? HoloStyle.LIGHT_CYAN : waiting || menu.making() || reason != null ? WARNING : READY);

        float x = leftPos + BUTTON_X;
        float y = topPos + BUTTON_Y;
        boolean usable = working || reason == null && !menu.making();
        draw.button(x, y, BUTTON_W, BUTTON_H, usable && !working, usable && over(mouseX, mouseY));
        if (working) {
            draw.rect(x + 3, y + 3, (BUTTON_W - 6) * menu.progress(), BUTTON_H - 6, HoloStyle.ON_FILL);
            draw.rect(x + 3, y + BUTTON_H - 5, (BUTTON_W - 6) * menu.progress(), 2, HoloStyle.CYAN);
            draw.graphics.flush();
        }
        draw.centered(text(working ? "stop" : "start"), x + BUTTON_W / 2F, y + 5, BUTTON_W - 10, 1F, usable ? HoloStyle.TEXT : HoloStyle.MUTED);
    }

    // ------------------------------------------------------------------ the page for parts and materials

    @Nullable
    private static ResearchNode missing(AssemblerRecipe recipe) {
        return ResearchCrafting.missing(recipe.makes().getItem(), node -> Research.has(Minecraft.getInstance().player, node));
    }

    private int finished() {
        AssemblerRecipe chosen = menu.chosen();
        return chosen == null ? 0 : menu.finished(menu.recipes().indexOf(chosen));
    }

    /** How many batches the boxes have ingredients for. */
    private int enough(AssemblerRecipe recipe) {
        int enough = Integer.MAX_VALUE;
        for (int i = 0; i < recipe.takes().size(); i++) {
            enough = Math.min(enough, menu.inBox(i) / recipe.takes().get(i).getCount());
        }
        return enough;
    }

    private boolean fits(AssemblerRecipe recipe) {
        return finished() == 0 || finished() + recipe.makes().getCount() <= recipe.makes().getMaxStackSize();
    }

    private void makePage(GuiGraphics graphics, HoloDraw draw, int mouseX, int mouseY) {
        AssemblerRecipe chosen = menu.chosen();
        scroll = Math.clamp(scroll, 0, Math.max(0, shelf.height() - SHELF_H));
        boolean rolls = shelf.height() > SHELF_H;
        if (rolls) {
            graphics.flush();
            clip(graphics, leftPos + SHELF_X, topPos + SHELF_Y, SHELF_W + 2, SHELF_H);
        }
        float left = leftPos + SHELF_X;
        float top = topPos + SHELF_Y - scroll;
        for (RecipeShelf.Row row : shelf.rows()) {
            draw.text(row.name(), left, top + row.y() + 5, SHELF_NAME - 3, 0.75F, HoloStyle.MUTED);
        }
        RecipeShelf.Cell over = tileAt(mouseX, mouseY);
        for (RecipeShelf.Cell cell : shelf.cells()) {
            AssemblerRecipe recipe = menu.recipes().get(cell.recipe());
            recipeTile(draw, recipe.makes(), left + cell.x(), top + cell.y(), recipe == chosen, cell.equals(over), missing(recipe) != null, menu.finished(cell.recipe()));
        }
        if (rolls) {
            graphics.flush();
            graphics.disableScissor();
        }
        if (chosen == null) {
            return;
        }
        float middle = leftPos + BasicAssemblerMenu.BOX_MIDDLE;
        draw.halo(middle, topPos + PICTURE_Y, PICTURE * 0.8F, HoloStyle.CYAN, overPicture(mouseX, mouseY) && finished() > 0 ? 0.9F : 0.5F);
        draw.item(chosen.makes(), middle, topPos + PICTURE_Y, PICTURE);
        if (finished() > 0) {
            graphics.pose().pushPose();
            graphics.pose().translate(0F, 0F, 200F);
            draw.text(Component.literal(String.valueOf(finished())), middle + 8, topPos + PICTURE_Y + 5, 24, 1F, HoloStyle.TEXT);
            graphics.flush();
            graphics.pose().popPose();
        }
        int count = chosen.makes().getCount();
        Component name = chosen.makes().getHoverName().plainCopy();
        draw.centered(count > 1 ? make("name", name, count) : name, middle, topPos + 51, 76, 0.85F, HoloStyle.TEXT);
        for (int i = 0; i < chosen.takes().size(); i++) {
            ItemStack each = chosen.takes().get(i);
            int x = leftPos + BasicAssemblerMenu.boxX(chosen.takes().size(), i);
            int y = topPos + BasicAssemblerMenu.boxY(i);
            int have = menu.inBox(i);
            draw.centered(Component.literal(have + "/" + each.getCount()), x + 8, y + 18, 18, 0.7F, have >= each.getCount() ? READY : WARNING);
            if (have == 0) {
                ghost(graphics, each.copyWithCount(1), x, y);
            }
        }
        boolean making = menu.making();
        boolean usable = making || canMake(chosen);
        draw.button(leftPos + MAKE_X, topPos + MAKE_Y, MAKE_W, MAKE_H, usable && !making, usable && overMake(mouseX, mouseY));
        draw.centered(make(making ? "stop" : "start"), leftPos + MAKE_X + MAKE_W / 2F, topPos + MAKE_Y + 6, MAKE_W - 8, 1F, usable ? HoloStyle.TEXT : HoloStyle.MUTED);
        draw.bar(leftPos + BAR_X, topPos + MAKE_Y + 2, BAR_W, 7, SEGMENTS, making ? menu.progress() : 0F, YELLOW);
        boolean fine = making && !menu.makeWaits() || !making && usable;
        draw.text(makeLine(chosen), leftPos + BAR_X, topPos + MAKE_Y + 12, BAR_W, 0.8F, !fine ? WARNING : making ? HoloStyle.LIGHT_CYAN : READY);
    }

    private boolean canMake(AssemblerRecipe recipe) {
        return menu.working() == 0 && missing(recipe) == null && enough(recipe) > 0 && fits(recipe);
    }

    /** What the bench is up to, or what it lacks. */
    private Component makeLine(AssemblerRecipe recipe) {
        int enough = enough(recipe);
        if (menu.making()) {
            return menu.makeWaits() ? make("room") : enough > 1 ? make(enough == 2 ? "enough_more_1" : "enough_more", enough - 1) : make("last", menu.secondsLeft());
        }
        if (menu.working() > 0) {
            return make("busy_building");
        }
        ResearchNode missing = missing(recipe);
        if (missing != null) {
            return text("research", Research.name(missing));
        }
        for (int i = 0; i < recipe.takes().size(); i++) {
            ItemStack each = recipe.takes().get(i);
            if (menu.inBox(i) < each.getCount()) {
                return make("needs", each.getCount() - menu.inBox(i), each.getHoverName());
            }
        }
        return !fits(recipe) ? make("room") : make(enough == 1 ? "enough_1" : "enough", enough);
    }

    private boolean overTab(int tab, double mouseX, double mouseY) {
        return within(mouseX, mouseY, TAB_X + tab * TAB_STEP, TAB_Y, TAB_W, TAB_H);
    }

    private boolean overPicture(double mouseX, double mouseY) {
        return within(mouseX, mouseY, BasicAssemblerMenu.BOX_MIDDLE - PICTURE / 2 - 4, PICTURE_Y - PICTURE / 2, PICTURE + 8, PICTURE);
    }

    private boolean overMake(double mouseX, double mouseY) {
        return within(mouseX, mouseY, MAKE_X, MAKE_Y, MAKE_W, MAKE_H);
    }

    private boolean within(double mouseX, double mouseY, int x, int y, int w, int h) {
        return mouseX >= leftPos + x && mouseY >= topPos + y && mouseX < leftPos + x + w && mouseY < topPos + y + h;
    }

    @Nullable
    private RecipeShelf.Cell tileAt(double mouseX, double mouseY) {
        return within(mouseX, mouseY, SHELF_X, SHELF_Y, SHELF_W + 2, SHELF_H) ? shelf.at(mouseX - leftPos - SHELF_X, mouseY - topPos - SHELF_Y + scroll) : null;
    }

    /** A box says how much is in it on the line below, together with what one set takes. */
    @Override
    protected void renderSlotContents(GuiGraphics graphics, net.minecraft.world.item.ItemStack stack, net.minecraft.world.inventory.Slot slot, @org.jetbrains.annotations.Nullable String count) {
        super.renderSlotContents(graphics, stack, slot, slot instanceof BasicAssemblerMenu.Box ? "" : count);
    }

    @Override
    protected void renderTips(GuiGraphics graphics, int mouseX, int mouseY) {
        super.renderTips(graphics, mouseX, mouseY);
        AssemblerRecipe chosen = menu.makePage() ? menu.chosen() : null;
        if (chosen == null || !menu.getCarried().isEmpty()) {
            return;
        }
        RecipeShelf.Cell cell = tileAt(mouseX, mouseY);
        if (cell != null) {
            graphics.renderComponentTooltip(font, tip(menu.recipes().get(cell.recipe()), missing(menu.recipes().get(cell.recipe()))), mouseX, mouseY);
        } else if (overPicture(mouseX, mouseY)) {
            graphics.renderComponentTooltip(font, finished() == 0 ? List.of(chosen.makes().getHoverName())
                    : List.of(chosen.makes().getHoverName(), make("take", finished()).copy().withStyle(ChatFormatting.GRAY)), mouseX, mouseY);
        } else if (hoveredSlot != null && !hoveredSlot.hasItem()) {
            for (int i = 0; i < chosen.takes().size(); i++) {
                if (within(mouseX, mouseY, BasicAssemblerMenu.boxX(chosen.takes().size(), i), BasicAssemblerMenu.boxY(i), 16, 16)) {
                    graphics.renderTooltip(font, chosen.takes().get(i).getHoverName(), mouseX, mouseY);
                }
            }
        }
    }

    /** The name of something it can make, and the project that is missing before it can. */
    static List<Component> tip(AssemblerRecipe recipe, @Nullable ResearchNode missing) {
        return missing == null ? List.of(recipe.makes().getHoverName())
                : List.of(recipe.makes().getHoverName(), text("research", Research.name(missing)).copy().withStyle(ChatFormatting.GOLD));
    }

    private boolean makeClicked(double mouseX, double mouseY) {
        RecipeShelf.Cell cell = tileAt(mouseX, mouseY);
        if (cell != null) {
            if (!menu.making()) {
                button(BasicAssemblerMenu.choose(cell.recipe()));
            }
            return true;
        }
        if (overPicture(mouseX, mouseY)) {
            if (finished() > 0) {
                button(BasicAssemblerMenu.TAKE);
            }
            return true;
        }
        if (overMake(mouseX, mouseY)) {
            if (menu.making()) {
                button(BasicAssemblerMenu.STOP);
            } else if (menu.chosen() != null && canMake(menu.chosen())) {
                button(BasicAssemblerMenu.MAKE);
            }
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (menu.makePage() && within(WrightsGuiScale.localX(mouseX, this.width), WrightsGuiScale.localY(mouseY, this.height), SHELF_X, SHELF_Y, SHELF_W + 2, SHELF_H)) {
            scroll -= (int) Math.round(scrollY * RecipeShelf.STEP);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    private static Component tier(int target) {
        return Component.translatable(WrightTier.nameKey(target));
    }

    private int seconds() {
        return (AssemblyPlan.ticks(node -> Research.has(minecraft.player, node)) + 19) / 20;
    }

    @Nullable
    private AssemblyText.Reason reason() {
        return BasicAssemblerBlockEntity.reason(menu.items(), minecraft.player);
    }

    private Component describe(AssemblyText.Reason reason, int target) {
        if (reason.key().equals(AssemblyText.NEED_WRIGHT)) {
            return Component.translatable(reason.key(), tier(reason.count()));
        }
        if (reason.slot() != null) {
            return Component.translatable(reason.key(), reason.count(), Component.translatable(reason.slot().fittedKey(target)));
        }
        if (reason.key().equals(AssemblyText.RESEARCH)) {
            ResearchNode node = AssemblyPlan.missingResearch(target,
                    AssemblyPlan.needs(BasicAssemblerBlockEntity.current(menu.items()), target), done -> Research.has(minecraft.player, done));
            return Component.translatable(reason.key(), node == null ? Component.empty() : Research.name(node));
        }
        return Component.translatable(reason.key());
    }

    private boolean over(double mouseX, double mouseY) {
        double x = mouseX - leftPos - BUTTON_X;
        double y = mouseY - topPos - BUTTON_Y;
        return x >= 0 && y >= 0 && x < BUTTON_W && y < BUTTON_H;
    }

    @Override
    protected boolean clicked(double mouseX, double mouseY, int button) {
        if (button != 0) {
            return false;
        }
        for (int i = 0; i < 2; i++) {
            if (overTab(i, mouseX, mouseY)) {
                show(i == 1);
                click();
                return true;
            }
        }
        if (menu.makePage()) {
            return makeClicked(mouseX, mouseY);
        }
        if (!over(mouseX, mouseY)) {
            return false;
        }
        if (menu.working() > 0) {
            button(BasicAssemblerMenu.STOP);
        } else if (reason() == null && !menu.making()) {
            button(BasicAssemblerMenu.START);
        }
        return true;
    }
}
