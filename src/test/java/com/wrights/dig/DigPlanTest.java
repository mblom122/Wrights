package com.wrights.dig;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.wrights.WrightsConfig;
import com.wrights.dig.DigPlan.Digger;
import com.wrights.drone.WrightTier;

import static org.junit.jupiter.api.Assertions.*;

class DigPlanTest {
    private static final int STONE = 1000;

    private static Digger digger(String name, int tier, int fortune, int silk) {
        return new Digger(name, tier, tier, tier, fortune, silk, false);
    }

    private static DigPlan plan(DigMode mode, long blocks, int limit, Digger... free) {
        return DigPlan.of(mode, blocks, null, List.of(free), limit, WrightsConfig::digEnergy, tier -> WrightTier.actions(tier, 0));
    }

    @Test
    void aScoutTakesTwelveTicksForAStone() {
        DigPlan plan = plan(DigMode.KEEP, 300, 4, digger("A", WrightTier.SCOUT, 0, 0));
        assertEquals(300 * 12, plan.ticks());
        assertEquals(300L * WrightTier.energyCost(200, 1, 1, 1), plan.energy());
        assertEquals(WrightTier.energyCost(200, 1, 1, 1), plan.each());
    }

    @Test
    void vanishingTakesNoTimeForTheBlockItself() {
        assertTrue(plan(DigMode.VOID, STONE, 4, digger("A", WrightTier.RANGER, 0, 0)).ticks() < plan(DigMode.KEEP, STONE, 4, digger("A", WrightTier.RANGER, 0, 0)).ticks() / 7);
        assertEquals(300 * WrightTier.restTicks(WrightTier.SCOUT), plan(DigMode.VOID, 300, 4, digger("A", WrightTier.SCOUT, 0, 0)).ticks(), "A Scout rests between two blocks");
    }

    @Test
    void onlyThoseWithTheModuleGo() {
        Digger plain = digger("A", WrightTier.APEX, 0, 0);
        Digger lucky = digger("B", WrightTier.SCOUT, 2, 0);
        Digger careful = digger("C", WrightTier.RANGER, 0, 1);
        assertEquals(List.of(lucky), plan(DigMode.FORTUNE, STONE, 4, plain, lucky, careful).crew());
        assertEquals(List.of(careful), plan(DigMode.SILK, STONE, 4, plain, lucky, careful).crew());
        assertEquals(3, plan(DigMode.KEEP, STONE, 4, plain, lucky, careful).crew().size());
        DigPlan nobody = plan(DigMode.SILK, STONE, 4, plain, lucky);
        assertTrue(nobody.crew().isEmpty());
        assertEquals(-1, nobody.ticks());
        assertEquals(-1, nobody.energy());
        assertEquals(800, nobody.each(), "The price is told all the same");
    }

    @Test
    void theBestGoesWhenNotAllCan() {
        Digger scout = digger("A", WrightTier.SCOUT, 0, 0);
        Digger vector = digger("B", WrightTier.VECTOR, 0, 0);
        assertEquals(List.of(vector), plan(DigMode.KEEP, STONE, 1, scout, vector).crew());
        Digger chosen = new Digger("A", 1, 1, 1, 0, 0, false, true);
        assertEquals(List.of(chosen), plan(DigMode.KEEP, STONE, 1, vector, chosen).crew(), "The ones the player picked go first");
    }

    @Test
    void eachPaysForItsOwnLevel() {
        long low = plan(DigMode.FORTUNE, STONE, 1, digger("A", WrightTier.APEX, 1, 0)).energy();
        long high = plan(DigMode.FORTUNE, STONE, 1, digger("A", WrightTier.APEX, 3, 0)).energy();
        long both = plan(DigMode.FORTUNE, STONE, 2, digger("A", WrightTier.APEX, 1, 0), digger("B", WrightTier.APEX, 3, 0)).energy();
        assertTrue(low < both && both < high);
        assertEquals(0, plan(DigMode.KEEP, STONE, 1, new Digger("A", 5, 5, 5, 0, 0, true)).energy(), "A Fusion Core pays");
    }

    @Test
    void anUnknownNumberOfBlocksHasNoTimeAndNoSum() {
        DigPlan plan = plan(DigMode.KEEP, -1, 4, digger("A", WrightTier.SCOUT, 0, 0));
        assertEquals(-1, plan.ticks());
        assertEquals(-1, plan.energy());
        assertEquals(1, plan.crew().size());
        assertEquals(20 / 12.0, plan.perSecond(), 1e-6, "One block in twelve ticks");
    }

    @Test
    void fortuneGoesOnGettingDearerAboveThree() {
        assertEquals(700, WrightsConfig.digEnergy(DigMode.FORTUNE, 3));
        assertEquals(800, WrightsConfig.digEnergy(DigMode.FORTUNE, 4));
        assertEquals(1400, WrightsConfig.digEnergy(DigMode.FORTUNE, 10));
    }
}
