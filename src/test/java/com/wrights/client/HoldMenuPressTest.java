package com.wrights.client;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import com.wrights.client.HoldMenuPress.Result;

class HoldMenuPressTest {
    private final HoldMenuPress press = new HoldMenuPress();

    @Test
    void oneHeldPressIsOneStep() {
        assertEquals(Result.STEP, press.click(true, true));
        press.tick(true);
        assertEquals(Result.SWALLOW, press.click(true, true));
        press.tick(false);
        assertEquals(Result.STEP, press.click(true, true));
    }

    @Test
    void aButtonAlreadyDownWhenTheMenuOpensIsNotAStep() {
        press.menuOpened(true);
        assertEquals(Result.SWALLOW, press.click(true, true));
        press.tick(false);
        assertEquals(Result.STEP, press.click(true, true));
    }

    @Test
    void aStepNeverBecomesAWorldClickWhenTheMenuCloses() {
        press.click(true, true);
        press.tick(true);
        assertEquals(Result.SWALLOW, press.click(false, true));
        press.tick(false);
        assertEquals(Result.PASS, press.click(false, true));
    }

    @Test
    void miningGoesOnAfterAMenuThatOpenedMeanwhile() {
        press.menuOpened(true);
        assertEquals(Result.SWALLOW, press.click(true, true));
        assertEquals(Result.PASS, press.click(false, true));
    }

    @Test
    void aClickTheMenuDoesNotTakeIsLeftAlone() {
        assertEquals(Result.PASS, press.click(true, false));
        // Still held when a level opens: it must not step straight back out.
        assertEquals(Result.SWALLOW, press.click(true, true));
    }

    @Test
    void theClickThatWentBackToTheFirstLevelDoesNotOpenTheQuickSettings() {
        assertEquals(Result.STEP, press.click(true, true));
        assertEquals(Result.SWALLOW, press.click(true, false));
    }

    /** The game looks at the button once a tick. Let go of and pressed again between two looks, it seems to be held all the time. */
    @Test
    void aSecondClickBetweenTwoTicksIsNotLost() {
        press.pressed();
        assertEquals(Result.STEP, press.click(true, true));
        press.tick(true);
        press.pressed();
        assertEquals(Result.STEP, press.click(true, true));
        press.tick(true);
        assertEquals(Result.SWALLOW, press.click(true, true), "Still held");
    }

    /** The menu opens in the same tick as the click comes: the click was made after all, and counts. */
    @Test
    void aClickOnItsWayWhenTheMenuOpensCounts() {
        press.pressed();
        press.menuOpened(true);
        assertEquals(Result.STEP, press.click(true, true));
        press.tick(false);
        press.pressed();
        assertEquals(Result.PASS, press.click(false, true));
        press.menuOpened(true);
        assertEquals(Result.SWALLOW, press.click(true, true), "The world had this one already");
    }

    /** Faster than the menu comes up: the click opens it and is its first step, and the world never gets it. */
    @Test
    void aFastClickIsAStepAtOnce() {
        press.menuOpened(true);
        press.menuOpened(false);
        assertEquals(Result.STEP, press.click(true, true));
        press.tick(true);
        assertEquals(Result.SWALLOW, press.click(false, true));
    }
}
