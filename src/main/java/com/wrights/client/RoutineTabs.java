package com.wrights.client;

import java.util.Locale;

import org.jetbrains.annotations.Nullable;

import net.minecraft.network.chat.Component;

import com.wrights.client.QuickEditLayout.Area;

/** The pages behind Routines on the front page, and the row of tabs each of them has. */
enum RoutineTabs {
    ALL, LOGISTICS, HARVEST, ORE_ORDERS;

    private static final int LEFT = 186;
    private static final int WIDE = 66;

    static Component title() {
        return Component.translatable("hud.wrights.main_routines");
    }

    private Component label() {
        return Component.translatable(switch (this) {
            case ALL -> "menu.wrights.routines_tab_all";
            case LOGISTICS -> "menu.wrights.logistics";
            case HARVEST -> "hud.wrights.mine_harvest";
            case ORE_ORDERS -> "menu.wrights.ore_orders";
        });
    }

    private MenuPage page() {
        return switch (this) {
            case ALL -> RoutinesPage.live();
            case LOGISTICS -> LogisticsPage.live();
            case HARVEST -> HarvestListPage.live();
            case ORE_ORDERS -> OreOrdersPage.live();
        };
    }

    /** Why no tool can be used now, or null. */
    @Nullable
    static Component toolLock() {
        net.minecraft.client.Minecraft game = net.minecraft.client.Minecraft.getInstance();
        return game == null || com.wrights.item.ControllerItem.isHeld(game.player) ? null : Component.translatable("menu.wrights.controller_needed");
    }

    /** The settings new harvests start with. */
    static ToolPage harvestTool() {
        return new ToolPage("routines", "harvest", HoldMenuTree::build, MainMenu::open);
    }

    static void add(MenuParts parts, RoutineTabs now, @Nullable MenuFrame frame) {
        add(parts, now, frame, false);
    }

    /** @param inside the page lies behind the list of that tab, so a click on the tab goes to the list */
    static void add(MenuParts parts, RoutineTabs now, @Nullable MenuFrame frame, boolean inside) {
        for (RoutineTabs tab : values()) {
            parts.button("tab/" + tab.name().toLowerCase(Locale.ROOT), new Area(LEFT + tab.ordinal() * (WIDE + 2), 13, WIDE, 16), tab.label(), tab == now, () -> {
                if (frame != null && (inside || tab != now)) {
                    frame.swap(tab.page());
                }
            }).lock(tab == LOGISTICS ? StorageTool.lockedWhy() : tab == HARVEST ? RoutinesPage.harvestLock() : tab == ORE_ORDERS ? OreOrderPage.locked() : null);
        }
    }
}
