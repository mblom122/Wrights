package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.IntStream;

import net.minecraft.network.chat.Component;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.wrights.TestConfigs;
import com.wrights.client.HangarView.Port;
import com.wrights.client.HangarView.Wright;
import com.wrights.client.QuickEditLayout.Area;
import com.wrights.drone.AssemblyTransfers.Stage;
import com.wrights.drone.Loadout;
import com.wrights.drone.UpgradeCheck;
import com.wrights.research.ResearchNode;

import static org.junit.jupiter.api.Assertions.*;

class PersonalViewTest {
    private static final List<Integer> NONE = List.of(0, 0, 0, 0);
    private static final Loadout RANGER = new Loadout(2, 2, 2, 2);

    private final List<String> did = new ArrayList<>();
    private final MenuParts parts = new MenuParts();
    private boolean held;
    private final PersonalView view = new PersonalView(new HangarView.Does() {
        @Override
        public void take(List<UUID> wrights) {
            did.add("take " + wrights.stream().map(UUID::getLeastSignificantBits).toList());
        }

        @Override
        public void send(UUID wright) {
            did.add("send " + wright.getLeastSignificantBits());
        }

        @Override
        public void recall(UUID wright) {
            did.add("recall " + wright.getLeastSignificantBits());
        }

        @Override
        public void module(UUID wright, com.wrights.drone.ModuleSlot slot, ModulePick.Have one) {
            did.add("module " + (wright.getLeastSignificantBits()) + " " + slot + (one == null ? "" : " " + one.name().getString()));
        }

        @Override
        public boolean putHeld() {
            return held;
        }

        @Override
        public WrightPick.Stock wrights() {
            return stock;
        }

        @Override
        public void put(WrightPick.Have one) {
            did.add("put " + one.title().getString());
        }

        @Override
        public void add(int count, boolean order) {
            did.add("add " + count + " " + order);
        }

        @Override
        public void research(ResearchNode node) {
            did.add("research " + node);
        }

        @Override
        public Component name(ResearchNode node) {
            return Component.literal(node.name());
        }

        @Override
        public void work(UUID wright, java.util.Set<com.wrights.crew.JobType> kinds) {
            CrewState.work(wright, kinds);
            did.add("work " + kinds.size());
        }

        @Override
        public void away() {
            did.add("away");
        }

        @Override
        public void run(HangarView.Tool tool) {
            did.add(tool.name());
        }
    }, new TidyView(new TidyViewTest.Kept()), () -> TidyViewTest.look(null));
    private WrightPick.Stock stock = new WrightPick.Stock(List.of(WrightPickTest.have("", 5, 1, 0, 0), WrightPickTest.have("Berta", 2, 0, 3, 0)), 9, 200);
    private List<WrightModuleRow.Place> modules = List.of();
    private List<Wright> wrights = List.of();
    private Predicate<ResearchNode> done = node -> true;
    private UpgradeCheck answer = new UpgradeCheck(null, 3, NONE, NONE, NONE);
    private int bays = 10;
    private boolean controller = true;
    private PortChestLine chest = PortChestLine.NONE;
    private long now = 100_000;
    private boolean down;

    @BeforeEach
    void fresh() {
        TestConfigs.fresh();
    }

    private Wright wright(int id, WrightStatus status) {
        return new Wright(new UUID(0, id), "", RANGER, status, null, modules);
    }

    private List<Wright> ready(int count) {
        return IntStream.rangeClosed(1, count).mapToObj(i -> wright(i, WrightStatus.READY)).toList();
    }

    private void list() {
        parts.clear();
        view.parts(parts, new Port(wrights, bays, 0.84F, true, chest, null, false, controller, false, null, false, null, done, one -> PortView.of(one.parts(), done, answer),
                new AddWrights.Stock(3, 2, true, false)), false, now, down);
    }

    /** With any number of wrights around the player, the line is free of their platforms. */
    @Test
    void thePortSaysWhetherAChestIsBound() {
        for (int count = 0; count <= 10; count++) {
            wrights = ready(count);
            for (PortChestLine one : PortChestLineTest.ALL) {
                chest = one;
                now += 1000;
                list();
                now += 1000;
                list();
                for (String id : List.of("chest", "chest_more", "energy", "bays", "bind")) {
                    MenuParts.Part line = part(id);
                    if (line == null) {
                        assertTrue(id.equals("bind") && !one.bind(), id + " is not there");
                        continue;
                    }
                    MenuChecks.inside(line.area(), new Area(0, 0, HoldMenuLayout.WIDTH, HoldMenuLayout.HEIGHT));
                    for (var place : RingLayout.of(count, count < 10, HoldMenuLayout.WIDTH, HoldMenuLayout.HEIGHT).wrights()) {
                        assertFalse(MenuChecks.overlap(line.area(), new Area(place.box().x(), place.box().y(), place.box().w(), place.box().h())), id + " under a wright of " + count);
                    }
                }
                MenuChecks.page(parts.all(), new Area(0, 0, HoldMenuLayout.WIDTH, HoldMenuLayout.HEIGHT));
        MenuChecks.message(parts.all(), PersonalView.MESSAGE, new Area(0, 0, HoldMenuLayout.WIDTH, HoldMenuLayout.HEIGHT));
            }
        }
        chest = PortChestLine.NONE;
        click("bind");
        assertEquals(List.of("LINK"), did);
        controller = false;
        assertTrue(part("bind").locked());
        chest = PortChestLineTest.LONG;
        click("chest");
        assertEquals(List.of("LINK", "FIND"), did);
        view.showBag(true);
        assertNotNull(part("chest"), "Also with the bag open");
    }

    private MenuParts.Part part(String id) {
        list();
        return parts.all().stream().filter(one -> one.id().equals(id)).findFirst().orElse(null);
    }

    private void click(String id) {
        MenuParts.Part part = part(id);
        assertNotNull(part, id);
        assertNotNull(part.click(), id + " cannot be clicked");
        part.click().run();
    }

    /** When everything has come to rest. */
    private void fits() {
        list();
        now += 1000;
        list();
        MenuChecks.page(parts.all(), new Area(0, 0, HoldMenuLayout.WIDTH, HoldMenuLayout.HEIGHT));
        MenuChecks.message(parts.all(), PersonalView.MESSAGE, new Area(0, 0, HoldMenuLayout.WIDTH, HoldMenuLayout.HEIGHT));
    }

    /** A click in the middle of that platform. */
    private boolean on(int bay, int button, boolean ctrl, boolean shift) {
        Area at = part("bay_" + bay).area();
        return view.clicked(at.x() + at.w() / 2.0, at.y() + at.h() / 2.0, button, ctrl, shift, now);
    }

    @Test
    void everyStateFits() {
        for (int count = 0; count <= 10; count++) {
            for (int free = 0; free <= 1 && count + free <= 10; free++) {
                wrights = ready(count);
                bays = Math.max(1, count + free);
                fits();
                assertEquals(count < bays, part("bay_" + count) != null, "one free platform while there is room");
                now += 1000;
            }
        }
        for (String open : new String[] {"bag", "bay_4"}) {
            wrights = ready(4);
            bays = 5;
            click(open);
            fits();
            view.back();
        }
        for (Predicate<ResearchNode> one : List.<Predicate<ResearchNode>>of(node -> false, node -> node != ResearchNode.ADVANCED_ASSEMBLER, node -> node.age() < 3)) {
            done = one;
            fits();
        }
    }

    @Test
    void aClickPicksAndASecondOneTakesTheWrightOut() {
        wrights = ready(4);
        assertTrue(on(2, 0, false, false));
        assertTrue(view.shown(new UUID(0, 3)));
        assertEquals(List.of(), did);
        now += 1000;
        on(2, 0, false, false);
        assertEquals(List.of(), did, "two slow clicks are not a double click");
        now += 150;
        on(2, 0, false, false);
        assertEquals(List.of("take [3]"), did);
    }

    @Test
    void twoFastClicksOnDifferentWrightsTakeNone() {
        wrights = ready(4);
        on(1, 0, false, false);
        now += 100;
        on(2, 0, false, false);
        assertEquals(List.of(), did);
    }

    @Test
    void rightClickAndShiftClickTakeItOutButNotOneThatIsAway() {
        wrights = List.of(wright(1, WrightStatus.READY), wright(2, WrightStatus.READY), wright(3, WrightStatus.BUILDING));
        on(0, 1, false, false);
        on(1, 0, false, true);
        on(2, 1, false, false);
        assertEquals(List.of("take [1]", "take [2]", "away"), did);
    }

    @Test
    void ctrlClickMarksAndTheButtonTakesTheMarked() {
        wrights = ready(5);
        on(1, 0, true, false);
        on(3, 0, true, false);
        click("take");
        assertEquals(List.of("take [2, 4]"), did);
    }

    @Test
    void theFreePlatformTakesTheHeldWrightOrAsksHowMany() {
        wrights = ready(3);
        held = true;
        click("bay_3");
        assertNull(part("count_1"));
        held = false;
        click("bay_3");
        click("several");
        click("count_2");
        assertEquals(List.of("add 2 false"), did);
        click("bay_3");
        click("pick_1");
        assertEquals(List.of("add 2 false", "put Berta"), did);
        assertNull(part("pick_1"));
    }

    @Test
    void thePanelFollowsItsWright() {
        wrights = ready(3);
        on(1, 0, false, false);
        wrights = wrights.subList(1, 3);
        click("send");
        assertEquals(List.of("send 2"), did);
    }

    @Test
    void aWrightAtTheAssemblerCanBeCalledBack() {
        wrights = List.of(new Wright(new UUID(0, 1), "", RANGER, WrightStatus.UPGRADING, new HangarView.Trip(3, Stage.WORKING, 0.5F), modules));
        fits();
        assertNull(part("send"));
        assertTrue(part("take").locked());
        click("recall");
        assertEquals(List.of("recall 1"), did);
        wrights = List.of(new Wright(new UUID(0, 1), "", RANGER, WrightStatus.UPGRADING, new HangarView.Trip(0, Stage.LEAVING, 1F), modules));
        assertTrue(part("recall").locked());
    }

    @Test
    void thePlatformsGlideToTheirNewPlacesAndStandStillWhileTheMouseIsDown() {
        wrights = ready(4);
        Area before = part("bay_1").area();
        now += 1000;
        wrights = wrights.subList(1, 4);
        assertEquals(before, part("bay_0").area(), "it starts where it stood");
        Area free = part("bay_3").area();
        down = true;
        now += 1000;
        wrights = wrights.subList(0, 2);
        part("bay_0");
        assertEquals(free, part(parts.all().stream().anyMatch(one -> one.id().equals("bay_3")) ? "bay_3" : "bay_2").area(), "the free platform stands still too");
        wrights = ready(4).subList(1, 4);
        assertEquals(before, part("bay_0").area(), "still while the button is down");
        down = false;
        part("bay_0");
        now += 100;
        Area half = part("bay_0").area();
        now += 1000;
        Area after = part("bay_0").area();
        assertNotEquals(before, half);
        assertNotEquals(half, after);
        now += 1000;
        assertEquals(after, part("bay_0").area());
    }

    @Test
    void moreBaysAreOfferedOnlyWhileThereAreMore() {
        bays = 6;
        done = node -> node != ResearchNode.BAY_UPGRADE_2;
        wrights = ready(1);
        click("more");
        assertEquals(List.of("research BAY_UPGRADE_2"), did);
        bays = 10;
        assertNull(part("more"));
    }

    @Test
    void missingResearchGreysTheButtonAndLeadsToTheMap() {
        wrights = ready(1);
        done = node -> node != com.wrights.research.Research.partNode(com.wrights.drone.PartSlot.CORE, 3);
        assertTrue(part("send").locked());
        click("research");
        assertTrue(did.getFirst().startsWith("research "));
    }

    /** Any work until a kind is ticked, and again when the last tick is taken away. */
    @Test
    void theWorkOfAWrightIsPicked() {
        CrewState.accept(new com.wrights.network.CrewPayloads.CrewSync(java.util.Map.of(), java.util.Map.of(), java.util.Set.of(), java.util.Map.of()));
        wrights = ready(5);
        UUID id = wrights.getFirst().id();
        click("work");
        fits();
        assertFalse(view.slotsShown());
        for (var kind : com.wrights.crew.JobType.SHOWN) {
            assertNotNull(part("work_" + kind.id()), kind.id());
        }
        click("work_quarry");
        click("work_haul");
        fits();
        assertEquals(java.util.Set.of(com.wrights.crew.JobType.QUARRY, com.wrights.crew.JobType.HAUL), CrewState.works(id));
        assertFalse(CrewState.takes(id, com.wrights.crew.JobType.BUILD));
        assertFalse(CrewState.going(com.wrights.crew.JobType.BUILD).allows(id));
        click("work_haul");
        click("work_quarry");
        assertTrue(CrewState.works(id).isEmpty());
        click("work_quarry");
        click("work_any");
        assertEquals("work 0", did.getLast());
        assertTrue(view.back());
        assertNull(part("work_any"));
        click("work");
        view.showBag(true);
        assertNull(part("work_any"), "It lies over the bag");
        view.showBag(false);
        fits();
    }

    @Test
    void theTidyPageOpensOverThePlatformsAndCloses() {
        for (int count = 0; count <= 10; count++) {
            wrights = ready(count);
            click("tidy");
            fits();
            assertTrue(view.tidying());
            assertFalse(view.slotsShown(), "The places of the bag take clicks under it");
            Area at = TidyView.AREA;
            assertFalse(MenuChecks.overlap(part("chest").area(), at), "It lies on the line about the chest");
            view.clicked(at.x() + 5, at.y() + 5, 1, false, false, now);
            assertTrue(did.stream().noneMatch(one -> one.startsWith("take")), "A wright under the page was taken");
            assertTrue(view.back());
            assertFalse(view.tidying());
            assertFalse(view.back());
        }
        click("tidy");
        click("close");
        click("bag");
        assertTrue(view.slotsShown());
        click("close");
        assertFalse(view.tidying());
    }

    @Test
    void theOpenBagHidesNothingThatCanBeClickedBelowIt() {
        wrights = ready(5);
        List<Area> platforms = IntStream.range(0, 5).mapToObj(i -> part("bay_" + i).area()).toList();
        click("bag");
        assertTrue(view.slotsShown());
        Area at = PersonalView.BAG;
        assertFalse(view.clicked(at.x() + at.w() / 2.0, at.y() + at.h() - 10, 0, false, false, now));
        int under = 0;
        for (Area platform : platforms) {
            int x = platform.x() + platform.w() / 2;
            int y = platform.y() + platform.h() / 2;
            if (at.has(x, y)) {
                under++;
                assertFalse(view.clicked(x, y, 1, false, false, now), "The wright under the drawer was taken");
            }
        }
        assertTrue(under > 0);
        assertEquals(List.of(), did.stream().filter(one -> one.startsWith("take")).toList());
        assertTrue(view.back());
        assertFalse(view.slotsShown());
    }

    private static final WrightModuleRow.Place FILLED = new WrightModuleRow.Place(com.wrights.drone.ModuleSlot.WORK,
            net.minecraft.network.chat.Component.literal("Carry Module"), (draw, at) -> { });

    @Test
    void theModulePlacesFitAndAreClickedForTheirWright() {
        modules = List.of(new WrightModuleRow.Place(com.wrights.drone.ModuleSlot.MINING, null, null),
                new WrightModuleRow.Place(com.wrights.drone.ModuleSlot.TOOL, null, null), FILLED);
        wrights = List.of(wright(1, WrightStatus.READY), wright(2, WrightStatus.READY));
        fits();
        click("module_mining");
        click("module_work");
        assertEquals(List.of("module 1 MINING", "module 1 WORK"), did);
        modules = List.of();
        wrights = List.of(wright(1, WrightStatus.READY));
        assertNull(part("module_work"), "no row before the research");
    }

    /** What the player has for a place is chosen in a window, and the window goes when the wright does. */
    @Test
    void aModuleIsChosenFromWhatThePlayerHas() {
        var have = java.util.stream.IntStream.range(0, 9).mapToObj(i -> new ModulePick.Have(net.minecraft.network.chat.Component.literal("Fortune Module with a very long name " + i),
                (draw, at) -> { }, null, i == 0 ? 2 : 0, 1_234_567, i)).toList();
        for (boolean filled : new boolean[] {false, true}) {
            did.clear();
            modules = List.of(new WrightModuleRow.Place(com.wrights.drone.ModuleSlot.MINING, filled ? FILLED.name() : null, filled ? FILLED.picture() : null, have));
            wrights = List.of(wright(1, WrightStatus.READY), wright(2, WrightStatus.READY));
            click("module_mining");
            assertEquals(List.of(), did, "Nothing before the choice");
            fits();
            click("choose_1");
            assertEquals(List.of("module 1 MINING Fortune Module with a very long name 1"), did);
            assertNull(part("choose_1"), "It closes");
            click("module_mining");
            assertEquals(filled, part("take_module") != null);
            if (filled) {
                click("take_module");
                assertEquals("module 1 MINING", did.getLast());
                click("module_mining");
            }
            assertTrue(view.back());
            assertNull(part("choose_0"));
            click("module_mining");
            wrights = List.of(wright(1, WrightStatus.BUILDING), wright(2, WrightStatus.READY));
            assertNull(part("choose_0"), "Open for a wright that is out");
            wrights = List.of(wright(1, WrightStatus.READY), wright(2, WrightStatus.READY));
            assertNull(part("choose_0"));
        }
    }

    @Test
    void theModulesOfAWrightThatIsOutAreLocked() {
        modules = List.of(FILLED);
        wrights = List.of(wright(1, WrightStatus.BUILDING));
        fits();
        assertTrue(part("module_work").locked());
        wrights = List.of(new Wright(new UUID(0, 1), "", RANGER, WrightStatus.UPGRADING, new HangarView.Trip(3, Stage.WORKING, 0.5F), modules));
        fits();
        assertTrue(part("module_work").locked());
    }
}
