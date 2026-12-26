package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.wrights.TestConfigs;
import com.wrights.crew.CrewChoice;
import com.wrights.crew.CrewChoice.Mode;
import com.wrights.crew.CrewChoice.Part;
import com.wrights.crew.JobType;
import com.wrights.drone.Loadout;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightHomes;
import com.wrights.network.CrewPayloads;

import static com.wrights.client.ToolPageTest.part;
import static org.junit.jupiter.api.Assertions.*;

class CrewPageTest {
    private static final Supplier<List<Swarm.Unit>> REAL = CrewWrights.nearby;
    private static final Supplier<Swarm> WORN = JobCrew.worn;
    private static final Supplier<List<WrightHomes.Port>> PORTS = CrewWrights.ports;
    private static final java.util.function.Function<Swarm.Unit, List<WrightModuleRow.Place>> MODULES = CrewWrights.modules;
    private static final CrewWrights.Have HAVE = CrewWrights.have;
    private final List<CustomPacketPayload> sent = new ArrayList<>();
    private Component lock;
    private CrewPage page;

    @BeforeEach
    void fresh() {
        TestConfigs.fresh();
        JobListTest.jobs();
        CrewState.accept(new CrewPayloads.CrewSync(Map.of(), Map.of(), java.util.Set.of(), Map.of()));
        lock = null;
        page = new CrewPage(sent::add, () -> lock);
        wrights(3);
    }

    @AfterEach
    void putBack() {
        CrewWrights.nearby = REAL;
        CrewPage.kinds = JobType.SHOWN;
        JobCrew.worn = WORN;
        CrewWrights.ports = PORTS;
        CrewWrights.modules = MODULES;
        CrewWrights.have = HAVE;
        CrewState.accept(new CrewPayloads.CrewSync(Map.of(), Map.of(), java.util.Set.of(), Map.of()));
        page.on(CrewPage.View.WRIGHTS, JobType.BUILD);
    }

    private static UUID wright(int n) {
        return new UUID(77, n);
    }

    private static void wrights(int count) {
        List<Swarm.Unit> units = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            units.add(new Swarm.Unit(wright(i), Loadout.SCOUT, "Wright with a very long name number " + i));
        }
        CrewWrights.nearby = () -> units;
        JobCrew.worn = () -> new Swarm(units, 0);
    }

    private MenuParts parts(CrewPage.View view, JobType kind) {
        return ToolPageTest.parts(page.on(view, kind));
    }

    @Test
    void everyViewFitsWithNobodyAndWithMany() {
        for (int count : new int[] {0, 1, 4, 40}) {
            wrights(count);
            for (Mode mode : Mode.values()) {
                for (JobType type : JobType.SHOWN) {
                    CrewState.set(type, new CrewChoice(mode, count == 0 ? Set.of() : Set.of(wright(0), new UUID(5, 5)), Set.of(new UUID(6, 6)), true));
                    for (CrewPage.View view : CrewPage.View.values()) {
                        MenuChecks.page(parts(view, type).all());
                    }
                    MenuChecks.page(ToolPageTest.parts(new CrewAskPage(type, choice -> {
                    })).all());
                    MenuChecks.page(ToolPageTest.parts(new JobChoicePage(new UUID(1, 1), sent::add, () -> lock)).all());
                }
            }
        }
    }

    /** There are seven now. More are coming, so nine have to fit, and every one can be reached. */
    @Test
    void thereIsRoomForNineKinds() {
        List<JobType> nine = new ArrayList<>(JobType.SHOWN);
        nine.addAll(List.of(JobType.ORES, JobType.BUILD, JobType.QUARRY).subList(0, 9 - nine.size()));
        for (int count : new int[] {1, 40}) {
            wrights(count);
            CrewPage.kinds = nine;
            assertEquals(9, seen(CrewPage.View.JOBS, "job/", 24));
            choose(0);
            part(parts(CrewPage.View.WRIGHTS, JobType.BUILD), "may").click().run();
            assertEquals(9, seen(CrewPage.View.WRIGHTS, "may/", 18));
            // The table goes on with a click.
            MenuParts first = parts(CrewPage.View.TABLE, JobType.BUILD);
            MenuChecks.page(first.all());
            part(first, "more").click().run();
            MenuParts second = parts(CrewPage.View.TABLE, JobType.BUILD);
            MenuChecks.page(second.all());
            assertEquals(6, heads(first));
            assertEquals(3, heads(second));
            part(second, "more").click().run();
            assertEquals(6, heads(parts(CrewPage.View.TABLE, JobType.BUILD)));
            CrewPage.kinds = JobType.SHOWN.subList(0, 6);
            assertTrue(parts(CrewPage.View.TABLE, JobType.BUILD).all().stream().noneMatch(part -> part.id().equals("more")), "Six need no button");
        }
    }

    private static long heads(MenuParts parts) {
        return parts.all().stream().filter(part -> part.id().startsWith("head/")).count();
    }

    /** How many different places in a list can be seen in full, from its top to its end. */
    private int seen(CrewPage.View view, String id, int height) {
        parts(view, JobType.BUILD).all().stream().filter(part -> part.id().startsWith("wright/")).findFirst().ifPresent(part -> part.click().run());
        Set<Integer> seen = new java.util.HashSet<>();
        int columns = view == CrewPage.View.WRIGHTS ? 2 : 1;
        // From the top, wherever it was left.
        parts(view, JobType.BUILD).scrolls().forEach(list -> list.set().accept(0));
        for (int down = 0; down < 300; down++) {
            MenuParts parts = parts(view, JobType.BUILD);
            MenuChecks.page(parts.all());
            var list = view == CrewPage.View.JOBS ? parts.scrolls().getFirst() : parts.scrolls().getLast();
            for (MenuParts.Part part : parts.all()) {
                if (part.id().startsWith(id) && part.area().y() >= list.view().y() && part.area().y() + height <= list.view().y() + list.view().h()) {
                    seen.add((part.area().y() + list.now() - list.view().y()) * columns + (part.area().x() - list.view().x()) / 80);
                }
            }
            if (list.now() + list.view().h() >= list.content()) {
                break;
            }
            list.set().accept(list.now() + 1);
        }
        return seen.size();
    }

    private void choose(int n) {
        part(parts(CrewPage.View.WRIGHTS, JobType.BUILD), "wright/" + wright(n)).click().run();
    }

    private static Swarm.Unit unit(int n, Loadout parts) {
        return new Swarm.Unit(wright(n), parts, "W" + n);
    }

    private static void ports(Swarm.Unit... units) {
        CrewWrights.ports = () -> List.of(
                new WrightHomes.Port(new BlockPos(10, 64, -3), Component.literal("A wrightport with a very long name indeed"), new Swarm(List.of(units), 0)),
                new WrightHomes.Port(new BlockPos(20, 64, -3), Component.literal("Empty"), Swarm.EMPTY));
    }

    private List<String> listed() {
        return parts(CrewPage.View.WRIGHTS, JobType.BUILD).all().stream().map(MenuParts.Part::id).filter(id -> id.startsWith("wright/")).toList();
    }

    @Test
    void yourWrightsComeFirstAndThePortsNearbyHaveTheirOwnList() {
        wrights(2);
        ports(unit(7, Loadout.SCOUT));
        assertEquals(List.of("wright/" + wright(0), "wright/" + wright(1)), listed());
        part(parts(CrewPage.View.WRIGHTS, JobType.BUILD), "near").click().run();
        assertEquals(List.of("wright/" + wright(7)), listed());
        MenuParts parts = parts(CrewPage.View.WRIGHTS, JobType.BUILD);
        assertEquals(2, parts.all().stream().filter(part -> part.id().startsWith("port/")).count());
        MenuChecks.page(parts.all());
        part(parts, "yours").click().run();
        assertEquals(2, listed().size());
    }

    /** The first ones in the list are those that can go now. */
    @Test
    void theOnesThatAreReadyStandFirst() {
        Loadout broken = new Loadout(1, 1, 1, 1, 2);
        assertFalse(broken.complete());
        JobCrew.worn = () -> new Swarm(List.of(unit(0, broken), unit(1, Loadout.SCOUT)), 0);
        assertEquals(List.of("wright/" + wright(1), "wright/" + wright(0)), listed());
    }

    @Test
    void theCardShowsThePlacesForModulesAndTheWayToJobAndPort() {
        CrewWrights.modules = unit -> List.of(new WrightModuleRow.Place(com.wrights.drone.ModuleSlot.MINING, Component.literal("Fortune III with a very long name for a module"), (draw, at) -> {
        }), new WrightModuleRow.Place(com.wrights.drone.ModuleSlot.TOOL, null, null), new WrightModuleRow.Place(com.wrights.drone.ModuleSlot.WORK, null, null));
        choose(1);
        part(parts(CrewPage.View.WRIGHTS, JobType.BUILD), "modules").click().run();
        MenuParts parts = parts(CrewPage.View.WRIGHTS, JobType.BUILD);
        MenuChecks.page(parts.all());
        for (String id : List.of("place/mining", "place/tool", "place/work", "to_port")) {
            assertNotNull(part(parts, id));
        }
        assertTrue(part(parts, "to_job").locked(), "It has no job");
        for (String id : List.of("may", "goes", "stats", "modules")) {
            part(parts(CrewPage.View.WRIGHTS, JobType.BUILD), id).click().run();
            MenuChecks.page(parts(CrewPage.View.WRIGHTS, JobType.BUILD).all());
        }
    }

    /** A click on a wright shows its numbers first, and they are those the game works with. */
    @Test
    void theCardOpensOnWhatTheWrightCanDo() {
        ports(unit(7, new Loadout(5, 5, 5, 5, 4)));
        part(parts(CrewPage.View.WRIGHTS, JobType.BUILD), "near").click().run();
        choose(7);
        MenuParts parts = parts(CrewPage.View.WRIGHTS, JobType.BUILD);
        MenuChecks.page(parts.all());
        List<String> tabs = parts.all().stream().map(MenuParts.Part::id).filter(List.of("stats", "modules", "may", "goes")::contains).toList();
        assertEquals(List.of("stats", "modules", "may", "goes"), tabs);
        for (String id : List.of("speed", "work", "reach", "bag", "energy", "modules", "home", "job")) {
            assertNotNull(part(parts, "stat/" + id).tip(), id);
            assertTrue(com.wrights.TestLang.has("menu.wrights.stats_" + id), id);
        }
        String home = com.wrights.TestLang.text(part(parts, "stat/home").tip());
        assertTrue(home.contains("very long name") && home.contains("10, 64, -3"), home);
        assertTrue(com.wrights.TestLang.text(part(parts, "stat/job").tip()).contains("no job"));
        assertTrue(parts.all().stream().noneMatch(part -> part.id().startsWith("place/")));
    }

    @Test
    void everyTabHasAName() {
        for (WrightsTabs tab : WrightsTabs.values()) {
            assertTrue(com.wrights.TestLang.has("menu.wrights.wrights_tab_" + tab.name().toLowerCase(java.util.Locale.ROOT)), tab.name());
        }
        assertEquals(WrightsTabs.values().length, parts(CrewPage.View.TABLE, JobType.BUILD).all().stream().filter(part -> part.id().startsWith("tab/")).count());
    }

    @Test
    void aClickPutsAWrightFirstAndAnotherTakesItOut() {
        part(parts(CrewPage.View.JOBS, JobType.QUARRY), "pick/" + wright(1)).click().run();
        assertEquals(new CrewChoice(Mode.FIRST, Set.of(wright(1)), Set.of(), false), CrewState.choice(JobType.QUARRY));
        assertEquals(List.of(new CrewPayloads.SetCrew(JobType.QUARRY, CrewState.choice(JobType.QUARRY))), sent);
        assertEquals(CrewChoice.EVERYONE, CrewState.choice(JobType.TUNNEL));
        part(parts(CrewPage.View.JOBS, JobType.QUARRY), "pick/" + wright(1)).click().run();
        assertFalse(CrewState.choice(JobType.QUARRY).first(wright(1)));
    }

    @Test
    void aBoxInTheTableGoesRound() {
        Part expected = Part.HELP;
        for (int i = 0; i < 4; i++) {
            part(parts(CrewPage.View.TABLE, JobType.BUILD), "box/" + wright(0) + "/ores").click().run();
            expected = expected.next();
            assertEquals(expected, CrewState.choice(JobType.ORES).part(wright(0)));
        }
    }

    @Test
    void nothingChangesWhileItIsLocked() {
        lock = Component.literal("No");
        for (CrewPage.View view : new CrewPage.View[] {CrewPage.View.JOBS, CrewPage.View.TABLE}) {
            for (MenuParts.Part part : parts(view, JobType.BUILD).all()) {
                if (part.id().startsWith("pick/") || part.id().startsWith("box/") || part.id().startsWith("mode/")) {
                    assertTrue(part.locked(), part.id());
                }
            }
        }
    }

    @Test
    void theFirstAnswerIsTheUsualChoice() {
        CrewChoice usual = new CrewChoice(Mode.ONLY, Set.of(wright(2)), Set.of(wright(1)), true);
        CrewState.set(JobType.QUARRY, usual);
        List<CrewChoice> answers = new ArrayList<>();
        MenuParts parts = ToolPageTest.parts(new CrewAskPage(JobType.QUARRY, answers::add));
        part(parts, "answer/usual").click().run();
        part(parts, "answer/start/" + wright(0)).click().run();
        assertEquals(usual, answers.get(0));
        assertTrue(answers.get(1).first(wright(0)));
        // Someone who never does this is no answer either.
        assertTrue(parts.all().stream().noneMatch(part -> part.id().equals("answer/start/" + wright(1))));
        assertFalse(answers.get(1).allows(wright(1)));
    }

    @Test
    void itOnlyAsksWhenThereIsAChoice() {
        CrewChoice ask = CrewChoice.EVERYONE.withAsk(true);
        assertTrue(CrewAsk.asks(ask, 2, false));
        assertFalse(CrewAsk.asks(CrewChoice.EVERYONE, 2, false));
        assertFalse(CrewAsk.asks(ask, 1, false));
        assertFalse(CrewAsk.asks(ask, 2, true));
    }

    /** An empty place tells how many the player has for it, and a click on it leads to where one is put in. */
    @Test
    void anEmptyPlaceTellsWhatThePlayerHas() {
        CrewWrights.modules = unit -> List.of(new WrightModuleRow.Place(com.wrights.drone.ModuleSlot.MINING, null, null), new WrightModuleRow.Place(com.wrights.drone.ModuleSlot.TOOL, null, null),
                new WrightModuleRow.Place(com.wrights.drone.ModuleSlot.WORK, Component.literal("Carry Module"), (draw, at) -> {
                }));
        CrewWrights.have = (wright, port, slot) -> slot == com.wrights.drone.ModuleSlot.MINING ? 3 : 0;
        choose(1);
        part(parts(CrewPage.View.WRIGHTS, JobType.BUILD), "modules").click().run();
        MenuParts parts = parts(CrewPage.View.WRIGHTS, JobType.BUILD);
        assertTrue(com.wrights.TestLang.text(part(parts, "place/mining").tip()).contains("you have 3"));
        assertNotNull(part(parts, "place/mining").click());
        assertTrue(com.wrights.TestLang.text(part(parts, "place/tool").tip()).contains("empty"));
        assertNull(part(parts, "place/work").click());
        MenuChecks.page(parts.all());
    }

    private boolean nearShows() {
        MenuParts parts = parts(CrewPage.View.WRIGHTS, JobType.BUILD);
        MenuChecks.page(parts.all());
        return parts.all().stream().anyMatch(part -> part.id().startsWith("port/"));
    }

    /** Wrights that are out flying are the port's own all the same: they are in the same list. */
    @Test
    void thePageOpensOnYourOwnWrightsWhenYouHaveSome() {
        wrights(1);
        ports(unit(7, Loadout.SCOUT));
        assertFalse(nearShows());
        // They all leave while the player reads.
        wrights(0);
        assertFalse(nearShows());
    }

    @Test
    void thePageOpensOnThePortsNearbyWhenYourOwnIsEmpty() {
        wrights(0);
        ports(unit(7, Loadout.SCOUT));
        assertTrue(nearShows());
        // One comes home while the player reads.
        wrights(1);
        assertTrue(nearShows());
        part(parts(CrewPage.View.WRIGHTS, JobType.BUILD), "yours").click().run();
        assertFalse(nearShows());
    }

    @Test
    void withNothingAnywhereItStaysOnYourOwn() {
        wrights(0);
        CrewWrights.ports = List::of;
        assertFalse(nearShows());
        assertTrue(parts(CrewPage.View.WRIGHTS, JobType.BUILD).all().stream().noneMatch(part -> part.id().startsWith("wright/")));
    }

    /** The list can come a moment after the page. */
    @Test
    void portsThatComeLateAreShownUnlessATabWasClicked() {
        wrights(0);
        CrewWrights.ports = List::of;
        assertFalse(nearShows());
        ports(unit(7, Loadout.SCOUT));
        assertTrue(nearShows());

        page = new CrewPage(sent::add, () -> lock);
        CrewWrights.ports = List::of;
        part(parts(CrewPage.View.WRIGHTS, JobType.BUILD), "yours").click().run();
        ports(unit(7, Loadout.SCOUT));
        assertFalse(nearShows());
    }

    /** After a few seconds the player is reading, and the page stays where it is. */
    @Test
    void portsThatComeMuchLaterDoNotTurnThePage() {
        wrights(0);
        CrewWrights.ports = List::of;
        assertFalse(nearShows());
        for (int i = 0; i < 100; i++) {
            page.tick();
        }
        ports(unit(7, Loadout.SCOUT));
        assertFalse(nearShows());
    }
}
