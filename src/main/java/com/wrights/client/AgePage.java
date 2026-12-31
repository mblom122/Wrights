package com.wrights.client;

import org.jetbrains.annotations.Nullable;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import com.wrights.client.QuickEditLayout.Area;
import com.wrights.drone.Loadout;
import com.wrights.drone.WrightTier;
import com.wrights.item.WrightItem;
import com.wrights.platform.client.Draw;
import com.wrights.research.Ages;
import com.wrights.research.Breakthrough;
import com.wrights.research.Breakthrough.Status;
import com.wrights.research.Research;
import com.wrights.research.ResearchNode;

/** The lab screen's page about the ages: the five wrights, the goals of the player's age, and what the next one costs. */
final class AgePage {
    static final int GOOD = 0xFF6BE38A;
    static final int BAD = 0xFFFF6B5E;
    private static final int ROTOR_SPIN = 900;

    /** A line or a button, and whether it is good news. */
    record Label(Component text, boolean on) {
    }

    private AgePage() {
    }

    private static Component text(String key, Object... values) {
        return Component.translatable("screen.wrights.age_" + key, values);
    }

    private static Component age(int age) {
        return Component.translatable(Ages.nameKey(age));
    }

    /** The one button of the page: opens the next age, or says the first thing that is missing. Null when there is none to show. */
    @Nullable
    static Label button(Status status, boolean mine) {
        if (!mine) {
            return null;
        }
        return switch (status.missing()) {
            case LAST_AGE -> null;
            case NONE -> new Label(text("open", age(status.age() + 1)), true);
            case BLOCKS -> new Label(text("need_blocks"), false);
            case WRIGHT -> new Label(text("need_wright", Component.translatable(WrightTier.nameKey(status.age()))), false);
            case PROJECTS -> new Label(text("need_projects"), false);
            case LAB -> new Label(text("need_lab", Research.name(Ages.key(status.age()))), false);
            case CORE -> new Label(text("need_core"), false);
            case METAL -> new Label(text("need_metal", status.metalGoal() - status.metal()), false);
            case LEVELS -> new Label(text("need_levels", status.levelGoal()), false);
        };
    }

    /** For each goal of the player's age whether it is met. None in the last age. */
    static java.util.List<Boolean> goalsMet(Status status) {
        java.util.List<Boolean> met = new java.util.ArrayList<>();
        if (status.age() < Ages.LAST) {
            Ages.Goals goals = status.goals();
            met.add(goals.blocks() >= goals.blocksGoal());
            met.add(goals.flown());
            met.add(goals.found() >= goals.foundGoal());
            if (Ages.key(status.age()) != null) {
                met.add(goals.key());
            }
        }
        return met;
    }

    /** Whether every goal is met, so only the price is left. */
    static boolean ready(Status status) {
        return status.age() < Ages.LAST && status.goals().met();
    }

    /** The line over the bar on the map: what age comes next. */
    static Component bar(Status status) {
        if (status.age() >= Ages.LAST) {
            return age(Ages.LAST);
        }
        return Component.translatable("screen.wrights.lab_" + (ready(status) ? "age_ready" : "next_age"), age(status.age() + 1));
    }

    /** What happens to the player's levels. */
    static Label levels(Status status) {
        if (status.free()) {
            return new Label(text("free"), true);
        }
        int left = status.levels() - status.levelGoal();
        return left >= 0 ? new Label(text("keep", status.levelGoal(), left), true) : new Label(text("more_levels", -left), false);
    }

    static void render(HoloDraw draw, ResearchLabLayout.AgePage at, Status status, boolean mine, int mouseX, int mouseY) {
        int color = Ages.color(status.age());
        draw.button(at.back().x(), at.back().y(), at.back().w(), at.back().h(), false, at.back().has(mouseX, mouseY));
        draw.centered(text("back"), at.back().x() + at.back().w() / 2F, at.back().y() + 6, at.back().w() - 8, 1F, HoloStyle.TEXT);
        draw.text(text("title"), at.title().x(), at.title().y() + 3, at.title().w(), 1.75F, HoloStyle.TEXT);
        Component where = text(mine ? "you_are" : "they_are", age(status.age()));
        float width = Math.min(at.where().w(), draw.font.width(where));
        draw.text(where, at.where().x() + at.where().w() - width, at.where().y() + 6, width, 1F, color);

        platforms(draw, at, status.age());
        draw.framed(at.goals().x(), at.goals().y(), at.goals().w(), at.goals().h(), 3, HoloStyle.PANEL_TOP, HoloStyle.PANEL_BOTTOM, HoloStyle.INNER_EDGE);
        if (status.age() >= Ages.LAST) {
            Area all = at.goals();
            draw.framed(at.price().x(), at.price().y(), at.price().w(), at.price().h(), 3, HoloStyle.PANEL_TOP, HoloStyle.PANEL_BOTTOM, color);
            draw.text(text("last"), all.x() + 8, all.y() + 8, all.w() - 16, 1.5F, HoloStyle.TEXT);
            lines(draw, text("last_text"), all.x() + 8, all.y() + 28, all.w() - 16, 4);
            draw.centered(age(Ages.LAST), at.price().x() + at.price().w() / 2F, at.price().y() + at.price().h() / 2F - 8, at.price().w() - 16, 2F, color);
            Draw.flush(draw.graphics);
            return;
        }
        goals(draw, at.goals(), status);
        price(draw, at, status, mine, mouseX, mouseY);
        Draw.flush(draw.graphics);
    }

    private static void platforms(HoloDraw draw, ResearchLabLayout.AgePage at, int now) {
        Area first = at.platforms().get(0);
        float r = Math.min(30, Math.min(first.w() / 2F - 4, first.h() * 0.36F));
        float y = first.y() + first.h() - 12 - r * HoldMenuLayout.SQUASH;
        for (int i = 1; i < at.platforms().size(); i++) {
            Area from = at.platforms().get(i - 1);
            Area to = at.platforms().get(i);
            float x1 = from.x() + from.w() / 2F + r;
            float x2 = to.x() + to.w() / 2F - r;
            boolean reached = i < now;
            if (reached) {
                draw.line(x1, y, x2, y, 2, HoloStyle.CYAN);
            } else {
                draw.dashes(x1, y, x2, y, 2, 4, 0, HoloStyle.EDGE);
            }
        }
        Draw.flush(draw.graphics);
        for (int i = 0; i < at.platforms().size(); i++) {
            Area area = at.platforms().get(i);
            int age = i + 1;
            float x = area.x() + area.w() / 2F;
            boolean later = age > now;
            draw.platform(x, y, r, age == now, later);
            wright(draw.graphics, age, x, y - r * 0.6F, r * 1.75F, later ? 0x500050 : net.minecraft.client.renderer.LightTexture.FULL_BRIGHT);
            draw.centered(age(age), x, area.y() + area.h() - 8, area.w(), 1F, later ? HoloStyle.MUTED : Ages.color(age));
        }
    }

    /** The wright of a tier as it flies, turning slowly. */
    static void wright(GuiGraphics graphics, int tier, float x, float y, float size, int light) {
        wright(graphics, tier, x, y, size, light, null);
    }

    /** The same, or standing still when it is turned to {@code still} degrees. */
    static void wright(GuiGraphics graphics, int tier, float x, float y, float size, int light, @Nullable Float still) {
        Draw.flush(graphics);
        Loadout parts = WrightItem.parts(WrightItem.tierStack(tier));
        double seconds = net.minecraft.Util.getMillis() / 1000.0;
        PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate(x, y + (still == null ? Math.sin(seconds * 2 + tier) * 1.2 : 0), 80F);
        pose.scale(size, -size, size);
        pose.mulPose(Axis.XP.rotationDegrees(22F));
        pose.mulPose(Axis.YP.rotationDegrees(still == null ? (float) (seconds * 24 % 360) + tier * 40 : still));
        pose.translate(-0.5F, -0.35F, -0.5F);
        Lighting.setupFor3DItems();
        WrightModel.render(pose, graphics.bufferSource(), parts, WrightModel.State.idle(still == null ? (float) (seconds * ROTOR_SPIN % 360) : 0F), light);
        Draw.flush(graphics);
        pose.popPose();
    }

    private static void goals(HoloDraw draw, Area at, Status status) {
        Ages.Goals goals = status.goals();
        draw.text(text("to_reach", age(status.age() + 1)), at.x() + 8, at.y() + 7, at.w() - 16, 1.5F, HoloStyle.TEXT);
        ResearchNode key = Ages.key(status.age());
        float step = (at.h() - 24) / (key == null ? 3F : 4F);
        float y = at.y() + 23;
        goal(draw, at, y, step, null, "house", text("goal_blocks", goals.blocksGoal()), goals.blocks(), goals.blocksGoal(), 20);
        goal(draw, at, y + step, step, WrightItem.tierStack(status.age()), null,
                text("goal_wright", Component.translatable(WrightTier.nameKey(status.age()))), goals.flown() ? 1 : 0, 1, 1);
        goal(draw, at, y + step * 2, step, null, "sphere", text("goal_projects", goals.foundGoal()),
                goals.found(), goals.foundGoal(), Math.max(1, goals.foundGoal()));
        if (key != null) {
            goal(draw, at, y + step * 3, step, ResearchPicture.of(key).stack(), null, text("goal_lab", Research.name(key)), goals.key() ? 1 : 0, 1, 1);
        }
    }

    private static void goal(HoloDraw draw, Area at, float y, float h, @Nullable ItemStack stack, @Nullable String icon, Component text,
            int have, int want, int segments) {
        boolean done = have >= want;
        float mid = y + h / 2F;
        if (stack != null) {
            draw.item(stack, at.x() + 18, mid, 20);
        } else {
            draw.icon(icon + "_c", at.x() + 6, mid - 10, 24, 20, 1F);
        }
        float x = at.x() + 36;
        float room = at.x() + at.w() - 8 - x;
        draw.text(text, x, mid - 10, room, 0.85F, HoloStyle.TEXT);
        Component count = Component.literal(Math.min(have, want) + " / " + want);
        float wide = Math.min(room * 0.45F, draw.font.width(count) * 0.85F);
        draw.bar(x, mid + 1, room - wide - 6, 6, segments, want == 0 ? 1F : (float) have / want, done ? GOOD : HoloStyle.CYAN);
        if (done) {
            draw.tick(x + room - 10, mid, GOOD);
        } else {
            draw.text(count, x + room - wide, mid + 1, wide, 0.85F, HoloStyle.TEXT);
        }
    }

    private static void price(HoloDraw draw, ResearchLabLayout.AgePage at, Status status, boolean mine, int mouseX, int mouseY) {
        Area box = at.price();
        int color = Ages.color(status.age() + 1);
        draw.framed(box.x(), box.y(), box.w(), box.h(), 3, HoloStyle.PANEL_TOP, HoloStyle.PANEL_BOTTOM, color);
        draw.text(text("breakthrough"), box.x() + 8, box.y() + 7, box.w() - 16, 1.5F, color);
        Breakthrough.Price price = Breakthrough.price(status.age());
        float bottom = mine ? at.button().y() - 2 : box.y() + box.h() - 6;
        float y = box.y() + 23;
        float step = (bottom - y) / 3F;
        float half = (box.w() - 16) / 2F;
        cost(draw, price.core(), status.cores(), 1, status.free(), box.x() + 8, y, half, step);
        cost(draw, price.metal(), status.metal(), price.metalCount(), status.free(), box.x() + 8 + half, y, half, step);

        boolean enough = status.free() || status.levels() >= status.levelGoal();
        float room = box.w() - 16;
        draw.text(text("levels", status.levels(), status.levelGoal()), box.x() + 8, y + step + 1, room, 0.85F, HoloStyle.TEXT);
        draw.bar(box.x() + 8, y + step + 10, room, 5, 15, status.levelGoal() == 0 ? 1F : (float) status.levels() / status.levelGoal(), enough ? GOOD : BAD);
        Label levels = levels(status);
        draw.text(levels.text(), box.x() + 8, y + step * 2 + 4, room, 0.85F, levels.on() ? GOOD : BAD);

        Label button = button(status, mine);
        if (button != null) {
            Area b = at.button();
            if (button.on()) {
                draw.bright(b.x(), b.y(), b.w(), b.h(), b.has(mouseX, mouseY));
            } else {
                draw.button(b.x(), b.y(), b.w(), b.h(), false, false);
            }
            draw.centered(button.text(), b.x() + b.w() / 2F, b.y() + 6, b.w() - 10, 1F, button.on() ? HoloStyle.DARK_TEXT : HoloStyle.MUTED);
        }
    }

    private static void cost(HoloDraw draw, Item item, int have, int want, boolean free, float x, float y, float w, float h) {
        draw.item(new ItemStack(item), x + 9, y + h / 2F, 18);
        boolean enough = free || have >= want;
        draw.text(Component.literal(Math.min(have, want) + " / " + want), x + 22, y + h / 2F - 4, w - 24, 1F, enough ? GOOD : BAD);
    }

    private static final float SMALL = ProjectCard.SMALL;

    private static java.util.List<net.minecraft.util.FormattedCharSequence> split(HoloDraw draw, Component text, float room) {
        return draw.font.split(text, (int) (room / SMALL));
    }

    /** How many lines of 8 high {@link #lines} needs for all of it. */
    static int linesOf(HoloDraw draw, Component text, float room) {
        return split(draw, text, room).size();
    }

    /** Wrapped small text. Returns the height used. */
    static float lines(HoloDraw draw, Component text, float x, float y, float room, int most) {
        var lines = split(draw, text, room);
        int count = Math.min(most, lines.size());
        for (int i = 0; i < count; i++) {
            draw.line(lines.get(i), x, y + i * ProjectCard.LINE, SMALL, HoloStyle.LIGHT_CYAN);
        }
        return count * ProjectCard.LINE;
    }
}
