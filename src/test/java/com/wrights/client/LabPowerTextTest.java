package com.wrights.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.wrights.TestConfigs;
import com.wrights.TestLang;
import com.wrights.WrightsConfig;
import com.wrights.block.PortPower.Ports;
import com.wrights.research.ResearchNode;

/** What a player reads about the power of a lab. */
class LabPowerTextTest {
    @BeforeEach
    @AfterEach
    void standard() {
        TestConfigs.fresh();
    }

    private static List<String> gauge(int stored, ResearchNode on, boolean dark, ResearchNode target, Ports ports) {
        return LabPowerText.gauge(stored, 200_000, on, dark, target, ports).stream().map(TestLang::text).toList();
    }

    @Test
    void aCardSaysWhatTheProjectUses() {
        assertEquals("No power needed", TestLang.text(LabPowerText.price(ResearchNode.MINING)));
        assertEquals("20 FE per tick in each lab", TestLang.text(LabPowerText.price(ResearchNode.CORE_RANGER)));
        assertEquals("1,000 FE per tick in each lab", TestLang.text(LabPowerText.price(ResearchNode.CORE_APEX)));
        WrightsConfig.ENERGY.set(false);
        assertNull(LabPowerText.price(ResearchNode.CORE_APEX));
    }

    @Test
    void theGaugeSaysWhatTheLabDoesWithItsPower() {
        assertEquals(List.of("Power: 1,500 of 200,000 FE"), gauge(1_500, null, false, null, Ports.NONE));
        assertEquals("Uses 300 FE per tick now", gauge(1_500, ResearchNode.CORE_TEMPEST, false, ResearchNode.CORE_TEMPEST, Ports.NONE).get(1));
        assertEquals("Will use 300 FE per tick for Tempest Power Core", gauge(1_500, null, false, ResearchNode.CORE_TEMPEST, Ports.NONE).get(1));
        assertTrue(gauge(0, ResearchNode.MINING, false, ResearchNode.MINING, Ports.NONE).get(1).endsWith("needs no power"));
        assertEquals("Powered by Wrightport", gauge(1_500, null, false, null, Ports.POWERING).getLast());
    }

    @Test
    void withoutPowerItSaysWhatToDo() {
        assertEquals(List.of("Power: 12 of 200,000 FE", "This lab has no power", "Needs power: 20 FE per tick", "Put a Coal Generator beside the lab"),
                gauge(12, ResearchNode.CORE_RANGER, true, ResearchNode.CORE_RANGER, Ports.NONE));
        assertEquals("Waiting for the Wrightport to charge. It must be over half full", gauge(12, ResearchNode.CORE_RANGER, true, ResearchNode.CORE_RANGER, Ports.LOW).getLast());
    }

    @Test
    void theShortWordsSayTheSame() {
        assertEquals("Add a Coal Generator", TestLang.text(LabPowerText.howShort(Ports.NONE)));
        assertEquals("The port must charge first", TestLang.text(LabPowerText.howShort(Ports.LOW)));
    }

    @Test
    void theHelpTellsTheRealPricesAndThatPowerNeedsNoResearch() {
        String help = TestLang.text(HelpTopics.words("help.wrights.research.p_power"));
        assertTrue(help.contains("Scout 0, Ranger 20, Vector 80, Tempest 300, Apex 1,000"), help);
        assertTrue(help.contains("Coal Generator") && help.contains("Energy Cable") && help.contains("without research"), help);
        assertFalse(help.contains("%s"));
        WrightsConfig.RESEARCH_FE_PER_TICK.set(List.of(0, 0, 0, 0, 0));
        assertEquals("Labs need no power here.", TestLang.text(HelpTopics.words("help.wrights.research.p_power")));
    }

    @Test
    void aLabHoldsNoLessThanOneTickTakes() {
        assertEquals(200_000, WrightsConfig.labCapacity());
        assertEquals(20, WrightsConfig.researchMostPerTick(2));
        assertEquals(1_000, WrightsConfig.researchMostPerTick(5));
        WrightsConfig.RESEARCH_FE_PER_TICK.set(List.of(0, 0, 0, 0, 500_000));
        assertEquals(500_000, WrightsConfig.labCapacity());
        WrightsConfig.RESEARCH.set(false);
        assertEquals(0, WrightsConfig.researchMostPerTick(5));
    }
}
