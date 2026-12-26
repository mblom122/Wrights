package com.wrights.client;

import java.util.List;

import org.jetbrains.annotations.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import com.wrights.client.QuickEditLayout.Area;
import com.wrights.network.LogisticsPayloads;

/** The player's chests in the network, to pick one end of a route from. */
final class RouteChestPage implements MenuPage {
    private static final Area VIEW = new Area(24, 50, 426, 172);
    private static final int ROW = 22;

    private final RoutineWorld world;
    private final RouteDraft draft;
    private final boolean first;
    @Nullable
    private MenuFrame frame;
    private int scroll;

    /** @param first the end it goes from, and not the one it goes to */
    RouteChestPage(RoutineWorld world, RouteDraft draft, boolean first) {
        this.world = world;
        this.draft = draft;
        this.first = first;
    }

    @Override
    public Component title() {
        return Component.translatable(first ? "menu.wrights.route_from_title" : "menu.wrights.route_to_title");
    }

    @Override
    public void opened(MenuFrame frame) {
        this.frame = frame;
    }

    private void pick(@Nullable net.minecraft.core.GlobalPos at) {
        draft.end(first, at);
        if (frame != null) {
            frame.back();
        }
    }

    @Override
    public void parts(MenuParts parts) {
        parts.text(new Area(24, 37, 330, 9), Component.translatable(first ? "menu.wrights.route_from_about" : "menu.wrights.route_to_about"), 0.9F, HoloStyle.LIGHT_CYAN);
        LogisticsPayloads.View view = LogisticsPage.heard();
        List<LogisticsPayloads.Chest> chests = view == null ? List.of() : view.chests().stream().filter(chest -> !chest.pos().equals(first ? draft.to : draft.from)).toList();
        if (first) {
            parts.button("any", new Area(364, 27, 86, 20), Component.translatable("menu.wrights.route_any"), draft.any, () -> pick(null)).tip(Component.translatable("menu.wrights.route_any_tip"));
        }
        if (chests.isEmpty()) {
            parts.wrapped(new Area(100, 116, 280, 40), Component.translatable(view == null ? "menu.wrights.storage_asking" : "menu.wrights.logistics_few"), 1F, HoloStyle.MUTED);
            return;
        }
        int content = chests.size() * ROW - 2;
        scroll = Mth.clamp(scroll, 0, Math.max(0, content - VIEW.h()));
        parts.scroll(VIEW, content, scroll, ROW, value -> scroll = value);
        for (int i = scroll / ROW; i < chests.size() && i * ROW - scroll < VIEW.h(); i++) {
            LogisticsPayloads.Chest chest = chests.get(i);
            boolean on = chest.pos().equals(first ? draft.from : draft.to);
            Component role = Component.translatable(StorageTool.nameKey(chest.role()));
            Component away = world.place(chest.pos().pos(), chest.pos().dimension().location().toString());
            String name = chest.name().isBlank() ? role.getString() : chest.name();
            parts.add("chest/" + chest.pos().pos().toShortString(), new Area(VIEW.x(), VIEW.y() + i * ROW - scroll, VIEW.w() - 2, ROW - 2), (draw, at, hover) -> {
                draw.button(at.x(), at.y(), at.w(), at.h(), on, hover);
                draw.rect(at.x() + 2, at.y() + 3, 3, at.h() - 6, StorageTool.color(chest.role()));
                draw.text(draw.cut(name, 160, 1F), at.x() + 12, at.y() + 6, 160, 1F, HoloStyle.TEXT);
                draw.text(role, at.x() + 178, at.y() + 6, 56, 0.9F, StorageTool.color(chest.role()));
                draw.text(away, at.x() + 240, at.y() + 6, at.w() - 248, 0.9F, HoloStyle.LIGHT_CYAN);
            }).click(() -> pick(chest.pos()));
        }
        parts.clip(null);
    }
}
