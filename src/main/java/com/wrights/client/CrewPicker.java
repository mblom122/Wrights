package com.wrights.client;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import org.jetbrains.annotations.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import com.wrights.client.CrewWrights.Member;
import com.wrights.client.QuickEditLayout.Area;
import com.wrights.crew.CrewChoice;
import com.wrights.crew.CrewChoice.Mode;
import com.wrights.crew.CrewChoice.Part;

/** Everyone, these first or only these, the wrights to click, and what comes of it. For a kind of job or for one job. */
final class CrewPicker {
    static final int CARD_W = 62;
    static final int CARD_H = 52;
    private static final int STEP_X = CARD_W + 4;
    private static final int STEP_Y = CARD_H + 4;
    private int scroll;

    /** Back to the top, for another job. */
    void reset() {
        scroll = 0;
    }

    /** @param lock why nothing can be changed now, or null */
    void parts(MenuParts parts, Area at, CrewChoice now, Consumer<CrewChoice> set, @Nullable Component lock) {
        int third = (at.w() - 8) / 3;
        for (Mode mode : Mode.values()) {
            String key = mode.name().toLowerCase(java.util.Locale.ROOT);
            parts.button("mode/" + key, new Area(at.x() + mode.ordinal() * (third + 4), at.y(), third, 18), Component.translatable("menu.wrights.crew_mode_" + key), now.mode() == mode,
                    () -> set.accept(now.withMode(mode))).lock(lock).tip(Component.translatable("menu.wrights.crew_mode_" + key + "_tip"));
        }
        Component comes = outcome(now);
        parts.wrapped(new Area(at.x(), at.y() + at.h() - 20, at.w(), 20), comes, 0.9F, now.mode() != Mode.EVERYONE && now.works() == Mode.EVERYONE ? HoloStyle.TEXT : HoloStyle.LIGHT_CYAN).tip(comes);
        Set<UUID> also = new LinkedHashSet<>(now.chosen());
        also.addAll(now.never());
        List<Member> members = CrewWrights.all(also);
        Area view = new Area(at.x(), at.y() + 23, at.w(), at.h() - 46);
        if (members.isEmpty()) {
            parts.centered(new Area(view.x(), view.y() + view.h() / 2 - 5, view.w(), 10), Component.translatable("menu.wrights.front_none"), 1F, HoloStyle.MUTED);
            return;
        }
        int columns = Math.max(1, (view.w() + 2) / STEP_X);
        int content = Math.ceilDiv(members.size(), columns) * STEP_Y - 4;
        scroll = Mth.clamp(scroll, 0, Math.max(0, content - view.h()));
        parts.scroll(view, content, scroll, STEP_Y / 2, value -> scroll = value);
        for (int i = 0; i < members.size(); i++) {
            Member member = members.get(i);
            int y = view.y() + i / columns * STEP_Y - scroll;
            if (y + CARD_H > view.y() && y < view.y() + view.h()) {
                card(parts, new Area(view.x() + i % columns * STEP_X, y, CARD_W, CARD_H), member, now, () -> set.accept(clicked(now, member.id())), lock);
            }
        }
        parts.clip(null);
    }

    /** A click puts a wright in or out. With everyone going there is nothing to be in, so then it goes first. */
    static CrewChoice clicked(CrewChoice now, UUID wright) {
        if (now.never().contains(wright)) {
            return now.withPart(wright, Part.HELP);
        }
        if (now.mode() == Mode.EVERYONE) {
            // Old picks that have been lying unseen do not come along.
            return new CrewChoice(Mode.FIRST, Set.of(wright), now.never(), now.ask());
        }
        return now.toggle(wright);
    }

    private static void card(MenuParts parts, Area area, Member member, CrewChoice now, Runnable click, @Nullable Component lock) {
        Part part = now.part(member.id());
        boolean in = part == Part.FIRST || part == Part.ONLY;
        Component tip = member.name().copy().append("\n").append(Component.translatable(partKey(part)));
        if (member.parts() != null) {
            tip = tip.copy().append("\n").append(com.wrights.drone.WrightTier.called(member.parts().chassis()));
        }
        if (!member.here()) {
            tip = tip.copy().append("\n").append(Component.translatable("menu.wrights.crew_away"));
        }
        parts.add("pick/" + member.id(), area, (draw, at, hover) -> {
            draw.button(at.x(), at.y(), at.w(), at.h(), in, hover);
            face(draw, member, at.x() + at.w() / 2F, at.y() + 19, 34);
            MenuParts.overItems(draw, () -> {
                draw.name(member.name().getString(), new Area(at.x() + 3, at.y() + at.h() - 18, at.w() - 6, 16), 0.85F, true, part == Part.NEVER ? HoloStyle.MUTED : HoloStyle.TEXT);
                if (part != Part.HELP) {
                    mark(draw, part, at.x() + at.w() - 11, at.y() + 4);
                }
            });
        }).click(click).tip(tip).lock(lock);
    }

    /** The wright itself, or its outline when it is not nearby. */
    static void face(HoloDraw draw, Member member, float x, float y, float size) {
        if (member.here()) {
            WrightPicture.live(draw, member.parts(), x, y, size);
        } else {
            WrightPicture.ghost(draw, com.wrights.drone.Loadout.SCOUT, x, y, size, 0x5022E0F2);
        }
    }

    /** A star, a padlock or a cross, eight wide. */
    static void mark(HoloDraw draw, Part part, float x, float y) {
        switch (part) {
            case FIRST -> star(draw, x + 4, y + 4, 4.5F, 0xFFFFC83D);
            case ONLY -> draw.lock(x, y);
            case NEVER -> {
                draw.line(x + 1, y + 1, x + 7, y + 7, 1.6F, MenuParts.BAD);
                draw.line(x + 7, y + 1, x + 1, y + 7, 1.6F, MenuParts.BAD);
            }
            default -> {
            }
        }
    }

    private static void star(HoloDraw draw, float x, float y, float r, int color) {
        for (int i = 0; i < 5; i++) {
            double tip = Math.PI * 2 * i / 5 - Math.PI / 2;
            float in = r * 0.42F;
            draw.face(x, y, x + in * (float) Math.cos(tip - Math.PI / 5), y + in * (float) Math.sin(tip - Math.PI / 5), x + r * (float) Math.cos(tip), y + r * (float) Math.sin(tip),
                    x + in * (float) Math.cos(tip + Math.PI / 5), y + in * (float) Math.sin(tip + Math.PI / 5), color);
        }
    }

    static String partKey(Part part) {
        return "menu.wrights.crew_part_" + part.name().toLowerCase(java.util.Locale.ROOT);
    }

    private static List<Component> names(CrewChoice choice) {
        List<Component> names = new ArrayList<>();
        for (Member member : CrewWrights.all(choice.chosen())) {
            if (choice.first(member.id())) {
                names.add(member.name());
            }
        }
        return names;
    }

    /** What happens with this choice, in one line or two. */
    static Component outcome(CrewChoice choice) {
        if (choice.mode() == Mode.EVERYONE) {
            return Component.translatable("menu.wrights.crew_then_everyone");
        }
        List<Component> names = names(choice);
        if (names.isEmpty()) {
            return Component.translatable("menu.wrights.crew_then_pick");
        }
        String key = "menu.wrights.crew_then_" + (choice.mode() == Mode.FIRST ? "first" : "only");
        return names.size() == 1 ? Component.translatable(key, names.get(0)) : Component.translatable(key + "_many", names.get(0), names.size() - 1);
    }

    /** "Only Digger", for a list. */
    static Component brief(CrewChoice choice) {
        List<Component> names = choice.works() == Mode.EVERYONE ? List.of() : names(choice);
        if (names.isEmpty()) {
            return Component.translatable(choice.never().isEmpty() ? "menu.wrights.crew_brief_everyone" : "menu.wrights.crew_brief_most");
        }
        String key = "menu.wrights.crew_brief_" + (choice.mode() == Mode.FIRST ? "first" : "only");
        return names.size() == 1 ? Component.translatable(key, names.get(0)) : Component.translatable(key + "_many", names.get(0), names.size() - 1);
    }
}
