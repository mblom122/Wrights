package com.wrights.client;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.wrights.TestConfigs;
import com.wrights.WrightsClientConfig;

import static org.junit.jupiter.api.Assertions.*;

/** The page the menu was closed on, after the world or the game was left. */
class MenuPlacesTest {
    private static final String JOB = "job " + new UUID(1, 2);

    @BeforeEach
    void fresh() {
        TestConfigs.fresh();
        WrightsClientConfig.setMenuIntroSeen(true);
        MainMenu.forget();
    }

    @AfterEach
    void forget() {
        MainMenu.forget();
    }

    @Test
    void everyPageIsMadeAgainFromItsWords() {
        for (String way : List.of("tool build shape", "tool build shape|more SIZE", "tool build shape|shapes", "tool dig quarry|levels", "tool routines harvest", "blueprints",
                "crew WRIGHTS build", "crew JOBS harvest", "crew TABLE build|" + JOB, "stock", "link", "jobs|" + JOB + "|who " + new UUID(1, 2), "jobs|history",
                "harvests|harvest " + new UUID(3, 4), "logistics", "routines", "ore_orders|ore_order minecraft:overworld 1 -60 3", "ore_map", "ore_map minecraft:the_nether -5 70 9",
                "hangar", "hangar minecraft:overworld 1 2 3", "port_map minecraft:overworld 1 2 3", "settings SCREEN", "storage CHESTS", "storage ITEMS minecraft:overworld 1 2 3",
                "research", "research SHAPE", "help start")) {
            List<MenuPage> pages = MenuPlaces.read("here|" + way, "here");
            assertEquals("here|" + way, MenuPlaces.write("here", pages));
        }
    }

    @Test
    void anotherWorldAndWordsNobodyKnowsShowNothing() {
        assertEquals(List.of(), MenuPlaces.read("here|jobs", "there"));
        assertEquals(List.of(), MenuPlaces.read("", "here"));
        assertEquals(List.of(), MenuPlaces.read("here|something new", "here"));
        assertEquals(1, MenuPlaces.read("here|jobs|job nonsense", "here").size(), "As far as it can be made");
        assertEquals(1, MenuPlaces.read("here|storage NOTHING minecraft:overworld 1 two 3", "here").size());
    }

    /** Closed, out of the world and in again: the page is another one, but the same place. */
    @Test
    void theMenuGoesOnAfterTheWorldWasLeft() {
        closed("settings SCREEN");
        MainMenu.forget();
        MenuPage page = ((MenuFrame) MainMenu.key()).page();
        assertEquals("settings SCREEN", page.place());

        closed("jobs", JOB);
        MainMenu.forget();
        assertInstanceOf(JobsPage.class, ((MenuFrame) MainMenu.key()).page(), "The job is over, so the list shows");

        new MenuFrame(new MenuTrail<>(page, page)).removed();
        MainMenu.forget();
        assertInstanceOf(FrontPage.class, ((MenuFrame) MainMenu.key()).page(), "It was closed on the front page");
    }

    @Test
    void theSettingTurnsItOff() {
        closed("jobs");
        WrightsClientConfig.MENU_RETURN.set(false);
        assertInstanceOf(FrontPage.class, ((MenuFrame) MainMenu.key()).page());
        MainMenu.forget();
        assertInstanceOf(FrontPage.class, ((MenuFrame) MainMenu.key()).page());
    }

    private static void closed(String... places) {
        MenuPage front = MenuPlaces.page("stock", null);
        MenuTrail<MenuPage> trail = new MenuTrail<>(front, front);
        for (String place : places) {
            trail.open(MenuPlaces.page(place, trail.now()));
        }
        new MenuFrame(trail).removed();
    }
}
