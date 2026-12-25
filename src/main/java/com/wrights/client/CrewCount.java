package com.wrights.client;

import java.util.Collection;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import com.wrights.drone.Swarm;
import com.wrights.drone.WrightHomes;

/**
 * How many wrights can go to work now. Every page of the menu tells it with these words, so that the number is the same everywhere.
 *
 * @param ready  whole and at home, with no job
 * @param busy   on a job, or on the way
 * @param broken without all their parts, so they cannot fly
 */
record CrewCount(int ready, int busy, int broken) {
    static final CrewCount NONE = new CrewCount(0, 0, 0);

    /** Those in the port the player wears and in their ports nearby. */
    static CrewCount now() {
        Minecraft game = Minecraft.getInstance();
        return game == null || game.player == null ? NONE : of(WrightHomes.nearby(game.player).units());
    }

    static CrewCount of(Collection<Swarm.Unit> units) {
        int ready = 0;
        int broken = 0;
        for (Swarm.Unit unit : units) {
            WrightStatus status = WrightStatus.of(unit);
            ready += status == WrightStatus.READY ? 1 : 0;
            broken += status == WrightStatus.NOT_WHOLE ? 1 : 0;
        }
        return new CrewCount(ready, units.size() - ready - broken, broken);
    }

    int all() {
        return ready + busy + broken;
    }

    /** "9 wrights are ready", or "4 ready, 5 at work, 1 missing parts" */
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
        MutableComponent work = Component.translatable("menu.wrights.crew_count_busy", busy);
        Component parts = Component.translatable("menu.wrights.crew_count_broken", broken);
        return busy > 0 && broken > 0 ? work.append(", ").append(parts) : busy > 0 ? work : broken > 0 ? parts : null;
    }
}
