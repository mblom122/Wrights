package com.wrights.client;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

import org.junit.jupiter.api.Test;

import com.wrights.client.FrontPage.Job;
import com.wrights.client.FrontPage.Status;

import static org.junit.jupiter.api.Assertions.*;

class FrontPageTest {
    private final List<String> went = new ArrayList<>();
    private Status status = new Status(true, new CrewCount(1, 5, 0, 0), 84, 3, 2, new Job(Component.literal("House"), 42, "2m"));
    private List<HoldMenu.Entry> tools = List.of(tool("build", null), tool("wrights", null), tool("dig", null), tool("storage", null), tool("routines", null));
    private int news;
    private final FrontPage page = new FrontPage(() -> status, () -> tools, () -> news, went::add);

    private static HoldMenu.Entry tool(String id, String lock) {
        List<HoldMenu.Entry> inside = id.equals("build") ? List.of(new HoldMenu.Entry("copy", "hud.wrights.hold_copy", "copy", lock, false, () -> {
        }, List.of())) : List.of();
        return new HoldMenu.Entry(id, "label." + id, "house", lock, false, () -> {
        }, inside);
    }

    private MenuParts parts() {
        MenuParts parts = new MenuParts();
        page.parts(parts);
        return parts;
    }

    private static MenuParts.Part part(MenuParts parts, String id) {
        return parts.all().stream().filter(part -> part.id().equals(id)).findFirst().orElseThrow(() -> new AssertionError("no " + id));
    }

    private static String key(Component text) {
        return text == null ? null : ((TranslatableContents) text.getContents()).getKey();
    }

    @Test
    void everythingIsInTheWindowAndNothingLiesOnAnother() {
        MenuChecks.page(parts().all());
        status = new Status(false, new CrewCount(0, 0, 0, 0), -1, 0, 0, null);
        MenuChecks.page(parts().all());
        tools = List.of(tool("wrights", null));
        MenuChecks.page(parts().all());
    }

    @Test
    void everyButtonOpensItsPage() {
        for (String id : List.of("wrights", "jobs", "build", "dig", "storage", "routines", "blueprints", "research", "hangar", "learn", "settings", "link", "job")) {
            part(parts(), id).click().run();
        }
        assertEquals(List.of("wrights", "jobs", "build", "dig", "storage", "routines", "blueprints", "research", "hangar", "learn", "settings", "link_now", "jobs"), went);
    }

    /** Link aims in the world, so it needs the controller in the hand. */
    @Test
    void linkWaitsForTheController() {
        assertFalse(part(parts(), "link").locked());
        status = new Status(false, new CrewCount(1, 0, 0, 0), 50, 1, 0, null);
        assertTrue(part(parts(), "link").locked());
        assertEquals("menu.wrights.controller_needed", key(part(parts(), "link").tip()));
    }

    @Test
    void aLockedToolSaysWhyAndCannotBeOpened() {
        tools = List.of(tool("wrights", null), tool("build", "hud.wrights.lock_mining"), tool("dig", "hud.wrights.lock_mining"));
        var dig = part(parts(), "dig");
        assertNull(dig.click());
        assertEquals("hud.wrights.lock_mining", key(dig.tip()));
        assertTrue(part(parts(), "blueprints").locked());
    }

    @Test
    void theWrightIsTheFirstButtonAndThenComeJobsBuildAndDig() {
        tools = List.of(tool("wrights", null), tool("jobs", null), tool("build", null), tool("routines", null), tool("link", null), tool("storage", "x"), tool("dig", "x"));
        MenuParts parts = parts();
        List<String> across = parts.all().stream().filter(part -> List.of("wrights", "jobs", "build", "dig", "storage", "routines").contains(part.id()))
                .sorted(java.util.Comparator.comparing(part -> part.area().x())).map(MenuParts.Part::id).toList();
        assertEquals(List.of("wrights", "jobs", "build", "dig", "storage", "routines"), across, "A locked one keeps its place");
    }

    /** Its page says what each routine needs, so it opens before anything in it is researched. */
    @Test
    void routinesOpensAlsoWhenEverythingInItIsLocked() {
        tools = List.of(tool("routines", "hud.wrights.lock_mining"));
        assertFalse(part(parts(), "routines").locked());
        tools = List.of(tool("wrights", null));
        assertTrue(parts().all().stream().noneMatch(part -> part.id().equals("routines")), "The server has both off");
    }

    /** With digging switched off there is no Harvest, and Logistics still has to be found. */
    @Test
    void routinesIsThereWhenOnlyLogisticsIsInIt() {
        tools = List.of(tool("wrights", null), tool("storage", null));
        assertEquals(tools, FrontPage.pads(tools, false));
        tools = FrontPage.pads(tools, true);
        assertEquals("routines", tools.getLast().id());
        assertEquals(tools, FrontPage.pads(tools, true), "It is there twice");
        assertNotNull(part(parts(), "routines").click());
    }

    private static Status chests(int chests, int problems) {
        return new Status(true, new CrewCount(6, 0, 0, 0), 84, 0, 0, null, 0, 2,
                new com.wrights.logistics.StorageBoard.Counts(1, problems, false, List.of(chests)));
    }

    private List<Integer> under() {
        return parts().all().stream().map(MenuParts.Part::area).filter(area -> area.w() == 58 && area.h() == 9).map(com.wrights.client.QuickEditLayout.Area::y).sorted().toList();
    }

    @Test
    void underStorageStandsHowManyChestsAndHowManyProblems() {
        status = chests(9, 0);
        assertEquals(List.of(172, 172), under(), "One line for the chests, one for the routines");
        status = chests(9, 1);
        assertEquals(List.of(172, 172, 181), under());
        MenuChecks.page(parts().all());
        tools = List.of(tool("storage", "x"));
        assertEquals(List.of(), under(), "A locked one tells of chests");
    }

    /** Nobody has to take out the controller, or be allowed its Jobs tool, to look at jobs and wrights. */
    @Test
    void jobsAndWrightsAreAlwaysThere() {
        tools = List.of();
        assertNotNull(part(parts(), "jobs").click());
        assertNotNull(part(parts(), "wrights").click());
        MenuChecks.page(parts().all());
    }

    @Test
    void theNumberOfJobsThatRunIsOnJobs() {
        assertFalse(part(parts(), "jobs_running").live());
        status = new Status(true, new CrewCount(6, 0, 0, 0), 84, 3, 0, null);
        assertTrue(parts().all().stream().noneMatch(part -> part.id().equals("jobs_running")));
    }

    @Test
    void aToolTheServerTurnedOffIsNotShown() {
        tools = List.of(tool("wrights", null));
        assertTrue(parts().all().stream().noneMatch(part -> part.id().equals("build") || part.id().equals("dig") || part.id().equals("blueprints")));
    }

    @Test
    void theTextTellsHowManyJobsWait() {
        assertEquals("menu.wrights.front_idle", key(FrontPage.idle(new Status(true, new CrewCount(6, 0, 0, 0), -1, 0, 0, null))));
        assertEquals("3 jobs are waiting", com.wrights.TestLang.text(FrontPage.idle(new Status(true, new CrewCount(6, 0, 0, 0), -1, 0, 0, null, 3))));
        assertEquals("1 job is waiting", com.wrights.TestLang.text(FrontPage.idle(new Status(true, new CrewCount(6, 0, 0, 0), -1, 0, 0, null, 1))));
    }

    @Test
    void energyIsShownOnlyWhenThereIsAPort() {
        assertEquals("menu.wrights.front_energy", key(page.corner()));
        status = new Status(true, new CrewCount(0, 0, 0, 0), -1, 0, 0, null);
        assertNull(page.corner());
    }

    @Test
    void theLineUnderThePlatformsExplainsTheOneUnderTheMouse() {
        assertEquals(net.minecraft.network.chat.Component.empty(), FrontPage.line(status, null));
        assertEquals("menu.wrights.front_dig", key(FrontPage.line(status, "dig")));
        for (String id : List.of("wrights", "jobs", "build", "dig", "storage", "routines")) {
            assertTrue(com.wrights.TestLang.has("menu.wrights.front_" + id), id);
        }
        assertEquals("menu.wrights.front_no_controller", key(FrontPage.line(new Status(false, new CrewCount(1, 0, 0, 0), 50, 1, 0, null), null)));
    }

    @Test
    void theLearnButtonTellsOfNewLessons() {
        assertNull(part(parts(), "learn").tip());
        news = 1;
        assertEquals("menu.wrights.front_news_one", key(part(parts(), "learn").tip()));
        news = 3;
        assertEquals("menu.wrights.front_news", key(part(parts(), "learn").tip()));
        assertNull(part(parts(), "settings").tip());
        MenuChecks.page(parts().all());
    }
}
