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
}
