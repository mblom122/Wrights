package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.wrights.TestConfigs;
import com.wrights.crew.CrewChoice;
import com.wrights.logistics.ChestFilter.Rule;
import com.wrights.logistics.ChestRole;
import com.wrights.logistics.HaulKind;
import com.wrights.logistics.HaulRoute;
import com.wrights.logistics.HaulRoute.End;
import com.wrights.logistics.HaulRoute.Much;
import com.wrights.logistics.HaulRoutes.Tone;
import com.wrights.logistics.RouteBook;
import com.wrights.logistics.SideTag;
import com.wrights.network.LogisticsPayloads.Ask;
import com.wrights.network.LogisticsPayloads.Chest;
import com.wrights.network.LogisticsPayloads.KindLine;
import com.wrights.network.LogisticsPayloads.KindSet;
import com.wrights.network.LogisticsPayloads.RouteLine;
import com.wrights.network.LogisticsPayloads.RouteSet;
import com.wrights.network.LogisticsPayloads.RoutesControl;
import com.wrights.network.LogisticsPayloads.View;

import static com.wrights.client.ToolPageTest.part;
import static com.wrights.client.ToolPageTest.parts;
import static org.junit.jupiter.api.Assertions.*;

/** The Logistics page: what goes on by itself, the player's own routes, and the pages a route is written on. */
class LogisticsPageTest {
    private static final ResourceLocation IRON = ResourceLocation.parse("c:raw_materials/iron");
    private static final ResourceLocation CHEST = ResourceLocation.parse("minecraft:chest");
    private static final GlobalPos PORT = at(0);
    private static final GlobalPos METALS = at(5);
    private static final GlobalPos FURNACE = at(9);

    private final List<CustomPacketPayload> sent = new ArrayList<>();
    private final List<RoutineWorld.Shown> shown = new ArrayList<>();
    private final List<String> went = new ArrayList<>();
    private Component lock;
    private Component hand;
    private SidePicture.Block block;
    private long now = 100_000;
    private final RoutineWorld world = new RoutineWorld() {
        @Override
        public void send(CustomPacketPayload payload) {
            sent.add(payload);
        }

        @Override
        public Component lock() {
            return lock;
        }

        @Override
        public Component hand() {
            return hand;
        }

        @Override
        public boolean here(String dimension) {
            return dimension.equals("minecraft:overworld");
        }

        @Override
        public SidePicture.Block block(GlobalPos at) {
            return block;
        }

        @Override
        public Component away(BlockPos to, String dimension) {
            return here(dimension) ? RoutineList.away(to.getX(), 0, to.getZ()) : null;
        }

        @Override
        public void show(List<Shown> list) {
            shown.addAll(list);
        }
    };
    private final LogisticsPage page = new LogisticsPage(world, () -> now, went::add);

    private static GlobalPos at(int x) {
        return GlobalPos.of(Level.OVERWORLD, new BlockPos(x, 64, 7));
    }

    private static UUID id(int n) {
        return new UUID(3, n);
    }

    private static RouteLine route(int n, GlobalPos from, boolean paused, int today) {
        HaulRoute route = new HaulRoute(id(n), id(100), "Route " + n, from, FURNACE, List.of(Rule.takeTag(IRON)), Much.KEEP, 32, CrewChoice.EVERYONE, 0, paused, PORT);
        return new RouteLine(route, Component.literal(paused ? "Paused" : "1 wright carrying"), paused ? Tone.QUIET : Tone.GOOD, today);
    }

    private static KindLine kind(HaulKind kind, boolean paused, int chests, int today, int waiting) {
        return new KindLine(kind, paused, CrewChoice.EVERYONE, chests, today, waiting, Component.literal("No chest takes Dirt"));
    }

    private static View view(List<GlobalPos> nets, List<RouteLine> routes, KindLine... kinds) {
        return new View(Optional.of(PORT), nets, List.of(kinds), routes, List.of(new Chest(METALS, Optional.of(METALS.pos().east()), ChestRole.STORAGE, "Metals", CHEST),
                new Chest(FURNACE, Optional.empty(), ChestRole.MACHINE, "", ResourceLocation.parse("minecraft:furnace"))), 1, 6);
    }

    private static View usual(RouteLine... routes) {
        return view(List.of(PORT), List.of(routes), kind(HaulKind.DUMP, false, 1, 14, 0), kind(HaulKind.REQUEST, false, 5, 0, 0), kind(HaulKind.MACHINE, true, 2, 3, 0));
    }

    @BeforeEach
    @AfterEach
    void fresh() {
        TestConfigs.fresh();
        LogisticsPage.reset();
        StoragePage.forget();
    }

    private static String key(Component text) {
        return ((TranslatableContents) text.getContents()).getKey();
    }

    @Test
    void eachKindSaysHowItGoes() {
        assertEquals("menu.wrights.storage_asking", key(LogisticsPage.state(HaulKind.DUMP)));
        assertTrue(part(parts(page), "pause/dump").locked());
        MenuChecks.page(parts(page).all());
        LogisticsPage.hear(view(List.of(PORT), List.of(), kind(HaulKind.DUMP, false, 1, 14, 0), kind(HaulKind.REQUEST, false, 5, 9, 2), kind(HaulKind.MACHINE, true, 2, 0, 0)));
        MenuChecks.page(parts(page).all());
        assertEquals("menu.wrights.logistics_today", key(LogisticsPage.state(HaulKind.DUMP)));
        assertEquals("menu.wrights.logistics_waits", key(LogisticsPage.state(HaulKind.REQUEST)));
        assertEquals("menu.wrights.logistics_paused_machine", key(LogisticsPage.state(HaulKind.MACHINE)));
        LogisticsPage.hear(view(List.of(PORT), List.of(), kind(HaulKind.DUMP, false, 0, 0, 0), kind(HaulKind.REQUEST, false, 1, 0, 0), kind(HaulKind.MACHINE, false, 2, 0, 1)));
        assertEquals("menu.wrights.logistics_none_dump", key(LogisticsPage.state(HaulKind.DUMP)));
        assertEquals("menu.wrights.logistics_request_one", key(LogisticsPage.state(HaulKind.REQUEST)));
        assertEquals("menu.wrights.logistics_waits_one", key(LogisticsPage.state(HaulKind.MACHINE)));
    }

    @Test
    void aKindIsPausedAndTurnedOnAndTheRestStaysAsItIs() {
        LogisticsPage.hear(usual());
        part(parts(page), "pause/dump").click().run();
        assertEquals(List.of(new KindSet(PORT, HaulKind.DUMP, true, CrewChoice.EVERYONE)), sent);
        // It shows at once, before the server has answered.
        assertEquals("menu.wrights.logistics_paused_dump", key(LogisticsPage.state(HaulKind.DUMP)));
        part(parts(page), "on/machine").click().run();
        assertEquals(new KindSet(PORT, HaulKind.MACHINE, false, CrewChoice.EVERYONE), sent.getLast());
        lock = Component.literal("no controller");
        for (HaulKind kind : HaulKind.values()) {
            assertTrue(part(parts(page), "pause/" + kind.id()).locked());
            assertTrue(part(parts(page), "who/" + kind.id()).locked());
        }
    }

    @Test
    void itAsksOnceASecondAndLeadsToStorage() {
        for (int i = 0; i < StoragePage.ASK_TICKS + 1; i++) {
            page.tick();
        }
        assertEquals(List.of(new Ask(Optional.empty()), new Ask(Optional.empty())), sent);
        part(parts(page), "storage").click().run();
        assertEquals(List.of("storage"), went);
        assertTrue(parts(page).all().stream().anyMatch(part -> part.id().equals("tab/logistics")));
    }

    @Test
    void theButtonForTheNextNetworkIsThereOnlyWithMoreThanOne() {
        LogisticsPage.hear(usual());
        assertTrue(parts(page).all().stream().noneMatch(part -> part.id().equals("net")));
        GlobalPos far = at(900);
        LogisticsPage.hear(view(List.of(PORT, far), List.of(route(1, METALS, false, 0))));
        MenuChecks.page(parts(page).all());
        part(parts(page), "net").click().run();
        assertEquals(new Ask(Optional.of(far)), sent.getLast());
    }

    @Test
    void theRoutesStandInTheListThatAllRoutinesHave() {
        LogisticsPage.hear(usual(route(1, METALS, false, 6), route(2, null, true, 0), route(3, METALS, false, 1)));
        MenuParts parts = parts(page);
        MenuChecks.page(parts.all());
        List<String> ids = parts.all().stream().map(MenuParts.Part::id).toList();
        List<String> row = ids.stream().filter(one -> one.contains(id(1).toString())).toList();
        assertTrue(row.size() >= 3, "A row has no buttons: " + ids);
        // Both ends are outlined, the double chest with both its halves.
        String show = row.stream().filter(one -> one.contains("show")).findFirst().orElseThrow(() -> new AssertionError("no Show in " + row));
        part(parts, show).click().run();
        assertEquals(List.of(METALS, FURNACE), shown.stream().map(RoutineWorld.Shown::id).toList());
        assertEquals(2, shown.getFirst().boxes().size());
        String pause = row.stream().filter(one -> one.contains("pause")).findFirst().orElseThrow(() -> new AssertionError("no Pause in " + row));
        part(parts, pause).click().run();
        assertTrue(sent.contains(new RoutesControl(List.of(id(1)), RoutesControl.PAUSE)), sent.toString());
    }

    @Test
    void aNewRouteNeedsTwoChestsAndThereIsRoomForThirtyTwo() {
        LogisticsPage.hear(usual());
        assertNull(page.action().lock());
        View one = usual();
        LogisticsPage.hear(new View(one.port(), one.nets(), one.kinds(), List.of(), one.chests().subList(0, 1), 0, 0));
        assertEquals("menu.wrights.logistics_few", key(page.action().lock()));
        List<RouteLine> all = new ArrayList<>();
        for (int i = 0; i < RouteBook.MOST; i++) {
            all.add(route(i, METALS, false, 0));
        }
        LogisticsPage.hear(usual(all.toArray(RouteLine[]::new)));
        assertEquals("menu.wrights.logistics_full", key(page.action().lock()));
        MenuChecks.page(parts(page).all());
        LogisticsPage.hear(new View(Optional.empty(), List.of(), List.of(), List.of(), List.of(), 0, 0));
        assertEquals("menu.wrights.logistics_no_port", key(page.action().lock()));
        MenuChecks.page(parts(page).all());
    }

    @Test
    void aRouteIsWrittenStepByStepAndSaidWhatItLacks() {
        LogisticsPage.hear(usual(route(1, METALS, false, 0)));
        RouteDraft draft = RouteDraft.fresh(LogisticsPage.heard());
        RoutePage write = new RoutePage(world, draft);
        MenuChecks.page(parts(write).all());
        MenuChecks.big(parts(write).all(), "from", "to", "what", "item", "tag", "everything", "any", "much/", "who", "most/");
        assertEquals("menu.wrights.route_lacks_from", key(write.action().lock()));
        part(parts(write), "any").click().run();
        assertEquals("menu.wrights.route_lacks_to", key(write.action().lock()));
        draft.add(false, METALS);
        draft.add(true, METALS);
        assertEquals("menu.wrights.route_lacks_same", key(write.action().lock()));
        draft.drop(false, METALS);
        draft.add(false, FURNACE);
        assertEquals("menu.wrights.route_lacks_what", key(write.action().lock()));
        part(parts(write), "everything").click().run();
        assertNull(write.action().lock());
        draft.toggle(Rule.takeTag(IRON));
        for (Much much : Much.values()) {
            part(parts(write), "much/" + much.id()).click().run();
            MenuChecks.page(parts(write).all());
        }
        part(parts(write), "most/more").click().run();
        write.action().run().run();
        HaulRoute saved = ((RouteSet) sent.getLast()).route();
        assertEquals(METALS, saved.from());
        assertEquals(FURNACE, saved.to());
        assertEquals(List.of(Rule.takeTag(IRON)), saved.what());
        assertEquals(Much.LEAVE, saved.much());
        assertEquals(1, saved.most());
        assertFalse(saved.paused());
        assertFalse(saved.name().isBlank());
        hand = Component.literal("hold it");
        assertTrue(part(parts(write), "from/world").locked());
    }

    @Test
    void aChangedRouteKeepsItsIdItsPauseAndMovesUpAndDown() {
        LogisticsPage.hear(usual(route(1, METALS, false, 0), route(2, METALS, true, 0)));
        RoutePage change = new RoutePage(world, RouteDraft.of(LogisticsPage.heard().routes().get(1).route()));
        MenuChecks.page(parts(change).all());
        assertFalse(part(parts(change), "up").locked());
        assertTrue(part(parts(change), "down").locked());
        assertEquals("menu.wrights.edit_cancel", key(change.backLabel()));
        sent.clear();
        part(parts(change), "up").click().run();
        assertTrue(part(parts(change), "up").locked(), "It is shown where it will be");
        assertFalse(part(parts(change), "down").locked());
        change.draft().count = 40;
        assertEquals(List.of(), sent, "Nothing is sent before it is saved, so Cancel changes nothing");
        change.action().run().run();
        assertEquals(new RoutesControl(List.of(id(2)), RoutesControl.UP), sent.getLast());
        assertEquals(2, sent.size());
        HaulRoute saved = ((RouteSet) sent.getFirst()).route();
        assertEquals(id(2), saved.id());
        assertEquals(40, saved.count());
        assertTrue(saved.paused());
        // Two things kept there, each by itself, is said so.
        change.draft().toggle(Rule.takeTag(ResourceLocation.parse("minecraft:planks")));
        MenuChecks.page(parts(change).all());
    }

    /** The route was paused after the page was opened: saving does not start it again. */
    @Test
    void savingLeavesThePauseAsItIsNow() {
        LogisticsPage.hear(usual(route(1, METALS, false, 0)));
        RoutePage change = new RoutePage(world, RouteDraft.of(LogisticsPage.heard().routes().getFirst().route()));
        LogisticsPage.hear(usual(route(1, METALS, true, 0)));
        change.action().run().run();
        assertTrue(((RouteSet) sent.getLast()).route().paused());
    }

    @Test
    void eachRouteHasAnEditButton() {
        LogisticsPage.hear(usual(route(1, METALS, false, 0)));
        MenuParts parts = parts(page);
        MenuChecks.page(parts.all());
        MenuChecks.big(parts.all(), "edit/", "show/", "pause/", "delete/");
        assertFalse(part(parts, "edit/" + id(1)).locked());
    }

    @Test
    void theOtherEndIsNotOfferedAndAPickedChestIsMarked() {
        LogisticsPage.hear(usual());
        RouteDraft draft = RouteDraft.fresh(LogisticsPage.heard());
        draft.add(false, FURNACE);
        RouteChestPage pick = new RouteChestPage(world, draft, true);
        List<MenuParts.Part> chests = parts(pick).all().stream().filter(part -> part.id().startsWith("chest/")).toList();
        assertEquals(1, chests.size());
        MenuChecks.page(parts(pick).all());
        MenuChecks.big(parts(pick).all(), "chest/", "any");
        chests.getFirst().click().run();
        assertEquals(List.of(new End(METALS)), draft.ends(true));
        MenuChecks.page(parts(pick).all());
        part(parts(pick), "any").click().run();
        assertTrue(draft.any && draft.ends(true).isEmpty());
    }

    /** From all sides to only one, then one more, one less, and all again. A chest has no sides to choose. */
    @Test
    void theSidesOfAMachineAreChosenOnThePicture() {
        LogisticsPage.hear(usual());
        block = new SidePicture.Block(null, Direction.NORTH, true);
        RouteDraft draft = RouteDraft.fresh(LogisticsPage.heard());
        RouteChestPage pick = new RouteChestPage(world, draft, false);
        MenuParts.Part furnace = part(parts(pick), "chest/" + FURNACE.pos().toShortString());
        furnace.click().run();
        MenuChecks.page(parts(pick).all());
        MenuChecks.big(parts(pick).all(), "side/", "sides/all", "drop/");
        part(parts(pick), "side/up").click().run();
        assertEquals(List.of(new End(FURNACE, SideTag.bit(Direction.UP))), draft.ends(false));
        part(parts(pick), "side/north").click().run();
        assertEquals(SideTag.bit(Direction.UP) | SideTag.bit(Direction.NORTH), draft.ends(false).getFirst().sides());
        part(parts(pick), "side/up").click().run();
        assertEquals(SideTag.bit(Direction.NORTH), draft.ends(false).getFirst().sides());
        part(parts(pick), "sides/all").click().run();
        assertFalse(draft.ends(false).getFirst().chosen());
        block = new SidePicture.Block(null, null, false);
        assertTrue(parts(pick).all().stream().noneMatch(part -> part.id().startsWith("side/")));
        MenuChecks.page(parts(pick).all());
        // A second block is one more, and x takes the first away.
        part(parts(pick), "chest/" + METALS.pos().toShortString()).click().run();
        assertEquals(List.of(FURNACE, METALS), draft.ends(false).stream().map(End::pos).toList());
        part(parts(pick), "drop/" + FURNACE.pos().toShortString()).click().run();
        assertEquals(List.of(new End(METALS)), draft.ends(false));
    }

    @Test
    void aRouteWithManyBlocksIsWrittenAndRead() {
        List<Chest> many = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            many.add(new Chest(at(20 + i), Optional.empty(), ChestRole.SUPPLY, "A long name for chest number " + i, CHEST));
        }
        View one = usual();
        LogisticsPage.hear(new View(one.port(), one.nets(), one.kinds(), List.of(), many, 0, 0));
        RouteDraft draft = RouteDraft.fresh(LogisticsPage.heard());
        RouteChestPage pick = new RouteChestPage(world, draft, true);
        for (int i = 0; i < HaulRoute.MAX_ENDS; i++) {
            draft.add(true, at(20 + i));
        }
        MenuChecks.page(parts(pick).all());
        draft.add(true, at(31));
        assertEquals(HaulRoute.MAX_ENDS, draft.ends(true).size());
        draft.add(false, at(31));
        draft.everything();
        HaulRoute route = draft.route();
        assertEquals(draft.ends(true), route.sources());
        assertEquals(route.sources(), RouteDraft.of(route).ends(true));
        assertEquals(9, LogisticsPage.ends(route).size());
        MenuChecks.page(parts(new RoutePage(world, draft)).all());
    }

    @Test
    void whoCarriesIsChosenOnAPageOfItsOwn() {
        CrewChoice[] choice = {CrewChoice.EVERYONE};
        HaulCrewPage who = new HaulCrewPage(Component.literal("Route 1"), () -> choice[0], next -> choice[0] = next, () -> null);
        MenuChecks.page(parts(who).all());
        choice[0] = new CrewChoice(CrewChoice.Mode.ONLY, Set.of(id(1)), Set.of(), false);
        MenuChecks.page(parts(who).all());
    }
}
