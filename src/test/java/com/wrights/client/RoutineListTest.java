package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.level.Level;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.wrights.TestConfigs;
import com.wrights.TestLang;
import com.wrights.crew.JobType;
import com.wrights.dig.DigMode;
import com.wrights.job.BuildJob;
import com.wrights.network.BlueprintPayloads.JobControl;
import com.wrights.network.BlueprintPayloads.JobLine;
import com.wrights.network.CrewPayloads;
import com.wrights.network.OrePayloads;
import com.wrights.network.RoutinePayloads;
import com.wrights.network.RoutinePayloads.OrdersControl;

import static com.wrights.client.ToolPageTest.part;
import static org.junit.jupiter.api.Assertions.*;

/** The lists of harvests and ore orders, and the page of one harvest. */
class RoutineListTest {
    private static final String OVERWORLD = "minecraft:overworld";

    private final List<CustomPacketPayload> sent = new ArrayList<>();
    private final List<RoutineWorld.Shown> shown = new ArrayList<>();
    private Component lock;
    private long now = 100_000;
    private final RoutineWorld world = new RoutineWorld() {
        @Override
        public void send(CustomPacketPayload payload) {
            sent.add(payload);
        }

        @Override
        public Component lock() {
            return lock;
        }

        @Override
        public boolean here(String dimension) {
            return dimension.equals(OVERWORLD);
        }

        @Override
        public Component away(BlockPos to, String dimension) {
            return here(dimension) ? RoutineList.away(to.getX(), 0, to.getZ()) : null;
        }

        @Override
        public void show(List<Shown> list) {
            shown.addAll(list);
        }
    };
    private final HarvestListPage page = new HarvestListPage(world, () -> now);

    @BeforeEach
    void fresh() {
        TestConfigs.fresh();
        empty();
    }

    @AfterEach
    void empty() {
        WrightsClientState.jobs = List.of();
        CrewState.accept(new CrewPayloads.JobCrews(List.of()));
        HarvestList.reset();
        OreOrdersPage.reset();
    }

    static UUID id(int n) {
        return new UUID(11, n);
    }

    static JobLine harvest(int n, int wait, int hold, String dimension) {
        return new JobLine(id(n), "Harvest " + n, 12, 12, 0, 0, hold != BuildJob.HOLD_NONE, false, false, false, false, false, false, dimension,
                new BlockPos(n * 10 + 1, 61, -19), new BlockPos(n * 10, 60, -20), 3, 3, 3, 0, List.of(), 0, hold, wait, 1, BlockPos.ZERO, false, false, 1, 4, "", false, List.of(), 12, 0);
    }

    static void harvests(JobLine... jobs) {
        WrightsClientState.jobs = List.of(jobs);
        CrewState.accept(new CrewPayloads.JobCrews(java.util.Arrays.stream(jobs).map(job -> new CrewPayloads.JobCrewLine(job.id(), JobType.HARVEST, null, null, null)).toList()));
        HarvestList.accept(new RoutinePayloads.HarvestZones(java.util.Arrays.stream(jobs)
                .map(job -> new RoutinePayloads.Zone(job.id(), DigMode.FORTUNE, List.of(new RoutinePayloads.Box(job.origin(), job.origin().offset(8, 5, 11))), 0, Optional.empty())).toList()));
    }

    private static JobLine watching(int n) {
        return harvest(n, BuildJob.WAIT_GROW, BuildJob.HOLD_NONE, OVERWORLD);
    }

    private MenuParts parts() {
        return ToolPageTest.parts(page);
    }

    private static String key(Component text) {
        return ((TranslatableContents) text.getContents()).getKey();
    }

    @Test
    void itFitsWithNoneAndWithMany() {
        MenuChecks.page(parts().all());
        harvests(IntStream.rangeClosed(1, 100).mapToObj(RoutineListTest::watching).toArray(JobLine[]::new));
        MenuChecks.page(parts().all());
        MenuChecks.big(parts().all(), "edit/", "show/", "pause/", "delete/", "row/", "show_all", "pause_all", "delete_all", "settings");
        assertTrue(parts().all().stream().filter(part -> part.id().startsWith("row/")).count() <= 6, "Only the rows in sight are drawn");
    }

    @Test
    void eachRowShowsPausesAndDeletesItsOwnHarvest() {
        harvests(watching(1), harvest(2, BuildJob.WAIT_GROW, BuildJob.HOLD_MANUAL, OVERWORLD));
        part(parts(), "show/" + id(2)).click().run();
        part(parts(), "where/" + id(1)).click().run();
        assertEquals(List.of(id(2), id(1)), shown.stream().map(RoutineWorld.Shown::id).toList());
        assertEquals(new net.minecraft.world.phys.AABB(20, 60, -20, 29, 66, -8), shown.getFirst().boxes().getFirst(), "The whole last block is inside");
        part(parts(), "pause/" + id(1)).click().run();
        part(parts(), "pause/" + id(2)).click().run();
        assertEquals(List.of(new RoutinePayloads.JobsControl(List.of(id(1)), JobControl.PAUSE), new RoutinePayloads.JobsControl(List.of(id(2)), JobControl.RESUME)), sent);
        sent.clear();
        part(parts(), "delete/" + id(2)).click().run();
        assertEquals(List.of(), sent, "It asks first");
        part(parts(), "delete/" + id(2)).click().run();
        assertEquals(List.of(new RoutinePayloads.JobsControl(List.of(id(2)), JobControl.REMOVE)), sent);
    }

    @Test
    void theButtonsForAllTakeAllAndDeleteAsksFirst() {
        harvests(watching(1), harvest(2, BuildJob.WAIT_GROW, BuildJob.HOLD_NONE, "minecraft:the_nether"));
        part(parts(), "show_all").click().run();
        assertEquals(List.of(id(1)), shown.stream().map(RoutineWorld.Shown::id).toList(), "Only what is in this world");
        assertTrue(part(parts(), "show/" + id(2)).locked());
        part(parts(), "pause_all").click().run();
        part(parts(), "delete_all").click().run();
        assertEquals(List.of(new RoutinePayloads.JobsControl(List.of(id(1), id(2)), JobControl.PAUSE)), sent);
        now += RowClicks.ASK_MILLIS + 1;
        part(parts(), "delete_all").click().run();
        assertEquals(1, sent.size(), "The question ran out, so it asks again");
        part(parts(), "delete_all").click().run();
        assertEquals(new RoutinePayloads.JobsControl(List.of(id(1), id(2)), JobControl.REMOVE), sent.getLast());
    }

    @Test
    void aClickRightAfterTheListMovedDoesNothing() {
        harvests(watching(1), watching(2));
        parts();
        harvests(watching(2));
        part(parts(), "pause/" + id(2)).click().run();
        part(parts(), "delete/" + id(2)).click().run();
        now += RowClicks.MOVED_MILLIS + 1;
        part(parts(), "delete/" + id(2)).click().run();
        assertEquals(List.of(), sent);
    }

    @Test
    void withoutAControllerTheListOnlyShows() {
        harvests(watching(1));
        lock = Component.literal("no controller");
        for (String id : List.of("edit/" + id(1), "pause/" + id(1), "delete/" + id(1), "pause_all", "delete_all")) {
            assertTrue(part(parts(), id).locked(), id);
        }
        assertFalse(part(parts(), "row/" + id(1)).locked() || part(parts(), "show/" + id(1)).locked());
    }

    @Test
    void onePageChangesOnlyThatHarvest() {
        harvests(watching(1), watching(2));
        HarvestPage one = new HarvestPage(id(1), world, () -> now);
        MenuParts parts = ToolPageTest.parts(one);
        MenuChecks.page(parts.all());
        MenuChecks.big(parts.all(), "show", "area", "less", "more", "any", "who", "dig/", "pause", "delete");
        assertTrue(part(parts, "dig/fortune").locked(), "Not researched yet");
        assertEquals("menu.wrights.edit_same", key(one.action().lock()));
        assertEquals("menu.wrights.edit_cancel", key(one.backLabel()));
        part(parts, "more").click().run();
        one.rename(" Geode ");
        part(ToolPageTest.parts(one), "dig/keep").click().run();
        assertEquals(List.of(), sent, "Nothing is sent before it is saved, so Cancel changes nothing");
        assertEquals("menu.wrights.harvest_change_first", key(part(ToolPageTest.parts(one), "area").tip()));
        MenuChecks.page(ToolPageTest.parts(one).all());
        one.action().run().run();
        assertEquals(List.of(new RoutinePayloads.HarvestName(id(1), "Geode"), new RoutinePayloads.HarvestCrew(id(1), 1), new RoutinePayloads.HarvestDig(id(1), DigMode.KEEP)), sent);
        assertNotNull(one.action().lock(), "All of it is saved");
        // Back to what it was is no change.
        part(ToolPageTest.parts(one), "more").click().run();
        part(ToolPageTest.parts(one), "any").click().run();
        one.rename("Harvest 1");
        assertNotNull(one.action().lock());
        part(parts, "place").click().run();
        assertEquals(id(1), shown.getFirst().id());
        assertNull(parts.all().stream().filter(part -> part.id().equals("dig/void")).findFirst().orElse(null), "A harvest always gives the crystals");
    }

    @Test
    void theChestIsNamedWithItsPlaceAndShown() {
        harvests(watching(1));
        HarvestList.accept(new RoutinePayloads.HarvestZones(List.of(new RoutinePayloads.Zone(id(1), DigMode.KEEP, List.of(new RoutinePayloads.Box(BlockPos.ZERO, BlockPos.ZERO)), 2, Optional.of(new BlockPos(4, 5, -6))))));
        MenuParts parts = ToolPageTest.parts(new HarvestPage(id(1), world, () -> now));
        part(parts, "chest").click().run();
        assertEquals(new net.minecraft.world.phys.AABB(4, 5, -6, 5, 6, -5), shown.getFirst().boxes().getFirst());
        assertEquals("4, 5, -6", ((TranslatableContents) shown.getFirst().name().getContents()).getArgs()[0]);
        assertEquals("menu.wrights.harvest_one", key(HarvestList.size(WrightsClientState.jobs.getFirst())));
    }

    // ------------------------------------------------------------------ ore orders

    private static GlobalPos port(int n) {
        return GlobalPos.of(Level.OVERWORLD, new BlockPos(n, 64, 0));
    }

    private static RoutinePayloads.OrderLine order(int n, boolean paused) {
        return new RoutinePayloads.OrderLine(port(n), "Port " + n, true, paused, new OrePayloads.Order(1, List.of(), Component.translatable("message.wrights.order_surveying"), false));
    }

    @Test
    void oreOrdersHaveTheSameList() {
        OreOrdersPage orders = new OreOrdersPage(world, () -> now);
        orders.tick();
        orders.tick();
        assertEquals(List.of(new RoutinePayloads.OrdersAsk()), sent, "Once a second is enough");
        sent.clear();
        MenuChecks.page(ToolPageTest.parts(orders).all());
        assertNotNull(orders.action().lock());
        OreOrdersPage.hear(new RoutinePayloads.OrdersView(List.of(order(1, false), order(2, true)), 2, Optional.empty()));
        ToolPageTest.parts(orders);
        now += RowClicks.MOVED_MILLIS + 1;
        MenuParts parts = ToolPageTest.parts(orders);
        MenuChecks.page(parts.all());
        assertEquals("menu.wrights.orders_all", key(orders.action().lock()));
        assertFalse(part(parts, "edit/" + port(1)).locked());
        part(parts, "pause/" + port(1)).click().run();
        part(parts, "pause/" + port(2)).click().run();
        part(parts, "show/" + port(1)).click().run();
        part(parts, "delete_all").click().run();
        part(ToolPageTest.parts(orders), "delete_all").click().run();
        assertEquals(List.of(new OrdersControl(List.of(port(1)), OrdersControl.PAUSE), new OrdersControl(List.of(port(2)), OrdersControl.RESUME),
                new OrdersControl(List.of(port(1), port(2)), OrdersControl.END)), sent);
        assertEquals("Port 1", shown.getFirst().name().getString());
        OreOrdersPage.hear(new RoutinePayloads.OrdersView(List.of(), 1, Optional.of(port(1))));
        assertNull(orders.action().lock());
    }

    // ------------------------------------------------------------------ the area

    @Test
    void theAreaSaysItsRealSize() {
        assertEquals("menu.wrights.harvest_one", key(ToolViews.around(0)));
        assertArrayEquals(new Object[] {3, 3, 3}, ((TranslatableContents) ToolViews.around(1).getContents()).getArgs());
        assertEquals("Area", TestLang.text(Component.translatable("menu.wrights.harvest_reach")));
    }

    @Test
    void ctrlScrollMovesOneSideOfTheArea() {
        int[] box = {0, 0, 0, 2, 2, 2};
        assertArrayEquals(new int[] {0, 0, 0, 3, 2, 2}, HarvestZone.moved(box, Direction.EAST, 1, -64, 319));
        assertArrayEquals(new int[] {-1, 0, 0, 2, 2, 2}, HarvestZone.moved(box, Direction.WEST, 1, -64, 319));
        assertArrayEquals(new int[] {0, 1, 0, 2, 2, 2}, HarvestZone.moved(box, Direction.DOWN, -1, -64, 319));
        assertNull(HarvestZone.moved(box, Direction.DOWN, 1, 0, 319), "Not under the world");
        assertNull(HarvestZone.moved(new int[] {0, 0, 0, 0, 2, 2}, Direction.EAST, -1, -64, 319), "It never turns inside out");
        int[] large = {0, 0, 0, 63, 2, 2};
        assertNull(HarvestZone.moved(large, Direction.EAST, 1, -64, 319), "No larger than a harvest can be");
        assertNotNull(HarvestZone.moved(new int[] {0, 0, 0, 90, 2, 2}, Direction.EAST, -1, -64, 319), "One that is too large can be made smaller");
    }

    @Test
    void itSaysHowFarAndWhichWay() {
        assertEquals("menu.wrights.list_here", key(RoutineList.away(1, 0, 1)));
        for (String way : List.of("up", "down", "north", "south", "east", "west", "northeast", "northwest", "southeast", "southwest")) {
            int x = way.endsWith("east") ? 10 : way.endsWith("west") ? -10 : 0;
            int z = way.startsWith("north") ? -10 : way.startsWith("south") ? 10 : 0;
            int y = way.equals("up") ? 10 : way.equals("down") ? -10 : 0;
            Component says = (Component) ((TranslatableContents) RoutineList.away(x, y, z).getContents()).getArgs()[1];
            assertEquals("menu.wrights.way_" + way, key(says));
            assertTrue(TestLang.has(key(says)), way);
        }
    }

    // ------------------------------------------------------------------ on Jobs

    @Test
    void aHarvestWithNothingRipeIsARoutineAndNoWaitingJob() {
        JobList list = new JobList(sent::add, () -> now);
        harvests(watching(1), harvest(2, BuildJob.WAIT_FULL, BuildJob.HOLD_NONE, OVERWORLD), harvest(3, BuildJob.WAIT_GROW, BuildJob.HOLD_MANUAL, OVERWORLD),
                harvest(4, BuildJob.WAIT_NONE, BuildJob.HOLD_NONE, OVERWORLD));
        assertEquals(List.of(id(1), id(3)), list.routines().stream().map(JobLine::id).toList());
        assertEquals(List.of(id(2)), list.waiting().stream().map(JobLine::id).toList());
        assertEquals(List.of(id(4)), list.running().stream().map(JobLine::id).toList());
        assertEquals("menu.wrights.why_grow", key(JobText.state(WrightsClientState.jobs.getFirst())));
        assertEquals("menu.wrights.why_full", key(JobText.state(WrightsClientState.jobs.get(1))));
        assertEquals("Watching - no crystals ready", TestLang.text(Component.translatable("menu.wrights.why_grow")));
        // The port is blocked: that is for the player to see to.
        CrewState.accept(new CrewPayloads.JobCrews(List.of(new CrewPayloads.JobCrewLine(id(1), JobType.HARVEST, null, Component.translatable("message.wrights.crew_why_blocked"), null))));
        assertTrue(JobList.waits(WrightsClientState.jobs.getFirst()));
        assertFalse(JobList.idle(WrightsClientState.jobs.getFirst()));
    }

    @Test
    void jobsHasAGroupForThem() {
        JobsPage jobs = new JobsPage(new JobList(sent::add, () -> now), () -> lock);
        assertTrue(ToolPageTest.parts(jobs).all().stream().noneMatch(part -> part.id().startsWith("routine/")));
        harvests(watching(1), harvest(2, BuildJob.WAIT_FULL, BuildJob.HOLD_NONE, OVERWORLD));
        MenuParts parts = ToolPageTest.parts(jobs);
        MenuChecks.page(parts.all());
        MenuChecks.big(parts.all(), "routine/" + id(1), "job/" + id(2));
        assertFalse(part(parts, "pause_all").locked());
    }

    // ------------------------------------------------------------------ how long it takes

    /** The page lists its parts for each picture, so that has to be a small part of one. */
    @Test
    void aHundredHarvestsAreListedFast() {
        harvests(IntStream.rangeClosed(1, 100).mapToObj(RoutineListTest::watching).toArray(JobLine[]::new));
        for (int i = 0; i < 2_000; i++) {
            parts();
        }
        long from = System.nanoTime();
        for (int i = 0; i < 500; i++) {
            parts();
        }
        double each = (System.nanoTime() - from) / 500 / 1000.0;
        System.out.println("QA: the list with 100 harvests takes " + Math.round(each) + " microseconds a picture");
        assertTrue(each < 2_000, "It takes " + each + " microseconds");
    }
}
