package com.wrights.client;

import org.jetbrains.annotations.Nullable;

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
import com.wrights.research.Research;
import com.wrights.research.ResearchNode;

/** The Basic Assembler's screen, in the look of the hologram menus. */
public class BasicAssemblerScreen extends PixelContainerScreen<BasicAssemblerMenu> {
    private static final int BUTTON_X = 14;
    private static final int BUTTON_Y = 102;
    private static final int BUTTON_W = 168;
    private static final int BUTTON_H = 18;
    private static final int WARNING = 0xFFFFA62B;
    private static final int READY = 0xFF6BE38A;

    public BasicAssemblerScreen(BasicAssemblerMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.imageWidth = BasicAssemblerMenu.WIDTH;
        this.imageHeight = BasicAssemblerMenu.HEIGHT;
    }

    private static Component text(String key, Object... values) {
        return Component.translatable("screen.wrights.assembler_" + key, values);
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        HoloDraw draw = new HoloDraw(graphics);
        draw.framed(leftPos, topPos, imageWidth, imageHeight, 4, HoloStyle.PANEL_TOP, HoloStyle.PANEL_BOTTOM, HoloStyle.EDGE);
        for (Slot slot : menu.slots) {
            draw.framed(leftPos + slot.x - 1, topPos + slot.y - 1, 18, 18, 1, HoloStyle.PANEL_SOLID, HoloStyle.PANEL_SOLID,
                    slot.index == BasicAssemblerBlockEntity.RESULT ? HoloStyle.CYAN
                            : slot.index < BasicAssemblerBlockEntity.RESULT ? HoloStyle.EDGE : HoloStyle.INNER_EDGE);
        }
        draw.text(title, leftPos + 12, topPos + 8, imageWidth - 24, 1F, HoloStyle.TEXT);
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
        } else if (working) {
            line = text("working", menu.made() + 1, menu.made() + Math.max(1, enough), menu.secondsLeft());
        } else if (reason != null) {
            line = describe(reason, target);
        } else {
            line = text("ready", enough, tier(target), seconds());
        }
        draw.centered(line, leftPos + imageWidth / 2F, topPos + 91, imageWidth - 24, 0.85F,
                working && !waiting ? HoloStyle.LIGHT_CYAN : waiting || reason != null ? WARNING : READY);

        float x = leftPos + BUTTON_X;
        float y = topPos + BUTTON_Y;
        boolean usable = working || reason == null;
        draw.button(x, y, BUTTON_W, BUTTON_H, usable && !working, usable && over(mouseX, mouseY));
        if (working) {
            draw.rect(x + 3, y + 3, (BUTTON_W - 6) * menu.progress(), BUTTON_H - 6, HoloStyle.ON_FILL);
            draw.rect(x + 3, y + BUTTON_H - 5, (BUTTON_W - 6) * menu.progress(), 2, HoloStyle.CYAN);
            draw.graphics.flush();
        }
        draw.centered(text(working ? "stop" : "start"), x + BUTTON_W / 2F, y + 5, BUTTON_W - 10, 1F, usable ? HoloStyle.TEXT : HoloStyle.MUTED);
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
            ResearchNode node = BasicAssemblerBlockEntity.missingResearch(target,
                    AssemblyPlan.needs(BasicAssemblerBlockEntity.current(menu.items()), target), done -> Research.has(minecraft.player, done));
            return Component.translatable(reason.key(), node == null ? Component.empty() : Component.translatable(node.nameKey()));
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
        if (button != 0 || !over(mouseX, mouseY)) {
            return false;
        }
        if (menu.working() > 0) {
            button(BasicAssemblerMenu.STOP);
        } else if (reason() == null) {
            button(BasicAssemblerMenu.START);
        }
        return true;
    }
}
