package com.wrights.client;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.wrights.TestLang;
import com.wrights.drone.Loadout;
import com.wrights.drone.Swarm;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CrewCountTest {
    private static String says(int ready, int busy, int broken) {
        return TestLang.text(new CrewCount(ready, busy, broken).text());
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
    }

    /** A wright without all its parts cannot fly, so it is never counted as ready. */
    @Test
    void aWrightThatMissesPartsIsNotReady() {
        List<Swarm.Unit> units = new ArrayList<>(Swarm.EMPTY.addUnit(Loadout.SCOUT, "A").addUnit(Loadout.SCOUT, "B").addUnit(new Loadout(1, 1, 1, 1, 2), "C").units());
        assertEquals(new CrewCount(2, 0, 1), CrewCount.of(units));
        assertEquals(new CrewCount(0, 0, 0), CrewCount.of(List.of()));
    }
}
