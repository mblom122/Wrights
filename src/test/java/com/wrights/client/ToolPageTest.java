package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import net.minecraft.network.chat.contents.TranslatableContents;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.wrights.TestConfigs;
import com.wrights.WrightsClientConfig;
import com.wrights.blueprint.Shapes;
import com.wrights.client.ToolView.Category;

import static org.junit.jupiter.api.Assertions.*;

class ToolPageTest {
    static final List<String> BUILD = List.of("place", "shape", "copy", "swap", "mirror");
    static final List<String> DIG = List.of("quarry", "tunnel", "stairs_down", "stairs_up", "scan", "mine_ores", "look_ore");

    private final List<String> went = new ArrayList<>();
    private String lock;

    @BeforeEach
    void fresh() {
        TestConfigs.fresh();
    }

    private List<HoldMenu.Entry> tree() {
        return List.of(group("build", BUILD), group("dig", DIG), group("routines", List.of("storage", "harvest")));
    }

    private HoldMenu.Entry group(String id, List<String> tools) {
        return new HoldMenu.Entry(id, "label." + id, "house", null, false, () -> {
        }, tools.stream().map(tool -> new HoldMenu.Entry(tool, "label." + tool, "house", tool.equals("swap") || tool.equals("scan") ? lock : null, false, () -> {
        }, List.of())).toList());
    }

    private ToolPage page(String group, String tool) {
        return new ToolPage(group, tool, this::tree, went::add);
    }

    static MenuParts parts(MenuPage page) {
        MenuParts parts = new MenuParts();
        page.parts(parts);
        MenuPage.Action action = page.action();
        parts.button("back", MenuLayout.BACK, page.title(), false, () -> {
        });
        if (action != null) {
            parts.bright("action", MenuLayout.ACTION, action.label(), action.run()).lock(action.lock());
        }
        return parts;
    }

    static MenuParts.Part part(MenuParts parts, String id) {
        return parts.all().stream().filter(part -> part.id().equals(id)).findFirst()
                .orElseThrow(() -> new AssertionError("no " + id + " in " + parts.all().stream().map(MenuParts.Part::id).toList()));
    }

    private static boolean has(MenuParts parts, String id) {
        return parts.all().stream().anyMatch(part -> part.id().equals(id));
    }

    /** Every tool with every form it has. */
    private void everywhere(java.util.function.Consumer<MenuPage> check) {
        for (Shapes.Kind kind : Shapes.Kind.values()) {
            for (boolean equal : new boolean[] {true, false}) {
                WrightsClientConfig.setShapeKind(kind.ordinal());
                WrightsClientConfig.setShapeEqualSides(equal);
                check.accept(page("build", "shape"));
            }
        }
        for (Shapes.ExchangeForm form : Shapes.ExchangeForm.exchangeForms()) {
            WrightsClientConfig.applyExchangeForm(form.ordinal(), null);
            check.accept(page("build", "swap"));
        }
        for (int style = 1; style <= 3; style++) {
            WrightsClientConfig.setPlaceStyle(style);
            check.accept(page("build", "place"));
        }
        check.accept(page("build", "copy"));
        WrightsClientConfig.setMirrorStyleAxes();
        check.accept(page("build", "mirror"));
        WrightsClientConfig.setMirrorStyleAnchored();
        WrightsClientConfig.setMirrorMine(true);
        check.accept(page("build", "mirror"));
        DIG.forEach(tool -> check.accept(page("dig", tool)));
        check.accept(page("routines", "harvest"));
    }

    @Test
    void everythingFitsForEveryToolAndForm() {
        everywhere(page -> MenuChecks.page(parts(page).all()));
    }

    /** The ore map is one click away from every tool of Dig, and only there. */
    @Test
    void theOreMapIsOnTheDigPage() {
        for (String tool : DIG) {
            MenuParts parts = parts(page("dig", tool));
            assertEquals(1, parts.all().stream().filter(part -> part.id().equals("ore_map")).count(), tool);
            went.clear();
            part(parts, "ore_map").click().run();
            assertEquals(List.of("ore_map"), went);
        }
        assertFalse(has(parts(page("build", "shape")), "ore_map"));
        assertFalse(has(parts(page("routines", "harvest")), "ore_map"));
    }

    @Test
    void theSimplePageHasAtMostThreeSettings() {
        everywhere(page -> assertTrue(((ToolPage) page).view().simple().size() <= 3));
    }

    @Test
    void moreSettingsFitInEveryCategory() {
        everywhere(page -> {
            ToolView view = ((ToolPage) page).view();
            for (Category category : view.more().keySet()) {
                MenuChecks.page(parts(new MorePage(((ToolPage) page)::view, category)).all());
            }
        });
    }

    @Test
    void everyToolHasTheCategoriesOfItsOldPage() {
        assertEquals(List.of(Category.SIZE, Category.TURN, Category.WHERE, Category.BLOCKS, Category.ORDER, Category.CREW), categories("build", "shape"));
        assertEquals(List.of(Category.SIZE, Category.WHERE, Category.BLOCKS, Category.ORDER, Category.CREW), categories("build", "swap"));
        assertEquals(List.of(Category.SIZE, Category.BLOCKS, Category.ORDER, Category.CREW), categories("build", "place"));
        assertEquals(List.of(Category.WHERE, Category.BLOCKS, Category.DIG, Category.ORDER), categories("build", "mirror"));
        assertEquals(List.of(), categories("build", "copy"));
        assertEquals(List.of(Category.SIZE, Category.BLOCKS, Category.CREW), categories("dig", "quarry"));
        assertEquals(List.of(Category.BLOCKS, Category.DIG, Category.CREW), categories("dig", "mine_ores"));
        assertEquals(List.of(Category.SIZE, Category.BLOCKS, Category.CREW), categories("routines", "harvest"));
        assertEquals(List.of(), categories("dig", "scan"));
    }

    private List<Category> categories(String group, String tool) {
        return List.copyOf(page(group, tool).view().more().keySet());
    }

    @Test
    void theRailShowsTheToolsInTheOrderOfTheShiftMenu() {
        MenuParts parts = parts(page("build", "shape"));
        for (int i = 0; i < BUILD.size(); i++) {
            var at = part(parts, "rail/" + BUILD.get(i)).area();
            assertEquals(i % 2 == 0 ? 52 : 116, at.x() + at.w() / 2);
        }
        part(parts, "rail/mirror").click().run();
        assertEquals(List.of(), went, "another tool opens in the same place");
    }

    @Test
    void choosingAToolInTheRailShowsItsSettings() {
        ToolPage page = page("build", "shape");
        part(parts(page), "rail/place").click().run();
        assertEquals("place", page.view().id());
        page = page("dig", "quarry");
        part(parts(page), "rail/tunnel").click().run();
        assertEquals(MineTool.TUNNEL, WrightsClientConfig.mineStyle());
    }

    @Test
    void everythingThatDigsHasTheFourWays() {
        for (String tool : DIG) {
            MenuParts parts = parts(page("dig", tool));
            for (com.wrights.dig.DigMode mode : com.wrights.dig.DigMode.values()) {
                assertEquals(!MineTool.finds(ToolViews.style(tool)), has(parts, "way/" + mode.id()), tool + " " + mode);
            }
            DIG.forEach(other -> assertTrue(has(parts, "rail/" + other), other));
        }
        MenuParts harvest = parts(page("routines", "harvest"));
        assertTrue(has(harvest, "way/keep") && has(harvest, "tab/storage"));
        assertFalse(has(harvest, "rail/quarry"));
        // Nothing is researched in a unit test, so the blocks can only vanish.
        assertTrue(part(parts(page("dig", "quarry")), "way/keep").locked());
        assertFalse(part(parts(page("dig", "quarry")), "way/void").locked());
    }

    @Test
    void aLockedToolIsShownWithTheReason() {
        lock = "hud.wrights.lock_mining";
        var swap = part(parts(page("build", "shape")), "rail/swap");
        assertTrue(swap.locked());
        assertEquals("hud.wrights.lock_mining", ((TranslatableContents) swap.tip().getContents()).getKey());
        assertNotNull(page("build", "swap").action().lock());
    }

    @Test
    void theRowHasSixShapesAndTheChosenOneIsAlwaysThere() {
        for (Shapes.Kind kind : Shapes.Kind.values()) {
            WrightsClientConfig.setShapeKind(kind.ordinal());
            MenuParts parts = parts(page("build", "shape"));
            assertEquals(7, parts.all().stream().filter(part -> part.id().startsWith("pick/")).count());
            assertTrue(has(parts, "pick/" + kind.name().toLowerCase(java.util.Locale.ROOT)), kind.name());
            assertTrue(has(parts, "pick/more"));
        }
    }

    @Test
    void moreShapesHasThemAll() {
        MenuParts parts = parts(new ShapesPage(() -> {
        }));
        MenuChecks.page(parts.all());
        for (Shapes.Kind kind : Shapes.Kind.values()) {
            part(parts, "pick/" + kind.name().toLowerCase(java.util.Locale.ROOT)).click().run();
            assertEquals(kind.ordinal(), WrightsClientConfig.SHAPE_KIND.get());
        }
    }

    @Test
    void theSettingsChangeTheSameValuesAsBefore() {
        WrightsClientConfig.setShapeKind(Shapes.Kind.SPHERE.ordinal());
        int size = WrightsClientConfig.SHAPE_SIZE.get();
        part(parts(page("build", "shape")), "size/more").click().run();
        assertEquals(size + 1, WrightsClientConfig.SHAPE_SIZE.get());
        part(parts(page("build", "shape")), "inside/0").click().run();
        assertTrue(WrightsClientConfig.SHAPE_HOLLOW.get());
        part(parts(page("build", "shape")), "inside/1").click().run();
        assertFalse(WrightsClientConfig.SHAPE_HOLLOW.get());
        part(parts(page("build", "place")), "pick/bridge").click().run();
        assertTrue(WrightsClientConfig.placeBridgeStyle());
        part(parts(page("build", "place")), "pick/stairs_down").click().run();
        assertTrue(WrightsClientConfig.placeStairsStyle());
        assertFalse(WrightsClientConfig.placeStairsUp());
    }

    @Test
    void resetPutsOnlyTheShownCategoryBack() {
        WrightsClientConfig.setShapeKind(Shapes.Kind.CYLINDER.ordinal());
        WrightsClientConfig.setShapeSize(WrightsClientConfig.SHAPE_SIZE.getDefault() + 4);
        WrightsClientConfig.setShapeYaw(2);
        ToolPage page = page("build", "shape");
        part(parts(new MorePage(page::view, Category.TURN)), "reset").click().run();
        assertEquals(WrightsClientConfig.SHAPE_YAW.getDefault(), WrightsClientConfig.SHAPE_YAW.get());
        assertEquals(WrightsClientConfig.SHAPE_SIZE.getDefault() + 4, WrightsClientConfig.SHAPE_SIZE.get());
        part(parts(new MorePage(page::view, Category.SIZE)), "reset").click().run();
        assertEquals(WrightsClientConfig.SHAPE_SIZE.getDefault(), WrightsClientConfig.SHAPE_SIZE.get());
        assertEquals(Shapes.Kind.CYLINDER.ordinal(), WrightsClientConfig.SHAPE_KIND.get());
    }

    /** A setting with nothing to reset would leave the button doing nothing. */
    @Test
    void everyCategoryCanBeReset() {
        everywhere(page -> ((ToolPage) page).view().more().forEach((category, list) -> {
            assertFalse(list.isEmpty(), category.name());
            assertNotNull(((ToolPage) page).view().resets().get(category), category.name());
        }));
    }
}
