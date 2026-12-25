package com.wrights.drone;

import com.wrights.research.ResearchSet;
import static org.junit.jupiter.api.Assertions.*;

import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import org.junit.jupiter.api.Test;

import com.wrights.research.ResearchNode;

class AssemblyPlanTest {
    private static final int ROTOR = PartSlot.ROTOR.ordinal();
    private static final int FABRICATOR = PartSlot.FABRICATOR.ordinal();
    private static final int CORE = PartSlot.CORE.ordinal();
    private static final int CHASSIS = PartSlot.CHASSIS.ordinal();

    private static int[] counts(int rotor, int fabricator, int core, int chassis) {
        int[] out = new int[4];
        out[ROTOR] = rotor;
        out[FABRICATOR] = fabricator;
        out[CORE] = core;
        out[CHASSIS] = chassis;
        return out;
    }

    @Test
    void newWrightNeedsEveryPartAndReturnsNothing() {
        assertEquals(2, AssemblyPlan.target(null, 2));
        assertEquals(0, AssemblyPlan.target(null, 0));
        assertArrayEquals(counts(4, 1, 1, 1), AssemblyPlan.needs(null, 2));
        assertArrayEquals(counts(0, 0, 0, 0), AssemblyPlan.returns(null, 2));
    }

    @Test
    void scoutToRangerNeedsAllFourSlots() {
        assertTrue(AssemblyPlan.whole(Loadout.SCOUT));
        assertEquals(2, AssemblyPlan.target(Loadout.SCOUT, 0));
        assertArrayEquals(counts(4, 1, 1, 1), AssemblyPlan.needs(Loadout.SCOUT, 2));
        assertArrayEquals(counts(4, 1, 1, 1), AssemblyPlan.returns(Loadout.SCOUT, 2));
        assertEquals(new Loadout(2, 2, 2, 2), AssemblyPlan.result(2));
    }

    /** Whatever an old wright was given, an assembler has a next job for it until it is a whole Apex. */
    @Test
    void noWrightIsLeftWithoutAWayOn() {
        for (int chassis = 1; chassis <= 5; chassis++) {
            for (int rotor = 0; rotor <= chassis; rotor++) {
                for (int fabricator = 0; fabricator <= chassis; fabricator++) {
                    for (int core = 0; core <= chassis; core++) {
                        var parts = new Loadout(rotor, fabricator, core, chassis);
                        int target = AssemblyPlan.target(parts, 0);
                        if (AssemblyPlan.whole(parts)) {
                            assertEquals(chassis == 5 ? 0 : chassis + 1, target, parts.toString());
                        } else {
                            assertEquals(chassis, target, parts + " is made whole first");
                            assertEquals(0, AssemblyPlan.needs(parts, target)[CHASSIS], parts + " keeps its chassis");
                        }
                        assertEquals(target != 0 && target <= 3, AssemblyPlan.basicCan(parts), parts.toString());
                    }
                }
            }
        }
    }

    @Test
    void everyTierNeedsTheFinishedOneBelow() {
        for (int tier = 1; tier <= 5; tier++) {
            assertEquals(tier - 1, AssemblyPlan.missingWright(null, tier), "straight from parts");
            for (int kit = 0; kit <= 5; kit++) {
                assertEquals(kit > tier + 1 ? kit - 1 : 0, AssemblyPlan.missingWright(AssemblyPlan.result(tier), kit), tier + " to " + kit);
            }
        }
        assertEquals(2, AssemblyPlan.missingWright(new Loadout(1, 2, 2, 2), 3), "An unfinished Ranger is no Ranger yet");
        assertFalse(AssemblyPlan.upgrades(null, 1));
        assertFalse(AssemblyPlan.upgrades(new Loadout(1, 2, 2, 2), 2));
        assertTrue(AssemblyPlan.upgrades(Loadout.SCOUT, 2));
    }

    @Test
    void upgradeStepsFollowEachOther() {
        float before = 0F;
        java.util.Set<Integer> parts = new java.util.TreeSet<>();
        for (var step : UpgradePlan.Step.values()) {
            assertEquals(before, step.begins());
            assertTrue(step.ends() > before);
            assertEquals(step, UpgradePlan.step(step.begins()));
            before = step.ends();
            if (step.part() >= 0) {
                assertTrue(parts.add(step.part()));
            }
            var turn = UpgradePlan.turn((step.begins() + step.ends()) / 2F);
            if (!step.turns()) {
                boolean head = step == UpgradePlan.Step.HEAD_OFF || step == UpgradePlan.Step.HEAD_ON;
                assertEquals(new AssemblyPlan.Turn(head ? 1F : 0F, 0F), turn, step.name());
            }
        }
        assertEquals(1F, before);
        assertEquals(UpgradePlan.PARTS, parts.size());
        assertEquals(new AssemblyPlan.Turn(0F, 0F), UpgradePlan.turn(1F));
    }

    @Test
    void mixedWrightIsMadeWholeFirst() {
        Loadout mixed = new Loadout(3, 1, 3, 3);
        assertFalse(AssemblyPlan.whole(mixed));
        assertEquals(3, AssemblyPlan.target(mixed, 0));
        assertArrayEquals(counts(0, 1, 0, 0), AssemblyPlan.needs(mixed, 3));
        assertArrayEquals(counts(0, 1, 0, 0), AssemblyPlan.returns(mixed, 3));
    }

    @Test
    void missingRotorsAreFilled() {
        Loadout two = new Loadout(2, 2, 2, 2, 2);
        assertEquals(2, AssemblyPlan.target(two, 0));
        assertArrayEquals(counts(2, 0, 0, 0), AssemblyPlan.needs(two, 2));
        assertArrayEquals(counts(0, 0, 0, 0), AssemblyPlan.returns(two, 2));
    }

    @Test
    void wholeApexHasNothingToDo() {
        assertEquals(0, AssemblyPlan.target(new Loadout(5, 5, 5, 5), 0));
    }

    @Test
    void partsInEqualsPartsOut() {
        for (int chassis = 1; chassis <= 5; chassis++) {
            for (int rotor = 0; rotor <= chassis; rotor++) {
                for (int fabricator = 0; fabricator <= chassis; fabricator++) {
                    for (int core = 0; core <= chassis; core++) {
                        for (int rotors = 1; rotors <= 4; rotors++) {
                            Loadout before = new Loadout(rotor, fabricator, core, chassis, rotors);
                            int target = AssemblyPlan.target(before, 0);
                            if (target == 0) {
                                continue;
                            }
                            int[] needs = AssemblyPlan.needs(before, target);
                            int[] returns = AssemblyPlan.returns(before, target);
                            Map<String, Integer> in = new TreeMap<>();
                            Map<String, Integer> out = new TreeMap<>();
                            Loadout after = AssemblyPlan.result(target);
                            for (PartSlot slot : PartSlot.values()) {
                                int at = slot.ordinal();
                                in.merge(slot + "" + before.tier(slot), before.count(slot), Integer::sum);
                                in.merge(slot + "" + target, needs[at], Integer::sum);
                                out.merge(slot + "" + target, after.count(slot), Integer::sum);
                                out.merge(slot + "" + before.tier(slot), returns[at], Integer::sum);
                            }
                            in.values().removeIf(n -> n == 0);
                            out.values().removeIf(n -> n == 0);
                            assertEquals(in, out, before.toString());
                        }
                    }
                }
            }
        }
    }

    @Test
    void shownStartsAsFrameAndEndsWhole() {
        assertEquals(new Loadout(0, 0, 0, 2), AssemblyPlan.shown(2, 0F, false));
        assertEquals(new Loadout(0, 0, 0, 2), AssemblyPlan.shown(2, 0.05F, false));
        assertEquals(1, AssemblyPlan.shown(2, 0.14F, false).rotors());
        assertEquals(4, AssemblyPlan.shown(2, 0.48F, false).rotors());
        assertFalse(AssemblyPlan.shown(2, 0.48F, false).has(PartSlot.CORE));
        assertTrue(AssemblyPlan.shown(2, 0.7F, false).has(PartSlot.CORE));
        assertFalse(AssemblyPlan.shown(2, 0.7F, false).has(PartSlot.FABRICATOR));
        assertTrue(AssemblyPlan.shown(2, 0.95F, false).has(PartSlot.FABRICATOR));
        assertEquals(new Loadout(2, 2, 2, 2), AssemblyPlan.shown(2, 1F, false));
        assertEquals(new Loadout(5, 5, 5, 5), AssemblyPlan.shown(5, 1F, true));
    }

    @Test
    void onePartAtATimeInOrder() {
        String order = "";
        for (int i = 0; i <= 1000; i++) {
            var now = AssemblyPlan.fitting(i / 1000F, false);
            assertTrue(now.size() <= 1);
            if (!now.isEmpty()) {
                var part = now.getFirst();
                assertTrue(part.step() >= 0F && part.step() <= 1F);
                assertEquals(part.slot() == PartSlot.ROTOR, part.rotor() >= 0);
                String name = part.slot().name().charAt(0) + (part.rotor() < 0 ? "" : "" + part.rotor()) + " ";
                if (!order.endsWith(name)) {
                    order += name;
                }
            }
        }
        assertEquals("R0 R1 R2 R3 C F ", order);
        assertTrue(AssemblyPlan.fitting(0.05F, false).isEmpty());
        assertTrue(AssemblyPlan.fitting(1F, false).isEmpty());
    }

    @Test
    void wrightIsOnItsBackForTheHeadOnly() {
        for (int i = 0; i <= 1000; i++) {
            float progress = i / 1000F;
            var turn = AssemblyPlan.turn(progress);
            for (var part : AssemblyPlan.fitting(progress, false)) {
                assertEquals(part.slot() == PartSlot.FABRICATOR ? 1F : 0F, turn.over(), 1.0E-4F, "at " + progress);
                assertEquals(0F, turn.lift(), 1.0E-4F, "at " + progress);
            }
        }
        assertEquals(1F, AssemblyPlan.turn(0.65F).lift(), 0.01F);
        assertEquals(1F, AssemblyPlan.turn(0.92F).lift(), 0.01F);
        assertEquals(new AssemblyPlan.Turn(0F, 0F), AssemblyPlan.turn(1F));
    }

    @Test
    void togetherFitsFourRotorsAtOnce() {
        assertEquals(4, AssemblyPlan.fitting(0.3F, true).size());
        assertEquals(2, AssemblyPlan.fitting(0.8F, true).size());
    }

    @Test
    void scarcestPartDecidesHowMany() {
        assertEquals(5, AssemblyPlan.enough(counts(23, 9, 5, 64), counts(4, 1, 1, 1)));
        assertEquals(0, AssemblyPlan.enough(counts(3, 9, 5, 64), counts(4, 1, 1, 1)));
        assertEquals(3, AssemblyPlan.enough(counts(6, 0, 0, 0), counts(2, 0, 0, 0)));
    }

    @Test
    void speedFollowsResearch() {
        assertEquals(400, AssemblyPlan.ticks(node -> false));
        assertEquals(240, AssemblyPlan.ticks(Set.of(ResearchNode.ASSEMBLER_FAST_1)::contains));
        assertEquals(160, AssemblyPlan.ticks(node -> true));
        assertEquals(200, AssemblyPlan.materialTicks(node -> false));
        assertEquals(120, AssemblyPlan.materialTicks(Set.of(ResearchNode.ASSEMBLER_FAST_1)::contains));
        assertEquals(60, AssemblyPlan.materialTicks(node -> true));
    }

    @Test
    void speedResearchFollowsTheChassis() {
        assertFalse(ResearchNode.ASSEMBLER_FAST_1.available(ResearchSet.EMPTY));
        assertTrue(ResearchNode.ASSEMBLER_FAST_1.available(ResearchSet.of(ResearchNode.CHASSIS_RANGER)));
        ResearchSet ranger = ResearchSet.of(ResearchNode.CHASSIS_RANGER, ResearchNode.ASSEMBLER_FAST_1);
        assertFalse(ResearchNode.ASSEMBLER_FAST_2.available(ranger));
        assertTrue(ResearchNode.ASSEMBLER_FAST_2.available(ranger.with(ResearchNode.CHASSIS_VECTOR)));
    }

    /** A new one begins as a Scout, one that is not whole is made whole first, and none goes down. */
    @Test
    void everyTierOnTheWayIsAStep() {
        Loadout vector = AssemblyPlan.result(3);
        assertEquals(java.util.List.of(1, 2, 3, 4, 5), AssemblyPlan.steps(null, 5));
        assertEquals(java.util.List.of(1), AssemblyPlan.steps(null, 1));
        assertEquals(java.util.List.of(4, 5), AssemblyPlan.steps(vector, 5));
        assertEquals(java.util.List.of(), AssemblyPlan.steps(vector, 3));
        assertEquals(java.util.List.of(3, 4), AssemblyPlan.steps(new Loadout(3, 2, 3, 3), 4));
        assertEquals(java.util.List.of(), AssemblyPlan.steps(AssemblyPlan.result(5), 5));
    }
}
