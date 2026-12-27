package com.wrights.client;

import java.util.List;
import java.util.function.Supplier;

import net.minecraft.network.chat.Component;

import com.wrights.WrightsClientConfig;
import com.wrights.client.QuickEditLayout.Area;
import com.wrights.client.ToolView.Category;
import com.wrights.drone.WrightTier;

/** Every setting of a tool, by category, with what it makes at the right. */
final class MorePage implements MenuPage {
    private static final Area SETTINGS = new Area(138, 38, 184, 182);
    private static final Area PANEL = new Area(334, 38, 122, 150);
    private static final Area RESET = new Area(334, 194, 122, 18);

    private final Supplier<ToolView> tool;
    private final MenuPreview preview = new MenuPreview();
    private Category category;
    private int scroll;

    MorePage(Supplier<ToolView> tool, Category category) {
        this.tool = tool;
        this.category = category;
    }

    @Override
    public String place() {
        return "more " + category;
    }

    @Override
    public Component title() {
        return Component.translatable("menu.wrights.tool_more");
    }

    @Override
    public Component backLabel() {
        return Component.translatable("menu.wrights.tool_simple");
    }

    @Override
    public Component corner() {
        return Component.translatable(tool.get().nameKey());
    }

    @Override
    public void tick() {
        if (tool.get().needs()) {
            MenuStock.tick();
        }
    }

    @Override
    public void released(double x, double y) {
        preview.released();
    }

    @Override
    public void parts(MenuParts parts) {
        ToolView view = tool.get();
        if (!view.more().containsKey(category)) {
            category = view.more().keySet().iterator().next();
        }
        int y = 38;
        for (Category entry : view.more().keySet()) {
            parts.button("category/" + entry, new Area(24, y, 92, 26), Component.translatable(entry.key()), entry == category, () -> {
                category = entry;
                scroll = 0;
            });
            y += 30;
        }
        parts.add("line", new Area(127, 38, 1, 182), (draw, at, hover) -> draw.rect(at.x(), at.y(), 1, at.h(), HoloStyle.INNER_EDGE));

        List<MenuSetting> settings = view.more().get(category);
        int content = MenuSetting.height(settings, SETTINGS.w()) + 2;
        scroll = Math.clamp(scroll, 0, Math.max(0, content - SETTINGS.h()));
        parts.scroll(SETTINGS, content, scroll, 20, next -> scroll = next);
        // Two down, so the frame round an open number is not cut off.
        MenuSetting.add(parts, settings, SETTINGS.x(), SETTINGS.y() + 2 - scroll, SETTINGS.w());
        parts.clip(null);

        preview.add(parts, new Area(PANEL.x(), PANEL.y(), PANEL.w(), 116), view);
        Component count = ToolPage.count(view);
        if (count != null) {
            parts.text(new Area(PANEL.x(), PANEL.y() + 121, PANEL.w(), 9), count, 0.9F, HoloStyle.TEXT);
        }
        if (view.more().containsKey(Category.CREW)) {
            int crew = Math.min(WrightsClientState.freeWrights(), WrightsClientConfig.droneCount());
            int best = WrightsClientState.bestFreeFabricator();
            int seconds = crew == 0 ? -1 : BlockNeed.seconds(view.blocks(), crew, DigCards.atOnce(best) / (double) WrightTier.restTicks(best));
            parts.text(new Area(PANEL.x(), PANEL.y() + 133, PANEL.w(), 9), seconds < 0 ? CrewCount.now().text()
                    : Component.translatable("menu.wrights.tool_time", WrightsHud.clock(seconds), crew), 0.9F, HoloStyle.LIGHT_CYAN);
        }
        Runnable reset = view.resets().get(category);
        parts.button("reset", RESET, Component.translatable("menu.wrights.tool_reset"), false, reset).tip(Component.translatable("menu.wrights.tool_reset_tip"));
    }
}
