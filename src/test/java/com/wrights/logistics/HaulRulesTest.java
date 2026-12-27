package com.wrights.logistics;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import static com.wrights.logistics.ChestFilter.Mode.ANY;
import static com.wrights.logistics.ChestFilter.Mode.PICK;
import static com.wrights.logistics.ChestFilter.Mode.REMEMBER;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HaulRulesTest {
    private record Chest(String name, int rank, int priority) {
    }

    @Test
    void targetsComeInTheOrderRequestLockedHoldingAny() {
        assertEquals(HaulRules.TARGET_REQUEST, HaulRules.targetRank(ChestRole.REQUEST, PICK, true, false, 5));
        assertEquals(HaulRules.TARGET_LOCKED, HaulRules.targetRank(ChestRole.STORAGE, PICK, true, false, 0));
        assertEquals(HaulRules.TARGET_LOCKED, HaulRules.targetRank(ChestRole.STORAGE, REMEMBER, true, true, 0));
        assertEquals(HaulRules.TARGET_HOLDING, HaulRules.targetRank(ChestRole.STORAGE, ANY, true, true, 0));
        assertEquals(HaulRules.TARGET_ANY, HaulRules.targetRank(ChestRole.STORAGE, ANY, true, false, 0));
        assertTrue(HaulRules.TARGET_REQUEST < HaulRules.TARGET_LOCKED && HaulRules.TARGET_LOCKED < HaulRules.TARGET_HOLDING
                && HaulRules.TARGET_HOLDING < HaulRules.TARGET_ANY);
    }

    @Test
    void theChestThatNamesTheItemComesBeforeATagThenNotRulesAloneThenAnything() {
        int exact = HaulRules.targetRank(ChestRole.STORAGE, ChestFilter.Match.EXACT, false, 0);
        int tag = HaulRules.targetRank(ChestRole.STORAGE, ChestFilter.Match.TAG, false, 0);
        int rest = HaulRules.targetRank(ChestRole.STORAGE, ChestFilter.Match.REST, true, 0);
        int holding = HaulRules.targetRank(ChestRole.STORAGE, ChestFilter.Match.ANY, true, 0);
        int any = HaulRules.targetRank(ChestRole.STORAGE, ChestFilter.Match.ANY, false, 0);
        int request = HaulRules.targetRank(ChestRole.REQUEST, ChestFilter.Match.EXACT, false, 3);
        assertTrue(request < exact && exact < tag && tag < rest && rest < holding && holding < any, request + " " + exact + " " + tag + " " + rest + " " + holding + " " + any);
        assertEquals(HaulRules.NOT_USED, HaulRules.targetRank(ChestRole.STORAGE, ChestFilter.Match.NONE, true, 0));
        for (ChestFilter.Match match : ChestFilter.Match.values()) {
            assertEquals(HaulRules.NOT_USED, HaulRules.targetRank(ChestRole.DUMP, match, true, 0));
            assertEquals(HaulRules.NOT_USED, HaulRules.targetRank(ChestRole.SUPPLY, match, true, 0));
        }
        // Priority only orders chests on the same level.
        record Chest(String name, int rank, int priority) {
        }
        var chests = new java.util.ArrayList<>(java.util.List.of(new Chest("any high", any, 9), new Chest("tag", tag, 0), new Chest("exact low", exact, -5), new Chest("exact", exact, 2)));
        chests.sort(HaulRules.order(Chest::rank, Chest::priority));
        assertEquals(java.util.List.of("exact", "exact low", "tag", "any high"), chests.stream().map(Chest::name).toList());
    }

    @Test
    void aFullRequestAndAChestThatDoesNotWantTheItemAreNoTargets() {
        assertEquals(HaulRules.NOT_USED, HaulRules.targetRank(ChestRole.REQUEST, PICK, true, true, 0));
        assertEquals(HaulRules.NOT_USED, HaulRules.targetRank(ChestRole.REQUEST, PICK, false, false, 5));
        assertEquals(HaulRules.NOT_USED, HaulRules.targetRank(ChestRole.STORAGE, PICK, false, false, 0));
    }

    @Test
    void nothingIsEverDeliveredToADumpOrASupplyChest() {
        assertEquals(HaulRules.NOT_USED, HaulRules.targetRank(ChestRole.DUMP, ANY, true, true, 0));
        assertEquals(HaulRules.NOT_USED, HaulRules.targetRank(ChestRole.SUPPLY, ANY, true, true, 0));
    }

    @Test
    void aDumpIsAlwaysEmptiedAndStorageOnlyFeedsRequests() {
        assertEquals(0, HaulRules.sourceRank(ChestRole.DUMP, false));
        assertEquals(0, HaulRules.sourceRank(ChestRole.DUMP, true));
        // Never storage to storage: storage and supply are only sources for a request.
        assertEquals(HaulRules.NOT_USED, HaulRules.sourceRank(ChestRole.STORAGE, false));
        assertEquals(HaulRules.NOT_USED, HaulRules.sourceRank(ChestRole.SUPPLY, false));
        assertTrue(HaulRules.sourceRank(ChestRole.DUMP, true) < HaulRules.sourceRank(ChestRole.STORAGE, true));
        assertTrue(HaulRules.sourceRank(ChestRole.STORAGE, true) < HaulRules.sourceRank(ChestRole.SUPPLY, true));
        assertEquals(HaulRules.NOT_USED, HaulRules.sourceRank(ChestRole.REQUEST, true));
    }

    @Test
    void buildsTakeFromStorageAndSupplyOnly() {
        assertTrue(HaulRules.feedsBuilds(ChestRole.STORAGE));
        assertTrue(HaulRules.feedsBuilds(ChestRole.SUPPLY));
        assertFalse(HaulRules.feedsBuilds(ChestRole.DUMP));
        assertFalse(HaulRules.feedsBuilds(ChestRole.REQUEST));
    }

    @Test
    void anItemGoesToARequestFirstThenToTheHighestPriorityWhereverItStands() {
        record Place(String name, int rank, int priority, double far) {
        }
        java.util.function.Function<List<Place>, List<String>> sorted = places -> {
            List<Place> list = new ArrayList<>(places);
            list.sort(HaulRules.targetOrder(Place::rank, Place::priority, Place::far));
            return list.stream().map(Place::name).toList();
        };
        // A far chest that takes anything, with the higher priority, comes before a near chest set aside for the item.
        assertEquals(List.of("far any high", "near exact"), sorted.apply(List.of(
                new Place("near exact", HaulRules.TARGET_LOCKED, 0, 2.0D), new Place("far any high", HaulRules.TARGET_ANY, 5, 900.0D))));
        // A request chest that is short comes before every storage chest, whatever their priority.
        assertEquals(List.of("request high", "request low", "storage high"), sorted.apply(List.of(
                new Place("storage high", HaulRules.TARGET_LOCKED, 99, 1.0D), new Place("request low", HaulRules.TARGET_REQUEST, -3, 1.0D),
                new Place("request high", HaulRules.TARGET_REQUEST, 4, 50.0D))));
        // With one priority all round it is as before: the rank decides, and then the nearest.
        assertEquals(List.of("request", "exact", "tag", "rest", "holding near", "holding far", "any"), sorted.apply(List.of(
                new Place("any", HaulRules.TARGET_ANY, 0, 1.0D), new Place("holding far", HaulRules.TARGET_HOLDING, 0, 9.0D),
                new Place("rest", HaulRules.TARGET_REST, 0, 5.0D), new Place("holding near", HaulRules.TARGET_HOLDING, 0, 3.0D),
                new Place("tag", HaulRules.TARGET_TAG, 0, 70.0D), new Place("exact", HaulRules.TARGET_LOCKED, 0, 80.0D),
                new Place("request", HaulRules.TARGET_REQUEST, 0, 99.0D))));
        // Equal in everything: the order they were tagged in.
        assertEquals(List.of("first", "second"), sorted.apply(List.of(new Place("first", HaulRules.TARGET_ANY, 1, 4.0D), new Place("second", HaulRules.TARGET_ANY, 1, 4.0D))));
    }

    @Test
    void rankComesBeforePriorityAndEqualChestsKeepTheirOrder() {
        List<Chest> chests = new ArrayList<>(List.of(
                new Chest("any", HaulRules.TARGET_ANY, 9),
                new Chest("locked low", HaulRules.TARGET_LOCKED, 0),
                new Chest("locked first", HaulRules.TARGET_LOCKED, 5),
                new Chest("locked second", HaulRules.TARGET_LOCKED, 5),
                new Chest("request", HaulRules.TARGET_REQUEST, -3)));
        chests.sort(HaulRules.order(Chest::rank, Chest::priority));
        assertEquals(List.of("request", "locked first", "locked second", "locked low", "any"),
                chests.stream().map(Chest::name).toList());
    }

    @Test
    void aMachineIsNeverAPlaceToPutThingsAwayOrToFetchThemFromForARequest() {
        for (ChestFilter.Match match : ChestFilter.Match.values()) {
            assertEquals(HaulRules.NOT_USED, HaulRules.targetRank(ChestRole.MACHINE, match, true, 64));
        }
        assertEquals(HaulRules.NOT_USED, HaulRules.sourceRank(ChestRole.MACHINE, true));
        assertEquals(HaulRules.NOT_USED, HaulRules.sourceRank(ChestRole.MACHINE, false));
        assertEquals(false, HaulRules.feedsBuilds(ChestRole.MACHINE));
    }

    @Test
    void aMachineIsFedFromDumpThenStorageAndNeverFromSupplyRequestOrAnotherMachine() {
        assertTrue(HaulRules.feedRank(ChestRole.DUMP) < HaulRules.feedRank(ChestRole.STORAGE));
        for (ChestRole role : new ChestRole[] {ChestRole.SUPPLY, ChestRole.REQUEST, ChestRole.MACHINE}) {
            assertEquals(HaulRules.NOT_USED, HaulRules.feedRank(role), role.id());
        }
    }

    @Test
    void whatMayBeCarriedBetweenTwoRoles() {
        // Into a machine from a dump or storage; out of it to storage, or straight to a chest that asks.
        assertTrue(HaulRules.carries(ChestRole.DUMP, ChestRole.MACHINE) && HaulRules.carries(ChestRole.STORAGE, ChestRole.MACHINE));
        assertTrue(!HaulRules.carries(ChestRole.SUPPLY, ChestRole.MACHINE) && !HaulRules.carries(ChestRole.REQUEST, ChestRole.MACHINE)
                && !HaulRules.carries(ChestRole.MACHINE, ChestRole.MACHINE));
        assertTrue(HaulRules.carries(ChestRole.MACHINE, ChestRole.STORAGE) && HaulRules.carries(ChestRole.MACHINE, ChestRole.REQUEST));
        for (ChestRole to : new ChestRole[] {ChestRole.DUMP, ChestRole.SUPPLY}) {
            assertTrue(!HaulRules.carries(ChestRole.MACHINE, to), to.id());
        }
        // Between chests as it always was.
        assertTrue(HaulRules.carries(ChestRole.DUMP, ChestRole.STORAGE) && HaulRules.carries(ChestRole.DUMP, ChestRole.REQUEST));
        assertTrue(HaulRules.carries(ChestRole.STORAGE, ChestRole.REQUEST) && HaulRules.carries(ChestRole.SUPPLY, ChestRole.REQUEST));
        assertTrue(!HaulRules.carries(ChestRole.STORAGE, ChestRole.STORAGE) && !HaulRules.carries(ChestRole.SUPPLY, ChestRole.STORAGE)
                && !HaulRules.carries(ChestRole.REQUEST, ChestRole.STORAGE) && !HaulRules.carries(ChestRole.REQUEST, ChestRole.REQUEST));
    }

    @Test
    void aSlotOfAMachineIsFilledAgainAtHalfAStackOrLess() {
        assertTrue(HaulRules.refill(0, 0, 64) && HaulRules.refill(32, 0, 64) && HaulRules.refill(8, 24, 64));
        assertTrue(!HaulRules.refill(33, 0, 64) && !HaulRules.refill(20, 13, 64) && !HaulRules.refill(64, 0, 64));
        // Things that stack to sixteen, and to one.
        assertTrue(HaulRules.refill(8, 0, 16) && !HaulRules.refill(9, 0, 16));
        assertTrue(HaulRules.refill(0, 0, 1) && !HaulRules.refill(1, 0, 1) && !HaulRules.refill(0, 1, 1));
    }
}
