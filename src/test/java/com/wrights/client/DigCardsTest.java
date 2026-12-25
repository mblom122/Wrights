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
        assertNull(DigCards.trouble(keep, keep.energy()));
        assertEquals("menu.wrights.dig_no_energy", key(DigCards.trouble(keep, keep.energy() - 1)));
        assertEquals("menu.wrights.dig_nobody", key(DigCards.trouble(plan(DigMode.FORTUNE, 1000, 0), Long.MAX_VALUE)));
        assertNull(DigCards.trouble(plan(DigMode.FORTUNE, 1000, 1), Long.MAX_VALUE));
        assertNull(DigCards.trouble(plan(DigMode.KEEP, -1, 0), 0), "It is not known how much it takes");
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
