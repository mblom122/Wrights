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
    private boolean digitalMod;
    private final List<String> opened = new ArrayList<>();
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
        public boolean digitalMod() {
            return digitalMod;
        }

        @Override
        public void open(String page) {
            opened.add(page);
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
        assertTrue(has("line/" + GOLD) && has("line/#" + INGOTS), "the panel does not show the rules");
        MenuChecks.page(parts().all());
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

    /** Opens the items to pick from with a button of the chosen chest's panel. */
    private void picking(String button) {
        part(button).click().run();
        MenuChecks.page(parts().all());
        assertTrue(has("done"), "no way back");
    }

    @Test
    void aClickOnAnItemAddsATakeRuleOrANotRuleAtTheTop() {
        ruling(ChestFilter.Rule.takeTag(INGOTS));
        picking("add");
        // Coal has no rule: a click adds one. Iron is lit by the tag, and a click gives it a rule of its own all the same.
        part("total/" + COAL).click().run();
        assertEquals(List.of(new StoragePayloads.PageToggle(at(1), COAL)), sent);
        sent.clear();
        part("notting").click().run();
        part("total/" + GOLD).click().run();
        assertEquals(List.of(StoragePayloads.RuleEdit.notThis(at(1), GOLD)), sent);
        sent.clear();
        // An item with a rule of its own loses it, whatever the button says.
        StoragePage.hear(view(List.of(row(1, ChestRole.STORAGE, ChestFilter.rules(List.of(ChestFilter.Rule.not(GOLD), ChestFilter.Rule.takeTag(INGOTS))))), someTotals(), List.of()));
        part("total/" + GOLD).click().run();
        assertEquals(List.of(new StoragePayloads.PageToggle(at(1), GOLD)), sent);
        part("done").click().run();
        assertTrue(has("chests"), "the rules that were open are gone");
    }

    @Test
    void anItemTagIsPickedThroughAnItemThatHasIt() {
        StoragePage.hear(view(someRows(), someTotals(), List.of()));
        part("chest/" + id(1)).click().run();
        picking("add_tag");
        part("total/" + COAL).click().run();
        MenuChecks.page(parts().all());
        assertFalse(has("tag/" + INGOTS), "coal is in no tag here");
        part("done").click().run();
        part("total/" + IRON).click().run();
        MenuChecks.page(parts().all());
        part("tag/" + INGOTS).click().run();
        assertEquals(List.of(StoragePayloads.RuleEdit.add(at(1), ChestFilter.Rule.takeTag(INGOTS))), sent);
        sent.clear();
        picking("add_tag");
        part("notting").click().run();
        part("total/" + IRON).click().run();
        part("tag/" + INGOTS).click().run();
        assertEquals(List.of(StoragePayloads.RuleEdit.notTag(at(1), INGOTS)), sent);
        assertTrue(has("chest/" + id(1)), "a picked tag does not lead back to the chests");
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
        for (String tab : List.of("items", "problems", "chests")) {
            part("tab/" + tab).click().run();
            MenuChecks.page(parts().all());
        }
    }

    @Test
    void itAsksOnceASecondAndForEveryPageOfItemsOnlyWhereTheyAreShown() {
        page.tick();
        assertEquals(List.of(new StoragePayloads.PageAsk(Optional.of(PORT), false, 0)), sent);
        for (int i = 0; i < StoragePage.ASK_TICKS - 1; i++) {
            page.tick();
        }
        assertEquals(1, sent.size(), "asked again within the second");
        StoragePage.hear(new StoragePayloads.PageView(Optional.of(PORT), false, List.of(PORT), someRows(), 0, 0, someTotals(), 0, 3, List.of()));
        page.tick();
        assertEquals(List.of(new StoragePayloads.PageAsk(Optional.of(PORT), false, 0)), sent.subList(1, sent.size()));
        sent.clear();
        part("tab/items").click().run();
        page.tick();
        assertEquals(List.of(new StoragePayloads.DigitalAsk(0), new StoragePayloads.PageAsk(Optional.of(PORT), false, 0), new StoragePayloads.PageAsk(Optional.of(PORT), false, 1),
                new StoragePayloads.PageAsk(Optional.of(PORT), false, 2)), sent);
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
        assertFalse(has("net_name"));
    }

    @Test
    void pagesOfTotalsAreJoinedAndSearchedByNameOrId() {
        StoragePage.hear(new StoragePayloads.PageView(Optional.of(PORT), false, List.of(PORT), someRows(), 0, 0, someTotals(), 0, 2, List.of()));
        StoragePage.hear(new StoragePayloads.PageView(Optional.of(PORT), false, List.of(PORT), someRows(), 0, 0,
                List.of(new StorageBoard.Total(ResourceLocation.parse("minecraft:dirt"), 2)), 1, 2, List.of()));
        assertEquals(4, page.found().size());
        assertEquals(COAL, page.found().getFirst().item());
        part("tab/items").click().run();
        MenuChecks.page(parts().all());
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
    void itemsAreOnlyPickedForAChestThatIsChosen() {
        StoragePage.hear(view(someRows(), someTotals(), List.of()));
        part("tab/items").click().run();
        assertNull(part("total/" + COAL).click(), "no chest is picked");
        part("tab/chests").click().run();
        part("chest/" + id(3)).click().run();
        assertFalse(has("add") || has("add_tag"), "a dump chest has a filter");
        // A chest that remembers gets a list of rules first.
        part("chest/" + id(2)).click().run();
        part("add").click().run();
        assertEquals(List.of(StoragePayloads.PageSet.mode(at(2), ChestFilter.Mode.PICK)), sent);
        part("done").click().run();
        sent.clear();
        part("chest/" + id(1)).click().run();
        part("add").click().run();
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
        // A chest that keeps nothing yet has no line to change until an item is clicked.
        part("chest/" + id(6)).click().run();
        assertFalse(parts().all().stream().anyMatch(part -> part.id().startsWith("want/")));
        picking("add");
        part("total/" + gold).click().run();
        assertEquals(List.of(new StoragePayloads.PageWant(at(6), gold, StoragePage.WANT_START)), sent);
        sent.clear();
        part("done").click().run();
        // Each line has its own minus and plus, which move it by one, or by sixteen with Shift.
        part("chest/" + id(4)).click().run();
        MenuChecks.page(parts().all());
        part("more/" + COAL).click().run();
        part("fewer/" + COAL).click().run();
        step = 16;
        part("more/" + COAL).click().run();
        part("fewer/" + IRON).click().run();
        assertEquals(List.of(new StoragePayloads.PageWant(at(4), COAL, 65), new StoragePayloads.PageWant(at(4), COAL, 63), new StoragePayloads.PageWant(at(4), COAL, 80),
                new StoragePayloads.PageWant(at(4), IRON, 0)), sent, "below zero is zero, which takes the line away");
        sent.clear();
        // An item it keeps already is dropped by a click.
        picking("add");
        part("total/" + IRON).click().run();
        assertEquals(List.of(new StoragePayloads.PageWant(at(4), IRON, 0)), sent);
    }

    @Test
    void theRoleIsChangedByAClickAndMachineIsOnlyOfferedForAMachine() {
        StoragePage.hear(view(List.of(row(3, ChestRole.DUMP, ChestFilter.any()), row(5, ChestRole.SUPPLY, ChestFilter.any()).looks(-1, null, true)), someTotals(), List.of()));
        part("chest/" + id(3)).click().run();
        assertFalse(has("role/machine"));
        assertNull(part("role/dump").click(), "the role it has can be clicked");
        part("role/request").click().run();
        part("chest/" + id(5)).click().run();
        MenuChecks.page(parts().all());
        part("role/machine").click().run();
        assertEquals(List.of(StoragePayloads.PageSet.role(at(3), ChestRole.REQUEST), StoragePayloads.PageSet.role(at(5), ChestRole.MACHINE)), sent);
    }

    @Test
    void theFiveRolesOfAMachineHaveRoomForTheirWordsWithEveryOneOfThem() {
        for (ChestRole role : ChestRole.values()) {
            StoragePage.hear(view(List.of(row(5, role, ChestFilter.any()).looks(-1, null, true)), someTotals(), List.of()));
            part("chest/" + id(5)).click().run();
            MenuChecks.page(parts().all());
            for (ChestRole each : ChestRole.values()) {
                assertTrue(part("role/" + each.id()).area().h() >= 12, "too low for the word of " + each);
            }
        }
    }

    @Test
    void theLabelsColourAndPictureAreSetFromThePage() {
        StoragePage.hear(view(someRows(), someTotals(), List.of()));
        part("chest/" + id(1)).click().run();
        part("color/14").click().run();
        part("color/-1").click().run();
        picking("icon");
        part("total/" + GOLD).click().run();
        assertTrue(has("chest/" + id(1)), "a picked picture does not lead back to the chests");
        picking("icon");
        part("no_icon").click().run();
        assertEquals(List.of(StoragePayloads.LabelSet.color(at(1), 14), StoragePayloads.LabelSet.color(at(1), -1), StoragePayloads.LabelSet.icon(at(1), GOLD),
                StoragePayloads.LabelSet.icon(at(1), null)), sent);
    }

    @Test
    void theTagOfOneOfTheModsOwnChestsCannotBeRemovedFromThePage() {
        var own = new StorageBoard.Row(at(7), ChestRole.DUMP, ChestFilter.any(), 0, "", ResourceLocation.parse("wrights:dump_chest"), 0, 27, true);
        StoragePage.hear(view(List.of(own, row(3, ChestRole.DUMP, ChestFilter.any())), someTotals(), List.of()));
        part("chest/" + id(7)).click().run();
        assertTrue(has("role/dump") && !has("role/storage"), "a built-in role can be changed");
        org.junit.jupiter.api.Assertions.assertTrue(part("remove").locked(), "Remove tag is open for a chest whose role is built in");
        part("chest/" + id(3)).click().run();
        assertFalse(part("remove").locked());
    }

    @Test
    void priorityIsSetForTheChosenChest() {
        StoragePage.hear(view(someRows(), someTotals(), List.of()));
        part("chest/" + id(1)).click().run();
        part("higher").click().run();
        part("chest/" + id(3)).click().run();
        step = 16;
        part("lower").click().run();
        assertEquals(List.of(new StoragePayloads.PageSet(at(1), StoragePayloads.PageSet.PRIORITY, 1), new StoragePayloads.PageSet(at(3), StoragePayloads.PageSet.PRIORITY, -16)), sent);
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
        assertFalse(has("strip"), "A red line with nothing to tell of");
        part("tab/problems").click().run();
        assertEquals(List.of(), problems());
        StoragePage.hear(view(someRows(), someTotals(), List.of(new StorageBoard.Stuck(GOLD, 5))));
        assertEquals(List.of("no_room/" + GOLD), problems());
        part("tab/chests").click().run();
        assertTrue(has("strip"), "No line for what nothing takes");
        part("fix").click().run();
        assertEquals(List.of("no_room/" + GOLD), problems());
    }

    private List<String> problems() {
        MenuChecks.page(parts().all());
        return parts().all().stream().map(MenuParts.Part::id).filter(part -> part.startsWith("problem/")).map(part -> part.substring("problem/".length())).toList();
    }

    @Test
    void aChestWithWorkNobodyDoesIsAProblemThatLeadsToTheChest() {
        try {
            // The Dump chest waits because the port is empty, and a Request chest because the wrights are busy.
            StorageTool.hearWaits(List.of(new StoragePayloads.WaitView(at(4), com.wrights.logistics.WaitReason.BUSY, Optional.empty()),
                    new StoragePayloads.WaitView(at(3), com.wrights.logistics.WaitReason.NO_ROOM, Optional.of(GOLD)),
                    new StoragePayloads.WaitView(at(90), com.wrights.logistics.WaitReason.NO_WRIGHTS, Optional.empty())));
            // What nothing takes is told of once: by the chest that waits because of it.
            StoragePage.hear(view(someRows(), someTotals(), List.of(new StorageBoard.Stuck(GOLD, 5))));
            assertTrue(has("strip"));
            part("tab/problems").click().run();
            assertEquals(List.of("wait/" + id(3), "wait/" + id(90), "wait/" + id(4)), problems(), "The faults do not come before a crew that is only busy");
            assertEquals(com.wrights.logistics.WaitReason.NO_ROOM, StorageTool.waiting(at(3)).reason());
            assertEquals(null, StorageTool.waiting(at(1)));
            part("problem/wait/" + id(90)).click().run();
            part("look/wait/" + id(3)).click().run();
            assertEquals(List.of(at(90), at(3)), shown);
            assertFalse(has("set/wait/" + id(90)), "A chest of another net opens in this one");
            part("set/wait/" + id(3)).click().run();
            assertTrue(has("remove") && has("chest/" + id(3)), "Set up does not open the chest");
            StorageTool.hearWaits(List.of());
            StoragePage.hear(view(someRows(), someTotals(), List.of()));
            assertFalse(has("strip"), "The line stays with nothing waiting");
        } finally {
            StorageTool.hearWaits(List.of());
        }
    }

    @Test
    void whatWaitsAtThePortIsAProblemWithAButtonToTakeIt() {
        var waiting = List.of(new StorageBoard.Stuck(IRON, 12), new StorageBoard.Stuck(COAL, 3));
        StoragePage.hear(new StoragePayloads.PageView(Optional.of(PORT), false, List.of(PORT), someRows(), 0, 4, someTotals(), 0, 1,
                List.of(new StorageBoard.Stuck(GOLD, 5)), Optional.empty(), waiting));
        part("tab/problems").click().run();
        assertEquals(List.of("held", "no_room/" + GOLD), problems());
        part("held/take").click().run();
        assertEquals(new StoragePayloads.PageHeld(PORT), sent.getLast());
        part("problem/held").click().run();
        assertEquals(List.of(PORT), shown);

        // The personal net has no port, and so nothing waits at it.
        page = new StoragePage(sent::add, world, null);
        StoragePage.hear(new StoragePayloads.PageView(Optional.empty(), true, List.of(PORT), someRows(), 0, 0, someTotals(), 0, 1, List.of(), Optional.empty(), waiting));
        part("tab/problems").click().run();
        assertFalse(has("held/take"), "The personal net shows the button");

        // What waits at another of the player's ports is told of too, and the button takes it there.
        page = new StoragePage(sent::add, world, PORT);
        GlobalPos other = GlobalPos.of(PORT.dimension(), PORT.pos().offset(40, 0, 0));
        StoragePage.hear(new StoragePayloads.PageView(Optional.of(PORT), false, List.of(PORT), someRows(), 0, 0, someTotals(), 0, 1,
                List.of(), Optional.empty(), waiting, Optional.of(other), 1, 0));
        part("tab/problems").click().run();
        assertEquals(List.of("held", "held_more"), problems());
        part("held/take").click().run();
        assertEquals(new StoragePayloads.PageHeld(other), sent.getLast());
    }

    @Test
    void theHeadingSaysThatThePortSharesItsChests() {
        for (int sharing : new int[] {0, 1, 3}) {
            StoragePage.hear(new StoragePayloads.PageView(Optional.of(PORT), false, List.of(PORT), someRows(), 0, 0, someTotals(), 0, 1, List.of(), Optional.empty(),
                    List.of(), Optional.empty(), 0, sharing));
            MenuChecks.page(parts().all());
            var tip = parts().all().stream().filter(part -> part.id().equals("net_name")).findFirst().orElseThrow().tip();
            assertEquals(sharing == 0 ? null : sharing == 1 ? "menu.wrights.storage_shares_one" : "menu.wrights.storage_shares",
                    tip.getSiblings().stream().filter(part -> part.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents)
                            .map(part -> ((net.minecraft.network.chat.contents.TranslatableContents) part.getContents()).getKey()).findFirst().orElse(null));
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

    @Test
    void withAModForItTheDigitalStorageIsOfferedBeforeItIsLinkedAndInThePersonalNetToo() {
        StoragePage.hear(view(someRows(), someTotals(), List.of()));
        digitalMod = true;
        MenuChecks.page(parts().all());
        assertFalse(has("digital/switch"));
        part("digital/link").click().run();
        assertEquals(List.of("link"), opened);
        page = new StoragePage(sent::add, world, null);
        StoragePage.hear(new StoragePayloads.PageView(Optional.empty(), true, List.of(PORT), someRows(), 0, 0, List.of(), 0, 1, List.of(),
                Optional.of(new StorageBoard.Digital(at(40), BARREL, false, -99, true, true))));
        part("digital/switch").click().run();
        assertEquals(new StoragePayloads.PageDigital(null, StoragePayloads.PageDigital.SWITCH, 1), sent.getLast());
    }

    private static StoragePayloads.DigitalView digital(int stamp, int page, int pages, StorageBoard.Total... totals) {
        return new StoragePayloads.DigitalView(stamp, com.wrights.logistics.DigitalItems.State.READ, page, pages, List.of(totals));
    }

    @Test
    void theDigitalStorageIsReadOnceAndCountedTogetherWithTheChests() {
        page.tick();
        assertFalse(sent.stream().anyMatch(StoragePayloads.DigitalAsk.class::isInstance), "It is read before its items are shown");
        StoragePage.hear(view(someRows(), someTotals(), List.of()));
        part("tab/items").click().run();
        page.tick();
        StoragePage.hear(digital(7, 0, 3, new StorageBoard.Total(COAL, 1000), new StorageBoard.Total(COPPER, 50)));
        MenuChecks.page(parts().all());
        for (int i = 0; i < 5; i++) {
            page.tick();
        }
        assertEquals(List.of(new StoragePayloads.DigitalAsk(0), new StoragePayloads.DigitalAsk(1)), sent.stream().filter(StoragePayloads.DigitalAsk.class::isInstance).toList(),
                "The next page is asked for before this one came");
        StoragePage.hear(digital(7, 1, 3, new StorageBoard.Total(IRON, 1)));
        page.tick();
        StoragePage.hear(digital(6, 2, 3, new StorageBoard.Total(IRON, 9999)));
        StoragePage.hear(digital(7, 2, 3, new StorageBoard.Total(ResourceLocation.parse("minecraft:dirt"), 3)));
        for (int i = 0; i < 100; i++) {
            page.tick();
        }
        assertEquals(3, sent.stream().filter(StoragePayloads.DigitalAsk.class::isInstance).count());
        var found = page.found();
        assertEquals(new StoragePage.Found(COAL, 4000, 1000), found.getFirst());
        assertTrue(found.contains(new StoragePage.Found(IRON, 21, 1)) && found.contains(new StoragePage.Found(COPPER, 0, 50)) && found.size() == 5, found.toString());
        org.junit.jupiter.api.Assertions.assertSame(found, page.found(), "The list is put together anew for each frame");
    }

    @Test
    void manyKindsComeInPagesThatButtonsTurn() {
        List<StorageBoard.Total> totals = new ArrayList<>();
        for (int i = 0; i < StorageBoard.TOTALS_PER_PAGE; i++) {
            totals.add(new StorageBoard.Total(ResourceLocation.parse("minecraft:item_" + i), 1000 - i));
        }
        StoragePage.hear(view(someRows(), totals, List.of()));
        part("tab/items").click().run();
        assertTrue(part("page/back").locked() && has("total/minecraft:item_0") && !has("total/minecraft:item_147"));
        part("page/next").click().run();
        MenuChecks.page(parts().all());
        assertTrue(part("page/next").locked() && !has("total/minecraft:item_0") && has("total/minecraft:item_147") && has("total/minecraft:item_199"));
    }

    @Test
    void theFootLeadsToLogistics() {
        part("logistics").click().run();
        assertEquals(List.of("logistics"), opened);
    }

    /** Each text the page can ask for by a name it puts together. */
    @Test
    void theTextsAreThere() {
        List<String> keys = new ArrayList<>(List.of("storage_tab_chests", "storage_tab_items", "storage_tab_problems", "storage_tab_problems_count", "logistics"));
        for (String kind : List.of("dump", "request", "machine")) {
            for (String form : List.of("logistics_%s", "logistics_%s_about", "logistics_none_%s", "logistics_%s_one", "logistics_%s_many")) {
                keys.add(form.formatted(kind));
            }
        }
        for (var reason : com.wrights.logistics.WaitReason.values()) {
            keys.add(reason.key().substring("menu.wrights.".length()));
        }
        keys.forEach(key -> assertTrue(com.wrights.TestLang.has("menu.wrights." + key), key));
    }
}
