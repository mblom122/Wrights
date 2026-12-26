package com.wrights.client;

import java.util.Locale;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import com.wrights.client.QuickEditLayout.Area;
import com.wrights.logistics.PortStorage.Choice;
import com.wrights.logistics.PortStorage.Look;
import com.wrights.logistics.PortStorage.Problem;

/** Where the player picks which storage a placed port uses. An option that cannot be used now can still be picked, and says what is missing. */
final class PortStoreView {
    private static final int ROW = 28;

    private PortStoreView() {
    }

    interface Pick {
        void pick(Choice choice);
    }

    private static Component text(String key) {
        return Component.translatable("screen.wrights.port_store_" + key);
    }

    static Component name(Choice choice) {
        return text(choice.id());
    }

    /** What keeps the port from using that storage, or null when nothing does. */
    @javax.annotation.Nullable
    static Component problem(Look look, Choice choice) {
        Problem problem = look.problem(choice);
        return problem == Problem.OK || problem == Problem.NOTHING ? null : text("needs_" + problem.name().toLowerCase(Locale.ROOT));
    }

    /** Lists the four options in {@code area}. */
    static void parts(MenuParts parts, Area area, Look look, boolean mine, Pick pick) {
        parts.text(new Area(area.x() + 10, area.y() + 8, 260, 10), text("title"), 1.25F, HoloStyle.TEXT);
        for (Choice choice : Choice.values()) {
            Component problem = problem(look, choice);
            boolean on = look.choice() == choice;
            Area row = new Area(area.x() + 10, area.y() + 30 + choice.ordinal() * (ROW + 2), area.w() - 20, ROW);
            Component about = problem != null ? problem : text(choice.id() + "_about");
            parts.add("store_" + choice.id(), row, (draw, at, hover) -> {
                draw.button(at.x(), at.y(), at.w(), at.h(), on, hover && mine);
                draw.text(name(choice), at.x() + 10, at.y() + 5, at.w() - 34, 1F, HoloStyle.TEXT);
                draw.text(about, at.x() + 10, at.y() + 16, at.w() - 34, 1F, problem != null ? HangarView.AMBER : HoloStyle.MUTED);
                if (on) {
                    draw.tick(at.x() + at.w() - 16, at.y() + at.h() / 2F - 3, HoloStyle.LIGHT_CYAN);
                }
            }).click(() -> pick.pick(choice)).tip(text(choice.id() + "_tip")).lock(mine ? null : Component.translatable("screen.wrights.port_not_yours"));
        }
    }

    /** The button among the tools of the port. */
    static void tool(MenuParts parts, int x, int y, int wide, Look look, Runnable open) {
        Component problem = problem(look, look.choice());
        HangarView.tool(parts, x, y, wide, "store", false, open, (draw, at) -> {
            draw.item(new ItemStack(Items.BARREL), at.x() + at.w() / 2F, at.y() + at.h() / 2F, 14);
            if (problem != null) {
                MenuParts.overItems(draw, () -> draw.rect(at.x() + at.w() - 6, at.y() + 3, 3, 3, HangarView.AMBER));
            }
        }).tip(Component.translatable("screen.wrights.port_store_tip", name(look.choice())).append(problem == null ? Component.empty() : Component.literal("\n").append(problem)));
    }

    /** The two lines in the corner of the port, when it does not use its chest. */
    static void line(MenuParts parts, Area area, Look look, Runnable open) {
        Component problem = problem(look, look.choice());
        HangarView.right(parts, new Area(area.x(), area.y() - 1, area.w(), 10), look.choice() == Choice.NONE ? text("none_line") : name(look.choice()), problem == null ? HoloStyle.LIGHT_CYAN : HangarView.AMBER)
                .click(open).tip(text(look.choice().id() + "_tip"));
        HangarView.right(parts, new Area(area.x(), area.y() + 9, area.w(), 10), problem == null ? text(look.choice().id() + "_short") : problem, problem == null ? HoloStyle.MUTED : HangarView.AMBER)
                .click(open).tip(text(look.choice().id() + "_tip"));
    }
}
