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
final class RouteDraft implements ItemPicks {
    static final int COUNT = 64;

    /** The route it changes, or null for a new one. */
    @Nullable
    final HaulRoute old;
    final GlobalPos home;
    String name;
    /** The blocks it goes from. None while none is picked, or when {@link #any}. */
    private final List<HaulRoute.End> sources = new ArrayList<>();
    boolean any;
    private final List<HaulRoute.End> targets = new ArrayList<>();
    final List<ChestFilter.Rule> what = new ArrayList<>();
    /** The player has said what it carries: things, or everything. */
    boolean said;
    HaulRoute.Much much = HaulRoute.Much.KEEP;
    int count = COUNT;
    CrewChoice who = CrewChoice.EVERYONE;
    int most;
    /** How many places up or down among the routes it goes when it is saved. Up is less than 0. */
    int shift;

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
        draft.sources.addAll(route.sources());
        draft.any = route.sources().isEmpty();
        draft.targets.addAll(route.targets());
        draft.what.addAll(route.what());
        draft.said = true;
        draft.much = route.much();
        draft.count = route.count();
        draft.who = route.who();
        draft.most = route.most();
        return draft;
    }

    /** The blocks on one end: those it goes from, or those it goes to. */
    List<HaulRoute.End> ends(boolean first) {
        return List.copyOf(first ? sources : targets);
    }

    @Nullable
    HaulRoute.End end(boolean first, GlobalPos at) {
        return (first ? sources : targets).stream().filter(end -> end.pos().equals(at)).findFirst().orElse(null);
    }

    boolean full(boolean first) {
        return (first ? sources : targets).size() >= HaulRoute.MAX_ENDS;
    }

    /** It goes from any Storage chest. */
    void any() {
        sources.clear();
        any = true;
    }

    /** One more block on that end, with all its sides. */
    void add(boolean first, GlobalPos at) {
        if (end(first, at) == null && !full(first)) {
            (first ? sources : targets).add(new HaulRoute.End(at));
            any &= !first;
        }
    }

    void drop(boolean first, GlobalPos at) {
        (first ? sources : targets).removeIf(end -> end.pos().equals(at));
    }

    /** The sides that block is used by. */
    void sides(boolean first, GlobalPos at, int sides) {
        (first ? sources : targets).replaceAll(end -> end.pos().equals(at) ? new HaulRoute.End(at, sides) : end);
    }

    @Override
    public net.minecraft.network.chat.Component title() {
        return net.minecraft.network.chat.Component.translatable("menu.wrights.route_what_title");
    }

    @Override
    public List<ChestFilter.Rule> picked() {
        return List.copyOf(what);
    }

    @Override
    public int most() {
        return HaulRoute.MAX_WHAT;
    }

    @Override
    public GlobalPos near() {
        return home;
    }

    @Override
    public boolean has(ChestFilter.Rule rule) {
        return what.contains(rule);
    }

    @Override
    public void toggle(ChestFilter.Rule rule) {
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
        return sources.isEmpty() && !any ? "from" : targets.isEmpty() ? "to" : targets.stream().anyMatch(end -> end(true, end.pos()) != null) ? "same" : !said ? "what" : null;
    }

    /** The route it is now. Only when nothing lacks. */
    HaulRoute route() {
        return new HaulRoute(old == null ? new UUID(0L, 0L) : old.id(), old == null ? new UUID(0L, 0L) : old.owner(), name.isBlank() ? called(1) : name.strip(), sources, targets, what, much,
                count, who, most, old != null && old.paused(), home);
    }
}
