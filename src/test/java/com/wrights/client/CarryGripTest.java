package com.wrights.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.google.gson.JsonParser;

class CarryGripTest {
    private static final String[] TIERS = {"scout", "ranger", "vector", "tempest", "apex"};

    private static DroneMesh head(int tier) throws IOException {
        try (var stream = CarryGripTest.class.getResourceAsStream("/assets/wrights/drone/" + TIERS[tier - 1] + "_fabricator.json")) {
            return DroneMesh.parse(JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject());
        }
    }

    @Test
    void theBlockIsLargerOnABetterHead() {
        float[] sizes = {6.5F, 6.5F, 7.0F, 7.5F, 8.0F};
        for (int tier = 1; tier <= 5; tier++) {
            assertEquals(sizes[tier - 1], CarryGrip.of(tier).size() * WrightModel.FABRICATOR_SCALE, 0.001F);
        }
    }

    private static float top(CarryGrip grip) {
        return grip.height() - grip.size() / 2.0F;
    }

    private static float end(DroneMesh head, int tier, double seconds) {
        DroneMesh reaching = CarryGrip.of(tier).reaching(head);
        DroneMesh.Pose pose = reaching.pose();
        WrightModel.headPose(reaching, pose, tier, 1.0F, true, seconds);
        return reaching.bounds(pose)[4];
    }

    /** A claw, and the laser with its sparks, end on the top of the block. */
    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3})
    void theHeadReachesTheTopOfTheBlock(int tier) throws IOException {
        for (double seconds : new double[] {0, 0.3, 0.5, 0.7, 1.1}) {
            float end = end(head(tier), tier, seconds);
            float top = top(CarryGrip.of(tier));
            assertTrue(end >= top - 0.1F && end <= top + 2.0F, "tier " + tier + " at " + seconds + ": the head ends at " + end + ", the block starts at " + top);
        }
    }

    /** Nothing of the light shows below the shell round the block, or outside it. */
    @ParameterizedTest
    @ValueSource(ints = {4, 5})
    void theBlockStandsInTheLowestPartOfTheLight(int tier) throws IOException {
        CarryGrip grip = CarryGrip.of(tier);
        float bottom = grip.height() + grip.size() / 2.0F;
        for (double seconds : new double[] {0, 0.3, 0.5, 0.7, 1.1}) {
            float end = end(head(tier), tier, seconds);
            assertTrue(end >= bottom && end <= bottom + grip.size() * 0.1F, "tier " + tier + ": the light ends at " + end + ", the block at " + bottom);
        }
        DroneMesh reaching = grip.reaching(head(tier));
        for (double seconds = 0; seconds < 2; seconds += 0.1) {
            DroneMesh.Pose pose = reaching.pose();
            WrightModel.headPose(reaching, pose, tier, 1.0F, true, seconds);
            float[] box = reaching.bounds(pose);
            float half = Math.max(box[3] - 8.0F, box[5] - 8.0F);
            assertTrue(half <= grip.size() * (HeldGlow.SHELL + 0.005F), "at " + seconds + " the light is " + half + " to each side of a block of " + grip.size());
        }
    }

    /** Below the hull and the head's own body, so it does not cut into the wright. */
    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4, 5})
    void theBlockHangsFreeOfTheHull(int tier) {
        assertTrue(5.5F - top(CarryGrip.of(tier)) * WrightModel.FABRICATOR_SCALE <= 3.5F);
    }
}
