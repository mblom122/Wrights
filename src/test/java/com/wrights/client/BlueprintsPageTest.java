package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.wrights.TestConfigs;
import com.wrights.client.PlanShelf.View;
import com.wrights.network.BlueprintPayloads;

import static com.wrights.client.PlanShelfTest.*;
import static com.wrights.client.ToolPageTest.part;
import static org.junit.jupiter.api.Assertions.*;

class BlueprintsPageTest {
    private final List<CustomPacketPayload> sent = new ArrayList<>();
    private final List<String> did = new ArrayList<>();
    private Component lock;
    private BlueprintsPage page;

    @BeforeEach
    void fresh() {
        TestConfigs.fresh();
        library();
        lock = null;
        page = new BlueprintsPage(new PlanShelf(sent::add), () -> lock, new BlueprintsPage.Doing() {
            @Override
            public void build(BlueprintPayloads.Summary plan) {
                did.add("build " + plan.name());
            }

            @Override
            public void edit(BlueprintPayloads.Summary plan) {
                did.add("edit " + plan.name());
            }

            @Override
            public void copyNew() {
                did.add("copy");
            }

            @Override
            public void files(BlueprintList.Row row) {
                did.add("files");
            }

            @Override
            public void materials(UUID id) {
                did.add("materials");
            }
        });
    }

    private MenuParts parts() {
        return ToolPageTest.parts(page);
    }

    private boolean has(String id) {
        return parts().all().stream().anyMatch(part -> part.id().equals(id));
    }

    private static String key(Component text) {
        return ((TranslatableContents) text.getContents()).getKey();
    }

    private void press(String id, double alongX) {
        MenuParts.Part part = part(parts(), id);
        double x = part.area().x() + part.area().w() * alongX;
        double y = part.area().y() + part.area().h() / 2.0;
        part.drag().to(x, y, true);
        page.released(x, y);
    }

    private void dragTo(String from, String to, double alongX) {
        MenuParts.Part start = part(parts(), from);
        MenuParts.Part end = part(parts(), to);
        start.drag().to(start.area().x() + 20, start.area().y() + 30, true);
        double x = end.area().x() + end.area().w() * alongX;
        double y = end.area().y() + end.area().h() / 2.0;
        start.drag().to(x, y, false);
        page.released(x, y);
    }

    @Test
    void everythingFitsInEveryTab() {
        for (View view : View.values()) {
            PlanShelf.view = view;
            for (boolean known : new boolean[] {true, false}) {
                WrightsClientState.libraryKnown = known;
                MenuChecks.page(parts().all());
            }
        }
    }

    @Test
    void hundredsOfLongNamesScrollAndFit() {
        List<BlueprintPayloads.Summary> many = new ArrayList<>();
        for (int i = 0; i < 700; i++) {
            many.add(plan(i + 1, "A very long name for a blueprint, number " + i, ROOT, i, false, 0, 0));
        }
        WrightsClientState.library = many;
        MenuParts parts = parts();
        MenuChecks.page(parts.all());
        assertEquals(1, parts.scrolls().size());
        MenuParts.Scroll list = parts.scrolls().get(0);
        assertEquals(234 * 80 - 4, list.content());
        assertTrue(parts.all().size() < 80, "only what shows is listed");
        list.set().accept(list.content() - list.view().h());
        assertTrue(has("card/" + id(700)));
        assertFalse(has("card/" + id(1)));
        WrightsClientState.library = many.subList(0, 4);
        assertTrue(has("card/" + id(1)), "a shorter list scrolls back");
    }

    @Test
    void nothingToShowSaysWhy() {
        WrightsClientState.library = List.of();
        WrightsClientState.folders = List.of();
        assertEquals("menu.wrights.empty", BlueprintsPage.nothing(View.ALL, ""));
        assertEquals("menu.wrights.no_used", BlueprintsPage.nothing(View.LAST, ""));
        assertEquals("menu.wrights.no_used", BlueprintsPage.nothing(View.MOST, ""));
        assertEquals("menu.wrights.no_favorites", BlueprintsPage.nothing(View.FAVORITES, ""));
        assertEquals("menu.wrights.no_match", BlueprintsPage.nothing(View.FAVORITES, "x"));
        MenuChecks.page(parts().all());
        assertTrue(part(parts(), "action").locked());
    }

    @Test
    void aClickChoosesAndTwoClicksBuild() {
        press("card/" + id(4), 0.5);
        assertEquals(id(4), WrightsClientState.selected);
        assertEquals(List.of(), did);
        press("card/" + id(4), 0.5);
        assertEquals(List.of("build Tower"), did);
    }

    @Test
    void twoClicksOnAFolderOpenIt() {
        long[] now = {5000};
        page.clock = () -> now[0];
        PlanShelf.view = View.FOLDERS;
        press("card/" + HOUSES, 0.5);
        now[0] += 400;
        press("card/" + HOUSES, 0.5);
        assertEquals(ROOT, PlanShelf.here, "Two slow clicks are not a double click");
        now[0] += 300;
        press("card/" + HOUSES, 0.5);
        assertEquals(HOUSES, PlanShelf.here);
        assertTrue(has("up"));
        part(parts(), "up").click().run();
        assertEquals(ROOT, PlanShelf.here);
    }

    @Test
    void draggingToTheMiddleOfAFolderPutsItIn() {
        PlanShelf.view = View.FOLDERS;
        dragTo("card/" + id(1), "card/" + HOUSES, 0.5);
        BlueprintPayloads.ShelfEdit edit = (BlueprintPayloads.ShelfEdit) sent.get(0);
        assertEquals(BlueprintPayloads.ShelfEdit.MOVE, edit.action());
        assertEquals(HOUSES, edit.parent());
        assertEquals(1, sent.size());
    }

    @Test
    void draggingToTheCardUpTakesItOut() {
        PlanShelf.view = View.FOLDERS;
        PlanShelf.here = SMALL;
        dragTo("card/" + id(3), "up", 0.5);
        assertEquals(HOUSES, ((BlueprintPayloads.ShelfEdit) sent.get(0)).parent());
    }

    @Test
    void draggingToTheEdgeOfACardMovesItThere() {
        PlanShelf.view = View.FOLDERS;
        dragTo("card/" + id(5), "card/" + id(4), 0.1);
        assertEquals(2, ((BlueprintPayloads.ShelfEdit) sent.get(0)).index());
    }

    @Test
    void lettingGoOutsideTheCardsDoesNothing() {
        PlanShelf.view = View.FOLDERS;
        MenuParts.Part start = part(parts(), "card/" + id(1));
        start.drag().to(start.area().x() + 5, start.area().y() + 5, true);
        start.drag().to(400, 100, false);
        page.released(400, 100);
        assertEquals(List.of(), sent);
    }

    @Test
    void theStarDoesNotChooseTheCard() {
        MenuParts.Part star = part(parts(), "star/" + id(1));
        assertEquals("star/" + id(1), parts().at(star.area().x() + 2, star.area().y() + 2).id());
        star.click().run();
        assertTrue(WrightsClientState.library.get(0).favorite());
        assertEquals(BlueprintPayloads.ShelfEdit.FAVORITE, ((BlueprintPayloads.ShelfEdit) sent.get(0)).action());
        assertNull(WrightsClientState.selected);
    }

    @Test
    void buildSaysWhyItCannot() {
        assertEquals("menu.wrights.plans_choose", key(page.action().lock()));
        press("card/" + id(1), 0.5);
        assertNull(page.action().lock());
        lock = Component.translatable("menu.wrights.controller_needed");
        assertEquals("menu.wrights.controller_needed", key(page.action().lock()));
        lock = null;
        page.shelf().select(id(4), true, false);
        assertEquals("menu.wrights.plans_one", key(page.action().lock()));
    }

    @Test
    void theLockedToolIsNotUsedByTwoClicks() {
        lock = Component.translatable("menu.wrights.controller_needed");
        press("card/" + id(4), 0.5);
        press("card/" + id(4), 0.5);
        assertEquals(List.of(), did);
    }

    @Test
    void theLastUsedTabTurnsIntoMostUsed() {
        part(parts(), "tab/last").click().run();
        assertEquals(View.LAST, PlanShelf.view);
        part(parts(), "tab/last").click().run();
        assertEquals(View.MOST, PlanShelf.view);
        part(parts(), "tab/last").click().run();
        assertEquals(View.LAST, PlanShelf.view);
    }

    @Test
    void moreFitsForEverythingThatCanBeChosen() {
        for (int folders : new int[] {0, 40}) {
            List<BlueprintPayloads.FolderLine> lines = new ArrayList<>(WrightsClientState.folders);
            for (int i = 0; i < folders; i++) {
                lines.add(new BlueprintPayloads.FolderLine(id(200 + i), "Folder number " + i, i == 0 ? ROOT : id(199 + i), 5, false));
            }
            WrightsClientState.folders = lines;
            for (List<UUID> chosen : List.<List<UUID>>of(List.of(), List.of(id(1)), List.of(HOUSES), List.of(id(1), id(4)))) {
                PlanShelf.view = View.FOLDERS;
                chosen.forEach(id -> page.shelf().select(id, !id.equals(chosen.get(0)), false));
                MenuChecks.page(ToolPageTest.parts(new BlueprintMorePage(page.shelf(), page.doing())).all());
            }
        }
    }

    @Test
    void moreOffersOnlyWhatFitsTheChoice() {
        BlueprintMorePage more = new BlueprintMorePage(page.shelf(), page.doing());
        assertTrue(part(ToolPageTest.parts(more), "delete").locked());
        page.shelf().select(id(1), false, false);
        assertFalse(part(ToolPageTest.parts(more), "copy").locked());
        page.shelf().select(id(4), true, false);
        assertTrue(part(ToolPageTest.parts(more), "copy").locked());
        assertFalse(part(ToolPageTest.parts(more), "delete").locked());
        part(ToolPageTest.parts(more), "folder/" + HOUSES).click().run();
        assertEquals(2, sent.size());
    }

    @Test
    void theBlocksYouLackMostComeFirst() {
        List<BlueprintPayloads.MaterialLine> lines = List.of(new BlueprintPayloads.MaterialLine(1, 10, 10, 0, 0), new BlueprintPayloads.MaterialLine(2, 50, 1, -1, 0),
                new BlueprintPayloads.MaterialLine(3, 60, 0, 20, 20), new BlueprintPayloads.MaterialLine(4, 5, 0, 0, 0));
        List<PlanNeeds.Line> most = PlanNeeds.most(lines, 3);
        assertEquals(List.of(new PlanNeeds.Line(2, 1, 50), new PlanNeeds.Line(3, 40, 60), new PlanNeeds.Line(4, 0, 5)), most);
        assertEquals(new PlanNeeds.Line(1, 10, 10), PlanNeeds.most(lines, 4).get(3));
    }
}
