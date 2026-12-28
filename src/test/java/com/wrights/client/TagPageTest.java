package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.wrights.TestConfigs;
import com.wrights.TestLang;
import com.wrights.logistics.ChestFilter;
import com.wrights.logistics.ChestFilter.Rule;
import com.wrights.logistics.ChestRole;
import com.wrights.logistics.SideTag;
import com.wrights.network.StoragePayloads.RuleEdit;
import com.wrights.network.StoragePayloads.SetAmount;
import com.wrights.network.StoragePayloads.SideEdit;
import com.wrights.network.StoragePayloads.TagView;

import static com.wrights.client.ToolPageTest.part;
import static com.wrights.client.ToolPageTest.parts;
import static org.junit.jupiter.api.Assertions.*;

/** The settings of a tagged block: everything fits, a click asks the server for the right thing, and the sentence says it. */
class TagPageTest {
    private static final ResourceLocation COAL = ResourceLocation.parse("minecraft:coal");
    private static final ResourceLocation IRON = ResourceLocation.parse("minecraft:raw_iron");
    private static final ResourceLocation INGOTS = ResourceLocation.parse("c:ingots");
    private static final BlockPos POS = new BlockPos(12, 64, -8);
    private static final int TOP = SideTag.bit(Direction.UP);
    private static final int BOTTOM = SideTag.bit(Direction.DOWN);

    private final List<CustomPacketPayload> sent = new ArrayList<>();
    private TagView tag;
    private boolean sided = true;
    private ChestRole own;
    private Component lock;
    private final TagPage.Desk desk = new TagPage.Desk() {
        @Override
        public GlobalPos at() {
            return GlobalPos.of(Level.OVERWORLD, POS);
        }

        @Override
        public TagView tag() {
            return tag;
        }

        @Override
        public SidePicture.Block block() {
            return new SidePicture.Block(null, Direction.NORTH, sided);
        }

        @Override
        public Component name() {
            return Component.literal("Furnace");
        }

        @Override
        public ChestRole own() {
            return own;
        }

        @Override
        public boolean machine() {
            return sided;
        }

        @Override
        public boolean open(Direction side) {
            return true;
        }

        @Override
        public boolean lets(Direction side, ResourceLocation item) {
            return item.equals(COAL) ? side.getAxis().isHorizontal() : !item.equals(IRON) || side == Direction.UP;
        }

        @Override
        public Component locked(ChestRole role) {
            return role == ChestRole.MACHINE ? lock : null;
        }

        @Override
        public List<ItemStack> carried() {
            return List.of();
        }

        @Override
        public void send(CustomPacketPayload payload) {
            sent.add(payload);
        }
    };
    private final StoragePage.World world = new StoragePage.World() {
        @Override
        public String itemName(ResourceLocation item) {
            return item.equals(COAL) ? "Coal" : item.equals(IRON) ? "Raw Iron" : item.getPath();
        }

        @Override
        public String blockName(ResourceLocation block) {
            return block.getPath();
        }

        @Override
        public Component tagLock() {
            return null;
        }

        @Override
        public void tagTool() {
        }

        @Override
        public Component show(GlobalPos chest) {
            return null;
        }

        @Override
        public long now() {
            return 0;
        }

        @Override
        public int step() {
            return 1;
        }

        @Override
        public String say(String key, Object... args) {
            return TestLang.text(Component.translatable(key, args));
        }
    };

    @BeforeEach
    void fresh() {
        TestConfigs.fresh();
    }

    private TagPage page() {
        return new TagPage(desk, world, 0);
    }

    private static TagView sides(SideTag... parts) {
        return new TagView(POS, Optional.empty(), parts[0].role(), parts[0].filter(), 0, "", false, List.of(), List.of(parts));
    }

    private static TagView whole(ChestRole role, ChestFilter filter) {
        return new TagView(POS, Optional.empty(), role, filter, 0, "", false, List.of(COAL));
    }

    private static SideTag side(int id, int sides, ChestRole role, ChestFilter filter) {
        return new SideTag(id, sides, role, filter, null, null, null);
    }

    private String says(TagPage page, SideTag tag) {
        return TestLang.text(page.says(tag));
    }

    @Test
    void theSentenceSaysWhatTheTagDoes() {
        TagPage page = page();
        assertEquals("Keeps 32 Coal in the top side.", says(page, side(1, TOP, ChestRole.REQUEST, ChestFilter.request(Map.of(COAL, 32)))));
        assertEquals("Asks for nothing yet. Choose what to keep in the top side.", says(page, side(1, TOP, ChestRole.REQUEST, null)));
        assertEquals("Takes everything out of the bottom side and brings it to your storage.", says(page, side(1, BOTTOM, ChestRole.DUMP, null)));
        assertEquals("Takes Raw Iron (all but 8) out of these sides: top, bottom and brings it to your storage.",
                says(page, side(1, TOP | BOTTOM, ChestRole.DUMP, ChestFilter.rules(List.of(Rule.take(IRON))).withAmount(false, IRON, 8))));
        assertEquals("Builds and other chests may take everything but Coal out of it.", says(page, side(1, SideTag.ALL, ChestRole.SUPPLY, ChestFilter.rules(List.of(Rule.not(COAL))))));
        assertEquals("Puts in 16 Raw Iron. Burns Coal, charcoal. Takes out what it makes.",
                says(page, side(0, SideTag.ALL, ChestRole.MACHINE, ChestFilter.rules(List.of(Rule.take(IRON))).withAmount(false, IRON, 16))));
    }

    @Test
    void everythingFitsForEveryRoleWithAndWithoutSides() {
        List<Rule> many = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            many.add(i % 5 == 4 ? Rule.not(ResourceLocation.parse("a:thing_with_a_long_name_" + i)) : Rule.take(ResourceLocation.parse("a:thing_with_a_long_name_" + i)));
        }
        for (boolean with : new boolean[] {true, false}) {
            sided = with;
            tag = null;
            MenuChecks.page(parts(page()).all());
            for (ChestRole role : ChestRole.values()) {
                for (ChestFilter filter : List.of(ChestFilter.rules(List.of()), ChestFilter.rules(many), ChestFilter.any(), ChestFilter.remember(List.of(COAL)), ChestFilter.request(Map.of(COAL, 100_000)))) {
                    if (role != ChestRole.STORAGE && filter.mode() != ChestFilter.Mode.PICK) {
                        continue;
                    }
                    tag = whole(role, filter);
                    TagPage page = page();
                    MenuChecks.page(parts(page).all());
                    parts(page).all().stream().filter(part -> part.id().equals("slot/0")).findFirst().ifPresent(slot -> slot.click().run());
                    MenuChecks.page(parts(page).all());
                    part(parts(page), "change").click().run();
                    MenuChecks.page(parts(page).all());
                    if (with && role != ChestRole.STORAGE) {
                        SideTag[] eight = new SideTag[SideTag.MOST];
                        for (int i = 0; i < eight.length; i++) {
                            eight[i] = side(i + 1, 1 << i % 6, role, filter);
                        }
                        tag = sides(eight);
                        page = page();
                        MenuChecks.page(parts(page).all());
                        assertTrue(part(parts(page), "add").locked(), "A ninth rule");
                        part(parts(page), "change").click().run();
                        MenuChecks.page(parts(page).all());
                    }
                }
            }
        }
        own = ChestRole.DUMP;
        tag = whole(ChestRole.DUMP, ChestFilter.any());
        MenuParts parts = parts(page());
        MenuChecks.page(parts.all());
        assertTrue(parts.all().stream().noneMatch(part -> part.id().equals("change") || part.id().startsWith("role/")), "The rule is built in");
        assertTrue(parts.all().stream().noneMatch(part -> part.id().equals("remove")));
    }

    @Test
    void aClickOnASideGivesItToTheTag() {
        tag = sides(side(1, SideTag.ALL, ChestRole.REQUEST, null), side(2, BOTTOM, ChestRole.DUMP, null));
        TagPage page = page();
        part(parts(page), "side/up").click().run();
        assertEquals(SideEdit.sides(POS, 1, TOP), sent.getLast());
        part(parts(page), "tag/2").click().run();
        part(parts(page), "side/west").click().run();
        assertEquals(SideEdit.sides(POS, 2, BOTTOM | SideTag.bit(Direction.WEST)), sent.getLast());
        int before = sent.size();
        part(parts(page), "side/down").click().run();
        assertEquals(before, sent.size(), "A tag keeps its last side");
        part(parts(page), "side_all").click().run();
        assertEquals(SideEdit.sides(POS, 2, SideTag.ALL), sent.getLast());
        part(parts(page), "remove").click().run();
        assertEquals(SideEdit.remove(POS, 2), sent.getLast());
    }

    @Test
    void aNewTagIsForTheSideThatIsClickedAndIsShownWhenItComes() {
        tag = sides(side(1, TOP, ChestRole.REQUEST, null));
        TagPage page = page();
        part(parts(page), "add").click().run();
        assertTrue(parts(page).all().stream().anyMatch(part -> part.id().equals("tag/new")), "The new rule is not in the list");
        part(parts(page), "side/east").click().run();
        MenuChecks.page(parts(page).all());
        part(parts(page), "role/request").click().run();
        assertEquals(SideEdit.add(POS, ChestRole.REQUEST, SideTag.bit(Direction.EAST)), sent.getLast());
        tag = sides(side(1, TOP, ChestRole.REQUEST, null), side(4, SideTag.bit(Direction.EAST), ChestRole.REQUEST, null));
        parts(page);
        part(parts(page), "remove").click().run();
        assertEquals(SideEdit.remove(POS, 4), sent.getLast());
    }

    /** A player who knows nothing: open the furnace, click the first choice, click raw iron. */
    @Test
    void theFirstChoiceForAFurnaceRunsAllOfIt() {
        TagPage page = page();
        assertEquals(List.of("role/machine", "role/request", "role/dump", "role/supply", "role/storage"), types(page));
        part(parts(page), "role/machine").click().run();
        assertEquals(new com.wrights.network.StoragePayloads.SetRole(POS, ChestRole.MACHINE), sent.getLast());
        // Without its research it is last, and says why it is closed.
        lock = Component.literal("Needs research");
        assertEquals("role/machine", types(page()).getLast());
        assertTrue(part(parts(page()), "role/machine").locked());
        MenuChecks.page(parts(page()).all());
    }

    private static List<String> types(TagPage page) {
        return parts(page).all().stream().map(MenuParts.Part::id).filter(id -> id.startsWith("role/")).toList();
    }

    /** New rule, Keep filled, new rule, Keep filled, new rule, Empty it: they land on the top, a side and the bottom with no side clicked. */
    @Test
    void newRulesStartWhereAFurnaceNeedsThem() {
        TagPage page = page();
        part(parts(page), "role/request").click().run();
        assertEquals(SideEdit.click(POS, ChestRole.REQUEST, Direction.UP), sent.getLast());
        tag = sides(side(1, TOP, ChestRole.REQUEST, null));
        part(parts(page), "add").click().run();
        assertFalse(types(page).contains("role/storage"), "Storage is for the whole block");
        part(parts(page), "role/request").click().run();
        SideEdit second = (SideEdit) sent.getLast();
        assertTrue(second.action() == SideEdit.ADD && (second.sides() & SideTag.AROUND) != 0 && Integer.bitCount(second.sides()) == 1, "The second is on " + second.sides());
        tag = sides(side(1, TOP, ChestRole.REQUEST, null), side(2, second.sides(), ChestRole.REQUEST, null));
        parts(page);
        part(parts(page), "add").click().run();
        part(parts(page), "role/dump").click().run();
        assertEquals(SideEdit.add(POS, ChestRole.DUMP, BOTTOM), sent.getLast());
    }

    /** The items of the first rule are not shown with the second, and what is changed is changed in the one that is shown. */
    @Test
    void aRuleShowsOnlyItsOwnItemsAndSides() {
        tag = sides(side(5, TOP, ChestRole.REQUEST, ChestFilter.request(Map.of(IRON, 64))), side(7, SideTag.bit(Direction.WEST), ChestRole.REQUEST, ChestFilter.request(Map.of(COAL, 8))));
        TagPage page = page();
        assertEquals(List.of("Raw Iron"), items(page));
        assertTrue(lit(page, "up") && !lit(page, "west"), "Rule 1 is on the top only");
        part(parts(page), "tag/7").click().run();
        assertEquals(List.of("Coal"), items(page));
        assertTrue(!lit(page, "up") && lit(page, "west"), "Rule 2 is on the left only");
        part(parts(page), "slot/0").click().run();
        part(parts(page), "drop").click().run();
        assertEquals(new SetAmount(desk.at(), 7, false, COAL, 0), sent.getLast());
        // The other rule is told of by its number, not by its items.
        String tip = tip(page, "side/up");
        assertTrue(tip.contains("Rule 1 uses this side: Keep filled.") && !tip.contains("Raw Iron"), tip);
        part(parts(page), "add").click().run();
        assertTrue(!lit(page, "up") && !lit(page, "west"), "A new rule has no side yet");
    }

    private static String tip(TagPage page, String id) {
        return TestLang.text(part(parts(page), id).tip());
    }

    private static boolean lit(TagPage page, String side) {
        return tip(page, "side/" + side).contains("which you see now");
    }

    private static List<String> items(TagPage page) {
        return parts(page).all().stream().filter(part -> part.id().startsWith("slot/")).map(part -> TestLang.text(part.tip()).split("\n")[0]).toList();
    }

    @Test
    void theTypeOfARuleIsChangedWithItsOwnButton() {
        tag = sides(side(1, TOP, ChestRole.REQUEST, null), side(2, BOTTOM, ChestRole.DUMP, null));
        TagPage page = page();
        part(parts(page), "tag/2").click().run();
        assertTrue(types(page).isEmpty());
        part(parts(page), "change").click().run();
        int before = sent.size();
        part(parts(page), "role/dump").click().run();
        assertEquals(before, sent.size(), "It has that type already");
        part(parts(page), "change").click().run();
        part(parts(page), "cancel").click().run();
        assertTrue(types(page).isEmpty());
        part(parts(page), "change").click().run();
        part(parts(page), "role/supply").click().run();
        assertEquals(SideEdit.role(POS, 2, ChestRole.SUPPLY), sent.getLast());
    }

    /** Coal for the top of a furnace would never come. The page says so, and which sides take it. */
    @Test
    void whatCannotGoInAtTheSideIsSaid() {
        tag = sides(side(1, TOP, ChestRole.REQUEST, ChestFilter.request(Map.of(COAL, 8))));
        assertEquals("Coal cannot go in here. Click a side that takes it: front, left, back, right.", TestLang.text(page().wrong(tag.tags().getFirst())));
        assertNull(page().wrong(side(1, TOP, ChestRole.REQUEST, ChestFilter.request(Map.of(IRON, 8)))));
        assertNull(page().wrong(side(1, SideTag.ALL, ChestRole.REQUEST, ChestFilter.request(Map.of(IRON, 8, COAL, 8)))));
        MenuChecks.page(parts(page()).all());
    }

    @Test
    void theHelpSaysWhatToDoNow() {
        assertEquals("pick_help", TagPage.help(side(1, TOP, ChestRole.REQUEST, null), false));
        assertEquals("pick_help_slot", TagPage.help(side(1, TOP, ChestRole.REQUEST, ChestFilter.request(Map.of(COAL, 32))), false));
        assertEquals("pick_help_out", TagPage.help(side(1, BOTTOM, ChestRole.DUMP, null), false));
        assertEquals("pick_help_storage", TagPage.help(side(0, SideTag.ALL, ChestRole.STORAGE, ChestFilter.rules(List.of())), false));
        // A machine burns coal by itself, but has nothing to put in yet.
        SideTag machine = side(0, SideTag.ALL, ChestRole.MACHINE, null);
        assertEquals("pick_help", TagPage.help(machine, false));
        assertEquals("pick_help_slot", TagPage.help(machine, true));
        for (String key : List.of("pick_help", "pick_help_out", "pick_help_storage", "pick_help_slot")) {
            assertTrue(TestLang.has("menu.wrights.tag_" + key), key);
        }
    }

    @Test
    void aClickOnAnItemThatIsPickedAlreadyKeepsItPicked() {
        tag = sides(side(3, TOP, ChestRole.REQUEST, ChestFilter.request(Map.of(COAL, 32))));
        TagPage page = page();
        assertTrue(parts(page).all().stream().noneMatch(part -> part.id().equals("drop")), "Nothing is picked yet");
        part(parts(page), "slot/0").click().run();
        part(parts(page), "slot/0").click().run();
        assertNotNull(part(parts(page), "drop").click(), "Still picked");
    }

    @Test
    void theNumberOfASlotIsSet() {
        GlobalPos at = desk.at();
        tag = sides(side(3, TOP, ChestRole.REQUEST, ChestFilter.request(Map.of(COAL, 32))));
        TagPage page = page();
        part(parts(page), "slot/0").click().run();
        part(parts(page), "amount/more").click().run();
        assertEquals(new SetAmount(at, 3, false, COAL, 33), sent.getLast());
        part(parts(page), "drop").click().run();
        assertEquals(new SetAmount(at, 3, false, COAL, 0), sent.getLast());
        tag = sides(side(3, BOTTOM, ChestRole.DUMP, ChestFilter.rules(List.of(Rule.take(COAL), Rule.takeTag(INGOTS)))));
        page = page();
        part(parts(page), "slot/1").click().run();
        assertTrue(part(parts(page), "kinds").locked(), "It is a group already");
        part(parts(page), "amount/more").click().run();
        assertEquals(new SetAmount(at, 3, true, INGOTS, 1), sent.getLast());
        part(parts(page), "flip").click().run();
        assertEquals(RuleEdit.flip(at, 1).on(3), sent.getLast());
        part(parts(page), "slot/0").click().run();
        assertTrue(part(parts(page), "sooner").locked());
        part(parts(page), "drop").click().run();
        assertEquals(RuleEdit.remove(at, 0).on(3), sent.getLast());
        tag = sides(side(3, BOTTOM, ChestRole.DUMP, ChestFilter.rules(List.of(Rule.take(COAL)))));
        page = page();
        part(parts(page), "slot/0").click().run();
        assertTrue(parts(page).all().stream().noneMatch(one -> one.id().equals("sooner") || one.id().equals("later")), "One item alone has nowhere to move");
    }
}
