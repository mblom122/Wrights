package com.wrights.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.level.Level;

import com.wrights.dig.DigMode;
import com.wrights.network.OrePayloads;
import com.wrights.ore.OreOrder;
import com.wrights.ore.SurveyFleet;
import com.wrights.research.ResearchNode;

class OreOrderPageTest {
    private static final GlobalPos PORT = GlobalPos.of(Level.OVERWORLD, new BlockPos(8, 64, 8));
    private static final String IRON = "c:ores/iron";
    private static final String GOLD = "c:ores/gold";
    private static final String COAL = "c:ores/coal";

    private final List<CustomPacketPayload> sent = new ArrayList<>();
    private final List<GlobalPos> chests = new ArrayList<>();
    private boolean here = true;
    private final OreMapPage.World world = new OreMapPage.World() {
        @Override
        public void send(CustomPacketPayload payload) {
            sent.add(payload);
        }

        @Override
        public void start(com.wrights.crew.JobType type, CustomPacketPayload payload) {
            sent.add(payload);
        }

        @Override
        public void research(ResearchNode node) {
        }

        @Override
        public boolean done(ResearchNode node) {
            return true;
        }

        @Override
        public Component lock() {
            return null;
        }

        @Override
        public List<OreMapPage.Carried> bag() {
            return List.of();
        }

        @Override
        public net.minecraft.world.item.ItemStack stack(int slot) {
            return net.minecraft.world.item.ItemStack.EMPTY;
        }

        @Override
        public boolean here(GlobalPos port) {
            return here;
        }

        @Override
        public void chest(GlobalPos port) {
            chests.add(port);
        }
    };

    @org.junit.jupiter.api.BeforeAll
    static void configs() {
        com.wrights.TestConfigs.fresh();
    }

    @AfterEach
    void after() {
        OreChips.reset();
        OreMapPage.reset();
    }

    private OreOrderPage page(int most, @Nullable OrePayloads.Order order, String... picks) {
        OreChips.accept(new OrePayloads.Sight(true, 2, most, List.of(IRON, GOLD, COAL), List.of(picks)));
        OreOrderPage page = new OreOrderPage(world, PORT);
        page.tick();
        hear(order);
        return page;
    }

    private static void hear(@Nullable OrePayloads.Order order) {
        hear(List.of(PORT), PORT, order);
    }

    private static void hear(List<GlobalPos> ports, GlobalPos at, @Nullable OrePayloads.Order order) {
        OreMapPage.hear(new OrePayloads.MapView(ports, Optional.of(at), "Home", 2, SurveyFleet.State.NONE, false, List.of(), List.of(), new OrePayloads.Plan(0, 0, -1, -1), OrePayloads.Land.NONE, Optional.ofNullable(order)));
    }

    private static OrePayloads.Order order(String kind, int have, int want) {
        return new OrePayloads.Order(DigMode.KEEP.ordinal(), List.of(new OrePayloads.Want(kind, have, want)), Component.literal("Working"), false);
    }

    private static void click(OreOrderPage page, String id) {
        ToolPageTest.part(ToolPageTest.parts(page), id).click().run();
    }

    private static boolean has(OreOrderPage page, String id) {
        return ToolPageTest.parts(page).all().stream().anyMatch(part -> part.id().equals(id));
    }

    private OrePayloads.MapOrder last() {
        return (OrePayloads.MapOrder) sent.getLast();
    }

    @Test
    void whatIsPickedOnTheMapBecomesAnOrder() {
        OreOrderPage page = page(2, null, IRON, GOLD);
        MenuChecks.page(ToolPageTest.parts(page).all());
        assertFalse(has(page, "end"));
        click(page, "want/" + IRON + "/more");
        click(page, "remove/" + GOLD);
        page.action().run().run();
        assertEquals(PORT, last().port());
        assertEquals(List.of(new OrePayloads.Want(IRON, 0, 128)), last().wants());
        assertTrue(DigMode.at(last().mode()).keeps());
    }

    @Test
    void itsButtonsAreBigEnoughAndFourKindsShow() {
        List<String> kinds = java.util.stream.IntStream.range(0, 9).mapToObj(i -> "c:ores/kind_" + i).toList();
        OreChips.accept(new OrePayloads.Sight(true, 4, Integer.MAX_VALUE, kinds, kinds));
        OreOrderPage page = new OreOrderPage(world, PORT);
        page.tick();
        hear(new OrePayloads.Order(DigMode.KEEP.ordinal(), List.of(new OrePayloads.Want(kinds.get(0), 0, 64)), Component.translatable("message.wrights.order_no_chest"), true));
        var parts = ToolPageTest.parts(page).all();
        MenuChecks.page(parts);
        MenuChecks.big(parts, "want/", "remove/", "dig/", "ore_map", "end", "chest");
        var whole = parts.stream().filter(part -> part.id().startsWith("remove/") && part.area().y() >= part.clip().y()
                && part.area().y() + part.area().h() <= part.clip().y() + part.clip().h()).toList();
        assertEquals(4, whole.size());
    }

    /** Only when that is what is missing. */
    @Test
    void withoutAChestOneCanBeChosen() {
        OreOrderPage page = page(1, new OrePayloads.Order(DigMode.KEEP.ordinal(), List.of(new OrePayloads.Want(IRON, 0, 64)), Component.translatable("message.wrights.order_no_chest"), true));
        click(page, "chest");
        assertEquals(List.of(PORT), chests);
        assertFalse(ToolPageTest.part(ToolPageTest.parts(page), "chest").locked());
        here = false;
        var away = ToolPageTest.part(ToolPageTest.parts(page), "chest");
        assertTrue(away.locked());
        assertEquals(Component.translatable("menu.wrights.order_chest_world"), away.tip());
        here = true;
        assertFalse(has(page(1, order(IRON, 0, 64)), "chest"));
        assertFalse(has(page(1, new OrePayloads.Order(DigMode.KEEP.ordinal(), List.of(new OrePayloads.Want(IRON, 0, 64)), Component.translatable("message.wrights.order_full"), true)), "chest"));
    }

    @Test
    void numbersStayBetweenOneAndTheMost() {
        OreOrderPage page = page(1, order(IRON, 0, 64));
        click(page, "want/" + IRON + "/less");
        page.action().run().run();
        assertEquals(1, last().wants().getFirst().want());
        click(page, "want/" + IRON + "/more");
        page.action().run().run();
        assertEquals(64, last().wants().getFirst().want());
        OreOrderPage full = page(1, order(IRON, 0, OreOrder.MOST));
        click(full, "want/" + IRON + "/more");
        assertTrue(full.action().lock() != null, "Nothing is changed");
    }

    @Test
    void aRunningOrderCanBeChangedAndEnded() {
        OreOrderPage page = page(2, order(IRON, 10, 64), GOLD);
        assertNull(page.action().lock());
        page.action().run().run();
        assertEquals(Map.of(IRON, 64, GOLD, 64), last().wants().stream().collect(java.util.stream.Collectors.toMap(OrePayloads.Want::kind, OrePayloads.Want::want)));
        MenuChecks.page(ToolPageTest.parts(page).all());
        click(page, "end");
        assertEquals(List.of(), last().wants());
    }

    /** The Edit button shows the order as it is, also when something is picked on the map, and sends nothing before it is saved. */
    @Test
    void editingShowsTheOrderAndNothingMore() {
        page(2, order(IRON, 10, 64), GOLD);
        OreOrderPage page = new OreOrderPage(world, PORT, true);
        page.tick();
        hear(order(IRON, 10, 64));
        assertTrue(has(page, "want/" + IRON + "/value"));
        assertFalse(has(page, "want/" + GOLD + "/value"));
        assertEquals(Component.translatable("menu.wrights.edit_cancel"), page.backLabel());
        assertTrue(page.action().lock() != null, "Nothing is changed");
        int before = sent.size();
        click(page, "want/" + IRON + "/more");
        assertEquals(before, sent.size());
        MenuChecks.page(ToolPageTest.parts(page).all());
        page.action().run().run();
        assertEquals(List.of(new OrePayloads.Want(IRON, 0, 128)), last().wants());
    }

    /** What stopped it may be put right, and then the same order is wanted again. */
    @Test
    void anOrderThatWaitsCanBeTriedAgain() {
        OreOrderPage page = page(1, new OrePayloads.Order(DigMode.KEEP.ordinal(), List.of(new OrePayloads.Want(IRON, 0, 64)), Component.literal("Stopped"), true));
        assertNull(page.action().lock());
        assertTrue(Component.translatable("menu.wrights.order_again").equals(page.action().label()));
        page.action().run().run();
        assertEquals(List.of(new OrePayloads.Want(IRON, 0, 64)), last().wants());
    }

    @Test
    void anOrderThatIsTheSameIsNotSentAgain() {
        assertTrue(page(1, order(IRON, 10, 64), COAL).action().lock() != null, "The lens has room for one, so coal stays out");
        OreOrderPage empty = page(1, null);
        assertTrue(empty.action().lock() != null);
        MenuChecks.page(ToolPageTest.parts(empty).all());
    }

    /** From Routines there is no port yet: the server says which is nearest, and the order is that port's. */
    @Test
    void theTabFindsTheNearestPort() {
        OreChips.accept(new OrePayloads.Sight(true, 2, 2, List.of(IRON, GOLD, COAL), List.of(GOLD)));
        OreMapPage.forget();
        OreOrderPage page = new OreOrderPage(world, null);
        MenuChecks.page(ToolPageTest.parts(page).all());
        assertNull(page.action());
        page.tick();
        assertEquals(Optional.empty(), ((OrePayloads.MapAsk) sent.getLast()).port());
        hear(order(IRON, 10, 64));
        assertTrue(has(page, "want/" + IRON + "/value") && has(page, "want/" + GOLD + "/value"));
        click(page, "remove/" + GOLD);
        hear(order(IRON, 12, 64));
        assertFalse(has(page, "want/" + GOLD + "/value"), "What the player changed stays when the server says more");
        click(page, "want/" + IRON + "/more");
        page.action().run().run();
        assertEquals(PORT, last().port());
        assertTrue(has(page, "ore_map"));
    }

    @Test
    void withoutAPortItSaysSo() {
        OreMapPage.hear(new OrePayloads.MapView(List.of(), Optional.empty(), "", 2, SurveyFleet.State.NONE, false, List.of(), List.of(), new OrePayloads.Plan(0, 0, -1, -1), OrePayloads.Land.NONE, Optional.empty()));
        OreOrderPage page = new OreOrderPage(world, null);
        MenuChecks.page(ToolPageTest.parts(page).all());
        assertNull(page.action());
        assertFalse(has(page, "end"));
    }

    @Test
    void anotherPortHasItsOwnOrder() {
        GlobalPos other = GlobalPos.of(PORT.dimension(), PORT.pos().above(9));
        OreChips.accept(new OrePayloads.Sight(true, 2, 2, List.of(IRON, GOLD, COAL), List.of()));
        java.util.function.BiConsumer<GlobalPos, OrePayloads.Order> says = (at, order) -> OreMapPage.hear(new OrePayloads.MapView(List.of(PORT, other), Optional.of(at), "Home", 2, SurveyFleet.State.NONE, false, List.of(), List.of(), new OrePayloads.Plan(0, 0, -1, -1), OrePayloads.Land.NONE, Optional.ofNullable(order)));
        OreOrderPage page = new OreOrderPage(world, null);
        page.tick();
        says.accept(PORT, order(IRON, 1, 64));
        MenuChecks.page(ToolPageTest.parts(page).all());
        click(page, "port");
        assertEquals(Optional.of(other), ((OrePayloads.MapAsk) sent.getLast()).port());
        says.accept(other, order(GOLD, 1, 64));
        assertTrue(has(page, "want/" + GOLD + "/value"));
        assertFalse(has(page, "want/" + IRON + "/value"));
    }

    /** The player walks past another port while the page is open. It has no order yet, and must not get this one. */
    @Test
    void theTabStaysWithThePortItWasOpenedFor() {
        GlobalPos other = GlobalPos.of(PORT.dimension(), PORT.pos().east(40));
        OreChips.accept(new OrePayloads.Sight(true, 2, 2, List.of(IRON, GOLD, COAL), List.of()));
        OreOrderPage page = new OreOrderPage(world, null);
        page.tick();
        hear(order(IRON, 1, 64));
        click(page, "want/" + IRON + "/more");
        for (int i = 0; i < OreMapPage.ASK_TICKS; i++) {
            page.tick();
        }
        assertEquals(Optional.of(PORT), ((OrePayloads.MapAsk) sent.getLast()).port());
        // An answer about the nearest port that was on its way already.
        hear(List.of(other, PORT), other, null);
        assertNull(page.action(), "Nothing can be sent to the other port");
        hear(List.of(other, PORT), PORT, order(IRON, 1, 64));
        page.action().run().run();
        assertEquals(PORT, last().port());
        assertEquals(List.of(new OrePayloads.Want(IRON, 0, 128)), last().wants());
    }

    /** Its port is broken while the page is open. It does not wait for ever for a port that is gone. */
    @Test
    void aPortThatIsGoneIsLetGo() {
        GlobalPos other = GlobalPos.of(PORT.dimension(), PORT.pos().east(40));
        OreOrderPage page = page(2, order(IRON, 1, 64));
        click(page, "want/" + IRON + "/more");
        hear(List.of(other), other, order(GOLD, 1, 64));
        assertNull(page.action());
        page.tick();
        assertEquals(Optional.empty(), ((OrePayloads.MapAsk) sent.getLast()).port());
        hear(List.of(other), other, order(GOLD, 1, 64));
        assertTrue(has(page, "want/" + GOLD + "/value"));
        assertFalse(has(page, "want/" + IRON + "/value"), "That was for the port that is gone");
    }

    /** A page closed right after Start never hears the answer, so the last the client knows is that there is no order. */
    @Test
    void anOldAnswerIsNotTakenForTheOrder() {
        OreOrderPage first = page(2, null, GOLD);
        first.action().run().run();
        OreOrderPage page = new OreOrderPage(world, PORT);
        assertNull(page.action(), "Nothing can be saved before the server has said what the order is");
        assertFalse(has(page, "want/" + GOLD + "/value"));
        page.tick();
        hear(order(IRON, 0, 500));
        assertTrue(has(page, "want/" + IRON + "/value"));
        page.action().run().run();
        assertEquals(500, last().wants().getFirst().want());
    }

    @Test
    void anAnswerToAnEarlierPageIsNotTakenForTheOrder() {
        page(2, order(IRON, 0, 500), GOLD);
        OreOrderPage first = new OreOrderPage(world, PORT);
        first.tick();
        OreOrderPage page = new OreOrderPage(world, PORT);
        page.tick();
        hear(null);
        assertNull(page.action(), "That was the answer to the first page");
        hear(order(IRON, 0, 500));
        page.action().run().run();
        assertEquals(500, last().wants().getFirst().want());
    }

    /** From the page to the map, on to a new page of the same port, a change there, and back. */
    @Test
    void anOrderChangedOnAnotherPageIsShownWhenThePlayerComesBack() {
        OreOrderPage page = page(1, order(IRON, 0, 64));
        assertTrue(has(page, "want/" + IRON + "/value"));
        page.opened(null);
        assertTrue(page.action().lock() != null, "It is not known yet whether the order is still the same");
        page.tick();
        hear(order(IRON, 0, 500));
        click(page, "want/" + IRON + "/more");
        page.action().run().run();
        assertEquals(564, last().wants().getFirst().want());
    }

    @Test
    void manyKindsStayInTheirPlace() {
        OreOrderPage page = page(3, null, IRON, GOLD, COAL);
        MenuChecks.page(ToolPageTest.parts(page).all());
        for (String kind : List.of(IRON, GOLD, COAL)) {
            assertTrue(has(page, "want/" + kind + "/value"));
        }
    }
}
