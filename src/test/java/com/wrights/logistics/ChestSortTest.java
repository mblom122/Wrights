package com.wrights.logistics;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import org.junit.jupiter.api.Test;

import com.wrights.logistics.ChestSort.Pile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChestSortTest {
    /** A kind of thing for the tests: a name, where it stands in the creative menu, and how many stack. */
    private record Thing(String name, int type, int stack, String mark) {
        Thing(String name, int type, int stack) {
            this(name, type, stack, "");
        }
    }

    private static final Thing STONE = new Thing("Stone", 1, 64);
    private static final Thing COBBLE = new Thing("Cobblestone", 2, 64);
    private static final Thing IRON = new Thing("Iron Ingot", 50, 64);
    private static final Thing PEARL = new Thing("Ender Pearl", 70, 16);
    private static final Thing SWORD = new Thing("Diamond Sword", 90, 1);
    /** Another sword that no measure tells from the first: as two swords with different wear. */
    private static final Thing WORN = new Thing("Diamond Sword", 90, 1, "worn");

    private static List<Pile<Thing>> plan(ChestSort sort, List<Pile<Thing>> piles) {
        return sort.plan(piles, Thing::name, Thing::type, Thing::stack);
    }

    private static Map<Object, Long> counted(List<Pile<Thing>> piles) {
        Map<Object, Long> counts = new HashMap<>();
        for (Pile<Thing> pile : piles) {
            counts.merge(pile.kind(), (long) pile.count(), Long::sum);
        }
        return counts;
    }

    private static List<Pile<Thing>> mixed() {
        return List.of(new Pile<>(IRON, 10), new Pile<>(STONE, 40), new Pile<>(PEARL, 9), new Pile<>(COBBLE, 64), new Pile<>(STONE, 50), new Pile<>(SWORD, 1),
                new Pile<>(IRON, 3), new Pile<>(PEARL, 12), new Pile<>(STONE, 64), new Pile<>(COBBLE, 1));
    }

    @Test
    void partStacksAreMergedIntoFullStacksAndOneRest() {
        assertEquals(List.of(new Pile<>(STONE, 64), new Pile<>(STONE, 64), new Pile<>(STONE, 26)), plan(ChestSort.TYPE, List.of(new Pile<>(STONE, 40), new Pile<>(STONE, 50), new Pile<>(STONE, 64))));
        // Each kind by its own stack size.
        assertEquals(List.of(new Pile<>(PEARL, 16), new Pile<>(PEARL, 5)), plan(ChestSort.NAME, List.of(new Pile<>(PEARL, 9), new Pile<>(PEARL, 12))));
        assertEquals(List.of(new Pile<>(SWORD, 1), new Pile<>(SWORD, 1)), plan(ChestSort.COUNT, List.of(new Pile<>(SWORD, 1), new Pile<>(SWORD, 1))));
        assertEquals(List.of(), plan(ChestSort.TYPE, List.of()));
    }

    @Test
    void byTypeFollowsTheCreativeMenu() {
        assertEquals(List.of(STONE, STONE, STONE, COBBLE, COBBLE, IRON, PEARL, PEARL, SWORD), plan(ChestSort.TYPE, mixed()).stream().map(Pile::kind).toList());
    }

    @Test
    void byNameGoesFromAToZWhateverTheCase() {
        assertEquals(List.of(COBBLE, COBBLE, SWORD, PEARL, PEARL, IRON, STONE, STONE, STONE), plan(ChestSort.NAME, mixed()).stream().map(Pile::kind).toList());
        Thing lower = new Thing("apple", 5, 64);
        Thing upper = new Thing("Bread", 4, 64);
        assertEquals(List.of(lower, upper), plan(ChestSort.NAME, List.of(new Pile<>(upper, 1), new Pile<>(lower, 1))).stream().map(Pile::kind).toList());
    }

    @Test
    void byCountPutsTheKindThereIsMostOfFirst() {
        // Stone 154, cobblestone 65, pearls 21, iron 13, sword 1.
        assertEquals(List.of(STONE, STONE, STONE, COBBLE, COBBLE, PEARL, PEARL, IRON, SWORD), plan(ChestSort.COUNT, mixed()).stream().map(Pile::kind).toList());
        // Equal counts by name.
        assertEquals(List.of(COBBLE, STONE), plan(ChestSort.COUNT, List.of(new Pile<>(STONE, 5), new Pile<>(COBBLE, 5))).stream().map(Pile::kind).toList());
    }

    @Test
    void nothingIsAddedOrLostInAnyWayOfSortingAndASecondRunChangesNothing() {
        Thing[] things = {STONE, COBBLE, IRON, PEARL, SWORD, WORN};
        Random random = new Random(42L);
        for (int round = 0; round < 200; round++) {
            List<Pile<Thing>> piles = new ArrayList<>();
            for (int slot = 0; slot < 54; slot++) {
                if (random.nextInt(3) > 0) {
                    Thing thing = things[random.nextInt(things.length)];
                    piles.add(new Pile<>(thing, 1 + random.nextInt(thing.stack())));
                }
            }
            for (ChestSort sort : ChestSort.values()) {
                List<Pile<Thing>> once = plan(sort, piles);
                assertEquals(counted(piles), counted(once), sort + " changed what the chest holds");
                assertTrue(once.size() <= piles.size(), sort + " needs more slots than before");
                for (Pile<Thing> pile : once) {
                    assertTrue(pile.count() >= 1 && pile.count() <= pile.kind().stack(), "A stack of " + pile);
                }
                assertEquals(once, plan(sort, once), sort + " is not the same the second time");
            }
        }
    }

    @Test
    void twoKindsNoMeasureTellsApartKeepTheirOrderAndStayApart() {
        List<Pile<Thing>> piles = List.of(new Pile<>(WORN, 1), new Pile<>(STONE, 3), new Pile<>(SWORD, 1));
        for (ChestSort sort : ChestSort.values()) {
            List<Pile<Thing>> planned = plan(sort, piles);
            List<Pile<Thing>> swords = planned.stream().filter(pile -> pile.kind().name().equals("Diamond Sword")).toList();
            assertEquals(2, swords.size());
            assertTrue(swords.get(0).kind() == WORN && swords.get(1).kind() == SWORD, sort + " swapped two equal kinds");
        }
    }

    @Test
    void theWaysAreCycledAndReadBackAndAnUnknownOneIsByType() {
        assertEquals(ChestSort.NAME, ChestSort.TYPE.next());
        assertEquals(ChestSort.COUNT, ChestSort.NAME.next());
        assertEquals(ChestSort.TYPE, ChestSort.COUNT.next());
        for (ChestSort sort : ChestSort.values()) {
            assertEquals(sort, ChestSort.byId(sort.id()));
            assertEquals(sort, ChestSort.byIndex(sort.ordinal()));
        }
        assertEquals(ChestSort.TYPE, ChestSort.byId("nonsense"));
        assertEquals(ChestSort.TYPE, ChestSort.byIndex(9));
    }
}
