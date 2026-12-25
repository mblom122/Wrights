package com.wrights.logistics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Loads between a chest and a digital network that leave nothing changed. Needs no registries: the item is never looked at. */
class DigitalSeenTest {
    private static final ResourceKey<Level> OVERWORLD = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse("minecraft:overworld"));
    private static final GlobalPos CHEST = GlobalPos.of(OVERWORLD, new BlockPos(1, 64, 0));
    private static final GlobalPos OTHER = GlobalPos.of(OVERWORLD, new BlockPos(2, 64, 0));
    private static final GlobalPos NETWORK = GlobalPos.of(OVERWORLD, new BlockPos(9, 64, 0));

    @BeforeEach
    void forget() {
        DigitalSeen.reset();
    }

    /** Loads of eight out of a chest of 64 into a network, with what the chest and the network hold after each. */
    private static boolean out(long now, long chest, long network) {
        return DigitalSeen.carried(CHEST, NETWORK, null, 8, chest, network, now);
    }

    @Test
    void loadsThatEmptyTheChestIntoTheNetworkNeverMakeThemRest() {
        long chest = 64;
        long network = 0;
        for (int load = 0; load < 8; load++) {
            chest -= 8;
            network += 8;
            assertFalse(out(100 + load * 60L, chest, network), "load " + load);
        }
        assertFalse(DigitalSeen.resting(CHEST, NETWORK, 1000));
    }

    @Test
    void fourLoadsThatAllCameBackMakeThemRestAndEachRestIsLonger() {
        // Something pumps everything back: after each load the chest holds 64 again and the network nothing.
        assertFalse(out(100, 64, 0));
        assertFalse(out(160, 64, 0));
        assertFalse(out(220, 64, 0));
        assertTrue(out(280, 64, 0));
        assertTrue(DigitalSeen.resting(CHEST, NETWORK, 281));
        assertTrue(DigitalSeen.part(CHEST, NETWORK, 281));
        assertTrue(DigitalSeen.resting(CHEST, NETWORK, 280 + DigitalSeen.FIRST_REST - 1));
        assertFalse(DigitalSeen.resting(CHEST, NETWORK, 280 + DigitalSeen.FIRST_REST));
        // Tried again, and again nothing lasts: four times as long, and so on up to an hour and no further.
        long now = 280 + DigitalSeen.FIRST_REST;
        int rest = DigitalSeen.FIRST_REST;
        for (int round = 0; round < 6; round++) {
            assertFalse(out(now, 64, 0));
            assertFalse(out(now + 1, 64, 0));
            assertFalse(out(now + 2, 64, 0));
            assertTrue(out(now + 3, 64, 0));
            rest = Math.min(DigitalSeen.LONGEST_REST, rest * DigitalSeen.GROWTH);
            assertTrue(DigitalSeen.resting(CHEST, NETWORK, now + 3 + rest - 1), "round " + round);
            assertFalse(DigitalSeen.resting(CHEST, NETWORK, now + 3 + rest), "round " + round);
            now += 3 + rest;
        }
        assertEquals(DigitalSeen.LONGEST_REST, rest);
    }

    @Test
    void aChestThatIsFilledAgainByHandWhileTheNetworkGrowsIsNoRing() {
        // The player keeps putting 64 in: the chest is as full as ever, but the network has everything that was carried.
        assertFalse(out(100, 64, 8));
        assertFalse(out(160, 64, 16));
        assertFalse(out(220, 64, 24));
        assertFalse(out(280, 64, 32));
        assertFalse(DigitalSeen.resting(CHEST, NETWORK, 281));
    }

    /** Two rounds of 64 with 32, 16, 8 and 8 a load, as a Vector, a Ranger and a Scout carry them. Between them a player empties the network of 320. */
    private static boolean[] twoRounds(boolean opened) {
        DigitalSeen.carried(CHEST, NETWORK, null, 32, 16, 288, 100);
        DigitalSeen.carried(CHEST, NETWORK, null, 16, 0, 304, 110);
        DigitalSeen.carried(CHEST, NETWORK, null, 8, 0, 312, 116);
        DigitalSeen.carried(CHEST, NETWORK, null, 8, 0, 320, 130);
        if (opened) {
            DigitalSeen.forgive(CHEST, 900);
        }
        return new boolean[] {DigitalSeen.carried(CHEST, NETWORK, null, 32, 16, 32, 1000), DigitalSeen.carried(CHEST, NETWORK, null, 16, 8, 48, 1010),
                DigitalSeen.carried(CHEST, NETWORK, null, 8, 8, 56, 1016), DigitalSeen.resting(CHEST, NETWORK, 1017)};
    }

    @Test
    void whatAPlayerPutsInTheChestIsNotHeldAgainstTheLoadsBefore() {
        // By the numbers alone it is a ring: that is why eight of 64 once waited for a minute.
        assertTrue(twoRounds(false)[0]);
        DigitalSeen.reset();
        for (boolean ring : twoRounds(true)) {
            assertFalse(ring);
        }
    }

    @Test
    void openingTheChestEndsItsRestAndARealRingIsSeenAgainAndRestsLonger() {
        DigitalSeen.ring(CHEST, NETWORK, 100);
        DigitalSeen.ring(OTHER, NETWORK, 100);
        DigitalSeen.forgive(CHEST, 200);
        assertFalse(DigitalSeen.resting(CHEST, NETWORK, 200));
        assertTrue(DigitalSeen.resting(OTHER, NETWORK, 200));
        DigitalSeen.ring(CHEST, NETWORK, 300);
        assertTrue(DigitalSeen.resting(CHEST, NETWORK, 300 + DigitalSeen.FIRST_REST * DigitalSeen.GROWTH - 1));
    }

    @Test
    void aWholeCountOfLoadsThatLastEndsTheGrowingOfTheRest() {
        for (int load = 0; load < 4; load++) {
            out(100 + load, 64, 0);
        }
        long now = 104 + DigitalSeen.FIRST_REST;
        // This time everything stays in the network, for longer than loads are counted together.
        assertFalse(out(now, 56, 8));
        assertFalse(out(now + 1, 48, 16));
        assertFalse(out(now + 2, 40, 24));
        assertFalse(out(now + 3, 32, 32));
        now += DigitalSeen.WINDOW_TICKS + 10;
        // So a ring later starts with the short rest again.
        for (int load = 0; load < 4; load++) {
            out(now + load, 32, 32);
        }
        assertTrue(DigitalSeen.resting(CHEST, NETWORK, now + 3 + DigitalSeen.FIRST_REST - 1));
        assertFalse(DigitalSeen.resting(CHEST, NETWORK, now + 3 + DigitalSeen.FIRST_REST));
    }

    @Test
    void whatIsSentBackSlowlyShowsOverManyLoads() {
        // An export bus: the first 64 stay in the network for a while, then come back a few at a time and are carried again.
        long now = 100;
        for (int load = 1; load <= 8; load++) {
            assertFalse(out(now++, 64 - load * 8L, load * 8L), "first loads");
        }
        // The chest is empty and the network holds 64. From here every load is what the bus sent back.
        int more = 0;
        while (!out(now++, 0, 64)) {
            more++;
            assertTrue(more < 20, "The slow ring was never seen");
        }
        // Seen in the first four loads that left nothing behind.
        assertEquals(3, more);
        assertTrue(DigitalSeen.resting(CHEST, NETWORK, now));
    }

    @Test
    void aLoadSeenToComeStraightBackMakesThemRestAtOnceAndOnlyThoseTwo() {
        DigitalSeen.ring(CHEST, NETWORK, 100);
        assertTrue(DigitalSeen.resting(CHEST, NETWORK, 101));
        assertFalse(DigitalSeen.resting(OTHER, NETWORK, 101));
        assertFalse(DigitalSeen.part(OTHER, NETWORK, 101));
        // The same chest with another network block is another pair.
        assertFalse(DigitalSeen.resting(CHEST, OTHER, 101));
    }

    @Test
    void loadsFarApartAreNotCountedTogether() {
        assertFalse(out(100, 64, 0));
        assertFalse(out(200, 64, 0));
        assertFalse(out(300, 64, 0));
        // Long after: this one starts a new count.
        assertFalse(out(300 + DigitalSeen.WINDOW_TICKS + 1, 64, 0));
        assertFalse(DigitalSeen.resting(CHEST, NETWORK, 300 + DigitalSeen.WINDOW_TICKS + 2));
    }

    @Test
    void aClockThatGoesBackEndsARest() {
        DigitalSeen.ring(CHEST, NETWORK, 50_000);
        assertTrue(DigitalSeen.resting(CHEST, NETWORK, 50_200));
        // Another world, whose time starts over: nothing rests for longer than the rest is.
        assertFalse(DigitalSeen.resting(CHEST, NETWORK, 10));
    }
}
