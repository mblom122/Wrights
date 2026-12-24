package com.wrights.client;

import java.util.function.IntFunction;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.ItemStack;

import com.wrights.client.QuickEditLayout.Area;
import com.wrights.item.PortItems;
import com.wrights.item.PortModuleItem;
import com.wrights.item.PortUpgrades;

/** What lies round the item places of a port: the wells, what goes in them, and how the port gets its energy. */
final class PortBag {
    /**
     * @param item what is in a place of the port
     * @param place where a place of the port has its item
     * @param bag where the player's own items begin
     * @param room how wide the text about the energy may be
     * @param fusion what the Fusion Core does, or null when there is none
     */
    record Look(IntFunction<ItemStack> item, IntFunction<int[]> place, int[] bag, int stored, int capacity, int burnPercent, int burnSeconds, int room,
            @Nullable Component fusion) {
    }

    private PortBag() {
    }

    private static Component text(String key, Object... values) {
        return Component.translatable("screen.wrights.port_" + key, values);
    }

    private static MenuParts.Part well(MenuParts parts, int x, int y, boolean dim) {
        return parts.add("well", new Area(x - 1, y - 1, 18, 18), (draw, at, hover) -> draw.framed(at.x(), at.y(), at.w(), at.h(), 2, HoloStyle.PANEL_BOTTOM, HoloStyle.PANEL_SOLID,
                dim ? HoloStyle.INNER_EDGE : 0xFF17606C));
    }

    static void parts(MenuParts parts, Look look) {
        boolean burner = false;
        int[] first = look.place().apply(0);
        parts.text(new Area(first[0] - 1, first[1] - 12, 70, 8), text("modules"), 0.9F, HoloStyle.MUTED);
        for (int i = 0; i < PortItems.MODULE_SLOTS; i++) {
            int[] at = look.place().apply(i);
            well(parts, at[0], at[1], false).tip(text("module_tip").copy().append("\n").append(text("module_kinds")));
            burner |= look.item().apply(i).getItem() instanceof PortModuleItem module && module.kind() == PortModuleItem.Kind.FUEL;
        }
        int[] fuel = look.place().apply(PortItems.FUEL);
        MutableComponent about = text("fuel_tip").copy();
        parts.text(new Area(fuel[0] - 1, fuel[1] - 12, 34, 8), text("fuel"), 0.9F, HoloStyle.MUTED);
        well(parts, fuel[0], fuel[1], !burner).tip(burner ? about : about.append("\n").append(text("fuel_needs")));
        for (PortUpgrades.Kind kind : PortUpgrades.Kind.values()) {
            int[] at = look.place().apply(kind.slot());
            ItemStack stack = look.item().apply(kind.slot());
            int limit = UpgradeWells.limit(kind);
            MutableComponent tip = Component.empty();
            for (Component line : UpgradeWells.tooltip(kind, stack)) {
                tip.append(tip.getSiblings().isEmpty() ? "" : "\n").append(line);
            }
            if (kind.ordinal() == 0) {
                parts.text(new Area(at[0] - 1, at[1] - 12, 44, 8), text("upgrades"), 0.9F, HoloStyle.MUTED);
            }
            well(parts, at[0], at[1], limit == 0).tip(tip);
            parts.centered(new Area(at[0] - 2, at[1] + 19, 20, 8), Component.literal(UpgradeWells.count(stack, kind) + "/" + limit), 0.9F,
                    limit == 0 ? HoloStyle.MUTED : HoloStyle.LIGHT_CYAN);
        }
        int x = look.place().apply(PortUpgrades.Kind.BAYS.slot())[0] + 28;
        int room = look.room();
        parts.text(new Area(x, first[1] - 1, room, 9), look.fusion() != null ? look.fusion() : text("energy_amount", String.format(java.util.Locale.ROOT, "%,d", look.stored()),
                String.format(java.util.Locale.ROOT, "%,d", look.capacity())), 1F, HoloStyle.LIGHT_CYAN);
        parts.text(new Area(x, first[1] + 11, room, 9), !burner ? Component.empty() : look.burnPercent() > 0 ? text("burning", WrightsHud.clock(look.burnSeconds())) : text("burn_idle"), 1F,
                look.burnPercent() > 0 ? HangarView.AMBER : HoloStyle.MUTED);
        for (int row = 0; row < 4; row++) {
            for (int col = 0; col < 9; col++) {
                well(parts, look.bag()[0] + col * 18, look.bag()[1] + row * 18 + (row == 3 ? 4 : 0), true);
            }
        }
    }
}
