package com.wrights.client;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import net.minecraft.client.ParticleStatus;

class SurveyBeamTest {
    @Test
    void itFollowsTheGamesOwnSetting() {
        assertTrue(SurveyBeam.on(3, ParticleStatus.ALL));
        assertTrue(SurveyBeam.on(3, ParticleStatus.DECREASED));
        assertFalse(SurveyBeam.on(3, ParticleStatus.MINIMAL));
        assertFalse(SurveyBeam.on(0, ParticleStatus.ALL), "Not on a survey");
    }
}
