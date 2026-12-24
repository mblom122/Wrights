package com.wrights.client;

import java.util.function.BiPredicate;
import java.util.function.Function;

import org.jetbrains.annotations.Nullable;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;

import com.wrights.block.BasicAssemblerBlockEntity;
import com.wrights.drone.WrightHomes;
import com.wrights.item.ControllerItem;
import com.wrights.item.WrightItem;
import com.wrights.learn.Lesson;
import com.wrights.menu.BasicAssemblerMenu;
import com.wrights.network.LearnPayloads;

/** The player's lessons as the server last told them, and how far they are in the one going on. */
public final class LearnState {
    /** The card stays this long with everything ticked off. */
    static final int PRAISE = 7000;

    static int done;
    /** The lessons the player has looked at. */
    static int seen;
    static int percent = 100;
    @Nullable
    static Lesson active;
    /** The step to do now, 0 to 2. It never goes back while the lesson lasts. */
    static int step;
    /** The lesson that ended last, until {@link #praiseUntil}. */
    @Nullable
    static Lesson finished;
    static int got;
    private static long praiseUntil;

    private LearnState() {
    }

    public static void accept(LearnPayloads.LessonSync sync) {
        Lesson now = Lesson.at(sync.active());
        if (now != active) {
            step = 0;
        }
        done = sync.done();
        seen = sync.seen();
        percent = sync.percent();
        active = now;
        if (sync.finished() >= 0) {
            finished = Lesson.at(sync.finished());
            got = sync.got();
            praiseUntil = Util.getMillis() + PRAISE;
        }
    }

    static void forget() {
        done = seen = step = got = 0;
        active = finished = null;
        praiseUntil = 0;
    }

    static boolean done(Lesson lesson) {
        return (done & 1 << lesson.ordinal()) != 0;
    }

    /** The lessons that can be taken and have not been looked at, one bit each. */
    static int news(Function<Lesson, Component> lock) {
        int news = 0;
        for (Lesson lesson : Lesson.values()) {
            int bit = 1 << lesson.ordinal();
            news |= ((done | seen) & bit) == 0 && lock.apply(lesson) == null ? bit : 0;
        }
        return news;
    }

    static boolean praising() {
        return finished != null && Util.getMillis() < praiseUntil;
    }

    static void tick() {
        Player player = Minecraft.getInstance().player;
        if (player != null && active != null) {
            advance((lesson, at) -> ready(lesson, at, player));
        }
    }

    /** Goes past every step that is done. The server ends the last one. */
    static void advance(BiPredicate<Lesson, Integer> ready) {
        while (step < Lesson.STEPS - 1 && ready.test(active, step)) {
            step++;
        }
    }

    private static boolean ready(Lesson lesson, int at, Player player) {
        return switch (lesson) {
            case WAKE -> at == 0 ? WrightHomes.nearby(player).energyPercent() >= 0 : player.getInventory().hasAnyMatching(stack -> stack.getItem() instanceof WrightItem);
            case PARTS -> player.containerMenu instanceof BasicAssemblerMenu menu
                    && (at == 0 || menu.working() > 0 || BasicAssemblerBlockEntity.reason(menu.items(), player) == null);
            default -> at == 0 ? ControllerItem.isHeld(player) : switch (lesson) {
                case BRIDGE -> WrightsClientState.placeToolActive() && com.wrights.WrightsClientConfig.placePathStyle();
                case SHAPE -> WrightsClientState.shapeToolActive();
                case COPY -> WrightsClientState.mode == WrightsClientState.Mode.CAPTURE;
                default -> MineTool.active();
            };
        };
    }
}
