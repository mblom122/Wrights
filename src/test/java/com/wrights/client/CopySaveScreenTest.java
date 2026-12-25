package com.wrights.client;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.wrights.client.QuickEditLayout.Area;

class CopySaveScreenTest {
    /** The smallest window, the usual ones, and one that is narrower than the page. */
    @Test
    void everythingIsInsideThePanelAndEasyToHit() {
        for (int[] size : new int[][] {{240, 135}, {320, 240}, {427, 240}, {480, 270}, {640, 360}}) {
            CopySaveScreen.Layout at = CopySaveScreen.Layout.of(size[0], size[1]);
            Area panel = at.panel();
            assertTrue(panel.x() >= 0 && panel.y() >= 0 && panel.x() + panel.w() <= size[0] && panel.y() + panel.h() <= size[1], panel.toString());
            for (Area one : List.of(at.name(), at.save(), at.cancel())) {
                assertTrue(one.h() >= 20 && one.w() >= 60, one.toString());
                assertTrue(one.x() >= panel.x() + 8 && one.x() + one.w() <= panel.x() + panel.w() - 8, one.toString());
                assertTrue(one.y() + one.h() <= panel.y() + panel.h() - 8, one.toString());
            }
            assertTrue(at.save().x() + at.save().w() <= at.cancel().x());
            assertTrue(at.name().y() + at.name().h() < at.save().y());
        }
    }

    @Test
    void theTextsAreThere() {
        for (String key : List.of("screen.wrights.copy_save", "screen.wrights.copy_save_name", "screen.wrights.copy_save_about", "screen.wrights.save", "screen.wrights.cancel",
                "hud.wrights.hold_no_settings", "hud.wrights.hold_no_blueprint")) {
            assertTrue(com.wrights.TestLang.has(key), key);
        }
    }
}
