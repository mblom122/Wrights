package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.wrights.logistics.ChestFilter;
import com.wrights.logistics.ChestRole;
import com.wrights.logistics.StorageBoard;
import com.wrights.network.StoragePayloads;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StoragePageTest {
    private static final ResourceKey<Level> OVERWORLD = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse("minecraft:overworld"));
    private static final GlobalPos PORT = GlobalPos.of(OVERWORLD, new BlockPos(0, 64, 0));
    private static final ResourceLocation BARREL = ResourceLocation.parse("minecraft:barrel");
    private static final ResourceLocation IRON = ResourceLocation.parse("minecraft:iron_ingot");
    private static final ResourceLocation COAL = ResourceLocation.parse("minecraft:coal");

    private final List<CustomPacketPayload> sent = new ArrayList<>();
    private final List<GlobalPos> shown = new ArrayList<>();
    private Component tagLock;
    private boolean tagging;
    private long now;
    private int step;
    private StoragePage page;

    private final StoragePage.World world = new StoragePage.World() {
        @Override
        public String itemName(ResourceLocation item) {
            return item.getPath().replace('_', ' ');
        }

        @Override
        public String blockName(ResourceLocation block) {
            return block.getPath();
        }

        @Override
        public Component tagLock() {
            return tagLock;
        }

        @Override
        public void tagTool() {
            tagging = true;
        }

        @Override
        public Component show(GlobalPos chest) {
            shown.add(chest);
            return null;
        }

        @Override
        public long now() {
            return now;
        }

        @Override
        public int step() {
            return step;
        }

        @Override
        public String say(String key, Object... args) {
            return key.substring(key.lastIndexOf('.') + 1) + java.util.Arrays.toString(args);
        }

        @Override
        public java.util.Set<ResourceLocation> tagItems(ResourceLocation tag) {
            return tag.equals(INGOTS) ? java.util.Set.of(IRON, GOLD, COPPER) : java.util.Set.of();
        }

        @Override
        public List<com.wrights.logistics.TagChoices.Choice> tagsOf(ResourceLocation item) {
            return tagItems(INGOTS).contains(item) ? List.of(new com.wrights.logistics.TagChoices.Choice(INGOTS, 3)) : List.of();
        }
    };

    private static final ResourceLocation INGOTS = ResourceLocation.parse("c:ingots");
    private static final ResourceLocation GOLD = ResourceLocation.parse("minecraft:gold_ingot");
    private static final ResourceLocation COPPER = ResourceLocation.parse("minecraft:copper_ingot");

    /** A net with one chest whose rules are these, picked, with its rule list open. */
    private void ruling(ChestFilter.Rule... rules) {
        StoragePage.hear(view(List.of(row(1, ChestRole.STORAGE, ChestFilter.rules(List.of(rules)))), someTotals(), List.of()));
        if (!has("chests")) {
            part("chest/" + id(1)).click().run();
            part("rules").click().run();
        }
    }

    @Test
    void thePickedChestSaysItsRulesInPlainWordsAndOpensTheList() {
        StoragePage.hear(view(List.of(row(1, ChestRole.STORAGE, ChestFilter.rules(List.of(ChestFilter.Rule.not(GOLD), ChestFilter.Rule.takeTag(INGOTS))))), someTotals(), List.of()));
        part("chest/" + id(1)).click().run();
        var plain = (net.minecraft.network.chat.contents.TranslatableContents) page.plain(
                ChestFilter.rules(List.of(ChestFilter.Rule.not(GOLD), ChestFilter.Rule.takeTag(INGOTS)))).getContents();
        assertEquals("menu.wrights.rule_sum_only_but", plain.getKey());
        assertEquals(List.of("rule_all[ingots]", "gold ingot"), List.of(plain.getArgs()));
        assertEquals("menu.wrights.rule_sum_all_but", ((net.minecraft.network.chat.contents.TranslatableContents) page.plain(
                ChestFilter.rules(List.of(ChestFilter.Rule.not(GOLD)))).getContents()).getKey());
        assertEquals("menu.wrights.rule_sum_nothing", ((net.minecraft.network.chat.contents.TranslatableContents) page.plain(ChestFilter.rules(List.of())).getContents()).getKey());
        assertFalse(has("rule/" + GOLD));
        part("rules").click().run();
        MenuChecks.page(parts().all());
        assertTrue(has("rule/" + GOLD) && has("rule/#" + INGOTS) && !has("chest/" + id(1)), "the rules stand where the chests stood");
        part("chests").click().run();
        assertTrue(has("chest/" + id(1)) && !has("rule/" + GOLD));
        // A chest that only remembers has no rules to show.
        StoragePage.hear(view(someRows(), someTotals(), List.of()));
        part("chest/" + id(2)).click().run();
        assertFalse(has("rules"));
    }

    @Test
    void eachRuleCanBeFlippedMovedAndRemovedAndTheEndsCannotMoveFurther() {
        ruling(ChestFilter.Rule.not(GOLD), ChestFilter.Rule.takeTag(INGOTS), ChestFilter.Rule.take(COAL));
        MenuChecks.page(parts().all());
        part("flip/" + GOLD).click().run();
        part("down/" + GOLD).click().run();
        part("up/" + COAL).click().run();
        part("drop/#" + INGOTS).click().run();
        assertEquals(List.of(StoragePayloads.RuleEdit.flip(at(1), 0), StoragePayloads.RuleEdit.move(at(1), 0, 1), StoragePayloads.RuleEdit.move(at(1), 2, 1),
                StoragePayloads.RuleEdit.remove(at(1), 1)), sent);
        assertTrue(part("up/" + GOLD).locked() && part("down/" + COAL).locked());
        assertFalse(part("down/" + GOLD).locked() || part("up/" + COAL).locked());
    }

    @Test
    void aRuleThatIsNeverReachedSaysSo() {
        ruling(ChestFilter.Rule.takeTag(INGOTS), ChestFilter.Rule.not(GOLD), ChestFilter.Rule.take(COAL));
        assertEquals("menu.wrights.rule_never", ((net.minecraft.network.chat.contents.TranslatableContents) part("rule/" + GOLD).tip().getContents()).getKey());
        assertEquals("menu.wrights.rule_take_tip", ((net.minecraft.network.chat.contents.TranslatableContents) part("rule/" + COAL).tip().getContents()).getKey());
    }

    @Test
    void aPickedItemRuleOffersItsTagsAndAClickMakesItTheTag() {
        ruling(ChestFilter.Rule.take(COAL), ChestFilter.Rule.take(IRON));
        assertFalse(has("tag/" + INGOTS));
        part("rule/" + COAL).click().run();
        assertFalse(has("tag/" + INGOTS), "coal is in no tag here");
        part("rule/" + IRON).click().run();
        MenuChecks.page(parts().all());
        part("tag/" + INGOTS).click().run();
        assertEquals(List.of(StoragePayloads.RuleEdit.toTag(at(1), 1, INGOTS)), sent);
    }

    @Test
    void aClickInTheGridAddsATakeRuleOrWithNotThisANotRuleAtTheTop() {
        ruling(ChestFilter.Rule.takeTag(INGOTS));
        // Coal has no rule: a click adds one. Iron is lit by the tag, and a click gives it a rule of its own all the same.
        part("total/" + COAL).click().run();
        assertEquals(List.of(new StoragePayloads.PageToggle(at(1), COAL)), sent);
        sent.clear();
        part("notting").click().run();
        part("total/" + GOLD).click().run();
        assertEquals(List.of(StoragePayloads.RuleEdit.notThis(at(1), GOLD)), sent);
        sent.clear();
        // An item with a rule of its own loses it, whatever the button says.
        ruling(ChestFilter.Rule.not(GOLD), ChestFilter.Rule.takeTag(INGOTS));
        part("total/" + GOLD).click().run();
        assertEquals(List.of(new StoragePayloads.PageToggle(at(1), GOLD)), sent);
    }


    @BeforeEach
    void fresh() {
        StoragePage.forget();
        sent.clear();
        shown.clear();
        tagLock = null;
        tagging = false;
        now = 50_000;
        step = 1;
        page = new StoragePage(sent::add, world, PORT);
    }

    private static GlobalPos at(int x) {
        return GlobalPos.of(OVERWORLD, new BlockPos(x, 64, 5));
    }

    private static StorageBoard.Row row(int x, ChestRole role, ChestFilter filter) {
        return new StorageBoard.Row(at(x), role, filter, 0, x == 1 ? "Metals" : "", BARREL, 20, 27, true);
    }

    private static StoragePayloads.PageView view(List<StorageBoard.Row> rows, List<StorageBoard.Total> totals, List<StorageBoard.Stuck> stuck) {
        return new StoragePayloads.PageView(Optional.of(PORT), false, List.of(PORT), rows, 1, 4, totals, 0, 1, stuck);
    }

    private static List<StorageBoard.Row> someRows() {
        return List.of(row(1, ChestRole.STORAGE, ChestFilter.pick(List.of(IRON), List.of())), row(2, ChestRole.STORAGE, ChestFilter.remember(List.of(COAL))),
                row(3, ChestRole.DUMP, ChestFilter.any()), row(4, ChestRole.REQUEST, ChestFilter.request(java.util.Map.of(COAL, 64))),
                row(5, ChestRole.SUPPLY, ChestFilter.any()));
    }

    private static List<StorageBoard.Total> someTotals() {
        return List.of(new StorageBoard.Total(COAL, 4000), new StorageBoard.Total(IRON, 21), new StorageBoard.Total(ResourceLocation.parse("minecraft:gold_ingot"), 9));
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

    private static String id(int x) {
        return at(x).pos().toShortString();
    }

    @Test
    void fitsWhileAskingWithNothingAndWithMoreThanFitsOnTheScreen() {
        MenuChecks.page(parts().all());
        StoragePage.hear(view(List.of(), List.of(), List.of()));
        MenuChecks.page(parts().all());
        List<StorageBoard.Row> rows = new ArrayList<>();
        List<StorageBoard.Total> totals = new ArrayList<>();
        for (int i = 0; i < 60; i++) {
            rows.add(row(i, ChestRole.values()[i % 4], ChestFilter.any()));
        }
        for (int i = 0; i < StorageBoard.TOTALS_PER_PAGE; i++) {
            totals.add(new StorageBoard.Total(ResourceLocation.parse("minecraft:item_" + i), 1000 - i));
        }
        StoragePage.hear(new StoragePayloads.PageView(Optional.of(PORT), true, List.of(PORT, at(900)), rows, 2, 6, totals, 0, 1,
                List.of(new StorageBoard.Stuck(COAL, 128), new StorageBoard.Stuck(IRON, 3))));
        MenuChecks.page(parts().all());
        for (int x : new int[] {0, 1, 2, 3}) {
            part("chest/" + id(x)).click().run();
            MenuChecks.page(parts().all());
        }
        part("priority").click().run();
        MenuChecks.page(parts().all());
    }

    @Test
    void itAsksWhenItOpensAndThenOnceASecondForEveryPageOfTotals() {
        page.tick();
        assertEquals(List.of(new StoragePayloads.PageAsk(Optional.of(PORT), false, 0)), sent);
        for (int i = 0; i < StoragePage.ASK_TICKS - 1; i++) {
            page.tick();
        }
        assertEquals(1, sent.size(), "asked again within the second");
        StoragePage.hear(new StoragePayloads.PageView(Optional.of(PORT), false, List.of(PORT), someRows(), 0, 0, someTotals(), 0, 3, List.of()));
        page.tick();
        assertEquals(List.of(new StoragePayloads.PageAsk(Optional.of(PORT), false, 0), new StoragePayloads.PageAsk(Optional.of(PORT), false, 1),
                new StoragePayloads.PageAsk(Optional.of(PORT), false, 2)), sent.subList(1, sent.size()));
    }

    @Test
    void fromTheMenuTheServerPicksTheNetAndThePageKeepsToIt() {
        page = new StoragePage(sent::add, world, null);
        page.tick();
        assertEquals(List.of(new StoragePayloads.PageAsk(Optional.empty(), true, 0)), sent);
        StoragePage.hear(view(someRows(), someTotals(), List.of()));
        assertTrue(has("chest/" + id(1)));
        for (int i = 0; i < StoragePage.ASK_TICKS; i++) {
            page.tick();
        }
        assertEquals(new StoragePayloads.PageAsk(Optional.of(PORT), false, 0), sent.getLast());
    }

    @Test
    void anAnswerForAnotherNetIsNotShown() {
        StoragePage.hear(new StoragePayloads.PageView(Optional.empty(), true, List.of(PORT), someRows(), 0, 0, someTotals(), 0, 1, List.of()));
        assertFalse(has("chest/" + id(1)));
        assertFalse(has("tag"));
    }

    @Test
    void pagesOfTotalsAreJoinedAndSearchedByNameOrId() {
        StoragePage.hear(new StoragePayloads.PageView(Optional.of(PORT), false, List.of(PORT), someRows(), 0, 0, someTotals(), 0, 2, List.of()));
        StoragePage.hear(new StoragePayloads.PageView(Optional.of(PORT), false, List.of(PORT), someRows(), 0, 0,
                List.of(new StorageBoard.Total(ResourceLocation.parse("minecraft:dirt"), 2)), 1, 2, List.of()));
        assertEquals(4, page.found().size());
        assertEquals(COAL, page.found().getFirst().item());
        assertTrue(has("total/minecraft:dirt"));
        // The net shrank to one page: what came on the second is gone.
        StoragePage.hear(view(someRows(), someTotals(), List.of()));
        assertEquals(3, page.found().size());
    }

    @Test
    void aChestIsPickedShownAndItsTagRemovedOnlyOnTheSecondClick() {
        StoragePage.hear(view(someRows(), someTotals(), List.of()));
        assertFalse(has("remove"), "nothing is picked yet");
        part("show/" + id(3)).click().run();
        assertEquals(List.of(at(3)), shown);
        part("chest/" + id(3)).click().run();
        part("show").click().run();
        assertEquals(List.of(at(3), at(3)), shown);
        part("remove").click().run();
        assertEquals(List.of(), sent, "one click removed the tag");
        now += 5000;
        part("remove").click().run();
        assertEquals(List.of(), sent, "a click long after the first one removed the tag");
        part("remove").click().run();
        assertEquals(List.of(new StoragePayloads.PageSet(at(3), StoragePayloads.PageSet.REMOVE, 0)), sent);
        assertFalse(has("remove"), "the removed chest is still picked");
    }

    @Test
    void onlyAStorageChestHasTheTakesChoice() {
        StoragePage.hear(view(someRows(), someTotals(), List.of()));
        part("chest/" + id(3)).click().run();
        assertFalse(has("takes/0"));
        part("chest/" + id(2)).click().run();
        part("takes/2").click().run();
        part("takes/1").click().run();
        assertEquals(List.of(StoragePayloads.PageSet.mode(at(2), ChestFilter.Mode.ANY), StoragePayloads.PageSet.mode(at(2), ChestFilter.Mode.PICK)), sent);
    }

    @Test
    void theGridAddsAndDropsItemsOnlyForAChestThatTakesPickedItems() {
        StoragePage.hear(view(someRows(), someTotals(), List.of()));
        assertNull(part("total/" + COAL).click(), "no chest is picked");
        part("chest/" + id(2)).click().run();
        assertNull(part("total/" + COAL).click(), "a chest that remembers is not changed from the grid");
        part("chest/" + id(1)).click().run();
        part("total/" + COAL).click().run();
        part("total/" + IRON).click().run();
        assertEquals(List.of(new StoragePayloads.PageToggle(at(1), COAL), new StoragePayloads.PageToggle(at(1), IRON)), sent);
    }

    @Test
    void aRequestChestKeepsWhatIsClickedInTheGridAndMinusAndPlusSetHowMany() {
        ResourceLocation gold = ResourceLocation.parse("minecraft:gold_ingot");
        var wanted = new java.util.LinkedHashMap<ResourceLocation, Integer>();
        wanted.put(COAL, 64);
        wanted.put(IRON, 10);
        StoragePage.hear(view(List.of(row(4, ChestRole.REQUEST, ChestFilter.request(wanted)), row(6, ChestRole.REQUEST, ChestFilter.request(java.util.Map.of())),
                row(3, ChestRole.DUMP, ChestFilter.any())), someTotals(), List.of()));
        part("chest/" + id(3)).click().run();
        assertFalse(has("want") || has("more"), "a dump chest keeps no counts");
        // A chest that keeps nothing yet has no line to change until an item is clicked.
        part("chest/" + id(6)).click().run();
        assertFalse(has("want") || has("fewer") || has("more"));
        part("total/" + gold).click().run();
        assertEquals(List.of(new StoragePayloads.PageWant(at(6), gold, StoragePage.WANT_START)), sent);
        sent.clear();
        // The first line is the one shown; minus and plus move it by one, or by sixteen with Shift.
        part("chest/" + id(4)).click().run();
        MenuChecks.page(parts().all());
        part("more").click().run();
        part("fewer").click().run();
        step = 16;
        part("more").click().run();
        assertEquals(List.of(new StoragePayloads.PageWant(at(4), COAL, 65), new StoragePayloads.PageWant(at(4), COAL, 63), new StoragePayloads.PageWant(at(4), COAL, 80)), sent);
        sent.clear();
        // Clicking a kept item in the grid, or the line itself, picks the line; nothing is sent for that.
        part("total/" + IRON).click().run();
        assertEquals(List.of(), sent);
        part("fewer").click().run();
        assertEquals(List.of(new StoragePayloads.PageWant(at(4), IRON, 0)), sent, "below zero is zero, which takes the line away");
        part("want").click().run();
        sent.clear();
        part("more").click().run();
        assertEquals(List.of(new StoragePayloads.PageWant(at(4), COAL, 80)), sent);
    }

    @Test
    void theTagOfOneOfTheModsOwnChestsCannotBeRemovedFromThePage() {
        var own = new StorageBoard.Row(at(7), ChestRole.DUMP, ChestFilter.any(), 0, "", ResourceLocation.parse("wrights:dump_chest"), 0, 27, true);
        StoragePage.hear(view(List.of(own, row(3, ChestRole.DUMP, ChestFilter.any())), someTotals(), List.of()));
        part("chest/" + id(7)).click().run();
        org.junit.jupiter.api.Assertions.assertTrue(part("remove").locked(), "Remove tag is open for a chest whose role is built in");
        part("chest/" + id(3)).click().run();
        assertFalse(part("remove").locked());
    }

    @Test
    void priorityShowsEachNumberWithMinusAndPlus() {
        StoragePage.hear(view(someRows(), someTotals(), List.of()));
        assertFalse(has("higher/" + id(1)));
        part("priority").click().run();
        assertFalse(has("show/" + id(1)));
        part("higher/" + id(1)).click().run();
        part("lower/" + id(3)).click().run();
        assertEquals(List.of(new StoragePayloads.PageSet(at(1), StoragePayloads.PageSet.PRIORITY, 1), new StoragePayloads.PageSet(at(3), StoragePayloads.PageSet.PRIORITY, -1)), sent);
    }

    @Test
    void taggingNeedsTheControllerAndTakesUpTheTool() {
        StoragePage.hear(view(someRows(), someTotals(), List.of()));
        tagLock = Component.literal("Controller needed");
        assertTrue(part("tag").locked());
        assertFalse(tagging);
        tagLock = null;
        part("tag").click().run();
        assertTrue(tagging);
    }

    @Test
    void aChestIsCalledByItsNameOrElseByItsBlock() {
        assertEquals("Metals", page.rowName(row(1, ChestRole.STORAGE, ChestFilter.any())));
        assertEquals("barrel", page.rowName(row(2, ChestRole.STORAGE, ChestFilter.any())));
        assertEquals("12, 64, 5", StoragePage.coords(at(12)));
    }

    @Test
    void theNextNetIsOfferedOnlyWhenThereIsMoreThanOne() {
        StoragePage.hear(view(someRows(), someTotals(), List.of()));
        assertFalse(has("net"));
        StoragePage.hear(new StoragePayloads.PageView(Optional.of(PORT), true, List.of(PORT), someRows(), 0, 0, someTotals(), 0, 1, List.of()));
        part("net").click().run();
        page.tick();
        assertEquals(new StoragePayloads.PageAsk(Optional.empty(), false, 0), sent.getLast());
        assertNotNull(parts());
    }

    @Test
    void countsAreShortInTheGrid() {
        assertEquals("0", StoragePage.shortCount(0));
        assertEquals("999", StoragePage.shortCount(999));
        assertEquals("1.0k", StoragePage.shortCount(1000));
        assertEquals("1.9k", StoragePage.shortCount(1999));
        assertEquals("12k", StoragePage.shortCount(12_999));
        assertEquals("999k", StoragePage.shortCount(999_999));
        assertEquals("1.0M", StoragePage.shortCount(1_000_000));
        assertEquals("2.5M", StoragePage.shortCount(2_560_000));
    }

    private static StoragePayloads.PageView digitalView(boolean on, int priority, boolean reachable, List<StorageBoard.Row> rows) {
        return digitalView(on, priority, reachable, true, rows);
    }

    private static StoragePayloads.PageView digitalView(boolean on, int priority, boolean reachable, boolean ticked, List<StorageBoard.Row> rows) {
        return new StoragePayloads.PageView(Optional.of(PORT), false, List.of(PORT), rows, 0, 4, List.of(), 0, 1, List.of(),
                Optional.of(new StorageBoard.Digital(at(40), ResourceLocation.parse("ae2:wireless_access_point"), on, priority, reachable, ticked)));
    }

    /** Whether the port may use digital storage at all is ticked in the hangar, and the switch here says so. */
    @Test
    void carryingToDigitalStorageIsLockedWhileThePortDoesNotUseIt() {
        for (boolean on : new boolean[] {false, true}) {
            StoragePage.hear(digitalView(on, -99, true, false, someRows()));
            MenuChecks.page(parts().all());
            assertTrue(part("digital/switch").locked(), "The switch can be clicked");
            assertFalse(has("digital/higher"), "It has a priority");
            StoragePage.hear(digitalView(on, -99, true, someRows()));
            assertFalse(part("digital/switch").locked(), "The switch is locked");
        }
    }

    /** The server leaves out what a machine takes bit by bit: with nothing else without a place, the page shows no red line at all. */
    @Test
    void aNetWhereEverythingHasAPlaceShowsNoRedLine() {
        StoragePage.hear(view(someRows(), someTotals(), List.of()));
        assertEquals(0, parts().all().stream().filter(part -> part.area().y() == 234).count(), "A red line with nothing to tell of");
        StoragePage.hear(view(someRows(), someTotals(), List.of(new StorageBoard.Stuck(GOLD, 5))));
        assertEquals(1, parts().all().stream().filter(part -> part.area().y() == 234).count(), "No line for what nothing takes");
    }

    @Test
    void aChestWithWorkNobodyDoesSaysWhyOnThePage() {
        try {
            StoragePage.hear(view(someRows(), someTotals(), List.of()));
            assertEquals(0, parts().all().stream().filter(part -> part.area().y() == 234).count(), "A line at the bottom with nothing to tell of");
            // The Dump chest waits because the port is empty, and a Request chest because the wrights are busy.
            StorageTool.hearWaits(List.of(new StoragePayloads.WaitView(at(4), com.wrights.logistics.WaitReason.BUSY, Optional.empty()),
                    new StoragePayloads.WaitView(at(3), com.wrights.logistics.WaitReason.NO_WRIGHTS, Optional.empty())));
            StoragePage.hear(view(someRows(), someTotals(), List.of()));
            MenuChecks.page(parts().all());
            assertEquals(1, parts().all().stream().filter(part -> part.area().y() == 234).count(), "No line at the bottom for a chest that waits");
            assertEquals(com.wrights.logistics.WaitReason.NO_WRIGHTS, StorageTool.waiting(at(3)).reason());
            assertEquals(null, StorageTool.waiting(at(1)));
            // What nothing takes is told of first, as before.
            StoragePage.hear(view(someRows(), someTotals(), List.of(new StorageBoard.Stuck(GOLD, 5))));
            assertEquals(1, parts().all().stream().filter(part -> part.area().y() == 234).count(), "Two lines at the bottom");
            StorageTool.hearWaits(List.of());
            StoragePage.hear(view(someRows(), someTotals(), List.of()));
            assertEquals(0, parts().all().stream().filter(part -> part.area().y() == 234).count(), "The line stays with nothing waiting");
        } finally {
            StorageTool.hearWaits(List.of());
        }
    }

    @Test
    void whatWaitsAtThePortIsARedLineWithAButtonToTakeIt() {
        StoragePage.hear(view(someRows(), someTotals(), List.of()));
        assertFalse(has("held/take"), "A port with nothing waiting shows the button");

        var waiting = List.of(new StorageBoard.Stuck(IRON, 12), new StorageBoard.Stuck(COAL, 3));
        StoragePage.hear(new StoragePayloads.PageView(Optional.of(PORT), false, List.of(PORT), someRows(), 0, 4, someTotals(), 0, 1,
                List.of(new StorageBoard.Stuck(GOLD, 5)), Optional.empty(), waiting));
        MenuChecks.page(parts().all());
        assertTrue(has("held/take"), "No button to take what waits at the port");
        part("held/take").click().run();
        assertEquals(new StoragePayloads.PageHeld(PORT), sent.getLast());
        // Both would stand in the same place: what waits at the port is shown, and the Dump chests' line comes back after it.
        assertEquals(1, parts().all().stream().filter(part -> part.area().y() == 234).count(), "Two red lines are laid out in one place");
        assertEquals(298, parts().all().stream().filter(part -> part.area().y() == 234).findFirst().orElseThrow().area().w(), "The line shown is not the one about the port");
        StoragePage.hear(view(someRows(), someTotals(), List.of(new StorageBoard.Stuck(GOLD, 5))));
        assertFalse(has("held/take"), "The button stays when nothing waits");
        assertEquals(340, parts().all().stream().filter(part -> part.area().y() == 234).findFirst().orElseThrow().area().w(), "The Dump chests' line did not come back");

        // The personal net has no port, and so nothing waits at it.
        StoragePage.hear(new StoragePayloads.PageView(Optional.empty(), true, List.of(PORT), someRows(), 0, 0, someTotals(), 0, 1, List.of(), Optional.empty(), waiting));
        assertFalse(has("held/take"), "The personal net shows the button");

        // What waits at another of the player's ports is told of too, and the button takes it there.
        for (Optional<GlobalPos> shown : List.of(Optional.of(PORT))) {
            GlobalPos other = GlobalPos.of(PORT.dimension(), PORT.pos().offset(40, 0, 0));
            StoragePage.hear(new StoragePayloads.PageView(shown, shown.isEmpty(), List.of(PORT), someRows(), 0, 0, someTotals(), 0, 1,
                    List.of(new StorageBoard.Stuck(GOLD, 5)), Optional.empty(), waiting, Optional.of(other), 1, 0));
            MenuChecks.page(parts().all());
            part("held/take").click().run();
            assertEquals(new StoragePayloads.PageHeld(other), sent.getLast());
            assertEquals(1, parts().all().stream().filter(part -> part.area().y() == 234).count(), "Two red lines are laid out in one place");
        }
    }

    @Test
    void theHeadingSaysThatThePortSharesItsChests() {
        for (int sharing : new int[] {0, 1, 3}) {
            StoragePage.hear(new StoragePayloads.PageView(Optional.of(PORT), false, List.of(PORT), someRows(), 0, 0, someTotals(), 0, 1, List.of(), Optional.empty(),
                    List.of(), Optional.empty(), 0, sharing));
            MenuChecks.page(parts().all());
            var tip = parts().all().stream().filter(part -> part.area().y() == 38).findFirst().orElseThrow().tip();
            assertEquals(sharing == 0 ? null : sharing == 1 ? "menu.wrights.storage_shares_one" : "menu.wrights.storage_shares",
                    tip == null ? null : ((net.minecraft.network.chat.contents.TranslatableContents) tip.getContents()).getKey());
        }
    }

    @Test
    void theDigitalNetworkIsTheFirstRowWithASwitchAndAPriorityWhileItIsOn() {
        StoragePage.hear(view(someRows(), someTotals(), List.of()));
        assertFalse(has("digital"), "A net without a network shows a network row");

        // Off: the row and its switch, and no priority to set.
        StoragePage.hear(digitalView(false, -99, true, someRows()));
        MenuChecks.page(parts().all());
        assertTrue(has("digital") && has("digital/switch") && !has("digital/lower") && !has("digital/higher"));
        assertTrue(part("digital").area().y() < part("chest/" + id(1)).area().y(), "The network is not above the chests");
        part("digital/switch").click().run();
        assertEquals(new StoragePayloads.PageDigital(PORT, StoragePayloads.PageDigital.SWITCH, 1), sent.getLast());

        // On: the switch turns it off, and minus and plus change its priority by one.
        StoragePage.hear(digitalView(true, -99, true, someRows()));
        MenuChecks.page(parts().all());
        part("digital/switch").click().run();
        assertEquals(new StoragePayloads.PageDigital(PORT, StoragePayloads.PageDigital.SWITCH, 0), sent.getLast());
        part("digital/higher").click().run();
        assertEquals(new StoragePayloads.PageDigital(PORT, StoragePayloads.PageDigital.PRIORITY, -98), sent.getLast());
        part("digital/lower").click().run();
        assertEquals(new StoragePayloads.PageDigital(PORT, StoragePayloads.PageDigital.PRIORITY, -100), sent.getLast());

        // With no chests tagged yet, the network row is there alone, and fits when it is out of reach too.
        StoragePage.hear(digitalView(true, 5, false, List.of()));
        MenuChecks.page(parts().all());
        assertTrue(has("digital") && has("digital/switch"));
    }
}
