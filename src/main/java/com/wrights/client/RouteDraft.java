package com.wrights.client;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.GlobalPos;

import com.wrights.crew.CrewChoice;
import com.wrights.logistics.ChestFilter;
import com.wrights.logistics.HaulRoute;
import com.wrights.network.LogisticsPayloads;

/** A route while the player writes it. It stays while they go out to pick a chest in the world. */
final class RouteDraft {
    static final int COUNT = 64;

    /** The route it changes, or null for a new one. */
    @Nullable
    final HaulRoute old;
    final GlobalPos home;
    String name;
    /** The chest it goes from. Null while none is picked, or when {@link #any}. */
    @Nullable
    GlobalPos from;
    boolean any;
    @Nullable
    GlobalPos to;
    final List<ChestFilter.Rule> what = new ArrayList<>();
    /** The player has said what it carries: things, or everything. */
    boolean said;
    HaulRoute.Much much = HaulRoute.Much.KEEP;
    int count = COUNT;
    CrewChoice who = CrewChoice.EVERYONE;
    int most;

    private RouteDraft(@Nullable HaulRoute old, GlobalPos home, String name) {
        this.old = old;
        this.home = home;
        this.name = name;
    }

    /** A new one, called by the first number that is free. */
    static RouteDraft fresh(LogisticsPayloads.View view) {
        Set<String> taken = new HashSet<>();
        view.routes().forEach(line -> taken.add(line.route().name()));
        int number = 1;
        while (number <= taken.size() && taken.contains(called(number))) {
            number++;
        }
        return new RouteDraft(null, view.port().orElseThrow(), called(number));
    }

    private static String called(int number) {
        return net.minecraft.network.chat.Component.translatable("menu.wrights.route_called", number).getString();
    }

    static RouteDraft of(HaulRoute route) {
        RouteDraft draft = new RouteDraft(route, route.home(), route.name());
        draft.from = route.from();
        draft.any = route.from() == null;
        draft.to = route.to();
        draft.what.addAll(route.what());
        draft.said = true;
        draft.much = route.much();
        draft.count = route.count();
        draft.who = route.who();
        draft.most = route.most();
        return draft;
    }

    void end(boolean first, @Nullable GlobalPos at) {
        if (first) {
            from = at;
            any = at == null;
        } else {
            to = at;
        }
    }

    boolean has(ChestFilter.Rule rule) {
        return what.contains(rule);
    }

    void toggle(ChestFilter.Rule rule) {
        if (!what.remove(rule) && what.size() < HaulRoute.MAX_WHAT) {
            what.add(rule);
        }
        said = !what.isEmpty();
    }

    void everything() {
        what.clear();
        said = true;
    }

    /** What the player still has to say, as the last part of the key of the sentence, or null. */
    @Nullable
    String lacks() {
        return from == null && !any ? "from" : to == null ? "to" : to.equals(from) ? "same" : !said ? "what" : null;
    }

    /** The route it is now. Only when nothing lacks. */
    HaulRoute route() {
        return new HaulRoute(old == null ? new UUID(0L, 0L) : old.id(), old == null ? new UUID(0L, 0L) : old.owner(), name.isBlank() ? called(1) : name.strip(), any ? null : from, to, what, much,
                count, who, most, old != null && old.paused(), home);
    }
}
