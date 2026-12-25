package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.wrights.TestConfigs;
import com.wrights.TestLang;
import com.wrights.crew.JobType;
import com.wrights.network.BlueprintPayloads.JobControl;
import com.wrights.network.CrewPayloads;
import com.wrights.network.OrePayloads;
import com.wrights.network.StoragePayloads;

import static com.wrights.client.JobListTest.*;
import static com.wrights.client.ToolPageTest.part;
import static org.junit.jupiter.api.Assertions.*;

class RoutinesPageTest {
    private final List<CustomPacketPayload> sent = new ArrayList<>();
    private final List<String> went = new ArrayList<>();
    private List<String> offered = List.of("storage", "harvest");
    private String storageLock;
    private String harvestLock;
    private String orderLock;
    private Component lock;
    private final RoutinesPage page = new RoutinesPage(this::tree, new JobList(sent::add, () -> 100_000L), () -> lock, sent::add, went::add);

    @BeforeEach
    void fresh() {
        TestConfigs.fresh();
        empty();
    }

    @AfterEach
    void empty() {
        OreMapPage.forget();
        WrightsClientState.jobs = List.of();
        CrewState.accept(new CrewPayloads.JobCrews(List.of()));
        StoragePage.forget();
    }

    private List<HoldMenu.Entry> tree() {
        return List.of(new HoldMenu.Entry("routines", "x", "swap", null, false, () -> {
        }, offered.stream().map(id -> new HoldMenu.Entry(id, "x", "box", id.equals("storage") ? storageLock : id.equals("ore_orders") ? orderLock : harvestLock, false, () -> {
        }, List.of())).toList()));
    }

    private MenuParts parts() {
        return ToolPageTest.parts(page);
    }

    private boolean has(String id) {
        return parts().all().stream().anyMatch(part -> part.id().equals(id));
    }

    private static void harvests(int count) {
        List<com.wrights.network.BlueprintPayloads.JobLine> jobs = new ArrayList<>();
        List<CrewPayloads.JobCrewLine> crews = new ArrayList<>();
        for (int n = 1; n <= count; n++) {
            jobs.add(job(n, Is.RUNNING, 10));
            crews.add(new CrewPayloads.JobCrewLine(id(n), JobType.HARVEST, null, null, null));
        }
        WrightsClientState.jobs = jobs;
        CrewState.accept(new CrewPayloads.JobCrews(crews));
    }

    private static String key(Component text) {
        return ((TranslatableContents) text.getContents()).getKey();
    }

    @Test
    void itFitsWithNothingAndWithManyHarvests() {
        MenuChecks.page(parts().all());
        harvests(12);
        MenuChecks.page(parts().all());
        storageLock = harvestLock = "x";
        MenuChecks.page(parts().all());
    }

    private static void order(OrePayloads.Order order) {
        GlobalPos port = GlobalPos.of(net.minecraft.world.level.Level.OVERWORLD, new net.minecraft.core.BlockPos(1, 2, 3));
        OreMapPage.hear(new OrePayloads.MapView(List.of(port), Optional.of(port), "", 1, com.wrights.ore.SurveyFleet.State.NONE, false, List.of(), List.of(), new OrePayloads.Plan(0, 0, -1, -1), Optional.ofNullable(order)));
    }

    @Test
    void pauseIsBigEnough() {
        harvests(3);
        MenuChecks.big(parts().all(), "on/", "harvest/");
    }

    @Test
    void threeCardsAndManyHarvestsFit() {
        offered = List.of("storage", "harvest", "ore_orders");
        MenuChecks.page(parts().all());
        harvests(12);
        MenuChecks.page(parts().all());
        List<String> rows = parts().all().stream().map(MenuParts.Part::id).filter(id -> id.startsWith("harvest/")).toList();
        assertTrue(rows.size() >= 2, "Two harvests show: " + rows);
        part(parts(), "open/ore_orders").click().run();
        assertEquals(List.of("ore_orders"), went);
    }

    @Test
    void theCardOfOreOrdersSaysHowTheOrderIs() {
        offered = List.of("ore_orders");
        orderLock = "x";
        page.tick();
        assertEquals(List.of(), sent, "Nothing to ask for yet");
        assertEquals("message.wrights.research_needed", key(page.state("ore_orders")));
        orderLock = null;
        page.opened(null);
        page.tick();
        assertEquals(List.of(new OrePayloads.MapAsk(Optional.empty(), com.wrights.WrightsClientConfig.digMode().ordinal())), sent);
        assertEquals("menu.wrights.storage_asking", key(page.state("ore_orders")));
        order(null);
        assertEquals("menu.wrights.routine_no_order", key(page.state("ore_orders")));
        order(new OrePayloads.Order(1, List.of(), Component.translatable("message.wrights.order_surveying"), false));
        assertEquals("message.wrights.order_surveying", key(page.state("ore_orders")));
    }

    @Test
    void eachCardOpensItsPage() {
        part(parts(), "open/storage").click().run();
        part(parts(), "open/harvest").click().run();
        assertEquals(List.of("storage", "harvest"), went);
    }

    /** What is not researched stays in sight, with what opens it. What the server has off does not. */
    @Test
    void aLockedRoutineSaysWhatOpensIt() {
        harvestLock = "x";
        assertFalse(part(parts(), "open/storage").locked());
        assertTrue(part(parts(), "open/harvest").locked());
        assertEquals("message.wrights.research_needed", key(page.state("harvest")));
        offered = List.of("storage");
        assertFalse(has("open/harvest"));
    }

    @Test
    void theHarvestsThatGoOnAreListedAndCanBePaused() {
        harvests(2);
        part(parts(), "on/" + id(1)).click().run();
        assertEquals(List.of(new JobControl(id(1), JobControl.PAUSE)), sent);
        assertTrue(has("harvest/" + id(2)));
        lock = Component.literal("no controller");
        assertTrue(part(parts(), "on/" + id(1)).locked());
        assertFalse(part(parts(), "harvest/" + id(1)).locked(), "Looking needs no controller");
    }

    /** Pausing the one that is under the pointer now would be the wrong one when the list has just moved. */
    @Test
    void aClickRightAfterTheListMovedDoesNothing() {
        harvests(2);
        parts();
        WrightsClientState.jobs = List.of(WrightsClientState.jobs.get(1));
        part(parts(), "on/" + id(2)).click().run();
        assertEquals(List.of(), sent);
    }

    @Test
    void storageIsAskedForWhileThePageIsOpenAndNotWhenLocked() {
        page.tick();
        assertEquals(List.of(new StoragePayloads.PageAsk(Optional.empty(), true, 0)), sent);
        page.tick();
        assertEquals(1, sent.size(), "Once a second is enough");
        sent.clear();
        storageLock = "x";
        for (int i = 0; i < 3 * StoragePage.ASK_TICKS; i++) {
            page.tick();
        }
        assertEquals(List.of(), sent);
    }

    @Test
    void theStateOfStorageIsInWords() {
        assertEquals("menu.wrights.storage_asking", key(page.state("storage")));
        StoragePage.hear(new StoragePayloads.PageView(Optional.empty(), true, List.of(), List.of(), 0, 0, List.of(), 0, 1, List.of()));
        assertEquals("menu.wrights.routine_no_chests", key(page.state("storage")));
        assertEquals("menu.wrights.routine_no_harvest", key(page.state("harvest")));
    }

    @Test
    void everyTextIsThere() {
        for (String key : List.of("routine_storage_about", "routine_harvest_about", "routine_no_chests", "routine_no_harvest", "routine_two", "routine_chest", "routine_chests", "routine_carrying_none",
                "routine_carrying_one", "routine_carrying", "routine_nobody", "routine_place", "routine_places", "routine_ready", "routine_open", "routine_who", "routine_harvests", "routine_nets",
                "routines_tab_all", "front_routines", "routine_ore_orders_about", "routine_no_order")) {
            assertTrue(TestLang.has("menu.wrights." + key), key);
        }
        assertTrue(TestLang.has("hud.wrights.main_routines"));
    }
}
