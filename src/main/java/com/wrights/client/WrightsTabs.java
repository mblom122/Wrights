package com.wrights.client;

import java.util.Locale;

import org.jetbrains.annotations.Nullable;

import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.client.QuickEditLayout.Area;

/** The pages behind Wrights on the front page, and the row of tabs each of them has. */
enum WrightsTabs {
    INFO(36), WHO(76), TABLE(40), STOCK(40), LINK(36);

    private static final int LEFT = 220;
    private static final int GAP = 2;

    private final int wide;

    WrightsTabs(int wide) {
        this.wide = wide;
    }

    static Component title() {
        return Component.translatable("menu.wrights.jobs_title");
    }

    private Component label() {
        return Component.translatable("menu.wrights.wrights_tab_" + name().toLowerCase(Locale.ROOT));
    }

    private MenuPage page() {
        return switch (this) {
            case INFO -> CrewPage.live(CrewPage.View.WRIGHTS);
            case WHO -> CrewPage.live(CrewPage.View.JOBS);
            case TABLE -> CrewPage.live(CrewPage.View.TABLE);
            case STOCK -> new StockPage();
            case LINK -> new LinkPage(PacketDistributor::sendToServer, PlanActions::holds);
        };
    }

    static void add(MenuParts parts, WrightsTabs now, @Nullable MenuFrame frame) {
        int x = LEFT;
        for (WrightsTabs tab : values()) {
            parts.button("tab/" + tab.name().toLowerCase(Locale.ROOT), new Area(x, 13, tab.wide, 16), tab.label(), tab == now, () -> {
                if (frame != null && tab != now) {
                    frame.swap(tab.page());
                }
            });
            x += tab.wide + GAP;
        }
    }
}
