package com.wrights.client;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import net.minecraft.network.chat.contents.TranslatableContents;

import com.wrights.TestConfigs;
import com.wrights.WrightsConfig;
import com.wrights.client.QuickEditLayout.Area;
import com.wrights.dig.DigMode;
import com.wrights.dig.DigPlan;
import com.wrights.dig.DigPlan.Digger;

import static org.junit.jupiter.api.Assertions.*;

class DigCardsTest {
    @BeforeEach
    void fresh() {
        TestConfigs.fresh();
    }

    private static String key(net.minecraft.network.chat.Component text) {
        return ((TranslatableContents) text.getContents()).getKey();
    }

    private static DigPlan plan(DigMode mode, long blocks, int fortune) {
        return DigPlan.of(mode, blocks, List.of(new Digger("A", 1, 1, 1, fortune, 0, false)), 4, WrightsConfig::digEnergy);
    }

    @Test
    void fourCardsStandSideBySideInsideThePage() {
        for (int i = 0; i < 4; i++) {
            Area at = DigCards.card(i);
            MenuChecks.inside(at, new Area(24, 36, 432, 190));
            assertTrue(at.w() >= 100);
            assertTrue(i == 0 || at.x() > DigCards.card(i - 1).x() + DigCards.card(i - 1).w());
        }
    }

    /** The server digs with the real build head in creative too, unless jobs are instant. */
    @Test
    void onlyInstantJobsMakeAScoutDigLikeApex() {
        assertEquals(1, DigCards.head(1, false));
        assertEquals(com.wrights.drone.WrightTier.APEX, DigCards.head(1, true));
    }

    @Test
    void theTimeIsToldInWordsAChildKnows() {
        assertEquals("menu.wrights.dig_time_instant", key(DigCards.time(plan(DigMode.VOID, 512, 0))));
        assertEquals("menu.wrights.dig_time_seconds", key(DigCards.time(plan(DigMode.KEEP, 60, 0))));
        assertEquals("menu.wrights.dig_time_minutes", key(DigCards.time(plan(DigMode.KEEP, 3000, 0))));
        assertNull(DigCards.time(plan(DigMode.KEEP, -1, 0)), "Nobody knows how much ore there is");
        assertNull(DigCards.time(plan(DigMode.FORTUNE, 60, 0)));
    }

    @Test
    void theLastLineSaysWhatIsWrong() {
        DigPlan keep = plan(DigMode.KEEP, 1000, 0);
        assertNull(DigCards.trouble(keep, keep.energy(), team(false, 0)));
        assertEquals("menu.wrights.dig_no_energy", key(DigCards.trouble(keep, keep.energy() - 1, team(false, 0))));
        assertEquals("menu.wrights.dig_nobody", key(DigCards.trouble(plan(DigMode.FORTUNE, 1000, 0), Long.MAX_VALUE, team(false, 0))));
        assertNull(DigCards.trouble(plan(DigMode.FORTUNE, 1000, 1), Long.MAX_VALUE, team(false, 0)));
        assertNull(DigCards.trouble(plan(DigMode.KEEP, -1, 0), 0, team(false, 0)), "It is not known how much it takes");
    }

    private static DigCards.Team team(boolean only, int... fortune) {
        List<Digger> all = java.util.Arrays.stream(fortune).mapToObj(level -> new Digger("A", 1, 1, 1, level, 0, false)).toList();
        return new DigCards.Team(all, List.of(), List.of(), only);
    }

    /** The coal at the port: five wrights, and only one had the module. */
    @Test
    void theDigPageTellsHowManyHaveTheModule() {
        assertEquals("message.wrights.need_fortune", key(DigCards.needs(DigMode.FORTUNE, team(false, 0, 0, 2, 0, 0))));
        assertEquals("message.wrights.need_fortune_none", key(DigCards.needs(DigMode.FORTUNE, team(false, 0, 0))));
        assertEquals("message.wrights.need_fortune_chosen", key(DigCards.needs(DigMode.FORTUNE, team(true, 0))));
        assertNull(DigCards.needs(DigMode.FORTUNE, team(false, 1, 3)));
        assertNull(DigCards.needs(DigMode.KEEP, team(false, 0, 0)));
        DigPlan nobody = plan(DigMode.FORTUNE, 1000, 0);
        assertEquals("menu.wrights.dig_nobody_chosen", key(DigCards.trouble(nobody, 0, team(true, 0))));
        assertEquals("menu.wrights.dig_gear_busy", key(DigCards.trouble(nobody, 0, team(false, 0, 2))), "It has it, but it is on a job");
        assertEquals("menu.wrights.dig_gear_busy", key(DigCards.who(nobody, team(false, 0, 2), false)));
        assertEquals("message.wrights.need_fortune_chosen", key(DigCards.who(nobody, team(true, 0), false)));
        assertEquals("menu.wrights.dig_chosen_away", key(DigCards.who(DigPlan.of(DigMode.KEEP, 9, List.of(), 4, WrightsConfig::digEnergy), team(true), false)));
    }

    /** Nobody goes, because those at home have no power. That is said, and not that they are busy or away. */
    @Test
    void theDigPageTellsWhenPowerIsWhatIsMissing() {
        Digger plain = new Digger("A", 1, 1, 1, 0, 0, false);
        Digger lucky = new Digger("B", 1, 1, 1, 2, 0, false);
        DigCards.Team flat = new DigCards.Team(List.of(plain, lucky), List.of(), List.of(plain, lucky), false);
        for (DigMode mode : List.of(DigMode.KEEP, DigMode.VOID, DigMode.FORTUNE)) {
            DigPlan none = DigPlan.of(mode, 9, flat.free(), 4, WrightsConfig::digEnergy);
            assertEquals("menu.wrights.dig_no_energy", key(DigCards.trouble(none, 0, flat)), mode.id());
            assertEquals("menu.wrights.dig_no_power", key(DigCards.who(none, flat, false)), mode.id());
        }
        DigPlan fortune = DigPlan.of(DigMode.FORTUNE, 9, List.of(), 4, WrightsConfig::digEnergy);
        DigCards.Team busy = new DigCards.Team(List.of(plain, lucky), List.of(), List.of(plain), false);
        assertEquals("menu.wrights.dig_gear_busy", key(DigCards.trouble(fortune, 0, busy)), "The one with Fortune has a job");
        assertEquals("menu.wrights.dig_gear_busy", key(DigCards.who(fortune, busy, false)));
    }

    @Test
    void oneWithoutPowerIsNotCountedAsOneThatCanGo() {
        java.util.UUID flat = java.util.UUID.randomUUID();
        var before = CrewWrights.unpowered;
        CrewWrights.unpowered = () -> java.util.Set.of(flat);
        try {
            org.junit.jupiter.api.Assertions.assertFalse(WrightsClientState.canGo().test(flat));
            org.junit.jupiter.api.Assertions.assertTrue(WrightsClientState.canGo().test(java.util.UUID.randomUUID()));
        } finally {
            CrewWrights.unpowered = before;
        }
    }

    @Test
    void theLevelsFitOnTheirPage() {
        MenuParts parts = new MenuParts();
        new DigLevelsPage().parts(parts);
        MenuChecks.page(parts.all());
        assertEquals(5, parts.all().stream().filter(part -> part.id().startsWith("level/")).count());
    }

    /** A harvest always gives the crystals, also when digging is set to give nothing. */
    @Test
    void aHarvestNeverThrowsTheCrystalsAway() {
        com.wrights.WrightsClientConfig.setDigMode(DigMode.VOID);
        assertEquals(DigMode.KEEP, DigCards.chosen(true));
        assertEquals(DigMode.VOID, DigCards.chosen(false));
        assertEquals("menu.wrights.dig_not_crystals", key(DigCards.lock(DigMode.VOID, true)));
    }
}
