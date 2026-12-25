package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.wrights.TestLang;
import com.wrights.drone.Loadout;
import com.wrights.drone.Swarm;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CrewCountTest {
    private static String says(int ready, int busy, int broken) {
        return says(ready, busy, broken, 0);
    }

    private static String says(int ready, int busy, int broken, int unpowered) {
        return TestLang.text(new CrewCount(ready, busy, broken, unpowered).text());
    }

    @Test
    void onlyWhatIsThereIsSaid() {
        assertEquals("You have no wrights yet", says(0, 0, 0));
        assertEquals("1 wright is ready", says(1, 0, 0));
        assertEquals("9 wrights are ready", says(9, 0, 0));
        assertEquals("9 ready, 1 missing parts", says(9, 0, 1));
        assertEquals("4 ready, 5 at work", says(4, 5, 0));
        assertEquals("4 ready, 5 at work, 1 missing parts", says(4, 5, 1));
        assertEquals("0 ready, 5 at work", says(0, 5, 0));
        assertEquals("3 ready, 1 at work, 1 without power", says(3, 1, 0, 1));
        assertEquals("0 ready, 2 without power", says(0, 0, 0, 2));
        // Never more than three, so that the line fits on every page. The tip has them all.
        assertEquals("4 ready, 5 at work, 3 cannot work", says(4, 5, 1, 2));
        assertEquals("4 ready, 5 at work, 2 without power, 1 missing parts", TestLang.text(new CrewCount(4, 5, 1, 2).full()));
        assertEquals("9 wrights are ready", TestLang.text(new CrewCount(9, 0, 0, 0).full()));
    }

    /** A wright without all its parts cannot fly, so it is never counted as ready. */
    @Test
    void aWrightThatMissesPartsIsNotReady() {
        List<Swarm.Unit> units = new ArrayList<>(Swarm.EMPTY.addUnit(Loadout.SCOUT, "A").addUnit(Loadout.SCOUT, "B").addUnit(new Loadout(1, 1, 1, 1, 2), "C").units());
        assertEquals(new CrewCount(2, 0, 1, 0), CrewCount.of(units, Set.of()));
        assertEquals(CrewCount.NONE, CrewCount.of(List.of(), Set.of()));
    }

    /** One at home with nothing to do, but in a port without power, cannot go. One that misses parts or is out is told as that. */
    @Test
    void aWrightWithoutPowerIsNotReady() {
        List<Swarm.Unit> units = new ArrayList<>(Swarm.EMPTY.addUnit(Loadout.SCOUT, "A").addUnit(Loadout.SCOUT, "B").addUnit(new Loadout(1, 1, 1, 1, 2), "C").addUnit(Loadout.SCOUT, "D").units());
        Set<UUID> without = Set.of(units.get(1).id(), units.get(2).id(), units.get(3).id());
        WrightsClientState.wrightSpots = java.util.Map.of(units.get(3).id(), new com.wrights.network.BlueprintPayloads.WrightSpot(units.get(3).id(), "minecraft:overworld", net.minecraft.core.BlockPos.ZERO, 0));
        try {
            assertEquals(new CrewCount(1, 1, 1, 1), CrewCount.of(units, without));
            assertEquals(WrightStatus.NO_POWER, WrightStatus.of(units.get(1), false));
            org.junit.jupiter.api.Assertions.assertFalse(WrightStatus.NO_POWER.out());
            assertEquals("No power", TestLang.text(WrightStatus.NO_POWER.text()));
        } finally {
            WrightsClientState.wrightSpots = java.util.Map.of();
        }
    }
}
