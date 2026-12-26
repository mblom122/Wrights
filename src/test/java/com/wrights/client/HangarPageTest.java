package com.wrights.client;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.wrights.TestConfigs;
import com.wrights.drone.Loadout;
import com.wrights.drone.Swarm;
import com.wrights.network.BlueprintPayloads;
import com.wrights.network.BlueprintPayloads.PlacedPort;
import com.wrights.network.PortPayloads;

import static com.wrights.client.ToolPageTest.part;
import static com.wrights.client.ToolPageTest.parts;
import static org.junit.jupiter.api.Assertions.*;

class HangarPageTest {
    private static final String WORLD = "minecraft:overworld";

    private static final java.util.function.Function<PortTabs.Chosen, Component> LOCK = PortTabs.lock;

    private final List<CustomPacketPayload> sent = new ArrayList<>();
    private List<HangarPage.Carried> mine = List.of();
    private final HangarPage page = new HangarPage(() -> mine, sent::add, () -> null);

    @BeforeEach
    @AfterEach
    void fresh() {
        TestConfigs.fresh();
        PortTabs.lock = LOCK;
        WrightsClientState.placedPorts = List.of();
        WrightsClientState.placedKnown = false;
        WrightsClientState.placedMissing = false;
        WrightsClientState.markedPorts.clear();
    }

    private static Swarm swarm(int count) {
        Swarm swarm = Swarm.EMPTY;
        for (int i = 0; i < count; i++) {
            swarm = swarm.addUnit(Loadout.SCOUT, "Wright with a rather long name " + i);
        }
        return swarm;
    }

    private static HangarPage.Carried carried(int index, int wrights) {
        return new HangarPage.Carried(4, index, Component.literal("Personal Wrightport"), Component.literal("Bag"), swarm(wrights), 50, 100);
    }

    private static PlacedPort port(int x, String name) {
        return new PlacedPort(WORLD, new BlockPos(x, 64, 0), 3, false, name);
    }

    @Test
    void everythingFitsWithNothingAndWithVeryMuch() {
        MenuChecks.page(parts(page).all());
        mine = List.of(carried(9, 40), carried(10, 0));
        List<PlacedPort> many = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            many.add(port(i, i % 2 == 0 ? "" : "Port number " + i));
        }
        WrightsClientState.placedPorts = many;
        MenuChecks.page(parts(page).all());
        page.choose(many.get(3));
        MenuChecks.page(parts(page).all());
    }

    @Test
    void aPlacedPortIsAskedForAndShownWhenItsAnswerCame() {
        PlacedPort port = port(5, "Mine");
        WrightsClientState.placedPorts = List.of(port);
        page.choose(port);
        assertEquals(new BlueprintPayloads.PlacedSwarmAsk(WORLD, port.pos()), sent.getLast());
        assertTrue(parts(page).all().stream().noneMatch(part -> part.id().startsWith("wright/")));
        WrightsClientState.placedKnown = true;
        WrightsClientState.placedDim = WORLD;
        WrightsClientState.placedPos = port.pos();
        WrightsClientState.placedSwarm = swarm(2);
        assertEquals(2, parts(page).all().stream().filter(part -> part.id().startsWith("wright/")).count());
    }

    @Test
    void aNameIsSentOnceAndOnlyWhenItIsNew() {
        PlacedPort port = port(5, "Mine");
        WrightsClientState.placedPorts = List.of(port);
        page.choose(port);
        sent.clear();
        page.rename("Mine");
        assertTrue(sent.isEmpty());
        page.rename("Home");
        page.rename("Home");
        assertEquals(List.of(new BlueprintPayloads.RenameWrightport(WORLD, port.pos(), "Home")), sent);
    }

    @Test
    void aPortThatIsGoneGivesWayToAnother() {
        PlacedPort gone = port(5, "");
        WrightsClientState.placedPorts = List.of(gone);
        page.choose(gone);
        WrightsClientState.placedPorts = List.of();
        mine = List.of(carried(9, 1));
        assertNotNull(part(parts(page), "range"));
        mine = List.of();
        MenuChecks.page(parts(page).all());
    }

    @Test
    void theBrightButtonOpensTheChosenPort() {
        assertNull(page.action(), "There is no port");
        mine = List.of(carried(9, 1), carried(11, 1));
        parts(page);
        page.action().run().run();
        assertEquals(new PortPayloads.OpenCarried(4, 9), sent.getLast());
        assertNull(page.action().lock());
        PlacedPort port = port(5, "Mine");
        WrightsClientState.placedPorts = List.of(port);
        page.choose(port);
        PortTabs.lock = chosen -> PortTabs.lock(chosen.dimension().equals(WORLD), true);
        assertNull(page.action().lock());
        page.action().run().run();
        assertEquals(new PortPayloads.Open(port.pos()), sent.getLast());
        PortTabs.lock = chosen -> PortTabs.lock(true, false);
        assertEquals("Go closer to open it", com.wrights.TestLang.text(page.action().lock()));
        PortTabs.lock = chosen -> PortTabs.lock(false, true);
        assertEquals("This port is in another dimension", com.wrights.TestLang.text(page.action().lock()));
    }

    @Test
    void highlightsCanBeSetAndCleared() {
        PlacedPort port = port(5, "");
        WrightsClientState.placedPorts = List.of(port);
        page.choose(port);
        part(parts(page), "mark").click().run();
        assertTrue(WrightsClientState.portMarked(WORLD, port.pos()));
        part(parts(page), "unmark").click().run();
        assertFalse(WrightsClientState.portMarked(WORLD, port.pos()));
    }
}
