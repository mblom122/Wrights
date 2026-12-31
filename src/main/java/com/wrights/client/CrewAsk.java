package com.wrights.client;

import com.wrights.platform.client.Later;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import com.wrights.WrightsClientConfig;
import com.wrights.crew.CrewChoice;
import com.wrights.crew.JobType;
import com.wrights.network.CrewPayloads;
import com.wrights.platform.client.ToServer;

/** Asks who goes before a job starts, for the kinds of job where the player wants to be asked. */
final class CrewAsk {
    private static final Map<JobType, CrewChoice> LAST = new EnumMap<>(JobType.class);

    private CrewAsk() {
    }

    /**
     * Sends the start of a job, after the question if there is one. Closing the question starts nothing.
     *
     * @param again the same start once more, such as "Build anyway". The answer from before still holds
     */
    static void send(JobType type, boolean again, CustomPacketPayload start) {
        ask(type, again, choice -> {
            answer(type, choice);
            ToServer.send(start);
        });
    }

    /** The answer, for the next job of that kind. The usual choice needs no word. */
    static void answer(JobType type, CrewChoice choice) {
        if (!choice.equals(CrewState.choice(type))) {
            ToServer.send(new CrewPayloads.NextCrew(type, choice));
        }
    }

    /** Whether there is anything to ask about. */
    static boolean asks(CrewChoice usual, int wrights, boolean instant) {
        return usual.ask() && wrights > 1 && !instant;
    }

    static void ask(JobType type, boolean again, Consumer<CrewChoice> then) {
        CrewChoice usual = CrewState.choice(type);
        Minecraft game = Minecraft.getInstance();
        boolean instant = game.player != null && game.player.getAbilities().instabuild && WrightsClientConfig.INSTANT_JOBS.get();
        if (!asks(usual, CrewWrights.all(List.of()).size(), instant)) {
            then.accept(usual);
            return;
        }
        if (again && LAST.containsKey(type)) {
            then.accept(LAST.get(type));
            return;
        }
        // Later in this tick, when the screen the job was started from has closed itself.
        Later.run(game, () -> {
            MenuFrame frame = MainMenu.front();
            game.setScreen(frame);
            frame.open(new CrewAskPage(type, choice -> {
                LAST.put(type, choice);
                game.setScreen(null);
                then.accept(choice);
            }));
        });
    }
}
