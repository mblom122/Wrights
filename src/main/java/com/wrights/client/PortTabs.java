package com.wrights.client;

import java.util.Locale;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.client.QuickEditLayout.Area;
import com.wrights.platform.Ids;

/** The two pages under Ports, and the tabs over them. */
enum PortTabs {
    LIST, MAP;

    private static final int LEFT = 176;
    private static final int WIDE = 82;

    /** A placed port to open the other page on. */
    record Chosen(String dimension, BlockPos pos) {
    }

    @Nullable
    private static net.minecraft.client.multiplayer.ClientLevel level() {
        var game = net.minecraft.client.Minecraft.getInstance();
        return game == null ? null : game.level;
    }

    /** Whether the player's game has that port here, so that its screen can be opened. */
    static boolean sees(BlockPos port) {
        var level = level();
        return level != null && level.getBlockEntity(port) instanceof com.wrights.block.WrightportBlockEntity;
    }

    /** Whether the player's game can see that place, and there is no port any more. */
    static boolean gone(net.minecraft.core.GlobalPos port) {
        var level = level();
        return level != null && level.dimension().equals(port.dimension()) && level.isLoaded(port.pos()) && !sees(port.pos());
    }

    /** Why the screen of that placed port cannot be opened from here, or null. Swapped in tests. */
    static java.util.function.Function<Chosen, Component> lock = port -> {
        var level = level();
        return lock(level != null && Ids.of(level.dimension()).toString().equals(port.dimension()), sees(port.pos()));
    };

    /** @param here it is in the dimension the player is in, @param seen see {@link #sees} */
    @Nullable
    static Component lock(boolean here, boolean seen) {
        return here && seen ? null : Component.translatable(here ? "menu.wrights.port_map_open_far" : "menu.wrights.port_map_elsewhere");
    }

    /** The bright button that opens the whole screen of a port. */
    static MenuPage.Action opens(@Nullable Component lock, Runnable run) {
        return new MenuPage.Action(Component.translatable("menu.wrights.port_map_open"), lock, run);
    }

    MenuPage page(@Nullable Chosen port) {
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
