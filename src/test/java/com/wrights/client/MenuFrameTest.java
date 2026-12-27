package com.wrights.client;

import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;

import com.wrights.client.MenuFrame.Press;

import static org.junit.jupiter.api.Assertions.*;

class MenuFrameTest {
    @Test
    void escapeClosesFromEveryPage() {
        assertEquals(Press.CLOSE, MenuFrame.press(GLFW.GLFW_KEY_ESCAPE, false, false));
        assertEquals(Press.CLOSE, MenuFrame.press(GLFW.GLFW_KEY_ESCAPE, false, true));
    }

    @Test
    void escapeFirstLeavesANumberThatIsBeingTyped() {
        assertEquals(Press.DROP, MenuFrame.press(GLFW.GLFW_KEY_ESCAPE, true, false));
    }

    @Test
    void backspaceGoesBackOnlyWhenNothingIsBeingWritten() {
        assertEquals(Press.BACK, MenuFrame.press(GLFW.GLFW_KEY_BACKSPACE, false, false));
        assertEquals(Press.ERASE, MenuFrame.press(GLFW.GLFW_KEY_BACKSPACE, true, false));
        assertEquals(Press.NOTHING, MenuFrame.press(GLFW.GLFW_KEY_BACKSPACE, false, true));
    }

    @Test
    void enterKeepsTheTypedNumber() {
        assertEquals(Press.KEEP, MenuFrame.press(GLFW.GLFW_KEY_ENTER, true, false));
        assertEquals(Press.KEEP, MenuFrame.press(GLFW.GLFW_KEY_KP_ENTER, true, false));
        assertEquals(Press.NOTHING, MenuFrame.press(GLFW.GLFW_KEY_ENTER, false, false));
    }

    @Test
    void otherKeysDoNothingHere() {
        assertEquals(Press.NOTHING, MenuFrame.press(GLFW.GLFW_KEY_A, false, false));
        assertEquals(Press.NOTHING, MenuFrame.press(GLFW.GLFW_KEY_A, true, false));
    }

    @Test
    void aMessageFromTheGameShowsUnlessTheMenuSaysSomethingItself() {
        MenuPage page = new OfferPage(() -> {
        }, () -> {
        });
        MenuFrame frame = new MenuFrame(page, page);
        long now = System.currentTimeMillis();
        try {
            WrightsClientState.showNotice(net.minecraft.network.chat.Component.literal("from the server"));
            assertEquals("from the server", frame.notice(0, now).getString());
            assertNull(frame.notice(0, now + 60_000));
            frame.say(net.minecraft.network.chat.Component.literal("from the menu"));
            assertEquals("from the menu", frame.notice(0, now).getString());
        } finally {
            WrightsClientState.showNotice(null);
        }
    }

    /** A page that only has a name. */
    private static final class Plain implements MenuPage {
        private final String name;
        private boolean gone;
        private int opened;

        Plain(String name) {
            this.name = name;
        }

        @Override
        public net.minecraft.network.chat.Component title() {
            return net.minecraft.network.chat.Component.literal(name);
        }

        @Override
        public boolean gone() {
            return gone;
        }

        @Override
        public void opened(MenuFrame frame) {
            opened++;
        }

        @Override
        public void parts(MenuParts parts) {
        }
    }

    /** Opened and closed on the last of these, with the others behind it. */
    private static MenuTrail<MenuPage> closed(MenuPage... pages) {
        MenuTrail<MenuPage> trail = new MenuTrail<>(pages[0], pages[0]);
        for (int i = 1; i < pages.length; i++) {
            trail.open(pages[i]);
        }
        new MenuFrame(trail).removed();
        return trail;
    }

    /** Also for a player whose settings file has the old "off" written in it. */
    @Test
    void theLastPageIsRememberedUnlessThePlayerTurnsItOff() {
        com.wrights.TestConfigs.fresh("menuReturn", false);
        com.wrights.WrightsClientConfig.setMenuIntroSeen(true);
        Plain jobs = new Plain("jobs");
        try {
            closed(new Plain("front"), jobs);
            assertSame(jobs, ((MenuFrame) MainMenu.key()).page());
        } finally {
            MainMenu.forget();
        }
    }

    @Test
    void theMenuOpensWhereItWasClosed() {
        Plain front = new Plain("front");
        Plain jobs = new Plain("jobs");
        Plain job = new Plain("job");
        try {
            MenuTrail<MenuPage> trail = closed(front, jobs, job);
            assertSame(job, MainMenu.again(true).page());
            assertEquals(2, job.opened);
            assertTrue(trail.back());
            assertSame(jobs, trail.now(), "Back goes to the list");

            closed(front, jobs, job);
            job.gone = true;
            assertSame(jobs, MainMenu.again(true).page(), "The job is over, so its list shows");
            assertInstanceOf(FrontPage.class, MainMenu.again(false).page(), "The setting is off");

            job.gone = false;
            closed(front, jobs, job);
            closed(front);
            assertInstanceOf(FrontPage.class, MainMenu.again(true).page(), "It was closed on the front page");
            closed(front, jobs);
            closed(front, new CrewAskPage(com.wrights.crew.JobType.BUILD, choice -> {
            }));
            assertSame(jobs, MainMenu.again(true).page(), "A question before a job is no place the player went to");
        } finally {
            MainMenu.forget();
        }
        assertInstanceOf(FrontPage.class, MainMenu.again(true).page(), "Another world");
    }
}
