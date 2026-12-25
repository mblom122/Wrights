package com.wrights.client;

import java.util.Comparator;
import java.util.List;

import net.minecraft.client.Minecraft;

import com.wrights.crew.CrewChoice;
import com.wrights.crew.CrewPick;
import com.wrights.crew.JobType;
import com.wrights.drone.WrightHomes;

/** How many wrights the server will send, by the same rule as there. */
final class CrewGuess {
    private CrewGuess() {
    }

    /** @param limit no more than this */
    static int count(JobType type, int blocks, int sizeX, int sizeY, int sizeZ, int limit) {
        Minecraft game = Minecraft.getInstance();
        if (game == null || game.player == null || blocks <= 0) {
            return Math.max(1, limit);
        }
        CrewChoice choice = CrewState.choice(type);
        java.util.function.Predicate<java.util.UUID> canGo = WrightsClientState.canGo();
        List<CrewPick.Hand> hands = WrightHomes.nearby(game.player).units().stream()
                .filter(unit -> unit.parts().complete() && choice.allows(unit.id()) && canGo.test(unit.id()))
                .map(unit -> new CrewPick.Hand(choice.first(unit.id()), unit.rotor(), unit.fabricator(), 0))
                .sorted(Comparator.comparing((CrewPick.Hand hand) -> !hand.chosen()).thenComparing(hand -> -hand.fabricator()).thenComparing(hand -> -hand.rotor())).toList();
        return hands.isEmpty() ? Math.max(1, limit) : Math.max(1, CrewPick.pick(hands, CrewPick.Work.box(blocks, sizeX, sizeY, sizeZ, 0F), limit).size());
    }
}
