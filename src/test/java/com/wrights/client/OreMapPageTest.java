package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import io.netty.buffer.Unpooled;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.wrights.TestConfigs;
import com.wrights.crew.JobType;
import com.wrights.network.OrePayloads;
import com.wrights.ore.OreChunk;
import com.wrights.ore.SurveyFleet.State;
import com.wrights.research.ResearchNode;

import static org.junit.jupiter.api.Assertions.*;

class OreMapPageTest {
    private static final String IRON = "c:ores/iron";
    private static final String GOLD = "c:ores/gold";
    private static final String QUARTZ = "c:ores/quartz";
    private static final GlobalPos PORT = port(0);
    private static final GlobalPos OTHER = port(500);

    private final List<CustomPacketPayload> sent = new ArrayList<>();
    private final List<JobType> started = new ArrayList<>();
    private final List<ResearchNode> shown = new ArrayList<>();
    private List<OreMapPage.Carried> bag = List.of();
    private Component lock;
    private boolean done = true;
    private OreMapPage page;

    private static GlobalPos port(int x) {
        return GlobalPos.of(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse("minecraft:overworld")), new BlockPos(x, 64, 0));
    }

    @BeforeEach
    void fresh() {
        TestConfigs.fresh();
        OreChips.reset();
        OreMapPage.forget();
        page = new OreMapPage(new OreMapPage.World() {
            @Override
            public void send(CustomPacketPayload payload) {
                sent.add(payload);
            }

            @Override
            public void start(JobType type, CustomPacketPayload payload) {
                started.add(type);
                sent.add(payload);
            }

            @Override
            public void research(ResearchNode node) {
                shown.add(node);
            }

            @Override
            public boolean done(ResearchNode node) {
                return done;
            }

            @Override
            public Component lock() {
                return lock;
            }

            @Override
            public List<OreMapPage.Carried> bag() {
                return bag;
            }

            @Override
            public ItemStack stack(int slot) {
                return ItemStack.EMPTY;
            }

            @Override
            public boolean here(GlobalPos port) {
                return true;
            }

            @Override
            public void chest(GlobalPos port) {
            }
        }, PORT);
    }

    @AfterEach
    void after() {
        OreChips.reset();
        OreMapPage.forget();
    }

    private static OrePayloads.Tile tile(int x, int z, Map<String, Integer> counts) {
        return new OrePayloads.Tile(x, z, new OreChunk(5, counts, counts, counts, counts.keySet().stream().map(kind -> new OreChunk.Dot(3, 15, kind)).toList()));
    }

    /** Of one port, with those tiles as all that is known of its land. */
    private static OrePayloads.Land land(int radius, OrePayloads.Tile... tiles) {
        Map<String, Integer> counts = new java.util.HashMap<>();
        int left = Math.max(0, radius * 2 + 1) * Math.max(0, radius * 2 + 1);
        for (OrePayloads.Tile tile : tiles) {
            if (Math.max(Math.abs(tile.x()), Math.abs(tile.z())) <= radius) {
                left--;
                tile.ores().counts().forEach((kind, count) -> counts.merge(kind, count, Integer::sum));
            }
        }
        return new OrePayloads.Land(1, left, counts, counts);
    }

    private static OrePayloads.MapView view(int radius, State state, int blocks, OrePayloads.Tile... tiles) {
        return new OrePayloads.MapView(List.of(PORT, OTHER), Optional.of(PORT), "Home", radius, state, false, List.of(tiles),
                state == State.FLYING ? List.of(new OrePayloads.Air(1, 0, 0.5F)) : List.of(), new OrePayloads.Plan(blocks, 2, blocks * 200L, blocks * 10L), land(radius, tiles), Optional.empty());
    }

    private void sight(int level, int most, List<String> known, String... picks) {
        OreChips.accept(new OrePayloads.Sight(true, level, most, known, List.of(picks)));
    }

    private MenuParts parts() {
        return ToolPageTest.parts(page);
    }

    private MenuParts.Part part(String id) {
        return ToolPageTest.part(parts(), id);
    }

    private boolean has(String id) {
        return parts().all().stream().anyMatch(part -> part.id().equals(id));
    }

    private static String key(Component text) {
        return text != null && text.getContents() instanceof TranslatableContents words ? words.getKey() : String.valueOf(text);
    }

    @Test
    void itsButtonsAreBigEnough() {
        bag = java.util.stream.IntStream.range(0, 20).mapToObj(i -> new OreMapPage.Carried(i, "c:ores/other_" + i)).toList();
        sight(4, Integer.MAX_VALUE, List.of(IRON, GOLD), IRON);
        OreMapPage.hear(view(1, State.NONE, 9, tile(0, 0, Map.of(IRON, 9))));
        MenuChecks.big(parts().all(), "order", "dig/", "port", "add/", "survey");
        MenuChecks.page(parts().all());
    }

    @Test
    void everythingFits() {
        MenuChecks.page(parts().all());
        OreMapPage.hear(new OrePayloads.MapView(List.of(), Optional.empty(), "", 1, State.NONE, false, List.of(), List.of(), new OrePayloads.Plan(0, 0, -1, -1), OrePayloads.Land.NONE, Optional.empty()));
        MenuChecks.page(parts().all());
        List<String> many = new ArrayList<>(List.of(IRON, GOLD, QUARTZ));
        Map<String, Integer> counts = new java.util.HashMap<>(Map.of("", 77, IRON, 9_999_999));
        for (int i = 0; i < 40; i++) {
            many.add("c:ores/a_very_long_ore_name_of_some_mod_" + i);
            counts.put(many.getLast(), i + 1);
        }
        bag = java.util.stream.IntStream.range(0, 20).mapToObj(i -> new OreMapPage.Carried(i, "c:ores/other_" + i)).toList();
        for (State state : State.values()) {
            for (int level = 0; level <= 4; level++) {
                sight(level, level == 4 ? Integer.MAX_VALUE : level, many, level == 0 ? new String[0] : many.subList(0, Math.min(level * level, 9)).toArray(String[]::new));
                OreMapPage.hear(view(level - 1, state, 0));
                MenuChecks.page(parts().all());
                OreMapPage.hear(view(level - 1, state, 5_000_000, tile(0, 0, counts), tile(3, 3, Map.of())));
                MenuChecks.page(parts().all());
            }
        }
    }

    @Test
    void aRichFindIsMarkedOnlyForWhatIsPickedOrOrdered() {
        sight(1, 1, List.of(IRON, GOLD));
        var tiles = List.of(tile(0, 0, Map.of(IRON, 12)));
        OreMapPage.hear(view(1, State.NONE, 0, tiles.getFirst()));
        assertFalse(part("chunk/0/0").tip().toString().contains("ore_map_rich"), "Nothing is picked");
        sight(1, 1, List.of(IRON, GOLD), GOLD);
        assertFalse(part("chunk/0/0").tip().toString().contains("ore_map_rich"), "Gold is picked");
        sight(1, 1, List.of(IRON, GOLD), IRON);
        assertTrue(part("chunk/0/0").tip().toString().contains("ore_map_rich"));
        sight(1, 1, List.of(IRON, GOLD));
        var order = new OrePayloads.Order(0, List.of(new OrePayloads.Want(IRON, 0, 5)), Component.empty(), false);
        OreMapPage.hear(new OrePayloads.MapView(List.of(PORT), Optional.of(PORT), "Home", 1, State.NONE, false, tiles, List.of(), new OrePayloads.Plan(0, 0, -1, -1), OrePayloads.Land.NONE, Optional.of(order)));
        assertTrue(part("chunk/0/0").tip().toString().contains("ore_map_rich"), "Iron is in the order of this port");
    }

    @Test
    void itAsksForItsPortOverAndOver() {
        for (int i = 0; i <= OreMapPage.ASK_TICKS; i++) {
            page.tick();
        }
        assertEquals(2, sent.size());
        assertEquals(Optional.of(PORT), ((OrePayloads.MapAsk) sent.getFirst()).port());
    }

    @Test
    void aChunkOutOfReachHasAPadlockAndOpensItsProject() {
        OreMapPage.hear(view(1, State.NONE, 0));
        assertEquals(49, parts().all().stream().filter(part -> part.id().startsWith("chunk/")).count());
        assertNull(part("chunk/1/-1").click());
        assertEquals("menu.wrights.ore_map_unknown", key(part("chunk/1/-1").tip()));
        part("chunk/2/0").click().run();
        part("chunk/-1/3").click().run();
        assertEquals(List.of(ResearchNode.STANDING_ORDER, ResearchNode.DEEP_SCAN), shown);
    }

    @Test
    void aClickPicksAKindAndAsksAgain() {
        sight(1, 1, List.of(IRON, GOLD), GOLD);
        OreMapPage.hear(view(1, State.NONE, 3, tile(0, 0, Map.of(IRON, 12, "", 40))));
        part("ore/" + IRON).click().run();
        assertEquals(new OrePayloads.Pick(IRON), sent.getFirst());
        assertInstanceOf(OrePayloads.MapAsk.class, sent.get(1));
        assertTrue(has("ore/" + GOLD), "What is picked is listed, also when none was found");
        assertNull(part("unknown").click(), "What has no name cannot be picked");
    }

    @Test
    void mineNeedsAPickThatIsOnTheMap() {
        OreMapPage.hear(view(1, State.NONE, 0, tile(0, 0, Map.of(IRON, 12))));
        sight(1, 1, List.of(IRON, GOLD));
        assertEquals("message.wrights.ore_map_no_pick", key(page.action().lock()));
        sight(1, 1, List.of(IRON, GOLD), GOLD);
        assertEquals("menu.wrights.ore_map_none_here", key(page.action().lock()));
        OreMapPage.hear(view(1, State.NONE, 12, tile(0, 0, Map.of(GOLD, 12))));
        assertNull(page.action().lock());
        page.action().run().run();
        assertEquals(List.of(JobType.ORES), started);
        assertEquals(PORT, ((OrePayloads.MapMine) sent.getFirst()).port());
        lock = Component.literal("no controller");
        assertSame(lock, page.action().lock());
        assertTrue(part("survey").locked());
    }

    /** The other port's land is not among the chunks on the left, so the page says that it counts. */
    @Test
    void theListIsWhatAllThePortsHave() {
        sight(1, 2, List.of(IRON, GOLD), GOLD);
        var one = view(1, State.NONE, 0, tile(0, 0, Map.of(IRON, 12)), tile(3, 0, Map.of(IRON, 7)));
        OreMapPage.hear(one);
        assertFalse(parts().all().toString().contains("ore_map_all_ports"));
        assertEquals("menu.wrights.ore_map_mine_tip", key(page.action().tip()));
        assertTrue(part("ore/" + IRON).tip().toString().contains("12"), "Land that is not dug is counted: " + part("ore/" + IRON).tip());
        assertFalse(part("chunk/3/0").tip().toString().contains("needs"), "What is on the map there is not told");
        OreMapPage.hear(new OrePayloads.MapView(one.ports(), one.port(), one.name(), 1, State.NONE, false, one.tiles(), List.of(), new OrePayloads.Plan(40, 3, 100, 100),
                new OrePayloads.Land(3, 5, Map.of(IRON, 12, GOLD, 40), Map.of(IRON, 1, GOLD, 3)), Optional.empty()));
        MenuChecks.page(parts().all());
        assertTrue(part("ore/" + GOLD).tip().toString().contains("40"));
        assertEquals("menu.wrights.ore_map_mine_tip_all", key(page.action().tip()));
        assertNull(page.action().lock());
        assertFalse(part("survey").locked(), "Nobody has looked at all the land of the other ports");
    }

    @Test
    void aSurveyIsStartedAndStopped() {
        OreMapPage.hear(view(1, State.NONE, 0));
        part("survey").click().run();
        assertEquals(List.of(JobType.SURVEY), started);
        assertEquals(new OrePayloads.MapSurvey(Optional.of(PORT), true), sent.getFirst());
        sent.clear();
        OreMapPage.hear(view(1, State.FLYING, 0));
        assertEquals("menu.wrights.ore_map_flying", key(part("chunk/1/0").tip()));
        part("survey").click().run();
        assertEquals(new OrePayloads.MapSurvey(Optional.of(PORT), false), sent.getFirst());
        List<OrePayloads.Tile> all = new ArrayList<>();
        for (int i = 0; i < 9; i++) {
            all.add(tile(i % 3 - 1, i / 3 - 1, Map.of()));
        }
        OreMapPage.hear(view(1, State.NONE, 0, all.toArray(OrePayloads.Tile[]::new)));
        assertTrue(part("survey").locked(), "Nothing is left to look at");
        OreMapPage.hear(view(2, State.NONE, 0, all.toArray(OrePayloads.Tile[]::new)));
        assertFalse(part("survey").locked());
    }

    @Test
    void onlyTheDeepLensAddsAnOreFromTheBag() {
        bag = List.of(new OreMapPage.Carried(4, QUARTZ), new OreMapPage.Carried(7, IRON));
        OreMapPage.hear(view(1, State.NONE, 0));
        sight(3, 3, List.of(IRON, QUARTZ), IRON);
        assertFalse(has("add/" + QUARTZ));
        sight(4, Integer.MAX_VALUE, List.of(IRON, QUARTZ), IRON);
        assertFalse(has("add/" + IRON), "It is picked already");
        part("add/" + QUARTZ).click().run();
        assertEquals(new OrePayloads.MapAdd(4), sent.getFirst());
    }

    @Test
    void theNameGoesToTheNextPort() {
        OreMapPage.hear(view(1, State.NONE, 0));
        part("port").click().run();
        assertEquals(Optional.of(OTHER), ((OrePayloads.MapAsk) sent.getFirst()).port());
        assertFalse(has("port"), "The old port's map is not shown for the new one");
    }

    @Test
    void theMapGoesOverTheNetWhole() {
        var view = view(2, State.FLYING, 7, tile(-3, 3, Map.of(IRON, 12, "", 40)), tile(0, 0, Map.of()), tile(1, 1, Map.of(GOLD, 1, IRON, 2)));
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        OrePayloads.MapView.STREAM_CODEC.encode(buf, view);
        assertEquals(view, OrePayloads.MapView.STREAM_CODEC.decode(buf));
        assertEquals(0, buf.readableBytes());
    }

    @Test
    void anOrderNeedsItsProjectAndAPick() {
        sight(1, 2, List.of("c:ores/iron"));
        OreMapPage.hear(view(1, State.NONE, 0));
        assertTrue(part("order").locked(), "Nothing is picked");
        sight(1, 2, List.of("c:ores/iron"), "c:ores/iron");
        assertFalse(part("order").locked());
        done = false;
        assertTrue(part("order").locked(), "The project is not done");
    }
}
