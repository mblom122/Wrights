package com.wrights.client;

import java.util.Locale;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.client.QuickEditLayout.Area;

/** The two pages under Ports, and the tabs over them. */
enum PortTabs {
    LIST, MAP;

    private static final int LEFT = 176;
    private static final int WIDE = 82;

    /** A placed port to open the other page on. */
    record Chosen(String dimension, BlockPos pos) {
    }

    private MenuPage page(@Nullable Chosen port) {
        return this == MAP ? PortMapPage.live(port) : new HangarPage(HangarPage::live, PacketDistributor::sendToServer, PlanActions::carries).on(port);
    }

    static void open(@Nullable MenuFrame frame, PortTabs tab, @Nullable Chosen port) {
        if (frame != null) {
            frame.swap(tab.page(port));
        }
    }

    static void add(MenuParts parts, PortTabs now, @Nullable MenuFrame frame, @Nullable Chosen port) {
        for (PortTabs tab : values()) {
            String name = tab.name().toLowerCase(Locale.ROOT);
            parts.button("tab/" + name, new Area(LEFT + tab.ordinal() * (WIDE + 2), 12, WIDE, 20), Component.translatable("menu.wrights.ports_" + name), tab == now, () -> {
                if (tab != now) {
                    open(frame, tab, port);
                }
            });
        }
    }
}
