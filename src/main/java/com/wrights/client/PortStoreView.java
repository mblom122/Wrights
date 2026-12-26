package com.wrights.client;

import java.util.Locale;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import com.wrights.client.QuickEditLayout.Area;
import com.wrights.logistics.PortStorage.Choice;
import com.wrights.logistics.PortStorage.Look;
import com.wrights.logistics.PortStorage.Place;
import com.wrights.logistics.PortStorage.Problem;

/** Where the player ticks which storage a placed port uses. A place that cannot be used now can still be ticked, and says what is missing. */
final class PortStoreView {
    private static final int ROW = 28;

    private PortStoreView() {
    }

    interface Pick {
        void pick(Place place, boolean on);
    }

    private static Component text(String key) {
        return Component.translatable("screen.wrights.port_store_" + key);
    }

    static Component name(Choice choice) {
        return text(choice.id());
    }

    /** What to say of that problem, or null when nothing is wrong. */
    @javax.annotation.Nullable
    static Component problem(Problem problem) {
        return problem == Problem.OK ? null : text("needs_" + problem.name().toLowerCase(Locale.ROOT));
    }

    /** There is no such place yet, so its row is grey. Something that is there and does not work is amber. */
    static boolean absent(Problem problem) {
        return problem == Problem.NO_CHEST || problem == Problem.NO_NETWORK || problem == Problem.NO_NET_CHEST;
    }

    /** What the ticks together come to: the line under them. */
    static Component sum(Look look) {
        return text(look.choice() == Choice.NONE ? "sum_none" : look.now() != Problem.OK ? "sum_waits" : look.choice().bag() ? "sum_bag" : "sum_only");
    }

    /** Lists the three places in {@code area}, each with a box to tick. */
    static void parts(MenuParts parts, Area area, Look look, boolean mine, Pick pick) {
        parts.text(new Area(area.x() + 10, area.y() + 8, 260, 10), text("title"), 1.25F, HoloStyle.TEXT);
        for (Place place : Place.values()) {
            Problem problem = look.problem(place);
            Component says = problem(problem);
            boolean absent = absent(problem);
            boolean on = look.choice().has(place);
            Area row = new Area(area.x() + 10, area.y() + 28 + place.ordinal() * (ROW + 4), area.w() - 20, ROW);
            Component about = says != null ? says : text(place.id() + "_about");
            parts.add("store_" + place.id(), row, (draw, at, hover) -> {
                draw.button(at.x(), at.y(), at.w(), at.h(), on && !absent, hover && mine);
                HangarView.markBox(draw, new Area(at.x() + 8, at.y() + 9, 10, 10), on);
                draw.text(text(place.id()), at.x() + 26, at.y() + 5, at.w() - 34, 1F, absent ? HoloStyle.MUTED : HoloStyle.TEXT);
                draw.text(about, at.x() + 26, at.y() + 16, at.w() - 34, 1F, says != null && !absent && on ? HangarView.AMBER : HoloStyle.MUTED);
            }).click(() -> pick.pick(place, !on)).tip(text(place.id() + "_tip")).lock(mine ? null : Component.translatable("screen.wrights.port_not_yours"));
        }
        parts.wrapped(new Area(area.x() + 10, area.y() + 128, area.w() - 20, 20), sum(look), 1F, look.now() == Problem.OK ? HoloStyle.MUTED : HangarView.AMBER);
    }

    /** The button among the tools of the port. */
    static void tool(MenuParts parts, int x, int y, int wide, Look look, Runnable open) {
        Component problem = problem(look.now());
        HangarView.tool(parts, x, y, wide, "store", false, open, (draw, at) -> {
            draw.item(new ItemStack(Items.BARREL), at.x() + at.w() / 2F, at.y() + at.h() / 2F, 14);
            if (problem != null) {
                MenuParts.overItems(draw, () -> draw.rect(at.x() + at.w() - 6, at.y() + 3, 3, 3, HangarView.AMBER));
            }
        }).tip(Component.translatable("screen.wrights.port_store_tip", name(look.choice())).append(problem == null ? Component.empty() : Component.literal("\n").append(problem)));
    }

    /** The two lines in the corner of the port, when it does not use its chest. */
    static void line(MenuParts parts, Area area, Look look, Runnable open) {
        Component problem = problem(look.now());
        HangarView.right(parts, new Area(area.x(), area.y() - 1, area.w(), 10), name(look.choice()), problem == null ? HoloStyle.LIGHT_CYAN : HangarView.AMBER)
                .click(open).tip(sum(look));
        HangarView.right(parts, new Area(area.x(), area.y() + 9, area.w(), 10), problem == null ? text("unchosen") : problem, problem == null ? HoloStyle.MUTED : HangarView.AMBER)
                .click(open).tip(sum(look));
    }
}
