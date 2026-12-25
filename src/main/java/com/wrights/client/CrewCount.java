package com.wrights.client;

import java.util.Collection;
import java.util.Set;
import java.util.UUID;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import com.wrights.drone.Swarm;
import com.wrights.drone.WrightHomes;

/**
 * How many wrights can go to work now. Every page of the menu tells it with these words, so that the number is the same everywhere.
 *
 * @param ready     whole and at home, with no job, and with power
 * @param busy      on a job, or on the way
 * @param broken    without all their parts, so they cannot fly
 * @param unpowered at home, but with no power to work with
 */
record CrewCount(int ready, int busy, int broken, int unpowered) {
    static final CrewCount NONE = new CrewCount(0, 0, 0, 0);

    /** Those in the port the player wears and in their ports nearby. */
    static CrewCount now() {
        Minecraft game = Minecraft.getInstance();
        return game == null || game.player == null ? NONE : of(WrightHomes.nearby(game.player));
    }

    static CrewCount of(WrightHomes.Nearby near) {
        return of(near.units(), SteadyPower.of(near));
    }

    static CrewCount of(Collection<Swarm.Unit> units, Set<UUID> without) {
        int ready = 0;
        int broken = 0;
        int unpowered = 0;
        for (Swarm.Unit unit : units) {
            WrightStatus status = WrightStatus.of(unit, !without.contains(unit.id()));
            ready += status == WrightStatus.READY ? 1 : 0;
            broken += status == WrightStatus.NOT_WHOLE ? 1 : 0;
            unpowered += status == WrightStatus.NO_POWER ? 1 : 0;
        }
        return new CrewCount(ready, units.size() - ready - broken - unpowered, broken, unpowered);
    }

    int all() {
        return ready + busy + broken + unpowered;
    }

    /** "9 wrights are ready", or "4 ready, 5 at work, 1 without power" */
    Component text() {
        Component rest = rest();
        return all() == 0 || rest == null ? first() : first().copy().append(", ").append(rest);
    }

    /** The first half of {@link #text}, where the two stand on a line each. */
    Component first() {
        return all() == 0 ? Component.translatable("menu.wrights.front_none")
                : ready < all() ? Component.translatable("menu.wrights.crew_count_ready", ready)
                : ready == 1 ? Component.translatable("menu.wrights.tool_one_ready") : Component.translatable("menu.wrights.tool_ready", ready);
    }

    /** What the others do, or null when all are ready. */
    @org.jetbrains.annotations.Nullable
    Component rest() {
        return broken > 0 && unpowered > 0 ? list(new String[] {"busy", "stuck"}, busy, broken + unpowered) : others();
    }

    /** {@link #text} with every kind by itself, for a tip. It can be too long for a line. */
    Component full() {
        Component others = others();
        return others == null ? first() : first().copy().append(", ").append(others);
    }

    @org.jetbrains.annotations.Nullable
    private Component others() {
        return list(new String[] {"busy", "unpowered", "broken"}, busy, unpowered, broken);
    }

    @org.jetbrains.annotations.Nullable
    private static Component list(String[] keys, int... counts) {
        MutableComponent all = null;
        for (int i = 0; i < keys.length; i++) {
            if (counts[i] > 0) {
                Component one = Component.translatable("menu.wrights.crew_count_" + keys[i], counts[i]);
                all = all == null ? one.copy() : all.append(", ").append(one);
            }
        }
        return all;
    }
}
