package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.minecraft.Util;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.wrights.TestConfigs;
import com.wrights.client.PlanShelf.Side;
import com.wrights.client.PlanShelf.View;
import com.wrights.network.BlueprintPayloads;
import com.wrights.network.BlueprintPayloads.ShelfEdit;

import static org.junit.jupiter.api.Assertions.*;

class PlanShelfTest {
    static final UUID ROOT = Util.NIL_UUID;
    static final UUID HOUSES = id(100);
    static final UUID SMALL = id(101);

    private final List<CustomPacketPayload> sent = new ArrayList<>();
    private PlanShelf shelf;

    static UUID id(int n) {
        return new UUID(1, n);
    }

    static BlueprintPayloads.Summary plan(int n, String name, UUID folder, int order, boolean star, int uses, long last) {
        return new BlueprintPayloads.Summary(id(n), name, n, 2, 3, n * 10, "Home", folder, order, star, uses, last);
    }

    /** Barn, Houses[Small[Hut], Villa], Tower, Well. */
    static void library() {
        WrightsClientState.library = List.of(plan(1, "Barn", ROOT, 0, false, 0, 0), plan(2, "Villa", HOUSES, 1, true, 5, 100),
                plan(3, "Hut", SMALL, 0, false, 1, 300), plan(4, "Tower", ROOT, 2, true, 9, 200), plan(5, "Well", ROOT, 3, false, 0, 0));
        WrightsClientState.folders = List.of(new BlueprintPayloads.FolderLine(HOUSES, "Houses", ROOT, 1, false),
                new BlueprintPayloads.FolderLine(SMALL, "Small", HOUSES, 0, false));
        WrightsClientState.libraryKnown = true;
        WrightsClientState.libraryGlobal = false;
        WrightsClientState.selected = null;
        PlanShelf.view = View.ALL;
        PlanShelf.here = ROOT;
        PlanShelf.query = "";
    }

    @BeforeEach
    void fresh() {
        TestConfigs.fresh();
        library();
        shelf = new PlanShelf(sent::add);
    }

    private List<String> names() {
        return shelf.rows().stream().map(BlueprintList.Row::name).toList();
    }

    private static void edit(CustomPacketPayload sent, int action, UUID id, boolean folder, UUID parent, int index) {
        ShelfEdit edit = (ShelfEdit) sent;
        assertEquals(List.of(action, id, folder, parent, index), List.of(edit.action(), edit.id(), edit.folder(), edit.parent(), edit.index()));
    }

    @Test
    void allShowsEveryBlueprintAlsoThoseInFolders() {
        assertEquals(List.of("Barn", "Hut", "Villa", "Tower", "Well"), names());
    }

    @Test
    void theOtherTabsShowWhatTheySay() {
        shelf.show(View.LAST);
        assertEquals(List.of("Hut", "Tower", "Villa"), names());
        shelf.show(View.MOST);
        assertEquals(List.of("Tower", "Villa", "Hut"), names());
        shelf.show(View.FAVORITES);
        assertEquals(List.of("Tower", "Villa"), names());
        shelf.show(View.FOLDERS);
        assertEquals(List.of("Barn", "Houses", "Tower", "Well"), names());
    }

    @Test
    void foldersOpenAndGoUpAgain() {
        shelf.show(View.FOLDERS);
        shelf.enter(HOUSES);
        assertEquals(List.of("Small", "Villa"), names());
        shelf.enter(SMALL);
        assertEquals(List.of("Hut"), names());
        assertTrue(shelf.up());
        assertEquals(List.of("Small", "Villa"), names());
        assertTrue(shelf.up());
        assertFalse(shelf.up(), "already at the top");
        assertEquals(ROOT, PlanShelf.here);
    }

    @Test
    void aFolderThatIsGoneLeavesYouInWhatHeldIt() {
        shelf.show(View.FOLDERS);
        shelf.enter(HOUSES);
        WrightsClientState.folders = List.of();
        shelf.sync();
        assertEquals(ROOT, PlanShelf.here);
    }

    @Test
    void searchLooksInEveryFolder() {
        PlanShelf.query = " hU";
        assertEquals(List.of("Hut"), names());
        shelf.show(View.FOLDERS);
        assertEquals(List.of("Hut"), names());
        PlanShelf.query = "house";
        assertEquals(List.of("Houses"), names());
    }

    @Test
    void sortsBothWaysAndRemembersForEachTab() {
        shelf.sort(BlueprintList.SortKey.BLOCKS.ordinal());
        assertEquals(List.of("Well", "Tower", "Hut", "Villa", "Barn"), names());
        shelf.sort(BlueprintList.SortKey.BLOCKS.ordinal());
        assertEquals(List.of("Barn", "Villa", "Hut", "Tower", "Well"), names());
        shelf.show(View.FAVORITES);
        assertEquals(List.of("Tower", "Villa"), names(), "the other tab keeps its own");
    }

    @Test
    void choosesOneSeveralAndARow() {
        shelf.select(id(1), false, false);
        assertEquals(List.of(id(1)), shelf.marked());
        shelf.select(id(4), true, false);
        assertEquals(List.of(id(1), id(4)), shelf.marked());
        assertNull(shelf.blueprint(), "one at a time can be built");
        shelf.select(id(4), true, false);
        assertEquals(id(1), shelf.blueprint().id());
        shelf.select(id(4), false, true);
        assertEquals(List.of(id(1), id(3), id(2), id(4)), shelf.marked());
        shelf.select(id(5), false, false);
        assertEquals(List.of(id(5)), shelf.marked());
        assertEquals(id(5), WrightsClientState.selected);
    }

    @Test
    void deleteAsksFirstAndThenChoosesTheNext() {
        shelf.select(id(1), false, false);
        shelf.select(id(3), true, false);
        shelf.delete();
        assertTrue(sent.isEmpty());
        assertTrue(shelf.confirming());
        shelf.delete();
        assertEquals(List.of(new BlueprintPayloads.DeleteBlueprint(id(1)), new BlueprintPayloads.DeleteBlueprint(id(3))), sent);
        assertEquals(List.of(id(2)), shelf.marked());
        assertFalse(shelf.confirming());
    }

    @Test
    void aNewChoiceTakesBackTheQuestion() {
        shelf.select(id(1), false, false);
        shelf.delete();
        shelf.select(id(4), false, false);
        assertFalse(shelf.confirming());
        shelf.delete();
        assertTrue(sent.isEmpty(), "asks again for the new one");
    }

    @Test
    void deletesAFolderAsAFolder() {
        shelf.show(View.FOLDERS);
        shelf.select(HOUSES, false, false);
        shelf.delete();
        shelf.delete();
        edit(sent.get(0), ShelfEdit.DELETE, HOUSES, true, ROOT, 0);
    }

    @Test
    void dropsSeveralIntoAFolder() {
        shelf.show(View.FOLDERS);
        shelf.select(id(1), false, false);
        shelf.select(id(5), true, false);
        shelf.drop(id(1), HOUSES, Side.INTO);
        assertEquals(2, sent.size());
        edit(sent.get(0), ShelfEdit.MOVE, id(1), false, HOUSES, 1_000_000);
        edit(sent.get(1), ShelfEdit.MOVE, id(5), false, HOUSES, 1_000_000);
    }

    @Test
    void aFolderNeverGoesIntoItself() {
        shelf.show(View.FOLDERS);
        shelf.select(HOUSES, false, false);
        shelf.drop(HOUSES, HOUSES, Side.INTO);
        shelf.moveTo(SMALL);
        assertTrue(sent.isEmpty());
    }

    @Test
    void movesInTheOrderMadeByHand() {
        shelf.show(View.FOLDERS);
        shelf.drop(id(1), id(4), Side.AFTER);
        edit(sent.get(0), ShelfEdit.MOVE, id(1), false, ROOT, 2);
        shelf.drop(id(5), id(1), Side.BEFORE);
        edit(sent.get(1), ShelfEdit.MOVE, id(5), false, ROOT, 0);
        PlanShelf.query = "e";
        shelf.drop(id(5), id(4), Side.BEFORE);
        shelf.sort(BlueprintList.SortKey.NAME.ordinal());
        PlanShelf.query = "";
        shelf.drop(id(5), id(1), Side.BEFORE);
        assertEquals(2, sent.size(), "only in the order made by hand, with everything in view");
    }

    @Test
    void theOtherTabsKeepTheirOwnOrder() {
        shelf.show(View.FAVORITES);
        shelf.sort(BlueprintList.SortKey.MANUAL.ordinal());
        List<String> before = names();
        shelf.drop(shelf.rows().get(0).id(), shelf.rows().get(1).id(), Side.AFTER);
        assertEquals(List.of(before.get(1), before.get(0)), names());
        assertTrue(sent.isEmpty());
    }

    @Test
    void namesTheCopyWhenItComes() {
        shelf.select(id(2), false, false);
        shelf.duplicate();
        UUID copy = ((BlueprintPayloads.DuplicateBlueprint) sent.get(0)).copyId();
        assertFalse(shelf.takeNaming());
        List<BlueprintPayloads.Summary> more = new ArrayList<>(WrightsClientState.library);
        more.add(new BlueprintPayloads.Summary(copy, "Villa 2", 1, 1, 1, 1, "", HOUSES, 2, false, 0, 0));
        WrightsClientState.library = more;
        shelf.sync();
        assertEquals(List.of(copy), shelf.marked());
        assertTrue(shelf.takeNaming());
        assertFalse(shelf.takeNaming(), "only once");
    }

    @Test
    void aNewFolderIsMadeWhereYouAre() {
        shelf.show(View.FOLDERS);
        shelf.enter(HOUSES);
        shelf.newFolder("New folder");
        ShelfEdit edit = (ShelfEdit) sent.get(0);
        assertEquals(ShelfEdit.CREATE, edit.action());
        assertEquals(HOUSES, edit.parent());
        assertEquals("New folder", edit.name());
    }

    @Test
    void renamesBlueprintsAndFolders() {
        shelf.select(id(1), false, false);
        shelf.rename("Shed");
        assertEquals(new BlueprintPayloads.RenameBlueprint(id(1), "Shed"), sent.get(0));
        shelf.show(View.FOLDERS);
        shelf.select(HOUSES, false, false);
        shelf.rename("Homes");
        assertEquals("Homes", ((ShelfEdit) sent.get(1)).name());
        assertEquals(ShelfEdit.RENAME, ((ShelfEdit) sent.get(1)).action());
    }

    @Test
    void sendsSeveralToTheOtherLibrary() {
        shelf.show(View.FOLDERS);
        shelf.select(id(1), false, false);
        shelf.select(HOUSES, true, false);
        shelf.select(id(4), true, false);
        shelf.toOtherLibrary();
        assertEquals(List.of(new BlueprintPayloads.LibraryMove(id(1), true), new BlueprintPayloads.LibraryMove(id(4), true)), sent);
    }
}
