package com.wrights.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.client.ParticleStatus;
import net.minecraft.util.Mth;

import org.junit.jupiter.api.Test;

import com.wrights.block.CrystalDisplay;
import com.wrights.block.CrystalGrowth;
import com.wrights.client.GrowerMotes.Body;
import com.wrights.client.GrowerMotes.Mote;

class GrowerMotesTest {
    private interface Look {
        void at(int stage, Body body, int mote, double now, Mote before, Mote after);
    }

    /** Every mote through a few lives, at every size of the crystal, a quarter tick at a time. */
    private static void watch(Look look) {
        for (int stage = 0; stage < CrystalDisplay.FINISHED; stage++) {
            for (float within : new float[] {0.0F, 0.5F, 1.0F}) {
                Body body = GrowerLights.body(stage, within);
                for (int mote = 0; mote < GrowerMotes.COUNT; mote++) {
                    for (double now = 1000; now < 1000 + 4 * GrowerMotes.LIFE; now += 0.25) {
                        if (GrowerMotes.age(now + 0.25, mote) > GrowerMotes.age(now, mote)) {
                            look.at(stage, body, mote, now, GrowerMotes.at(now, mote, body), GrowerMotes.at(now + 0.25, mote, body));
                        }
                    }
                }
            }
        }
    }

    private static float out(Mote mote) {
        return Mth.sqrt(mote.x() * mote.x() + mote.z() * mote.z());
    }

    @Test
    void theyNeverMoveAwayFromTheCrystal() {
        watch((stage, body, mote, now, before, after) -> assertTrue(out(after) <= out(before) + 0.001F,
                "Mote " + mote + " moves out at stage " + stage + ", tick " + now + ": " + before + " then " + after));
    }

    @Test
    void theyLandOnItsSideAndStayThere() {
        watch((stage, body, mote, now, before, after) -> {
            if (before.glint() > 0.0F) {
                float side = body.side((float) Mth.atan2(before.x(), before.z()));
                assertEquals(side, out(before), 0.02F, "Mote " + mote + " at stage " + stage);
                assertTrue(before.y() >= body.low() - 0.01F && before.y() <= body.high() + 0.01F, "It landed at " + before.y() + " on " + body);
                assertEquals(before.y(), after.y(), 0.001F);
                assertEquals(0.0F, before.shine());
            }
        });
    }

    @Test
    void theySlowDown() {
        float before = 0.0F;
        float step = 1.0F;
        for (float age = 0.1F; age <= GrowerMotes.LANDS; age += 0.1F) {
            float way = GrowerMotes.way(age);
            assertTrue(way > before && way - before < step, "At " + age);
            step = way - before;
            before = way;
        }
        assertEquals(1.0F, GrowerMotes.way(GrowerMotes.LANDS), 0.001F);
    }

    /** The posts stand from 2.9 pixels out on both axes. */
    @Test
    void theyDoNotGoThroughThePosts() {
        watch((stage, body, mote, now, before, after) -> assertTrue(mote < GrowerMotes.BEAMS || Math.abs(before.x()) < 2.9F || Math.abs(before.z()) < 2.9F,
                "Mote " + mote + " is in a post at " + before));
    }

    @Test
    void theCrystalGrowsWithinAStageAndStillStepsUp() {
        for (int stage = 0; stage < CrystalDisplay.FINISHED; stage++) {
            Body start = GrowerLights.body(stage, 0.0F);
            Body end = GrowerLights.body(stage, 1.0F);
            Body next = GrowerLights.body(stage + 1, 0.0F);
            assertTrue(end.top() > start.top() + 0.4F, "Stage " + stage + " does not grow");
            assertTrue(next.top() > end.top() + 0.6F, "Stage " + (stage + 1) + " is no step up");
            assertTrue(end.half() >= start.half() && next.half() >= end.half(), "It gets thinner after stage " + stage);
        }
        assertEquals(GrowerLights.body(4, 0.0F), GrowerLights.body(4, 1.0F));
    }

    @Test
    void howFarItIsToTheNextStage() {
        var half = new CrystalDisplay(CrystalGrowth.State.GROWING, false, 2250, 6000, 0);
        assertEquals(0.5F, half.within(0), 0.001F);
        assertEquals(1.0F, half.within(9000), 0.001F, "It waits at its full size until the server says it is finished");
        assertEquals(0.5F, new CrystalDisplay(CrystalGrowth.State.NO_POWER, false, 2250, 6000, 0).within(500), 0.001F, "It grows without power");
        assertEquals(0.0F, new CrystalDisplay(CrystalGrowth.State.GROWING, true, 2250, 6000, 0).within(0));
        assertEquals(0.0F, CrystalDisplay.NONE.within(0));
    }

    @Test
    void theyFollowTheParticleSetting() {
        assertEquals(1, CrystalGrowerRenderer.motes(ParticleStatus.ALL));
        assertEquals(3, CrystalGrowerRenderer.motes(ParticleStatus.DECREASED));
        assertEquals(0, CrystalGrowerRenderer.motes(ParticleStatus.MINIMAL));
    }
}
