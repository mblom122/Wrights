package com.wrights.client;

import java.util.Comparator;
import java.util.List;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.client.QuickEditLayout.Area;
import com.wrights.item.FreeWork;
import com.wrights.network.BlueprintPayloads;

/** The blocks in the linked network, and how many of them the player carries. */
final class StockPage implements MenuPage {
    private static final Area LIST = new Area(24, 62, 426, 160);
    private static final int ROW = 19;
    static final int ASK_TICKS = 40;

    private static int scroll;

    @Nullable
    private MenuFrame frame;
    private int wait;

    @Override
    public String place() {
        return "stock";
    }

    @Override
    public Component title() {
        return WrightsTabs.title();
    }

    @Override
    public void opened(MenuFrame frame) {
        this.frame = frame;
    }

    @Override
    public void tick() {
        if (--wait <= 0) {
            wait = ASK_TICKS;
            PacketDistributor.sendToServer(new BlueprintPayloads.DigitalInfoRequest());
        }
    }

    /** In store first, then what can be crafted. */
    private static int rank(BlueprintPayloads.DigitalInfoLine line) {
        return line.stock() > 0 ? 0 : line.craftable() ? 1 : 2;
    }

    @Override
    public void parts(MenuParts parts) {
        WrightsTabs.add(parts, WrightsTabs.STOCK, frame);
        boolean live = WrightsClientState.digitalBound && WrightsClientState.digitalOnline;
        List<BlueprintPayloads.DigitalInfoLine> lines = !live ? List.of() : WrightsClientState.digitalLines.stream().filter(line -> Item.byId(line.itemId()) != Items.AIR)
                .sorted(Comparator.comparingInt(StockPage::rank).thenComparing(Comparator.comparingLong(BlueprintPayloads.DigitalInfoLine::stock).reversed())).toList();
        if (lines.isEmpty()) {
            parts.wrapped(new Area(100, 116, 280, 40), Component.translatable(!WrightsClientState.digitalBound ? "menu.wrights.stock_no_network"
                    : !WrightsClientState.digitalOnline ? LinkPage.advice(WrightsClientState.digitalTrouble) : "menu.wrights.digital_items_empty"), 1F, HoloStyle.MUTED);
            return;
        }
        long kinds = lines.stream().filter(line -> line.stock() > 0).count();
        long stored = lines.stream().mapToLong(BlueprintPayloads.DigitalInfoLine::stock).sum();
        long crafts = lines.stream().filter(BlueprintPayloads.DigitalInfoLine::craftable).count();
        parts.text(new Area(24, 38, 426, 9), Component.translatable("menu.wrights.stock_line", kinds, WrightsUi.count(stored), crafts), 0.9F, HoloStyle.LIGHT_CYAN);
        parts.text(new Area(250, 51, 60, 9), Component.translatable("menu.wrights.info_you"), 0.85F, HoloStyle.MUTED);
        parts.text(new Area(314, 51, 60, 9), Component.translatable("menu.wrights.info_net"), 0.85F, HoloStyle.MUTED);
        int content = lines.size() * ROW - 2;
        scroll = Mth.clamp(scroll, 0, Math.max(0, content - LIST.h()));
        parts.scroll(LIST, content, scroll, ROW, value -> scroll = value);
        boolean free = FreeWork.of(Minecraft.getInstance().player);
        for (int i = scroll / ROW; i < lines.size() && i * ROW - scroll < LIST.h(); i++) {
            BlueprintPayloads.DigitalInfoLine line = lines.get(i);
            Item item = Item.byId(line.itemId());
            int have = JobText.carried(item);
            parts.add("item/" + i, new Area(LIST.x(), LIST.y() + i * ROW - scroll, LIST.w() - 2, ROW - 2), (draw, at, hover) -> {
                draw.framed(at.x(), at.y(), at.w(), at.h(), 2, HoloStyle.PANEL_TOP, HoloStyle.PANEL_BOTTOM, HoloStyle.INNER_EDGE);
                draw.item(item.getDefaultInstance(), at.x() + 11, at.y() + 8, 14);
                draw.text(item.getDefaultInstance().getHoverName(), at.x() + 24, at.y() + 5, 196, 0.9F, HoloStyle.TEXT);
                draw.text(Component.literal(free ? "\u221e" : WrightsUi.count(have)), 250, at.y() + 5, 60, 0.9F, have > 0 || free ? HoloStyle.TEXT : HoloStyle.MUTED);
                draw.text(Component.literal(WrightsUi.count(line.stock())), 314, at.y() + 5, 60, 0.9F, line.stock() > 0 ? HoloStyle.TEXT : HoloStyle.MUTED);
                draw.text(Component.translatable(line.craftable() ? "menu.wrights.stock_crafts" : line.stock() > 0 ? "menu.wrights.info_stored" : "menu.wrights.info_empty_chip"), 378, at.y() + 5, 66, 0.85F,
                        line.craftable() ? MenuParts.GOOD : HoloStyle.LIGHT_CYAN);
            });
        }
        parts.clip(null);
    }
}
