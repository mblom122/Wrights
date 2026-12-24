package com.wrights.client;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.wrights.TestConfigs;
import com.wrights.learn.Lesson;
import com.wrights.network.LearnPayloads;

import static com.wrights.client.ToolPageTest.part;
import static com.wrights.client.ToolPageTest.parts;
import static org.junit.jupiter.api.Assertions.*;

class LearnPageTest {
    private final List<CustomPacketPayload> sent = new ArrayList<>();
    private int closed;

    @BeforeEach
    @AfterEach
    void fresh() {
        TestConfigs.fresh();
        LearnState.forget();
    }

    private static void server(int done, int active, int finished, int got) {
        LearnState.accept(new LearnPayloads.LessonSync(done, active, 63, 100, finished, got));
    }

    private LearnPage page() {
        return new LearnPage(sent::add, lesson -> lesson == Lesson.DIG ? Component.literal("research") : null, () -> closed++);
    }

    @Test
    void everythingFitsForEveryLesson() {
        for (int done : new int[] {0, 63}) {
            server(done, Lesson.SHAPE.ordinal(), -1, 0);
            LearnPage page = page();
            for (Lesson lesson : Lesson.values()) {
                part(parts(page), "lesson/" + lesson).click().run();
                MenuChecks.page(parts(page).all());
            }
        }
        MenuChecks.page(parts(new OfferPage(() -> {
        }, () -> {
        })).all());
    }

    @Test
    void startTellsTheServerAndClosesTheMenu() {
        page().action().run().run();
        assertEquals(List.of(new LearnPayloads.LessonStart(Lesson.WAKE.ordinal())), sent);
        assertEquals(1, closed);
    }

    @Test
    void theNextOpenLessonIsChosenAndALockedOneCannotStart() {
        server(1 | 2 | 4 | 8, -1, -1, 0);
        LearnPage page = page();
        page.action().run().run();
        assertEquals(List.of(new LearnPayloads.LessonStart(Lesson.PARTS.ordinal())), sent, "Dig is locked, so it is passed over");
        part(parts(page), "lesson/DIG").click().run();
        assertNotNull(page.action().lock());
        assertTrue(parts(page).all().stream().noneMatch(part -> part.id().equals("reward")), "a locked lesson tells why instead");
    }

    @Test
    void theLessonGoingOnCanBeStopped() {
        server(0, Lesson.BRIDGE.ordinal(), -1, 0);
        LearnPage page = page();
        assertNull(page.action());
        part(parts(page), "stop").click().run();
        assertEquals(List.of(new LearnPayloads.LessonStart(-1)), sent);
    }

    @Test
    void stepsNeverGoBackAndTheServerEndsTheLast() {
        server(0, Lesson.BRIDGE.ordinal(), -1, 0);
        LearnState.advance((lesson, step) -> step == 0);
        assertEquals(1, LearnState.step);
        LearnState.advance((lesson, step) -> false);
        assertEquals(1, LearnState.step);
        LearnState.advance((lesson, step) -> true);
        assertEquals(2, LearnState.step);
        server(2, -1, Lesson.BRIDGE.ordinal(), 8);
        assertTrue(LearnState.praising());
        assertTrue(LearnState.done(Lesson.BRIDGE));
        server(2, Lesson.WAKE.ordinal(), -1, 0);
        assertEquals(0, LearnState.step, "a new lesson starts at its first step");
    }

    @Test
    void theCardStaysOutOfTheWay() {
        assertTrue(LessonCard.shows(true, false, false, false, false));
        for (int i = 0; i < 4; i++) {
            assertFalse(LessonCard.shows(true, i == 0, i == 1, i == 2, i == 3));
        }
        assertFalse(LessonCard.shows(false, false, false, false, false));
    }

    @Test
    void searchFindsTopicsByNameFirstAndThenByText() {
        HelpPage page = new HelpPage(key -> key.equals("help.wrights.nav.mirror") ? "Two sides" : key.equals("help.wrights.jobs.lead") ? "Both SIDES of two jobs" : "x");
        MenuChecks.page(parts(page).all());
        page.find("sides  two");
        assertEquals("mirror,jobs", page.found().stream().map(HelpTopics.Topic::id).collect(Collectors.joining(",")));
        page.find("nothing like it");
        assertTrue(page.found().isEmpty());
        MenuChecks.page(parts(page).all());
        page.find("");
        assertEquals(Arrays.asList(HelpTopics.TOPICS), page.found());
    }

    private static final java.util.function.Function<Lesson, Component> LOCK = lesson -> lesson == Lesson.DIG ? Component.literal("research") : null;

    private static void seen(int done, int seen, int percent) {
        LearnState.accept(new LearnPayloads.LessonSync(done, -1, seen, percent, -1, 0));
    }

    @Test
    void newLessonsAreThoseThatCanBeTakenAndWereNotLookedAt() {
        seen(1 << Lesson.WAKE.ordinal(), 1 << Lesson.BRIDGE.ordinal(), 100);
        assertEquals(1 << Lesson.SHAPE.ordinal() | 1 << Lesson.COPY.ordinal() | 1 << Lesson.PARTS.ordinal(), LearnState.news(LOCK), "dig is locked");
        assertNotEquals(0, LearnState.news(lesson -> null) & 1 << Lesson.DIG.ordinal(), "and new once it is open");
    }

    @Test
    void theServerHearsOnceThatTheyWereSeen() {
        seen(0, 0, 100);
        page().opened(null);
        assertEquals(List.of(new LearnPayloads.LessonsSeen()), sent);
        seen(0, 63, 100);
        page().opened(null);
        assertEquals(1, sent.size());
    }

    @Test
    void theRewardIsShownUnlessTheServerGivesNone() {
        seen(0, 63, 100);
        assertNotNull(part(parts(page()), "reward"));
        seen(0, 63, 0);
        assertTrue(parts(page()).all().stream().noneMatch(part -> part.id().equals("reward")));
    }

    @Test
    void everyLessonHasAPictureOfItsOwn() {
        assertEquals(Lesson.values().length, Arrays.stream(Lesson.values()).map(Lesson::icon).distinct().count());
        for (Lesson lesson : Lesson.values()) {
            for (String look : List.of("a", "c", "g")) {
                assertNotNull(LearnPageTest.class.getResource("/assets/wrights/textures/gui/holdmenu/" + lesson.icon() + "_" + look + ".png"), lesson + " " + look);
            }
        }
    }
}
