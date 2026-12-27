package com.wrights.client;

import java.util.ArrayList;
import java.util.List;

import io.netty.buffer.Unpooled;

import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.wrights.TestConfigs;
import com.wrights.drone.Loadout;
import com.wrights.drone.Swarm;
import com.wrights.network.BlueprintPayloads;
import com.wrights.network.CrewPayloads;
import com.wrights.network.PortPayloads;
import com.wrights.network.PortPayloads.Spot;

import static com.wrights.client.ToolPageTest.part;
import static com.wrights.client.ToolPageTest.parts;
import static org.junit.jupiter.api.Assertions.*;

class PortMapPageTest {
    private static final String WORLD = "minecraft:overworld";
    private static final String NETHER = "minecraft:the_nether";

    private final List<CustomPacketPayload> sent = new ArrayList<>();
    private final List<BlockPos> shown = new ArrayList<>();
    private double[] player = {0, 0};
    private long millis;
    private boolean sees = true;
    private final PortMapPage page = page(null);

    private PortMapPage page(PortTabs.Chosen chosen) {
        return new PortMapPage(new PortMapPage.World() {
            @Override
            public void send(CustomPacketPayload payload) {
                sent.add(payload);
            }

            @Override
            public String dimension() {
                return WORLD;
            }

            @Override
            public double[] player() {
                return player;
            }

            @Override
            public boolean showing(BlockPos port) {
                return shown.contains(port);
            }

            @Override
            public void show(BlockPos port) {
                if (!shown.remove(port)) {
                    shown.add(port);
                }
            }

            @Override
            public boolean sees(BlockPos port) {
                return sees;
            }

            @Override
            public void glow(BlockPos port) {
            }
        }, () -> millis += 50, chosen);
    }

    @BeforeEach
    @AfterEach
    void fresh() {
        TestConfigs.fresh();
        PortSpots.forget();
        WrightsClientState.placedKnown = false;
        WrightsClientState.placedMissing = false;
    }

    private static Spot spot(String dimension, int chunkX, int chunkZ, String name, boolean joins, boolean loaded) {
        return new Spot(dimension, new BlockPos(chunkX * 16 + 8, 64, chunkZ * 16 + 8), name, 3, 6, joins, loaded, loaded ? 1000 : 0, loaded ? 2000 : 0);
    }

    private static Spot spot(int chunkX, int chunkZ, String name) {
        return spot(WORLD, chunkX, chunkZ, name, true, true);
    }

    private static String id(Spot port) {
        return "port/" + port.pos().toShortString();
    }

    private void crew(Spot port, int count) {
        Swarm swarm = Swarm.EMPTY;
        for (int i = 0; i < count; i++) {
            swarm = swarm.addUnit(Loadout.SCOUT, "Wright with a rather long name " + i);
        }
        WrightsClientState.placedKnown = true;
        WrightsClientState.placedDim = port.dimension();
        WrightsClientState.placedPos = port.pos();
        WrightsClientState.placedSwarm = swarm;
    }

    @Test
    void everythingFitsWithNothingAndWithVeryMuch() {
        MenuChecks.page(parts(page).all());
        PortSpots.hear(List.of());
        MenuChecks.page(parts(page).all());
        List<Spot> many = new ArrayList<>();
        for (int i = 0; i < 200; i++) {
            many.add(spot(i % 5 == 0 ? NETHER : WORLD, i % 20 * 5, i / 20 * 9, i % 2 == 0 ? "" : "Port with a long name " + i, i % 7 != 0, i % 3 != 0));
        }
        PortSpots.hear(many);
        parts(page);
        crew(many.get(3), 10);
        page.choose(many.get(3));
        crew(many.get(3), 10);
        List<MenuParts.Part> all = parts(page).all();
        MenuChecks.page(all);
        MenuChecks.big(all, "tab/", "joins", "area", "all", "dimension", "where", "port/");
        assertTrue(all.stream().anyMatch(part -> part.id().startsWith("wright/")));
        page.wheel(100, 100, 30);
        MenuChecks.page(parts(page).all());
    }

    @Test
    void theNearestPortIsChosenFirstAndAnyOtherWithAClick() {
        Spot near = spot(1, 0, "Near");
        Spot far = spot(6, 0, "Far");
        PortSpots.hear(List.of(far, near));
        parts(page);
        assertEquals(List.of(new BlueprintPayloads.PlacedSwarmAsk(WORLD, near.pos())), sent);
        part(parts(page), id(far)).click().run();
        assertEquals(new BlueprintPayloads.PlacedSwarmAsk(WORLD, far.pos()), sent.getLast());
        part(parts(page), "area").click().run();
        assertEquals(List.of(far.pos()), shown);
    }

    @Test
    void itOpensOnTheNearestNetworkAndShowsAllWhenAsked() {
        Spot near = spot(1, 0, "Near");
        Spot beside = spot(6, 0, "Beside");
        Spot far = spot(2000, 0, "Far");
        PortSpots.hear(List.of(far, beside, near));
        List<String> ids = parts(page).all().stream().map(MenuParts.Part::id).toList();
        assertTrue(ids.contains(id(near)) && ids.contains(id(beside)) && !ids.contains(id(far)), ids.toString());
        part(parts(page), "all").click().run();
        for (int i = 0; i < 200; i++) {
            parts(page);
        }
        part(parts(page), id(far));
    }

    @Test
    void manyConnectedPortsAreToldByName() {
        assertEquals("1, 64, 2", PortSpots.called(new Spot(WORLD, new BlockPos(1, 64, 2), "", 0, 0, true, true, 0, 0)));
        assertEquals("B, C", PortSpots.called(List.of(spot(0, 0, "B"), spot(1, 0, "C"))).getString());
        var more = (net.minecraft.network.chat.contents.TranslatableContents) PortSpots.called(List.of(spot(0, 0, ""), spot(1, 0, "C"), spot(2, 0, ""))).getContents();
        assertEquals(2, more.getArgs()[1]);
        assertEquals("menu.wrights.port_map_ports", ((net.minecraft.network.chat.contents.TranslatableContents) PortSpots.called(List.of(spot(0, 0, ""), spot(1, 0, ""))).getContents()).getKey());
    }

    @Test
    void theSwitchAsksForTheOtherWay() {
        Spot port = spot(1, 0, "Mine");
        PortSpots.hear(List.of(port));
        part(parts(page), "joins").click().run();
        assertEquals(new PortPayloads.Join(WORLD, port.pos(), false), sent.getLast());
        PortSpots.hear(List.of(spot(WORLD, 1, 0, "Mine", false, true)));
        part(parts(page), "joins").click().run();
        assertEquals(new PortPayloads.Join(WORLD, port.pos(), true), sent.getLast());
    }

    @Test
    void theBrightButtonOpensAPortThatIsNear() {
        Spot port = spot(1, 0, "Mine");
        PortSpots.hear(List.of(port));
        parts(page);
        assertNull(page.action().lock());
        page.action().run().run();
        assertEquals(new PortPayloads.Open(port.pos()), sent.getLast());
        sees = false;
        assertEquals("menu.wrights.port_map_open_far", ((net.minecraft.network.chat.contents.TranslatableContents) page.action().lock().getContents()).getKey());
    }

    @Test
    void aClickOnAWrightKeepsItHereAndAnotherLetsItMove() {
        Spot port = spot(1, 0, "Mine");
        PortSpots.hear(List.of(port));
        parts(page);
        crew(port, 1);
        var wright = WrightsClientState.placedSwarm.units().getFirst().id();
        part(parts(page), "wright/" + wright).click().run();
        assertEquals(new CrewPayloads.Stay(wright, true), sent.getLast());
        assertTrue(CrewState.stays(wright));
        MenuChecks.page(parts(page).all());
        part(parts(page), "wright/" + wright).click().run();
        assertEquals(new CrewPayloads.Stay(wright, false), sent.getLast());
        assertFalse(CrewState.stays(wright));
    }

    @Test
    void aPortThatIsNotLoadedIsAskedForItsWrightsOnlyWhenClicked() {
        Spot far = spot(WORLD, 60, 0, "Far", true, false);
        PortSpots.hear(List.of(far));
        parts(page);
        sent.clear();
        for (int i = 0; i < 100; i++) {
            page.tick();
        }
        assertEquals(5, sent.size());
        assertTrue(sent.stream().allMatch(PortPayloads.MapAsk.class::isInstance), sent.toString());
    }

    @Test
    void aPortThatIsGoneGivesWayToAnother() {
        Spot gone = spot(1, 0, "Gone");
        Spot left = spot(6, 0, "Left");
        PortSpots.hear(List.of(gone, left));
        parts(page);
        PortSpots.hear(List.of(left));
        parts(page);
        assertEquals(new BlueprintPayloads.PlacedSwarmAsk(WORLD, left.pos()), sent.getLast());
        PortSpots.hear(List.of());
        MenuChecks.page(parts(page).all());
        assertNull(page.action());
    }

    @Test
    void portsInAnotherDimensionHaveAMapOfTheirOwn() {
        Spot here = spot(1, 0, "Here");
        Spot there = spot(NETHER, 1, 0, "There", true, true);
        PortSpots.hear(List.of(here, there));
        part(parts(page), "dimension").click().run();
        part(parts(page), id(there));
        assertEquals(new BlueprintPayloads.PlacedSwarmAsk(NETHER, there.pos()), sent.getLast());
        assertTrue(part(parts(page), "area").locked());
        assertEquals("The Nether", PortMapPage.dimension(NETHER).getString());
        sent.clear();
        parts(page(new PortTabs.Chosen(NETHER, there.pos())));
        assertTrue(sent.isEmpty(), "The one it was opened on stays chosen");
    }

    @Test
    void coverageIsStrongWhereConnectedPortsMeetAndGreyWhereNothingIsLoaded() {
        PortMap map = new PortMap();
        map.set(List.of(spot(0, 0, "A"), spot(4, 0, "B")), null);
        List<PortMap.Run> row = map.runs().stream().filter(run -> run.z() == 0).toList();
        assertEquals(List.of(-3, 1, 4), row.stream().map(PortMap.Run::from).toList());
        assertEquals(List.of(0, 3, 7), row.stream().map(PortMap.Run::to).toList());
        assertEquals(row.get(0).color(), row.get(2).color());
        assertTrue(row.get(1).color() >>> 24 > row.get(0).color() >>> 24);

        map.set(List.of(spot(0, 0, "A"), spot(WORLD, 4, 0, "B", false, true)), null);
        assertEquals(2, map.networks().networks().size());
        assertEquals(2, map.runs().stream().filter(run -> run.z() == 0).count(), "Ports that are not connected do not add up");

        int bright = map.runs().getFirst().color();
        map.set(List.of(spot(WORLD, 0, 0, "A", true, false)), null);
        assertNotEquals(bright, map.runs().getFirst().color());
    }

    @Test
    void aFarPlayerDoesNotMakeThePortsTiny() {
        List<Spot> ports = List.of(spot(0, 0, "A"));
        assertEquals(PortMap.bounds(ports, null), PortMap.bounds(ports, new double[] {100_000, 0}));
        assertTrue(PortMap.bounds(ports, new double[] {300, 0}).right() > 300);
    }

    @Test
    void aHeldPortTellsWhatItWouldConnectTo() {
        List<Spot> ports = List.of(spot(0, 0, "A"), spot(6, 0, "B"), spot(6, 6, "C"), spot(WORLD, 1, 1, "Off", false, true));
        assertEquals(List.of("A", "B", "C"), PortPlacing.at(new BlockPos(5 * 16, 64, 5 * 16), ports).connects().stream().map(Spot::name).toList());
        assertEquals(List.of("A"), PortPlacing.at(new BlockPos(-6 * 16, 64, 0), ports).connects().stream().map(Spot::name).toList());
        assertEquals(List.of(), PortPlacing.at(new BlockPos(-7 * 16, 64, 0), ports).connects());
    }

    /** In chunks from the port in the hand, which stands in the middle. */
    @Test
    void aLineGoesToTheClosestPortOnEachSide() {
        BlockPos here = new BlockPos(0, 64, 0);
        List<Spot> ports = List.of(spot(0, -5, "Far north"), spot(1, -3, "North"), spot(4, 1, "East"), spot(6, 0, "Far east"), spot(-2, 6, "South"), spot(-7, 0, "Out of range"),
                spot(WORLD, -2, 0, "Off", false, true));
        PortPlacing.Plan plan = PortPlacing.at(here, ports);
        assertEquals(List.of("North", "East", "South"), plan.closest().stream().map(Spot::name).toList());
        assertTrue(plan.connects().containsAll(plan.closest()), "A line to one it would not connect to");
        assertEquals(List.of("One"), PortPlacing.at(here, List.of(spot(3, 3, "One"))).closest().stream().map(Spot::name).toList(), "One right between two sides has one line");
        assertEquals(List.of(), PortPlacing.at(here, List.of()).closest());
    }

    private static <T> void arrives(StreamCodec<RegistryFriendlyByteBuf, T> codec, T value) {
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        codec.encode(buf, value);
        assertEquals(value, codec.decode(buf));
        assertEquals(0, buf.readableBytes());
    }

    @Test
    void whatIsSentArrives() {
        arrives(PortPayloads.PortMap.STREAM_CODEC, new PortPayloads.PortMap(List.of(spot(-3, 7, ""), spot(NETHER, 1, 1, "Name", false, false))));
        arrives(PortPayloads.Join.STREAM_CODEC, new PortPayloads.Join(NETHER, new BlockPos(-5, -60, 9), false));
        arrives(PortPayloads.Open.STREAM_CODEC, new PortPayloads.Open(new BlockPos(-5, -60, 9)));
        arrives(PortPayloads.OpenCarried.STREAM_CODEC, new PortPayloads.OpenCarried(4, 12));
        arrives(com.wrights.network.PortHintSync.STREAM_CODEC, new com.wrights.network.PortHintSync(7, java.util.Optional.empty()));
        arrives(com.wrights.network.PortHintSync.STREAM_CODEC, new com.wrights.network.PortHintSync(7,
                java.util.Optional.of(new com.wrights.crew.WorkHint(com.wrights.crew.JobType.QUARRY, java.util.UUID.randomUUID(), true))));
        arrives(CrewPayloads.Stay.STREAM_CODEC, new CrewPayloads.Stay(java.util.UUID.randomUUID(), true));
        arrives(CrewPayloads.CrewSync.STREAM_CODEC, new CrewPayloads.CrewSync(java.util.Map.of(), java.util.Map.of(), java.util.Set.of(java.util.UUID.randomUUID()),
                java.util.Map.of(java.util.UUID.randomUUID(), java.util.Set.of(com.wrights.crew.JobType.QUARRY, com.wrights.crew.JobType.HAUL))));
        arrives(CrewPayloads.Work.STREAM_CODEC, new CrewPayloads.Work(java.util.UUID.randomUUID(), java.util.Set.of(com.wrights.crew.JobType.ORES)));
    }

    @Test
    void aNameKnowsWhichLinesItWouldHide() {
        assertTrue(PortMap.crosses(0, 0, 100, 100, 40, 40, 20, 19), "Through the middle");
        assertTrue(PortMap.crosses(50, 50, 200, 50, 40, 40, 20, 19), "Out of the box");
        assertTrue(PortMap.crosses(100, 100, 0, 0, 40, 40, 20, 19), "The other way");
        assertFalse(PortMap.crosses(0, 0, 100, 0, 40, 40, 20, 19), "Beside it");
        assertFalse(PortMap.crosses(0, 0, 30, 30, 40, 40, 20, 19), "Ends before it");
        assertFalse(PortMap.crosses(0, 60, 60, 120, 40, 40, 20, 19), "Past its corner");
    }
}
