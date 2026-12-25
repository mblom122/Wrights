package com.wrights.client;

import java.util.ArrayList;
import java.util.List;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.client.QuickEditLayout.Area;
import com.wrights.network.OrePayloads;
import com.wrights.ore.OreKind;
import com.wrights.ore.OreLens;

/** The ores to look for, as a row of small buttons: All signals, each ore the player can tell apart, and a locked one for each lens they lack. */
final class OreChips {
    static final int H = 13;
    static final int GAP = 3;
    private static final int SQUARE = 6;
    private static final OrePayloads.Sight NOTHING = new OrePayloads.Sight(false, 0, 0, List.of(), List.of());
    /** What the server said last. */
    private static OrePayloads.Sight sight = NOTHING;

    /** @param kind the ore, or empty for All signals and for a locked one */
    record Chip(String id, String kind, Component name, int color, boolean on, @Nullable Component lock) {
        /** Square, name and what is around them. */
        int width(int name) {
            return name + (color == 0 && lock == null ? 10 : 20);
        }

        void pick() {
            PacketDistributor.sendToServer(new OrePayloads.Pick(kind));
        }

        void draw(HoloDraw draw, Area at, boolean hover) {
            draw.button(at.x(), at.y(), at.w(), at.h(), on, hover && lock == null);
            int side = 0;
            if (lock != null) {
                draw.lock(at.x() + 4, at.y() + at.h() / 2F - 4);
                side = 10;
            } else if (color != 0) {
                draw.rect(at.x() + 5, at.y() + (at.h() - SQUARE) / 2F, SQUARE, SQUARE, 0xFF000000 | color);
                side = 10;
            }
            draw.centered(name, at.x() + (at.w() + side) / 2F, at.y() + at.h() / 2F - 4, at.w() - side - 6, 1F, lock != null ? HoloStyle.MUTED : HoloStyle.TEXT);
        }
    }

    private OreChips() {
    }

    static void accept(OrePayloads.Sight payload) {
        sight = payload;
        if (Minecraft.getInstance() != null && Minecraft.getInstance().screen instanceof MineTweakScreen screen) {
            screen.changed();
        }
    }

    static void reset() {
        sight = NOTHING;
    }

    /** The lenses fitted, 0 to 4. */
    static int level() {
        return sight.level();
    }

    /** How many kinds can be picked at once. */
    static int most() {
        return sight.most();
    }

    /** The kinds that have a name for the player, in the order to show. */
    static List<String> known() {
        return sight.known();
    }

    static List<String> picks() {
        return sight.picks();
    }

    /** Whether there is a filter to show: Ore Ping has none. */
    static boolean ready() {
        return sight.scanner();
    }

    static List<Chip> chips() {
        List<Chip> chips = new ArrayList<>();
        chips.add(new Chip("ore/all", "", Component.translatable("menu.wrights.ore_all"), 0, sight.picks().isEmpty(), null));
        for (String kind : sight.known()) {
            chips.add(new Chip("ore/" + kind, kind, OreKind.name(kind), OreKind.color(kind), sight.picks().contains(kind), null));
        }
        for (int level = sight.level() + 1; OreLens.at(level) != null; level++) {
            OreLens lens = OreLens.at(level);
            chips.add(new Chip("ore/locked_" + lens.id(), "", Component.translatable("menu.wrights.ore_locked"), 0, false,
                    Component.translatable("menu.wrights.ore_locked_tip", Component.translatable(lens.nameKey()))));
        }
        return chips;
    }

    /** "1 of 1 kinds picked". */
    static Component count() {
        return sight.most() == 0 ? Component.translatable("menu.wrights.ore_no_lens")
                : sight.most() == Integer.MAX_VALUE ? Component.translatable("menu.wrights.ore_picked_any", sight.picks().size())
                : Component.translatable("menu.wrights.ore_picked", sight.picks().size(), sight.most());
    }

    /** The places of things that wide, put in lines from left to right. Each line has at least one. */
    static List<List<Integer>> lines(int[] widths, int room, int gap) {
        List<List<Integer>> lines = new ArrayList<>();
        int used = 0;
        for (int i = 0; i < widths.length; i++) {
            if (lines.isEmpty() || used + gap + widths[i] > room) {
                lines.add(new ArrayList<>());
                used = widths[i];
            } else {
                used += gap + widths[i];
            }
            lines.getLast().add(i);
        }
        return lines;
    }
}
