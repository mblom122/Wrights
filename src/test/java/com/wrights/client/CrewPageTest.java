package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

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
import com.wrights.network.CrewPayloads;

import static com.wrights.client.ToolPageTest.part;
import static org.junit.jupiter.api.Assertions.*;

class CrewPageTest {
    private static final Supplier<List<Swarm.Unit>> REAL = CrewWrights.nearby;
    private static final Supplier<Swarm> WORN = JobCrew.worn;
    private final List<CustomPacketPayload> sent = new ArrayList<>();
    private Component lock;
    private CrewPage page;

    @BeforeEach
    void fresh() {
        TestConfigs.fresh();
        JobListTest.jobs();
        CrewState.accept(new CrewPayloads.CrewSync(Map.of(), Map.of()));
        lock = null;
        page = new CrewPage(sent::add, () -> lock);
        wrights(3);
    }

    @AfterEach
    void putBack() {
        CrewWrights.nearby = REAL;
        CrewPage.kinds = JobType.SHOWN;
        JobCrew.worn = WORN;
        CrewState.accept(new CrewPayloads.CrewSync(Map.of(), Map.of()));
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
}
