package com.wrights.client;

import static org.junit.jupiter.api.Assertions.*;

import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import com.wrights.drone.AssemblyPlan;

class BenchMakeTest {
    private static final int STEPS = 3000;

    @Test
    void theArmReachesEverythingWithoutAJump() {
        for (int count = 1; count <= 8; count++) {
            Vector3f before = null;
            for (int i = 0; i <= STEPS; i++) {
                BenchMake make = new BenchMake(count, (float) i / STEPS);
                Vector3f hand = BenchArm.reached(BenchArm.angles(make.tip()));
                assertTrue(hand.distance(BenchArm.point(make.tip())) < 0.1F, count + " ingredients at " + make.progress() + ": " + hand);
                assertTrue(before == null || hand.distance(before) < 0.6F, count + " ingredients jump at " + make.progress());
                assertTrue(hand.y > BenchArm.MAT, "Through the bench at " + make.progress());
                before = hand;
            }
        }
    }

    @Test
    void ingredientsGoIntoTheWorkOneByOne() {
        for (int count = 1; count <= 8; count++) {
            float work = 0.0F;
            for (int i = 0; i <= STEPS; i++) {
                BenchMake make = new BenchMake(count, (float) i / STEPS);
                assertTrue(make.work() >= work - 1.0E-4F, "The work shrinks");
                work = make.work();
                int left = 0;
                for (int j = 0; j < count; j++) {
                    left += make.ingredient(j) != null ? 1 : 0;
                }
                assertTrue(left >= count - make.now() - 1 && left <= count - make.now(), count + ": " + left + " left at " + make.now());
            }
            assertEquals(BenchMake.WORK, work, 0.01F);
        }
    }

    @Test
    void noTwoIngredientsLieInTheSamePlaceAndTheUpperOneIsTakenFirst() {
        BenchMake make = new BenchMake(8, 0.0F);
        for (int i = 0; i < 8; i++) {
            for (int j = i + 1; j < 8; j++) {
                Vector3f a = make.lying(i);
                Vector3f b = make.lying(j);
                assertTrue(a.distance(b) > 0.3F, i + " and " + j);
                assertTrue(Math.hypot(a.x - b.x, a.z - b.z) > 1.0 || a.y > b.y, j + " lies on " + i);
            }
        }
    }

    @Test
    void everyIngredientIsHeardOnce() {
        int solders = 0;
        float before = BenchCues.START;
        for (int i = 0; i <= 200; i++) {
            BenchMake make = new BenchMake(3, i / 200.0F);
            solders += make.cues(before).contains(BenchCues.Cue.SOLDER) ? 1 : 0;
            before = make.progress();
        }
        assertEquals(3, solders);
        assertTrue(new BenchMake(3, 0.0F).cues(BenchCues.START).contains(BenchCues.Cue.ARM));
        assertTrue(new BenchMake(3, new BenchMake(3, 0.0F).at(1, AssemblyPlan.CARRIED)).cues(0.0F).contains(BenchCues.Cue.ATTACH));
    }
}
