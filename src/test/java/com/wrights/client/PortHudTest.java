package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.wrights.TestConfigs;
import com.wrights.TestLang;
import com.wrights.WrightsClientConfig;
import com.wrights.drone.Loadout;
import com.wrights.drone.Swarm;
import com.wrights.energy.FusionCore;

import static org.junit.jupiter.api.Assertions.*;

/** The panel about the worn Personal Wrightport: where it goes and what it shows. */
class PortHudTest {
    /** 1080p at scale 2, 3 and 4, 1440p at 4, and the window the game starts in at 2. */
    private static final int[][] SCREENS = {{960, 540}, {640, 360}, {480, 270}, {640, 360}, {427, 240}};

    @BeforeEach
    void fresh() {
        TestConfigs.fresh();
    }

    private static PortHud.Look look(FusionCore.State core, String job) {
        return new PortHud.Look(true, 230_000, 500_000, core, 4, 6, 2, job, 45, PortHud.Doing.WORKING);
    }

    private static boolean meets(int[] at, int height, int[] box) {
        return at[0] < box[2] && at[0] + PortHud.WIDTH > box[0] && at[1] < box[3] && at[1] + height > box[1];
    }

    @Test
    void itFindsAFreePlaceInEveryCorner() {
        for (int[] screen : SCREENS) {
            int w = screen[0];
            int h = screen[1];
            for (int bars : new int[] {39, 49, 59}) {
                for (int corner = 0; corner < 4; corner++) {
                    for (PortHud.Look look : List.of(look(FusionCore.State.NONE, null), look(FusionCore.State.RUNNING, "Quarry"))) {
                        List<int[]> taken = new ArrayList<>(PortHud.game(w, h, bars));
                        taken.add(new int[] {0, h - 130, 332, h - 40});
                        taken.add(new int[] {0, 0, LessonCard.W + 8, LessonCard.H + 6});
                        taken.add(new int[] {w - 76, 0, w, 53});
                        taken.add(new int[] {w / 2 - 110, h - 100, w / 2 + 110, h - 46});
                        int height = look.height();
                        int[] at = PortHud.place(corner, height, w, h, taken);
                        String where = w + " x " + h + ", corner " + corner + ", bars " + bars;
                        if (at == null) {
                            // A small window with a lesson, the chat and the help all at once has no room on the left.
                            assertTrue(h <= 270 && corner % 2 == 0, where + " has no place");
                            continue;
                        }
                        assertTrue(at[0] >= 0 && at[1] >= 0 && at[0] + PortHud.WIDTH <= w && at[1] + height <= h, where + " is off the screen");
                        for (int[] box : taken) {
                            assertFalse(meets(at, height, box), where + " covers " + java.util.Arrays.toString(box));
                        }
                    }
                }
            }
        }
    }

    @Test
    void withNothingInTheWayItStaysInItsCorner() {
        int height = look(FusionCore.State.RUNNING, "Quarry").height();
        List<int[]> taken = PortHud.game(480, 270, 39);
        assertArrayEquals(new int[] {4, 4}, PortHud.place(PortHud.TOP_LEFT, height, 480, 270, taken));
        assertArrayEquals(new int[] {372, 4}, PortHud.place(PortHud.TOP_RIGHT, height, 480, 270, taken));
        assertArrayEquals(new int[] {372, 269 - height}, PortHud.place(PortHud.BOTTOM_RIGHT, height, 480, 270, taken));
        taken.add(new int[] {0, 140, 332, 230});
        assertArrayEquals(new int[] {4, 269 - height}, PortHud.place(PortHud.BOTTOM_LEFT, height, 480, 270, taken), "all of it fits under the chat");
        assertNull(PortHud.place(PortHud.TOP_LEFT, height, 480, 270, List.of(new int[] {0, 0, 480, 270})));
    }

    @Test
    void itShowsTheJobOfItsOwnWrights() {
        Swarm swarm = Swarm.EMPTY.adopt(new Swarm.Unit(new UUID(4, 2), Loadout.SCOUT, "")).adopt(new Swarm.Unit(new UUID(4, 3), Loadout.SCOUT, ""));
        assertNull(PortHud.job(swarm, List.of(JobListTest.job(1, JobListTest.Is.RUNNING, 10))), "a job of others");
        assertNull(PortHud.job(swarm, List.of(JobListTest.job(2, JobListTest.Is.DONE, 100))), "a job that is over");
        var paused = JobListTest.job(2, JobListTest.Is.PAUSED, 10);
        var running = JobListTest.job(3, JobListTest.Is.RUNNING, 45);
        assertEquals(paused, PortHud.job(swarm, List.of(paused)));
        assertEquals(running, PortHud.job(swarm, List.of(paused, running)), "one that goes on comes first");
    }

    @Test
    void theCoreStartsAtFiftyThousandOrWhenASmallPortIsFull() {
        assertEquals(50_000, FusionCore.startsAt(250_000));
        assertEquals(20_000, FusionCore.startsAt(20_000));
        assertTrue(TestLang.text(FusionCore.line(FusionCore.State.WAITING, 250_000)).matches(".*50\\D?000 FE"), TestLang.text(FusionCore.line(FusionCore.State.WAITING, 250_000)));
    }

    @Test
    void itIsOnAtTheTopLeftUntilThePlayerChangesIt() {
        assertTrue(WrightsClientConfig.PORT_PANEL.get());
        assertEquals(PortHud.TOP_LEFT, WrightsClientConfig.PORT_PANEL_CORNER.get());
        for (String key : List.of("port_wear", "port_swap", "port_open", "port_power", "port_wrights", "port_out", "port_home", "port_core_on", "port_core_off", "port_core_charging", "port_job_waits")) {
            assertTrue(TestLang.has("hud.wrights." + key), key);
        }
    }
}
