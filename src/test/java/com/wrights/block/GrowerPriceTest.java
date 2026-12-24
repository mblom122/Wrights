package com.wrights.block;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import com.wrights.WrightsConfig;
import com.wrights.block.GrowerPrice.Mode;

class GrowerPriceTest {
    @AfterEach
    void forget() {
        GrowerPrice.forget();
    }

    @Test
    void autoFollowsTheModsAndTheOthersDoNot() {
        assertEquals(1000, GrowerPrice.of(1000, Mode.AUTO, () -> true));
        assertEquals(200, GrowerPrice.of(1000, Mode.AUTO, () -> false));
        for (boolean mod : new boolean[] {true, false}) {
            assertEquals(1000, GrowerPrice.of(1000, Mode.FULL, () -> mod));
            assertEquals(200, GrowerPrice.of(1000, Mode.LOW, () -> mod));
        }
    }

    @Test
    void zeroIsFreeAndNothingElseBecomesFree() {
        for (Mode mode : Mode.values()) {
            assertEquals(0, GrowerPrice.of(0, mode, () -> false));
            assertTrue(GrowerPrice.of(1, mode, () -> false) == 1);
        }
    }

    @Test
    void oneModThatMakesPowerIsEnough() {
        var standard = WrightsConfig.crystalGrowerPowerMods();
        assertTrue(GrowerPrice.anyLoaded(standard, Set.of("wrights", "powah")::contains));
        // They store or move power, or use it.
        assertFalse(GrowerPrice.anyLoaded(standard, Set.of("wrights", "mekanism", "ae2", "refinedstorage", "create", "fluxnetworks")::contains));
        assertTrue(GrowerPrice.anyLoaded(List.of("MyPower"), "mypower"::equals));
        assertFalse(GrowerPrice.anyLoaded(List.of(), id -> true));
        assertFalse(GrowerPrice.anyLoaded(List.of("wrights", "Wrights"), id -> true), "its own generators do not count");
    }

    @Test
    void aPlayerSeesWhatTheServerSays() {
        GrowerPrice.hear(200);
        assertEquals(200, GrowerPrice.shown());
        assertEquals(1_200_000, GrowerPrice.shownForOne());
        GrowerPrice.hear(0);
        assertEquals(0, GrowerPrice.shownForOne());
    }
}
