package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.wrights.TestConfigs;
import com.wrights.client.HangarView.Port;
import com.wrights.client.HangarView.Wright;
import com.wrights.drone.AssemblyTransfers.Send;
import com.wrights.drone.AssemblyTransfers.Stage;
import com.wrights.drone.Loadout;
import com.wrights.drone.PartSlot;
import com.wrights.drone.UpgradeCheck;
import com.wrights.logistics.PortStorage.Choice;
import com.wrights.logistics.PortStorage.Look;
import com.wrights.logistics.PortStorage.Place;
import com.wrights.logistics.PortStorage.Problem;
import com.wrights.research.ResearchNode;

import static org.junit.jupiter.api.Assertions.*;

class HangarViewTest {
    private static final List<Integer> NONE = List.of(0, 0, 0, 0);
    private static final Loadout RANGER = new Loadout(2, 2, 2, 2);

    private final List<String> did = new ArrayList<>();
    private final MenuParts parts = new MenuParts();
    private boolean held;
    private WrightPick.Stock stock;
    private final HangarView view = new HangarView(new HangarView.Does() {
        @Override
        public void take(List<UUID> wrights) {
            did.add("take " + wrights);
        }

        @Override
        public void send(UUID wright) {
            did.add("send " + wright);
        }

        @Override
        public void recall(UUID wright) {
            did.add("recall " + wright);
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

        /** A chassis project is called what its item is, and there are no items in a unit test. */
        @Override
        public net.minecraft.network.chat.Component name(ResearchNode node) {
            return net.minecraft.network.chat.Component.literal(node.name());
        }

        @Override
        public void work(UUID wright, java.util.Set<com.wrights.crew.JobType> kinds) {
            CrewState.work(wright, kinds);
            did.add("work " + kinds.size());
        }

        @Override
        public void who(com.wrights.crew.JobType kind) {
            did.add("who " + kind);
        }

        @Override
        public void away() {
            did.add("away");
        }

        @Override
        public void run(HangarView.Tool tool) {
            did.add(tool.name());
        }

        @Override
        public void store(Place place, boolean on) {
            did.add("store " + place + " " + on);
        }
    });
    private List<WrightModuleRow.Place> modules = List.of();
    private List<Wright> wrights = List.of();
    private boolean storage = true;
    private net.minecraft.network.chat.Component lock;
    private Predicate<ResearchNode> done = node -> true;
    private UpgradeCheck answer = new UpgradeCheck(null, 3, NONE, NONE, NONE);
    private int bays = 4;
    private boolean controller = true;
    private PortChestLine chest = PortChestLine.NONE;
    private Look store = Look.UNKNOWN;

    @BeforeEach
    void fresh() {
        TestConfigs.fresh();
    }

    private Wright wright(int id, Loadout parts, WrightStatus status) {
        return new Wright(new UUID(0, id), "", parts, status, null, modules);
    }

    private void list() {
        parts.clear();
        view.parts(parts, new Port(wrights, bays, 0.84F, true, chest, store, false, controller, storage, lock, true, null, done, one -> PortView.of(one.parts(), done, answer),
                new AddWrights.Stock(3, 2, true, false)));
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

    private void fits() {
        list();
        MenuChecks.page(parts.all());
    }

    /** Always there, whatever is open, and the way to bind one is beside it when something is wrong. */
    @Test
    void thePortSaysWhetherAChestIsBound() {
        for (PortChestLine one : PortChestLineTest.ALL) {
            chest = one;
            for (boolean open : new boolean[] {false, true}) {
                view.showBag(open);
                fits();
                assertNotNull(part("chest"));
                assertNotNull(part("chest_more"));
                assertEquals(one.bind(), part("bind") != null, one.state().name());
            }
            view.showBag(false);
        }
        chest = PortChestLine.NONE;
        click("bind");
        assertEquals(List.of("LINK"), did);
        controller = false;
        assertTrue(part("bind").locked(), "Without a Controller");
        chest = PortChestLineTest.LONG;
        click("chest");
        assertEquals(List.of("LINK", "FIND"), did);
    }

    /** Every place shows, says what is missing, and can be ticked all the same. */
    @Test
    void theStorageOfThePortIsTicked() {
        wrights = List.of(wright(1, RANGER, WrightStatus.READY));
        chest = PortChestLineTest.LONG;
        assertNotNull(part("store"));
        for (Choice choice : Choice.values()) {
            for (Problem problem : Problem.values()) {
                store = new Look(choice, List.of(problem, problem, problem), choice == Choice.NONE ? Problem.NOTHING : problem);
                fits();
                assertEquals(choice.chest(), part("chest") != null, "The chest's lines with " + choice);
                click("store");
                fits();
                assertEquals(problem == Problem.OK, PortStoreView.problem(problem) == null, problem.name());
                for (Place each : Place.values()) {
                    click("store_" + each.id());
                    assertEquals("store " + each + " " + !choice.has(each), did.getLast());
                }
                assertTrue(view.back());
                assertNull(part("store_digital"));
            }
        }
        // It does not lie over or under the bag.
        click("store");
        view.showBag(true);
        assertNull(part("store_digital"));
        view.showBag(false);
        store = null;
        assertNull(part("store"), "The port a player carries has no such choice");
    }

    @Test
    void everyStateFits() {
        fits();
        wrights = List.of(new Wright(new UUID(0, 1), "A wright with a very long name", RANGER, WrightStatus.READY, null, modules), wright(2, new Loadout(1, 2, 3, 4), WrightStatus.BUILDING));
        for (UpgradeCheck one : new UpgradeCheck[] {null, answer, new UpgradeCheck(null, 3, List.of(2, 0, 1, 0), NONE, NONE),
                new UpgradeCheck(null, 3, NONE, List.of(4, 1, 1, 1), NONE), new UpgradeCheck(null, 3, NONE, NONE, List.of(3, 0, 1, 1)),
                new UpgradeCheck(null, 3, NONE, List.of(2, 0, 0, 0), List.of(2, 0, 1, 1)), new UpgradeCheck(Send.NO_ASSEMBLER, 3, NONE, NONE, NONE), new UpgradeCheck(Send.QUEUE_FULL, 3, NONE, NONE, NONE)}) {
            answer = one;
            fits();
        }
        done = node -> node != ResearchNode.ADVANCED_ASSEMBLER;
        fits();
        done = node -> false;
        fits();
        wrights = List.of(wright(1, new Loadout(5, 5, 5, 5), WrightStatus.READY));
        done = node -> true;
        fits();
        for (PartSlot slot : PartSlot.values()) {
            click("plate_" + slot.name());
            fits();
            assertTrue(view.back());
        }
        click("bag");
        fits();
        view.back();
        click("bay_1");
        fits();
        bays = 10;
        view.back();
        wrights = java.util.stream.IntStream.range(0, 10).mapToObj(i -> wright(i, RANGER, WrightStatus.READY)).toList();
        fits();
    }

    @Test
    void thePanelFollowsItsWright() {
        wrights = List.of(wright(1, RANGER, WrightStatus.READY), wright(2, RANGER, WrightStatus.READY), wright(3, RANGER, WrightStatus.READY));
        click("bay_1");
        wrights = List.of(wrights.get(1), wrights.get(2));
        click("send");
        assertEquals(List.of("send " + new UUID(0, 2)), did);
    }

    /** Any work until a kind is ticked, and again when the last tick is taken away. */
    @Test
    void theWorkOfAWrightIsPicked() {
        CrewState.accept(new com.wrights.network.CrewPayloads.CrewSync(java.util.Map.of(), java.util.Map.of(), java.util.Set.of(), java.util.Map.of()));
        wrights = List.of(wright(1, RANGER, WrightStatus.READY));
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
    void theClickSendsTheWrightThatWasDrawn() {
        wrights = List.of(wright(1, RANGER, WrightStatus.READY), wright(2, RANGER, WrightStatus.READY));
        MenuParts.Part drawn = part("take");
        wrights = List.of(wrights.get(1));
        drawn.click().run();
        assertEquals(List.of("take " + List.of(new UUID(0, 1))), did);
    }

    @Test
    void aWrightThatIsOutCannotBeTakenOrSent() {
        wrights = List.of(wright(1, RANGER, WrightStatus.BUILDING));
        assertTrue(part("take").locked());
        assertTrue(part("send").locked());
        view.second(HangarView.bay(0).x() + 5, HangarView.bay(0).y() + 20);
        assertEquals(List.of("away"), did);
    }

    private Wright sent(int id, int target, Stage stage, float progress) {
        return new Wright(new UUID(0, id), "", RANGER, WrightStatus.UPGRADING, new HangarView.Trip(target, stage, progress), modules);
    }

    @Test
    void aWrightAtTheAssemblerKeepsItsBay() {
        var port = new Port(List.of(wright(1, RANGER, WrightStatus.READY), new Wright(new UUID(0, 2), "", RANGER, WrightStatus.UPGRADING, new HangarView.Trip(3, Stage.WORKING, 0.5F), modules)),
                4, 1F, true, chest, store, false, true, storage, lock, true, null, done, one -> PortView.of(one.parts(), done, answer), new AddWrights.Stock(0, 0, false, false));
        assertEquals(2, port.taken());
        assertEquals(2, port.room());
    }

    @Test
    void aWrightAtTheAssemblerCanBeCalledBackWhileItIsNotBuilt() {
        for (Stage stage : Stage.values()) {
            wrights = List.of(sent(1, stage.recallable() ? 3 : 0, stage, 0.64F), wright(2, RANGER, WrightStatus.READY));
            fits();
            assertTrue(part("take").locked());
            assertNull(part("send"));
            assertEquals(stage.recallable(), !part("recall").locked());
        }
        wrights = List.of(sent(1, 3, Stage.WORKING, 0.64F));
        click("recall");
        assertEquals(List.of("recall " + new UUID(0, 1)), did);
    }

    @Test
    void aWrightThatWasSentIsStillTheOneThatShowsWhenItTurnsUpAtTheAssembler() {
        Wright other = wright(2, RANGER, WrightStatus.READY);
        wrights = List.of(wright(1, RANGER, WrightStatus.READY), other);
        click("send");
        wrights = List.of(other);
        list();
        wrights = List.of(other, sent(1, 3, Stage.QUEUED, 0));
        assertNotNull(part("recall"));
    }

    @Test
    void markedWrightsAreTakenTogetherButNotThoseThatAreOut() {
        wrights = List.of(wright(1, RANGER, WrightStatus.READY), wright(2, RANGER, WrightStatus.READY), wright(3, RANGER, WrightStatus.BUILDING));
        click("mark_all");
        click("take");
        assertEquals(List.of("take " + List.of(new UUID(0, 1), new UUID(0, 2))), did);
        click("mark_all");
        click("mark_all");
        did.clear();
        click("take");
        assertEquals(List.of("take " + List.of(new UUID(0, 1))), did);
    }

    @Test
    void rightClickAndShiftClickTakeAWrightOut() {
        wrights = List.of(wright(1, RANGER, WrightStatus.READY), wright(2, RANGER, WrightStatus.READY));
        list();
        assertTrue(view.second(HangarView.bay(1).x() + 5, HangarView.bay(1).y() + 20));
        assertFalse(view.second(HangarView.bay(2).x() + 5, HangarView.bay(2).y() + 20));
        assertEquals(List.of("take " + List.of(new UUID(0, 2))), did);
    }

    @Test
    void theFreeBayAsksHowManyUnlessAWrightIsHeld() {
        held = true;
        click("bay_0");
        assertNull(part("count_1"));
        held = false;
        click("bay_0");
        click("several");
        click("count_4");
        assertEquals(List.of("add 4 false"), did);
        assertNull(part("count_1"));
    }

    /** The list of a free bay: the wrights there are, and why none can go in. */
    @Test
    void theFreeBayListsTheWrights() {
        wrights = List.of(wright(1, RANGER, WrightStatus.READY));
        click("bay_1");
        fits();
        assertNull(part("pick_0"), "Not counted yet");
        assertTrue(said().contains("Looking for your wrights"), said());
        stock = new WrightPick.Stock(List.of(), 5, 200);
        fits();
        assertTrue(said().contains("Build a Scout in a Basic Assembler") && said().contains("click Add several"), said());
        stock = new WrightPick.Stock(java.util.stream.IntStream.range(0, 12).mapToObj(i -> WrightPickTest.have(i == 1 ? "ABCDEFGHIJKLMNOPQRSTUVWXYZABCDEF" : "Wright " + i, 5 - i / 3, i, 1, 2)).toList(), 5, 200);
        fits();
        assertTrue(part("pick_0").area().y() < part("pick_1").area().y());
        assertNull(part("pick_11"), "Out of sight");
        parts.scrolls().getLast().set().accept(10_000);
        fits();
        assertFalse(part("pick_11").locked());
        click("pick_10");
        assertEquals(List.of("put Wright 10"), did);
        assertNull(part("pick_10"), "It closes");
        click("bay_1");
        stock = new WrightPick.Stock(stock.have(), 0, 200);
        assertTrue(part("pick_0").locked(), "At the limit");
        assertEquals("The limit is 200 wrights in total", com.wrights.TestLang.text(part("pick_0").tip()));
        stock = new WrightPick.Stock(stock.have(), 5, 200);
        bays = 1;
        assertTrue(part("pick_0").locked(), "Another player took the last bay");
        assertEquals("No free bays", com.wrights.TestLang.text(part("pick_0").tip()));
        fits();
        assertTrue(view.back());
        assertNull(part("pick_0"));
        assertFalse(view.back());
    }

    /** What the window writes over several lines, which is not in the parts. */
    private String said() {
        WrightPick pick = new WrightPick();
        return com.wrights.TestLang.text(pick.nothing(stock, new AddWrights.Stock(3, 2, true, false)));
    }

    @Test
    void moreThanThereIsNeedsAnOrder() {
        bays = 10;
        click("bay_0");
        click("several");
        assertTrue(part("count_6").locked());
        click("order");
        click("count_6");
        assertEquals(List.of("add 6 true"), did);
    }

    @Test
    void aLockedBayShowsTheResearchThatOpensIt() {
        done = node -> node != ResearchNode.BAY_UPGRADE_2 && node != ResearchNode.BAY_UPGRADE_3;
        click("bay_6");
        click("bay_9");
        assertEquals(List.of("research BAY_UPGRADE_2", "research BAY_UPGRADE_3"), did);
        click("bay_4");
        assertTrue(view.bagOpen(), "the research is done, so an upgrade goes in the port");
    }

    @Test
    void missingResearchGreysTheButtonAndLeadsToTheMap() {
        wrights = List.of(wright(1, RANGER, WrightStatus.READY));
        done = node -> node != com.wrights.research.Research.partNode(PartSlot.CORE, 3);
        assertTrue(part("send").locked());
        click("research");
        assertEquals(1, did.size());
        assertTrue(did.getFirst().startsWith("research "));
    }

    @Test
    void beforeTheAdvancedAssemblerTheWrightIsTakenAlong() {
        wrights = List.of(wright(1, new Loadout(1, 1, 1, 1), WrightStatus.READY));
        done = node -> node != ResearchNode.ADVANCED_ASSEMBLER;
        assertTrue(part("send").locked());
        assertTrue(part("along").bright());
        click("along");
        assertEquals(List.of("take " + List.of(new UUID(0, 1))), did);
    }

    @Test
    void aPlateOpensItsCardAndClosesItAgain() {
        wrights = List.of(wright(1, RANGER, WrightStatus.READY));
        click("plate_CORE");
        assertNotNull(part("card"));
        click("card");
        assertNull(part("card"));
        assertFalse(view.back());
    }

    private static final WrightModuleRow.Place FILLED = new WrightModuleRow.Place(com.wrights.drone.ModuleSlot.WORK,
            net.minecraft.network.chat.Component.literal("Carry Module"), (draw, at) -> { });

    @Test
    void theModulePlacesFitAndAreClickedForTheirWright() {
        modules = List.of(new WrightModuleRow.Place(com.wrights.drone.ModuleSlot.MINING, null, null),
                new WrightModuleRow.Place(com.wrights.drone.ModuleSlot.TOOL, null, null), FILLED);
        wrights = List.of(wright(1, RANGER, WrightStatus.READY), wright(2, RANGER, WrightStatus.READY));
        fits();
        click("module_mining");
        click("module_work");
        assertEquals(List.of("module 1 MINING", "module 1 WORK"), did);
        modules = List.of();
        wrights = List.of(wright(1, RANGER, WrightStatus.READY));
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
            wrights = List.of(wright(1, RANGER, WrightStatus.READY), wright(2, RANGER, WrightStatus.READY));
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
            wrights = List.of(wright(1, RANGER, WrightStatus.BUILDING), wright(2, RANGER, WrightStatus.READY));
            assertNull(part("choose_0"), "Open for a wright that is out");
            wrights = List.of(wright(1, RANGER, WrightStatus.READY), wright(2, RANGER, WrightStatus.READY));
            assertNull(part("choose_0"));
        }
    }

    @Test
    void theModulesOfAWrightThatIsOutAreLocked() {
        modules = List.of(FILLED);
        wrights = List.of(wright(1, RANGER, WrightStatus.BUILDING));
        fits();
        assertTrue(part("module_work").locked());
        wrights = List.of(new Wright(new UUID(0, 1), "", RANGER, WrightStatus.UPGRADING, new HangarView.Trip(3, Stage.WORKING, 0.5F), modules));
        fits();
        assertTrue(part("module_work").locked());
    }

    @Test
    void theOreMapOpensWithItsResearch() {
        assertFalse(part("ores").locked());
        done = node -> false;
        assertTrue(part("ores").locked());
        done = node -> true;
        click("ores");
        assertEquals(List.of("ORES"), did);
    }

    @Test
    void theStorageButtonOpensThePageUnlessLockedAndIsGoneWhenChestSortingIsOff() {
        click("storage");
        assertEquals(List.of("STORAGE"), did);
        lock = net.minecraft.network.chat.Component.literal("not yet");
        assertTrue(part("storage").locked());
        storage = false;
        assertNull(part("storage"));
    }

    /** It is there only while it is true, and a click leads to where it is changed. */
    @Test
    void aJobThatWaitsForWorkIsTold() {
        var quarry = com.wrights.crew.JobType.QUARRY;
        UUID second = new UUID(0, 2);
        wrights = List.of(wright(1, RANGER, WrightStatus.READY), wright(2, RANGER, WrightStatus.READY));
        try {
            CrewState.work(second, java.util.Set.of(com.wrights.crew.JobType.HARVEST));
            assertNull(part(MessageBox.ID));
            view.hint(new com.wrights.crew.WorkHint(quarry, second, false));
            for (boolean open : new boolean[] {true, false}) {
                view.showBag(open);
                list();
                MenuChecks.page(parts.all(), MenuLayout.WINDOW);
                assertNotNull(part(MessageBox.ID));
            }
            click(MessageBox.ID);
            assertEquals(second, view.shown());
            assertNotNull(part("work_quarry"), "The window for its work is not open");
            assertEquals(List.of(), did, "Something was changed");
            click("work_quarry");
            assertNull(part(MessageBox.ID), "It takes that work now");

            view.hint(new com.wrights.crew.WorkHint(quarry, second, true));
            did.clear();
            click(MessageBox.ID);
            assertEquals(List.of("who QUARRY"), did);
            view.hint(new com.wrights.crew.WorkHint(quarry, new UUID(0, 9), true));
            assertNull(part(MessageBox.ID), "That wright is not here any more");
        } finally {
            CrewState.work(second, java.util.Set.of());
        }
    }
}
