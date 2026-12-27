package com.wrights.logistics;

import java.util.List;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;

import org.junit.jupiter.api.Test;

import com.wrights.crew.CrewChoice;
import com.wrights.logistics.ChestFilter.Rule;
import com.wrights.logistics.HaulRoute.End;
import com.wrights.logistics.HaulRoute.Much;

import static org.junit.jupiter.api.Assertions.*;

/** A route with several blocks and sides, and the ones saved before there were any. */
class HaulRouteTest {
    private static final int TOP = SideTag.bit(Direction.UP);

    private static GlobalPos at(int x) {
        return GlobalPos.of(Level.OVERWORLD, new BlockPos(x, 64, 0));
    }

    private static HaulRoute route(List<End> from, List<End> to) {
        return new HaulRoute(new UUID(1, 2), new UUID(3, 4), "Ore", from, to, List.of(Rule.take(ResourceLocation.parse("minecraft:raw_iron"))), Much.KEEP, 32, CrewChoice.EVERYONE, 2, false, at(0));
    }

    @Test
    void aRouteFromBeforeSidesIsReadAsItWasAndSavedTheSame() {
        for (GlobalPos from : new GlobalPos[] {at(1), null}) {
            HaulRoute old = new HaulRoute(new UUID(1, 2), new UUID(3, 4), "Ore", from, at(2), List.of(), Much.ALL, 1, CrewChoice.EVERYONE, 0, true, at(0));
            var data = old.save();
            assertFalse(data.contains("sources") || data.contains("targets"), "It is saved as before");
            HaulRoute loaded = HaulRoute.load(data);
            assertEquals(old, loaded);
            assertEquals(from, loaded.from());
            assertEquals(List.of(new End(at(2))), loaded.targets());
            assertFalse(loaded.targets().getFirst().chosen());
            assertEquals(List.of(loaded), loaded.legs());
        }
    }

    @Test
    void severalBlocksWithTheirSidesSurviveSaving() {
        HaulRoute route = route(List.of(new End(at(1)), new End(at(2), TOP)), List.of(new End(at(3), TOP | SideTag.bit(Direction.EAST)), new End(at(4))));
        assertEquals(route, HaulRoute.load(route.save()));
        assertEquals(route(List.of(new End(at(1), TOP)), List.of(new End(at(3)))), HaulRoute.load(route(List.of(new End(at(1), TOP)), List.of(new End(at(3)))).save()));
        assertEquals(route(List.of(), List.of(new End(at(3), TOP))), HaulRoute.load(route(List.of(), List.of(new End(at(3), TOP))).save()));
    }

    @Test
    void theFirstTargetIsTriedFromEverySourceFirst() {
        HaulRoute route = route(List.of(new End(at(1)), new End(at(2), TOP)), List.of(new End(at(3)), new End(at(4), TOP)));
        assertEquals(List.of("1-3", "2-3", "1-4", "2-4"), route.legs().stream().map(leg -> leg.from().pos().getX() + "-" + leg.to().pos().getX()).toList());
        assertTrue(route.legs().stream().allMatch(leg -> leg.id().equals(route.id()) && leg.sources().size() == 1 && leg.targets().size() == 1));
        assertEquals(TOP, route.leg(at(2), at(4)).sources().getFirst().sides());
        assertNull(route.leg(at(9), at(4)));
        assertEquals(2, route(List.of(), route.targets()).legs().size());
        assertTrue(route.uses(at(2)) && route.uses(at(4)) && !route.uses(at(5)));
        assertEquals(new End(at(7), TOP), route.moved(at(2), at(7)).sources().getLast());
    }

    @Test
    void noSideIsEverySideAndThereAreEightBlocksAtMost() {
        assertEquals(SideTag.ALL, new End(at(1), 0).sides());
        List<End> many = java.util.stream.IntStream.range(0, 20).mapToObj(i -> new End(at(i))).toList();
        assertEquals(HaulRoute.MAX_ENDS, route(many, many).sources().size());
        assertThrows(IllegalArgumentException.class, () -> route(many, List.of()));
    }
}
