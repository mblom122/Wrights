package com.wrights.client;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.jetbrains.annotations.Nullable;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.WrightsClientConfig;
import com.wrights.blueprint.ShapeMaterials;
import com.wrights.blueprint.ShapeSupply;
import com.wrights.item.FreeWork;
import com.wrights.network.BlueprintPayloads;

/** Whether there are blocks enough for what the menu shows. The server counts them, since only it sees every chest. */
public final class MenuStock {
    private static final int ASK_TICKS = 20;

    private static final Map<Item, Long> COUNTS = new HashMap<>();
    private static List<Item> asked = List.of();
    private static int wait;

    private MenuStock() {
    }

    /** Called each tick a page that shows it is open. */
    static void tick() {
        List<Item> items = WrightsClientConfig.shapeMaterials().stream().map(ShapeMaterials.Entry::item).toList();
        if (--wait > 0 && items.equals(asked)) {
            return;
        }
        wait = ASK_TICKS;
        asked = items;
        if (!items.isEmpty()) {
            PacketDistributor.sendToServer(new BlueprintPayloads.StockRequest(items.stream().map(Item::getId).toList(), ShapeSupply.encode(WrightsClientConfig.shapeSupplyOrder())));
        }
    }

    /** What was known may be old; ask again at once. */
    static void forget() {
        COUNTS.clear();
        wait = 0;
    }

    public static void received(BlueprintPayloads.Stock stock) {
        COUNTS.clear();
        for (BlueprintPayloads.StockLine line : stock.lines()) {
            COUNTS.put(Item.byId(line.itemId()), line.count());
        }
    }

    /** The line that says whether there is enough, or null when there is nothing to say yet. */
    @Nullable
    static Component line(long blocks) {
        List<ShapeMaterials.Entry> entries = ShapeMaterials.placeable(WrightsClientConfig.shapeMaterials());
        if (entries.isEmpty()) {
            return Component.translatable("menu.wrights.shape_materials_empty").withStyle(ChatFormatting.RED);
        }
        boolean free = Minecraft.getInstance() != null && FreeWork.of(Minecraft.getInstance().player);
        BlockNeed<Item> need = BlockNeed.of(entries.stream().map(entry -> new BlockNeed.Part<>(entry.item(), entry.weight())).toList(), WrightsClientConfig.shapeFillMode(), blocks);
        if (!free && !COUNTS.keySet().containsAll(need.counts().keySet())) {
            return null;
        }
        return line(blocks, free ? new BlockNeed.Missing<>(0, null) : need.missing(item -> COUNTS.getOrDefault(item, 0L)));
    }

    static Component line(long blocks, BlockNeed.Missing<Item> missing) {
        if (missing.blocks() == 0) {
            return Component.translatable("menu.wrights.tool_enough", WrightsUi.count(blocks)).withColor(MenuParts.GOOD & 0xFFFFFF);
        }
        String count = WrightsUi.count(missing.blocks());
        return (missing.only() == null ? Component.translatable("menu.wrights.tool_need", count)
                : Component.translatable("menu.wrights.tool_need_one", count, missing.only().getDefaultInstance().getHoverName())).withColor(MenuParts.BAD & 0xFFFFFF);
    }
}
