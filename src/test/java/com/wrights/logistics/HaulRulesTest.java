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
}
