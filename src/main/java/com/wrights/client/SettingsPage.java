package com.wrights.client;

import java.util.List;
import java.util.function.LongSupplier;

import net.minecraft.network.chat.Component;

import com.wrights.client.QuickEditLayout.Area;
import com.wrights.client.SettingsViews.Category;

/** Everything the player can set up, by category. "Back to normal" resets the category that is shown. */
final class SettingsPage implements MenuPage {
    private static final Area LEFT = new Area(138, 38, 152, 184);
    private static final Area RIGHT = new Area(302, 38, 148, 184);
    private static final Area RESET = new Area(334, 229, 122, 20);
    /** The second click on "Back to normal" has to come within this time. */
    static final int SURE = 4000;

    private final SettingsViews views;
    private final LongSupplier clock;
    private Category category;
    private int left;
    private int right;
    private long asked = -SURE;

    SettingsPage(SettingsViews views, LongSupplier clock, Category category) {
        this.views = views;
        this.clock = clock;
        this.category = category;
    }

    @Override
    public String place() {
        return "settings " + category;
    }

    @Override
    public Component title() {
        return Component.translatable("menu.wrights.front_settings");
    }

    @Override
    public Component corner() {
        return Component.translatable(category.key());
    }

    @Override
    public void opened(MenuFrame frame) {
        views.say = frame::say;
    }

    @Override
    public void parts(MenuParts parts) {
        int y = 38;
        for (Category entry : Category.values()) {
            parts.button("category/" + entry, new Area(24, y, 104, 26), Component.translatable(entry.key()), entry == category, () -> {
                category = entry;
                left = right = 0;
                asked = -SURE;
            });
            y += 30;
        }
        parts.add("line", new Area(132, 38, 1, 182), (draw, at, hover) -> draw.rect(at.x(), at.y(), 1, at.h(), HoloStyle.INNER_EDGE));
        SettingsViews.View view = views.view(category);
        left = column(parts, LEFT, view.left(), left, next -> left = next);
        right = column(parts, RIGHT, view.right(), right, next -> right = next);
        if (view.reset() != null) {
            boolean sure = sure();
            parts.button("reset", RESET, Component.translatable(sure ? "menu.wrights.set_reset_sure" : "menu.wrights.set_reset"), sure, () -> {
                if (sure()) {
                    view.reset().run();
                    asked = -SURE;
                } else {
                    asked = clock.getAsLong();
                }
            }).tip(Component.translatable("menu.wrights.tool_reset_tip"));
        }
    }

    private boolean sure() {
        return clock.getAsLong() - asked < SURE;
    }

    private static int column(MenuParts parts, Area area, List<MenuSetting> settings, int scroll, java.util.function.IntConsumer set) {
        int content = MenuSetting.height(settings, area.w()) + 2;
        int now = Math.clamp(scroll, 0, Math.max(0, content - area.h()));
        parts.scroll(area, content, now, 20, set);
        MenuSetting.add(parts, settings, area.x(), area.y() + 2 - now, area.w());
        parts.clip(null);
        return now;
    }
}
