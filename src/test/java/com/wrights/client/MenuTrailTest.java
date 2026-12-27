package com.wrights.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MenuTrailTest {
    @Test
    void backGoesTheWayItCame() {
        MenuTrail<String> trail = new MenuTrail<>("front", "front");
        trail.open("build");
        trail.open("more");
        assertEquals("more", trail.now());
        assertTrue(trail.back());
        assertEquals("build", trail.now());
        assertTrue(trail.back());
        assertEquals("front", trail.now());
        assertFalse(trail.back());
        assertEquals("front", trail.now());
    }

    @Test
    void aPageOpenedDirectlyHasTheFrontPageBehindIt() {
        MenuTrail<String> trail = new MenuTrail<>("front", "jobs");
        assertFalse(trail.atFront());
        assertTrue(trail.back());
        assertEquals("front", trail.now());
        assertTrue(trail.atFront());
    }

    @Test
    void anotherTabTakesThePlaceOfTheOneShown() {
        MenuTrail<String> trail = new MenuTrail<>("front", "front");
        trail.open("jobs");
        trail.swap("link");
        assertEquals("link", trail.now());
        trail.back();
        assertEquals("front", trail.now());
    }

    @Test
    void homeIsTheFrontPageWithNothingBehind() {
        MenuTrail<String> trail = new MenuTrail<>("front", "jobs");
        trail.open("job");
        trail.open("who");
        trail.home();
        assertTrue(trail.atFront());
        assertFalse(trail.back());
    }

    @Test
    void theWayGoesFromTheFrontPageInwards() {
        MenuTrail<String> trail = new MenuTrail<>("front", "front");
        assertEquals(java.util.List.of(), trail.way());
        trail.open("jobs");
        trail.open("job");
        assertEquals(java.util.List.of("jobs", "job"), trail.way());
        assertEquals("job", trail.now());
    }

    @Test
    void theWayEndsBeforeAPageThatIsGone() {
        MenuTrail<String> trail = new MenuTrail<>("front", "jobs");
        trail.open("job");
        trail.open("who");
        trail.cut(page -> false);
        assertEquals("who", trail.now());
        trail.cut(page -> page.equals("job"));
        assertEquals("jobs", trail.now(), "What lies behind a page that is gone goes too");
        assertTrue(trail.back());
        assertTrue(trail.atFront());
        assertFalse(trail.back());
        trail.open("jobs");
        trail.cut(page -> true);
        assertTrue(trail.atFront(), "The front page is never gone");
        assertFalse(trail.back());
    }
}
