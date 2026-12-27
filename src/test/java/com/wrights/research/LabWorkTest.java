package com.wrights.research;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

/** Many labs on one queue, without a world. */
class LabWorkTest {
    private static final int TICKS = 100;
    private static final int COST = 6;
    private static final int[] PRICE = {0, 0, 20, 80, 300, 1_000};
    private static final long PLENTY = 1_000_000_000L;

    /** A lab with a pile of samples of each age. */
    private static final class Lab implements LabWork.Samples, LabWork.Power {
        final LabWork work = new LabWork();
        final int highest;
        final int[] held = new int[Ages.LAST + 1];
        int room = 64;
        boolean loaded = true;
        /** What a tick costs for each age. Nothing, unless a test is about power. */
        int[] price = new int[Ages.LAST + 1];
        long store;
        long paid;

        Lab(int highest, int age, int count) {
            this.highest = highest;
            held[age] = count;
        }

        @Override
        public int count(int age) {
            return held[age];
        }

        @Override
        public void take(int age) {
            held[age]--;
        }

        @Override
        public boolean giveBack(int age) {
            if (held[age] >= room) {
                return false;
            }
            held[age]++;
            return true;
        }

        @Override
        public boolean pay(int age, boolean simulate) {
            if (store < price[age]) {
                return false;
            }
            if (!simulate) {
                store -= price[age];
                paid += price[age];
            }
            return true;
        }

        Lab power(long store) {
            price = PRICE;
            this.store = store;
            return this;
        }

        /** All its samples, the one it is working on too. */
        int all() {
            return IntStream.of(held).sum() + (work.started() > 0 ? 1 : 0);
        }
    }

    private static final class World {
        final ResearchProgress player = new ResearchProgress();
        final List<Lab> labs = new ArrayList<>();
        final List<ResearchNode> finished = new ArrayList<>();
        int now;

        Lab lab(int highest, int age, int count) {
            Lab lab = new Lab(highest, age, count);
            labs.add(lab);
            return lab;
        }

        World labs(int count, int samples) {
            for (int i = 0; i < count; i++) {
                lab(Ages.LAST, 1, samples);
            }
            return this;
        }

        void run(int ticks) {
            for (int i = 0; i < ticks; i++) {
                now++;
                for (Lab lab : labs) {
                    ResearchNode done = lab.loaded ? lab.work.tick(player, lab, lab, lab, lab.highest, node -> COST, TICKS, now) : null;
                    if (done != null && player.has(done)) {
                        finished.add(done);
                    }
                    for (ResearchNode node : ResearchNode.values()) {
                        assertTrue(player.has(node) || player.points(node, COST) + player.labs().claimed(node) <= COST, "Too many samples in " + node);
                    }
                }
            }
        }

        int samples() {
            return labs.stream().mapToInt(Lab::all).sum();
        }

        int points(ResearchNode node) {
            return player.points(node, COST);
        }
    }

    private static World on(ResearchNode... queue) {
        World world = new World();
        for (ResearchNode node : queue) {
            world.player.line().toggle(node, ResearchSet.EMPTY, Ages.LAST, Ages.LAST);
        }
        return world;
    }

    @Test
    void eachExtraLabAddsALittleLess() {
        assertEquals(0, LabTeam.total(0));
        assertEquals(1.0, LabTeam.total(1), 1e-9);
        assertEquals(1.8, LabTeam.total(2), 1e-9);
        assertEquals(2.44, LabTeam.total(3), 1e-9);
        assertEquals(2.952, LabTeam.total(4), 1e-9);
        assertTrue(LabTeam.total(20) > 4.9 && LabTeam.total(2_000) <= 5);
    }

    /** The time the first round of samples takes is what the speed says it should be. */
    @Test
    void theLabsTogetherAreAsFastAsTheRuleSays() {
        for (int labs : new int[] {1, 2, 4, 6}) {
            World world = on(ResearchNode.MINING).labs(labs, 1);
            int ticks = (int) Math.ceil(TICKS * labs / LabTeam.total(labs));
            world.run(ticks - 3);
            assertEquals(0, world.points(ResearchNode.MINING), labs + " labs were too fast");
            world.run(6);
            assertEquals(labs, world.player.has(ResearchNode.MINING) ? COST : world.points(ResearchNode.MINING), labs + " labs were too slow");
        }
    }

    @Test
    void aProjectUsesTheSameNumberOfSamplesHoweverManyLabsThereAre() {
        for (int labs : new int[] {1, 3, 10, 20}) {
            World world = on(ResearchNode.MINING).labs(labs, 10);
            world.run(TICKS * (COST + 1) * 4);
            assertTrue(world.player.has(ResearchNode.MINING));
            assertEquals(List.of(ResearchNode.MINING), world.finished);
            assertEquals(labs * 10 - COST, world.samples(), labs + " labs");
            assertEquals(0, world.player.labs().working());
        }
    }

    /** 1 % left, and ten labs that each have one sample. */
    @Test
    void tenLabsWithOneSampleEachUseOnlyTheOneThatIsNeeded() {
        World world = on(ResearchNode.MINING).labs(10, 1);
        world.player.restore(ResearchNode.MINING, 1, COST - 1);
        world.run(TICKS / 2);
        assertEquals(1, world.player.labs().working());
        assertEquals(9, world.labs.stream().filter(lab -> lab.held[1] == 1).count(), "A sample was started that is not needed");
        world.run(TICKS);
        assertEquals(List.of(ResearchNode.MINING), world.finished);
        assertEquals(9, world.samples());
    }

    @Test
    void theOtherNineGoStraightOnToTheNextProject() {
        World world = on(ResearchNode.MINING, ResearchNode.SOLAR).labs(10, 1);
        world.player.restore(ResearchNode.MINING, 1, COST - 1);
        world.run(1);
        assertEquals(1, world.player.labs().claimed(ResearchNode.MINING));
        assertEquals(COST, world.player.labs().claimed(ResearchNode.SOLAR));
        assertSame(ResearchNode.MINING, world.player.line().target(), "The first project stays the one that is shown");
        world.run(TICKS * 10);
        assertTrue(world.player.has(ResearchNode.MINING) && world.player.has(ResearchNode.SOLAR));
        assertEquals(10 - 1 - COST, world.samples());
    }

    @Test
    void twoLabsFinishingInTheSameTickFinishItOnce() {
        World world = on(ResearchNode.MINING).labs(2, 5);
        world.player.restore(ResearchNode.MINING, 1, COST - 2);
        world.run(TICKS * 3);
        assertEquals(List.of(ResearchNode.MINING), world.finished);
        assertEquals(8, world.samples());
        assertNull(world.player.line().target());
    }

    @Test
    void aLabThatRunsEmptyLowersTheSpeedAtOnce() {
        World world = on(ResearchNode.MINING).labs(1, 5);
        world.lab(Ages.LAST, 1, 1);
        world.run(5);
        assertEquals(2, world.player.labs().working());
        world.run(TICKS * 2 - 5);
        assertEquals(1, world.player.labs().working());
    }

    @Test
    void aBasicLabRestsWhileTheProjectIsTooHardForIt() {
        World world = new World();
        world.player.setAge(3);
        world.player.finish(ResearchNode.CORE_RANGER);
        world.player.line().toggle(ResearchNode.CORE_VECTOR, world.player.mask(), 3, Ages.LAST);
        world.player.line().toggle(ResearchNode.MINING, world.player.mask(), 3, Ages.LAST);
        Lab basic = world.lab(Ages.BASIC_LAB, 3, 5);
        world.run(TICKS * 2);
        assertEquals(5, basic.held[3]);
        assertEquals(LabTeam.Wait.LAB, world.player.waits());
        Lab better = world.lab(Ages.LAST, 1, 5);
        world.run(1);
        assertEquals(LabTeam.Wait.SAMPLES, world.player.waits());
        better.held[3] = 1;
        world.run(1);
        assertEquals(LabTeam.Wait.NOTHING, world.player.waits());
        assertEquals(1, world.player.labs().working());
    }

    @Test
    void twoPlayersDoNotAffectEachOther() {
        World one = on(ResearchNode.MINING).labs(3, 5);
        World two = on(ResearchNode.MINING).labs(1, 5);
        one.run(TICKS);
        two.run(TICKS);
        assertEquals(1, two.points(ResearchNode.MINING));
        assertEquals(1, two.player.labs().working());
        assertEquals(3, one.player.labs().working());
    }

    @Test
    void theProjectsOwnAgeIsUsedFirstThenTheNearestLater() {
        World world = on(ResearchNode.MINING);
        Lab lab = world.lab(Ages.LAST, 5, 1);
        lab.held[1] = 1;
        lab.held[3] = 1;
        world.run(1);
        assertEquals(1, lab.work.started());
        world.run(TICKS);
        assertEquals(3, lab.work.started());
        world.run(TICKS);
        assertEquals(5, lab.work.started());
    }

    @Test
    void aSampleOfTooEarlyAnAgeIsNotTouched() {
        World world = on(ResearchNode.CORE_RANGER);
        world.player.setAge(2);
        Lab lab = world.lab(Ages.LAST, 1, 4);
        world.run(TICKS);
        assertEquals(4, lab.held[1]);
        assertEquals(LabTeam.Wait.SAMPLES, world.player.waits());
    }

    /** Stopping, switching and finishing by a command never use up a sample, nor the time put into it. */
    @Test
    void aStartedSampleGoesOnIntoTheNextProjectOrBack() {
        World world = on(ResearchNode.MINING, ResearchNode.SOLAR).labs(1, 3);
        Lab lab = world.labs.getFirst();
        world.run(60);
        world.player.line().pick(ResearchNode.MINING, ResearchSet.EMPTY, Ages.LAST, Ages.LAST);
        world.run(41);
        assertEquals(0, world.points(ResearchNode.MINING));
        assertEquals(1, world.points(ResearchNode.SOLAR), "The sample did not go on into the next project");
        world.player.finish(ResearchNode.SOLAR);
        world.run(1);
        assertEquals(2, lab.held[1], "The sample did not come back");
        assertEquals(0, lab.work.started());
        assertEquals(0, world.player.labs().working());
    }

    @Test
    void theTimePutIntoAReturnedSampleCountsForTheNextOfItsAge() {
        World world = on(ResearchNode.MINING).labs(1, 1);
        world.run(80);
        world.player.line().pick(ResearchNode.MINING, ResearchSet.EMPTY, Ages.LAST, Ages.LAST);
        world.run(1);
        assertEquals(1, world.labs.getFirst().held[1]);
        world.player.line().pick(ResearchNode.MINING, ResearchSet.EMPTY, Ages.LAST, Ages.LAST);
        world.run(20);
        assertEquals(1, world.points(ResearchNode.MINING));
        assertEquals(0, world.samples());
    }

    @Test
    void aFullLabKeepsTheStartedSampleUntilThereIsRoom() {
        World world = on(ResearchNode.MINING).labs(1, 5);
        Lab lab = world.labs.getFirst();
        world.run(1);
        lab.room = 4;
        world.player.line().pick(ResearchNode.MINING, ResearchSet.EMPTY, Ages.LAST, Ages.LAST);
        world.run(5);
        assertEquals(1, lab.work.started());
        assertEquals(5, world.samples());
        lab.held[1] = 0;
        world.run(1);
        assertEquals(0, lab.work.started());
        assertEquals(1, lab.held[1]);
    }

    /** A lab out of reach with a claim must not hold the project up, and is not counted twice when it is back. */
    @Test
    void anUnloadedLabGivesItsClaimToTheOthers() {
        World world = on(ResearchNode.MINING).labs(2, 5);
        world.player.restore(ResearchNode.MINING, 1, COST - 1);
        Lab first = world.labs.getFirst();
        world.run(5);
        assertEquals(1, first.work.started());
        first.loaded = false;
        world.run(TICKS + LabTeam.SILENT + 2);
        assertEquals(List.of(ResearchNode.MINING), world.finished);
        first.loaded = true;
        world.run(TICKS * 2);
        assertEquals(List.of(ResearchNode.MINING), world.finished);
        assertEquals(9, world.samples());
    }

    @Test
    void aBrokenLabGivesItsClaimBackAtOnce() {
        World world = on(ResearchNode.MINING).labs(2, 5);
        world.player.restore(ResearchNode.MINING, 1, COST - 1);
        world.run(5);
        Lab first = world.labs.removeFirst();
        world.player.labs().leave(first);
        assertEquals(1, first.work.stop(), "The started sample drops whole");
        world.run(TICKS + 1);
        assertTrue(world.player.has(ResearchNode.MINING));
        assertEquals(4, world.samples());
    }

    /** Emptied but still standing, a lab must not count as one that works. */
    @Test
    void anEmptiedLabIsNotCounted() {
        World world = on(ResearchNode.MINING).labs(1, 1);
        world.run(5);
        world.labs.getFirst().work.stop();
        world.run(1);
        assertEquals(0, world.player.labs().working());
        assertEquals(LabTeam.Wait.SAMPLES, world.player.waits());
    }

    /** What is saved: the started sample and the time in it. The claims are taken again. */
    @Test
    void labsSavedInTheMiddleGoOnWhereTheyWere() {
        World world = on(ResearchNode.MINING).labs(3, 2);
        world.run(TICKS);
        World loaded = on(ResearchNode.MINING);
        loaded.player.restore(ResearchNode.MINING, 1, world.points(ResearchNode.MINING));
        for (Lab lab : world.labs) {
            Lab copy = loaded.lab(Ages.LAST, 1, lab.held[1]);
            copy.work.restore(lab.work.started(), lab.work.spent());
        }
        world.run(TICKS * 2);
        loaded.run(TICKS * 2);
        assertEquals(world.samples(), loaded.samples());
        assertEquals(world.finished, loaded.finished);
        assertEquals(world.points(ResearchNode.MINING), loaded.points(ResearchNode.MINING));
    }

    /** Between two samples a lab stays at work, so its hologram does not blink and the others keep their pace. */
    @Test
    void aLabGoesStraightOnToItsNextSample() {
        World world = on(ResearchNode.MINING).labs(2, 5);
        for (int i = 0; i < TICKS * 2; i++) {
            world.run(1);
            assertEquals(2, world.player.labs().working(), "in tick " + i);
        }
    }

    @Test
    void theShownProgressCountsEveryLab() {
        World world = on(ResearchNode.MINING).labs(2, 2);
        world.run(TICKS / 2);
        assertEquals(TICKS / 2 * 1.8 / TICKS, world.player.labs().started(ResearchNode.MINING), 0.02);
        assertFalse(world.player.has(ResearchNode.MINING));
    }

    // ------------------------------------------------------------------ power

    /** One project of that age, open, and the player in the last age. */
    private static World onAge(ResearchNode... nodes) {
        World world = new World();
        world.player.setAge(Ages.LAST);
        for (ResearchNode node : nodes) {
            open(world, node);
            world.player.line().toggle(node, world.player.mask(), Ages.LAST, Ages.LAST);
        }
        return world;
    }

    private static void open(World world, ResearchNode node) {
        for (ResearchNode need : node.needs()) {
            open(world, need);
            world.player.finish(need);
        }
    }

    private static final ResearchNode[] EACH_AGE = {ResearchNode.MINING, ResearchNode.CORE_RANGER, ResearchNode.CORE_VECTOR, ResearchNode.CORE_TEMPEST, ResearchNode.CORE_APEX};

    /** Also with a better sample: the project decides the price. */
    @Test
    void aSampleCostsWhatTheAgeOfItsProjectSays() {
        for (int age = 1; age <= Ages.LAST; age++) {
            for (int sample : new int[] {age, Ages.LAST}) {
                World world = onAge(EACH_AGE[age - 1]);
                Lab lab = world.lab(Ages.LAST, sample, 1).power(PLENTY);
                world.run(TICKS * 3);
                assertEquals(1, world.points(EACH_AGE[age - 1]), "age " + age);
                assertEquals((long) PRICE[age] * TICKS, lab.paid, "age " + age + " with a sample of " + sample);
            }
        }
    }

    @Test
    void everyLabPaysTheFullPriceHoweverManyThereAre() {
        for (int labs : new int[] {2, 4}) {
            World world = onAge(ResearchNode.CORE_VECTOR);
            for (int i = 0; i < labs; i++) {
                world.lab(Ages.LAST, 3, 1).power(PLENTY);
            }
            world.run(50);
            for (Lab lab : world.labs) {
                assertEquals(80 * 50, lab.paid, labs + " labs");
            }
            world.run(TICKS * 4);
            assertEquals(labs, world.points(ResearchNode.CORE_VECTOR));
            long ticks = Math.round(TICKS * labs / LabTeam.total(labs));
            for (Lab lab : world.labs) {
                assertEquals(80 * ticks, lab.paid, 80 * 2, labs + " labs, each slower and so paying for longer");
            }
        }
    }

    @Test
    void scoutProjectsNeedNoPowerInAnyLab() {
        for (int highest : new int[] {Ages.BASIC_LAB, Ages.LAST}) {
            World world = on(ResearchNode.MINING);
            Lab lab = world.lab(highest, 1, COST).power(0);
            world.run(TICKS * COST + 5);
            assertTrue(world.player.has(ResearchNode.MINING));
            assertEquals(0, lab.paid);
        }
    }

    @Test
    void aLabWithoutPowerTouchesNothingAndSaysSo() {
        World world = onAge(ResearchNode.CORE_RANGER);
        Lab lab = world.lab(Ages.BASIC_LAB, 2, 3).power(19);
        world.run(TICKS * 2);
        assertEquals(3, lab.held[2], "It started a sample");
        assertEquals(19, lab.store, "Less than a tick's worth was used");
        assertEquals(0, world.player.labs().working());
        assertEquals(LabTeam.Wait.POWER, world.player.waits());
        assertTrue(lab.work.dark());
        assertEquals(ResearchNode.CORE_RANGER, lab.work.wants());
        lab.store = PLENTY;
        world.run(1);
        assertEquals(LabTeam.Wait.NOTHING, world.player.waits());
        assertFalse(lab.work.dark());
        assertEquals(1, world.player.labs().working());
    }

    /** Power is only what is missing when all else is there. */
    @Test
    void theOtherReasonsComeBeforePower() {
        World world = onAge(ResearchNode.CORE_VECTOR);
        Lab basic = world.lab(Ages.BASIC_LAB, 2, 3).power(0);
        world.run(1);
        assertEquals(LabTeam.Wait.LAB, world.player.waits());
        Lab empty = world.lab(Ages.LAST, 1, 3).power(0);
        world.run(1);
        assertEquals(LabTeam.Wait.SAMPLES, world.player.waits());
        assertFalse(basic.work.dark() || empty.work.dark());
        empty.held[3] = 1;
        world.run(1);
        assertEquals(LabTeam.Wait.POWER, world.player.waits());
        world.player.setAge(2);
        world.run(1);
        assertEquals(LabTeam.Wait.AGE, world.player.waits());
    }

    @Test
    void aSampleGoesOnWhereItWasWhenThePowerComesBack() {
        World world = onAge(ResearchNode.CORE_RANGER);
        Lab lab = world.lab(Ages.LAST, 2, 3).power(20 * 60);
        world.run(500);
        assertEquals(20 * 60, lab.paid);
        assertEquals(60, lab.work.spent()[2], 1e-6);
        assertEquals(2, lab.work.started(), "It let go of its sample");
        assertEquals(2, lab.held[2]);
        assertEquals(0, world.points(ResearchNode.CORE_RANGER));
        assertEquals(0, world.player.labs().working());
        assertEquals(0.6, world.player.labs().started(ResearchNode.CORE_RANGER), 1e-6, "The bar must not fall back");
        lab.store = 20 * 40;
        world.run(39);
        assertEquals(0, world.points(ResearchNode.CORE_RANGER));
        world.run(1);
        assertEquals(1, world.points(ResearchNode.CORE_RANGER));
        assertEquals(20 * TICKS, lab.paid);
        assertEquals(2, world.samples());
    }

    @Test
    void aLabWithoutPowerDoesNotSlowTheOthers() {
        World world = onAge(ResearchNode.CORE_RANGER);
        world.lab(Ages.LAST, 2, 5).power(20 * 10);
        Lab good = world.lab(Ages.LAST, 2, 5).power(PLENTY);
        world.run(10);
        assertEquals(2, world.player.labs().working());
        double before = good.work.spent()[2];
        world.run(20);
        assertEquals(1, world.player.labs().working());
        assertEquals(before + 20, good.work.spent()[2], 0.2, "It is still as slow as one of two");
        assertEquals(LabTeam.Wait.NOTHING, world.player.waits());
    }

    /** The one without power began the last sample. The other must be able to finish, and nothing may come after. */
    @Test
    void theLastSampleGoesToTheLabWithPower() {
        World world = onAge(ResearchNode.CORE_RANGER);
        world.player.restore(ResearchNode.CORE_RANGER, 1, COST - 1);
        Lab poor = world.lab(Ages.LAST, 2, 2).power(20 * 30);
        Lab good = world.lab(Ages.LAST, 2, 2).power(PLENTY);
        world.run(30);
        assertEquals(2, good.held[2], "Two worked on one place");
        world.run(TICKS + 5);
        assertEquals(List.of(ResearchNode.CORE_RANGER), world.finished);
        assertEquals(1, good.all());
        assertEquals(2, poor.all(), "The sample it had begun is lost");
        assertEquals(0, poor.work.started());
        long paid = poor.paid + good.paid;
        poor.store = PLENTY;
        world.run(TICKS * 2);
        assertEquals(List.of(ResearchNode.CORE_RANGER), world.finished);
        assertEquals(3, world.samples());
        assertEquals(paid, poor.paid + good.paid, "They paid with nothing to do");
        assertFalse(poor.work.dark());
        assertEquals(30, poor.work.spent()[2], 1e-6, "The time in its sample is lost");
    }

    /** Power comes back while the other is on the last sample: it must wait, not start one too many. */
    @Test
    void aLabWhosePlaceWasTakenDoesNotStartOneTooMany() {
        World world = onAge(ResearchNode.CORE_RANGER);
        world.player.restore(ResearchNode.CORE_RANGER, 1, COST - 1);
        Lab poor = world.lab(Ages.LAST, 2, 1).power(20 * 90);
        world.lab(Ages.LAST, 2, 1).power(PLENTY);
        world.run(95);
        poor.store = PLENTY;
        world.run(TICKS * 2);
        assertEquals(List.of(ResearchNode.CORE_RANGER), world.finished);
        assertEquals(1, world.samples());
    }

    @Test
    void anotherProjectMidSampleCostsWhatItsOwnAgeSays() {
        World world = onAge(ResearchNode.CORE_RANGER);
        Lab lab = world.lab(Ages.LAST, 5, 2).power(PLENTY);
        world.run(40);
        assertEquals(20 * 40, lab.paid);
        open(world, ResearchNode.CORE_VECTOR);
        world.player.line().pick(ResearchNode.CORE_VECTOR, world.player.mask(), Ages.LAST, Ages.LAST);
        world.run(60);
        assertEquals(20 * 40 + 80 * 60, lab.paid);
        assertEquals(1, world.points(ResearchNode.CORE_VECTOR));
        assertEquals(1, world.samples());
    }

    /** It can do the free project at once, also with a sample begun for the dear one. */
    @Test
    void aLabWithoutPowerGoesOnWithAProjectThatNeedsNone() {
        World world = onAge(ResearchNode.CORE_RANGER);
        Lab lab = world.lab(Ages.LAST, 2, 2).power(20 * 40);
        world.run(80);
        world.player.line().pick(ResearchNode.MINING, world.player.mask(), Ages.LAST, Ages.LAST);
        world.run(60);
        assertEquals(1, world.points(ResearchNode.MINING));
        assertEquals(20 * 40, lab.paid);
        assertEquals(1, world.samples());
    }

    /** Half the power is half the speed, and the lab does not blink for it. */
    @Test
    void aWeakSupplyWorksSlowlyWithoutBlinking() {
        World world = onAge(ResearchNode.CORE_RANGER);
        Lab lab = world.lab(Ages.LAST, 2, 2).power(20);
        for (int i = 0; i < TICKS; i++) {
            world.run(1);
            lab.store += 10;
            assertFalse(lab.work.dark(), "in tick " + i);
            assertEquals(LabTeam.Wait.NOTHING, world.player.waits(), "in tick " + i);
            assertEquals(1, world.player.labs().shown(), "in tick " + i);
        }
        assertEquals(TICKS / 2.0, lab.work.spent()[2], 1.5);
        lab.store = 0;
        world.run(41);
        assertTrue(lab.work.dark());
        assertEquals(LabTeam.Wait.POWER, world.player.waits());
        assertEquals(0, world.player.labs().shown());
    }

    @Test
    void aLabThatRestsOrHasNothingToDoPaysNothing() {
        World world = onAge(ResearchNode.CORE_RANGER);
        world.player.restore(ResearchNode.CORE_RANGER, 1, COST - 1);
        world.lab(Ages.LAST, 2, 2).power(PLENTY);
        Lab rests = world.lab(Ages.LAST, 2, 2).power(PLENTY);
        Lab empty = world.lab(Ages.LAST, 2, 0).power(PLENTY);
        world.run(TICKS * 3);
        assertEquals(0, rests.paid);
        assertEquals(0, empty.paid);
        assertEquals(20 * TICKS, world.labs.getFirst().paid);
        assertFalse(rests.work.dark() || empty.work.dark());
    }

    @Test
    void whatIsSavedMidSampleGoesOnWithoutPayingTwice() {
        World world = onAge(ResearchNode.CORE_RANGER);
        Lab lab = world.lab(Ages.LAST, 2, 1).power(20 * 30);
        world.run(60);
        World loaded = onAge(ResearchNode.CORE_RANGER);
        Lab copy = loaded.lab(Ages.LAST, 2, lab.held[2]).power(0);
        copy.work.restore(lab.work.started(), lab.work.spent());
        loaded.run(5);
        assertTrue(copy.work.dark());
        assertEquals(2, copy.work.started());
        copy.store = PLENTY;
        loaded.run(70);
        assertEquals(1, loaded.points(ResearchNode.CORE_RANGER));
        assertEquals(20 * 70, copy.paid);
    }

    /** Labs whose power comes and goes at random. World.run checks in each tick that no project has too many samples. */
    @Test
    void nothingIsLostOrDoubledHoweverThePowerComesAndGoes() {
        for (int seed = 0; seed < 40; seed++) {
            var random = new java.util.Random(seed);
            World world = onAge(ResearchNode.CORE_RANGER, ResearchNode.MINING, ResearchNode.CORE_VECTOR);
            for (int i = 0; i < 4; i++) {
                world.lab(Ages.LAST, 3, 10).power(0);
            }
            for (int i = 0; i < 4_000; i++) {
                if (random.nextInt(30) == 0) {
                    world.labs.get(random.nextInt(4)).store = random.nextInt(2_500);
                }
                world.run(1);
                int used = world.finished.size() * COST;
                for (ResearchNode node : List.of(ResearchNode.CORE_RANGER, ResearchNode.MINING, ResearchNode.CORE_VECTOR)) {
                    used += world.player.has(node) ? 0 : world.points(node);
                }
                assertEquals(40 - used, world.samples(), "seed " + seed + " tick " + i);
            }
            assertTrue(world.finished.size() >= 1 && world.finished.stream().distinct().count() == world.finished.size(), "seed " + seed + ": " + world.finished);
        }
    }
}
