package com.wrights.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.wrights.client.HoldMenu.Entry;

class HoldMenuTreeTest {
    /** A player with everything unlocked, until a test says otherwise. */
    private static final class Player implements HoldMenuTree.Source {
        final Set<String> off = new HashSet<>();
        final Map<String, String> locks = new HashMap<>();
        final Map<String, String> last = new HashMap<>();
        final List<String> picked = new ArrayList<>();
        String using = "";

        @Override
        public boolean allowed(String path) {
            return !off.contains(path);
        }

        @Override
        public String lock(String path) {
            return locks.get(path);
        }

        @Override
        public boolean on(String path) {
            return (using + "/").startsWith(path + "/");
        }

        @Override
        public String last(String path) {
            return last.get(path);
        }

        @Override
        public void pick(String path) {
            picked.add(path);
            using = path;
        }
    }

    private final Player player = new Player();

    private List<Entry> level(String... path) {
        List<Entry> entries = HoldMenuTree.build(player);
        for (String id : path) {
            entries = find(entries, id).children();
        }
        return entries;
    }

    private static Entry find(List<Entry> entries, String id) {
        return entries.stream().filter(entry -> entry.id().equals(id)).findFirst().orElseThrow();
    }

    private static List<String> ids(List<Entry> entries) {
        return entries.stream().map(Entry::id).toList();
    }

    @Test
    void everyLevelIsInTheOrderThingsAreUnlocked() {
        assertEquals(List.of("info", "build", "dig", "storage", "routines", "link"), ids(level()));
        assertEquals(List.of("dump", "storage", "supply", "request", "machine", "none"), ids(level("storage")));
        assertEquals(List.of("place", "shape", "copy", "swap", "mirror", "carry"), ids(level("build")));
        assertEquals(List.of("to_me", "bridge", "stairs_up", "stairs_down"), ids(level("build", "place")));
        assertEquals(10, level("build", "shape").size());
        assertEquals(List.of("floor", "wall", "pillar", "beam", "circle"), ids(level("build", "swap")));
        assertEquals(List.of("blocks", "blueprints"), ids(level("build", "mirror")));
        assertEquals(List.of("harvest"), ids(level("routines")));
        assertEquals(List.of("pick_up", "drop"), ids(level("build", "carry")));
        assertEquals(List.of("quarry", "tunnel", "stairs_down", "stairs_up", "scan", "mine_ores", "look_ore"), ids(level("dig")));
    }

    @Test
    void moveSitsLastUntilThereIsABoxAndThenBesideBox() {
        player.locks.put("build/copy/move", "needs a box");
        assertEquals(List.of("corners", "box", "use", "move"), ids(level("build", "copy")));
        // Use template throws the box away, so it must not lie between Box and Move.
        player.locks.clear();
        assertEquals(List.of("corners", "box", "move", "use"), ids(level("build", "copy")));
    }

    @Test
    void lockedEntriesComeAfterTheOthersAndKeepTheirOrder() {
        player.locks.put("build/shape", "research");
        player.locks.put("build/swap", "research");
        assertEquals(List.of("place", "copy", "mirror", "carry", "shape", "swap"), ids(level("build")));
        assertTrue(level("build").get(4).locked());
    }

    @Test
    void lockedEntriesComeLastOnTheFirstAndThirdLevelToo() {
        player.locks.put("info", "research");
        player.locks.put("dig/quarry", "research");
        assertEquals(List.of("build", "dig", "storage", "routines", "link", "info"), ids(level()));
        assertEquals("quarry", ids(level("dig")).getLast());
    }

    /** Before Survey, Look for ore stands after what can be used. Ore orders is no tool to aim with, so it is only on the pages. */
    @Test
    void lookForOreIsLastUntilSurveyIsResearched() {
        player.locks.put("dig/look_ore", "research");
        player.locks.put("dig/scan", "research");
        assertEquals(List.of("scan", "look_ore"), ids(level("dig")).subList(5, 7));
        assertEquals(List.of("harvest"), ids(level("routines")));
    }

    @Test
    void aNewPlayerHasNoLockBetweenTwoOpenTools() {
        for (String path : List.of("build/shape", "build/copy", "build/swap", "build/mirror", "dig")) {
            player.locks.put(path, "research");
        }
        assertEquals(List.of("info", "build", "storage", "routines", "link", "dig"), ids(level()));
        assertEquals(List.of("place", "carry", "shape", "copy", "swap", "mirror"), ids(level("build")));
        assertFalse(level().get(0).locked());
    }

    @Test
    void aGroupIsLockedWhenEverythingInItIs() {
        player.off.addAll(List.of("build/place", "build/carry"));
        for (String tool : List.of("shape", "copy", "swap", "mirror")) {
            player.locks.put("build/" + tool, "research");
        }
        assertEquals("research", find(level(), "build").lockedKey());
    }

    @Test
    void whatTheServerTurnedOffIsHidden() {
        player.off.add("build/swap");
        player.off.add("dig/scan");
        assertEquals(List.of("place", "shape", "copy", "mirror", "carry"), ids(level("build")));
        assertFalse(ids(level("dig")).contains("scan"));
    }

    @Test
    void aGroupWithNothingInItIsHidden() {
        player.off.addAll(List.of("build/mirror/blocks", "build/mirror/blueprints", "info", "link", "storage", "routines/harvest", "build/carry"));
        assertEquals(List.of("place", "shape", "copy", "swap"), ids(level("build")));
        assertEquals(List.of("build", "dig"), ids(level()));
        player.off.addAll(List.of("build/place", "build/shape", "build/copy", "build/swap"));
        assertEquals(List.of("dig"), ids(level()));
    }

    @Test
    void buildGoesBackToTheToolLastUsedInIt() {
        for (String tool : List.of("place", "shape", "copy", "swap", "mirror", "carry")) {
            player.last.put("build", tool);
            find(level(), "build").select().run();
            assertEquals("build/" + tool, player.using);
        }
    }

    @Test
    void buildTakesTheFirstOpenToolWhenTheLastOneIsLockedOrUnknown() {
        player.last.put("build", "mirror");
        player.locks.put("build/mirror", "research");
        find(level(), "build").select().run();
        player.last.clear();
        find(level(), "build").select().run();
        assertEquals(List.of("build/place", "build/place"), player.picked);
    }

    @Test
    void leavesPickThemselves() {
        find(level(), "info").select().run();
        find(level("build", "place"), "bridge").select().run();
        find(level(), "link").select().run();
        assertEquals(List.of("info", "build/place/bridge", "link"), player.picked);
    }

    /** Info stands in the first row by itself, where the group that held only it stood. */
    @Test
    void infoIsADirectChoiceAndTheServerCanHideIt() {
        Entry info = level().getFirst();
        assertEquals("info", info.id());
        assertEquals(List.of(), info.children());
        assertEquals("tower", info.icon());
        assertEquals(new HoldMenuTree.Recent("info", "tower", null, "hud.wrights.main_info"), recent("info"));
        assertFalse(ids(level()).contains("wrights"));
        player.off.add("info");
        assertFalse(ids(level()).contains("info"));
        assertEquals(null, recent("info"));
    }

    @Test
    void routinesIsHarvestAndIsLockedWithIt() {
        find(level(), "routines").select().run();
        assertEquals("routines/harvest", player.using);
        player.locks.put("routines/harvest", "research");
        assertEquals("research", find(level(), "routines").lockedKey());
        assertEquals("routines", ids(level()).getLast());
    }

    /** Storage by itself takes up the tool with the role it had; a role inside picks that one. */
    @Test
    void storageIsAGroupOfItsOwnWithARoleInEachPlace() {
        find(level(), "storage").select().run();
        find(level("storage"), "request").select().run();
        assertEquals(List.of("storage", "storage/request"), player.picked);
        player.locks.put("storage/machine", "feeding");
        assertEquals("machine", ids(level("storage")).getLast());
        player.locks.put("storage", "tags");
        assertEquals("tags", find(level(), "storage").lockedKey());
        assertEquals("storage", ids(level()).getLast());
    }

    @Test
    void whileAWrightCarriesCarryStandsOnDrop() {
        player.last.put("build", "carry");
        player.locks.put("build/carry/pick_up", "drop first");
        assertEquals(List.of("drop", "pick_up"), ids(level("build", "carry")));
        find(level(), "build").select().run();
        assertEquals("build/carry", player.using);
        player.using = "build/carry/drop";
        HoldMenu menu = new HoldMenu(() -> HoldMenuTree.build(player));
        menu.open();
        assertEquals("build/carry/drop", menu.path());
        menu.openTop();
        menu.enter();
        assertEquals("carry", menu.entries().get(menu.selected()).id());
        menu.enter();
        assertEquals("drop", menu.entries().get(menu.selected()).id());
    }

    @Test
    void theMenuOpensOnBuildForEveryToolInside() {
        for (String tool : List.of("place/bridge", "shape/sphere", "copy/use", "swap/wall", "mirror/blocks", "carry/pick_up")) {
            player.using = "build/" + tool;
            HoldMenu menu = new HoldMenu(() -> HoldMenuTree.build(player));
            menu.open();
            assertEquals(player.using, menu.path());
            menu.openTop();
            assertEquals("build", menu.entries().get(menu.selected()).id());
            menu.enter();
            assertEquals(tool.substring(0, tool.indexOf('/')), menu.entries().get(menu.selected()).id());
            menu.enter();
            assertEquals(tool.substring(tool.indexOf('/') + 1), menu.entries().get(menu.selected()).id());
        }
    }

    @Test
    void theMenuOpensOnEveryOtherToolToo() {
        for (String tool : List.of("dig/quarry", "dig/mine_ores", "dig/look_ore", "info", "storage/dump", "storage/none", "routines/harvest", "link")) {
            player.using = tool;
            HoldMenu menu = new HoldMenu(() -> HoldMenuTree.build(player));
            menu.open();
            assertEquals(tool, menu.path());
        }
        assertEquals(List.of(), player.picked);
    }

    @Test
    void noIconIsUsedTwiceOnOneLevel() {
        distinctIcons(level());
    }

    private static void distinctIcons(List<Entry> entries) {
        assertEquals(entries.size(), entries.stream().map(Entry::icon).distinct().count(), () -> "icons of " + ids(entries));
        entries.forEach(entry -> distinctIcons(entry.children()));
    }

    @Test
    void theTreeHasThreeLevels() {
        for (Entry top : level()) {
            for (Entry middle : top.children()) {
                middle.children().forEach(leaf -> assertEquals(List.of(), leaf.children()));
            }
        }
    }

    /** The line over the hotbar has the same names as the menu. */
    @Test
    void theToolInUseIsNamedAsInTheMenu() {
        Map.of("dig/quarry", "Dig > Quarry", "build/copy/corners", "Build > Copy > Two corners", "build/swap/floor", "Build > Swap > Floor",
                "build/copy", "Build > Copy", "build/carry/pick_up", "Build > Move block > Pick up", "routines/harvest", "Routines > Harvest", "link", "Link", "info", "Info", "storage/supply", "Storage > Supply")
                .forEach((path, name) -> {
                    player.using = path;
                    assertEquals(name, com.wrights.TestLang.text(HoldMenuTree.name(() -> HoldMenuTree.build(player))));
                });
        player.using = "";
        assertEquals("", com.wrights.TestLang.text(HoldMenuTree.name(() -> HoldMenuTree.build(player))));
    }

    private static List<String> leaves(List<Entry> entries, String before) {
        List<String> paths = new ArrayList<>();
        for (Entry entry : entries) {
            if (entry.children().isEmpty()) {
                paths.add(before + entry.id());
            } else {
                paths.addAll(leaves(entry.children(), before + entry.id() + "/"));
            }
        }
        return paths;
    }

    /** With any tool in use, Shift + left-click opens its quick settings. Only these have none. */
    @Test
    void everyToolOpensItsQuickSettingsWithOneClick() {
        List<String> without = List.of("info", "build/carry/pick_up", "build/carry/drop", "storage/dump", "storage/storage", "storage/supply", "storage/request", "storage/machine", "storage/none");
        for (String path : leaves(level(), "")) {
            player.using = path;
            HoldMenu menu = new HoldMenu(() -> HoldMenuTree.build(player));
            menu.open();
            assertEquals(path, menu.path());
            assertEquals(without.contains(path) ? HoldMenu.Act.NO_SETTINGS : HoldMenu.Act.SETTINGS,
                    menu.click(at -> ControllerAim.settings(at) != ControllerAim.Settings.NONE), path);
            assertEquals(path, menu.path());
            assertEquals(List.of(), player.picked, "The click picked something");
        }
    }

    /** The row in a quick menu is the group the tool lies in now, whatever tool it is. */
    @Test
    void theQuickChoicesAreTheToolsOfItsOwnGroup() {
        for (String path : leaves(level(), "")) {
            player.using = path;
            List<Entry> row = HoldMenuTree.siblings(HoldMenuTree.build(player));
            int cut = path.lastIndexOf('/');
            List<Entry> group = cut < 0 ? List.of() : level(path.substring(0, cut).split("/"));
            // Alone in its group, there is nothing to choose between.
            group = group.size() < 2 ? List.of() : group;
            assertEquals(ids(group), ids(row), path);
            if (!group.isEmpty()) {
                assertTrue(find(row, path.substring(cut + 1)).on(), path + " is not marked");
            }
        }
        player.using = "dig/quarry";
        assertFalse(ids(HoldMenuTree.siblings(HoldMenuTree.build(player))).contains("harvest"));
    }

    @Test
    void aToolAloneInItsGroupHasNoRow() {
        player.using = "routines/harvest";
        assertEquals(List.of(), HoldMenuTree.siblings(HoldMenuTree.build(player)));
    }

    /** No quick menu of a tool has a list of its own. */
    @Test
    void everyQuickMenuReadsItsRowFromTheTree() throws Exception {
        for (String screen : List.of("PlaceTweakScreen", "ShapeTweakScreen", "MirrorTweakScreen", "CaptureTweakScreen", "MineTweakScreen")) {
            try (var in = getClass().getResourceAsStream(screen + ".class")) {
                String code = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.ISO_8859_1);
                assertTrue(code.contains("group"), screen + " does not ask the tree");
                assertFalse(code.contains("QuickEditScreen$Tile") && !screen.equals("MineTweakScreen"), screen + " has tiles of its own");
            }
        }
    }

    private HoldMenuTree.Recent recent(String path) {
        return HoldMenuTree.recent(HoldMenuTree.build(player), path);
    }

    @Test
    void aToolUsedLastIsNamedByWhatItLiesIn() {
        assertEquals(new HoldMenuTree.Recent("dig/quarry", "pit", "hud.wrights.hold_dig", "hud.wrights.mine_quarry"), recent("dig/quarry"));
        assertEquals("hud.wrights.tool_shape", recent("build/shape/box").groupKey());
        assertEquals(null, recent("link").groupKey());
        assertEquals(null, recent("jobs"), "Jobs is only a page, also when it was used last before");
    }

    @Test
    void whatIsLockedGoneOrOnlyAGroupIsNotOffered() {
        assertEquals(null, recent("build"));
        assertEquals(null, recent("build/shape"));
        assertEquals(null, recent("build/nothing"));
        player.locks.put("build/shape", "research");
        assertEquals(null, recent("build/shape/box"));
        player.off.add("dig");
        assertEquals(null, recent("dig/quarry"));
    }

    /** Only one of Pick up and Drop is open at a time, so they are remembered as one. */
    @Test
    void moveBlockIsOfferedWhateverIsCarried() {
        player.locks.put("build/carry/pick_up", "full");
        assertEquals("hud.wrights.main_carry", recent("build/carry").labelKey());
    }

    /** Whatever is in use before: going back to any place in the menu ends in that place. */
    @Test
    void everyToolCanBeGoneBackToFromEveryOther() {
        List<String> all = new ArrayList<>();
        leaves(HoldMenuTree.build(player), "", all);
        assertTrue(all.size() > 30);
        for (String from : all) {
            for (String to : all) {
                player.using = from;
                player.picked.clear();
                HoldMenuTree.choose(player, to);
                assertEquals(to, player.picked.getLast());
                // A form is only a setting: its tool must be in use, now or before.
                String tool = to.substring(0, Math.max(0, to.lastIndexOf('/')));
                if (to.startsWith("build/shape/") || to.startsWith("build/swap/") || to.startsWith("dig/")) {
                    assertTrue(from.startsWith(tool + "/") ? player.picked.size() == 1 : player.picked.equals(List.of(tool, to)), from + " to " + to + ": " + player.picked);
                } else {
                    assertEquals(1, player.picked.size(), from + " to " + to);
                }
            }
        }
    }

    private static void leaves(List<Entry> entries, String before, List<String> all) {
        for (Entry entry : entries) {
            if (entry.children().isEmpty()) {
                all.add(before + entry.id());
            }
            leaves(entry.children(), before + entry.id() + "/", all);
        }
    }

    @Test
    void theRowOfToolsUsedLastSaysWhichIsInUseAndWhichComesNext() {
        assertEquals("hud.wrights.recent_now", HoldMenuHud.recentFront(0, 1, 5));
        assertEquals(null, HoldMenuHud.recentFront(1, 1, 5));
        assertEquals("hud.wrights.recent_next", HoldMenuHud.recentFront(2, 1, 5));
        assertEquals("hud.wrights.recent_now", HoldMenuHud.recentFront(0, 4, 5));
        for (String key : List.of("recent_now", "recent_next", "recent_title", "recent_let_go", "recent_none", "recent_saving")) {
            assertTrue(com.wrights.TestLang.has("hud.wrights." + key), key);
        }
        for (boolean settings : new boolean[] {true, false}) {
            for (String[] row : HoldMenuHud.recentRows(settings)) {
                assertTrue(com.wrights.TestLang.has("hud.wrights.hold_key_" + row[0]) && com.wrights.TestLang.has("hud.wrights.hold_do_" + row[1]), row[1]);
            }
            assertEquals(settings ? "settings" : "choose", HoldMenuHud.recentRows(settings).get(2)[1]);
        }
    }
}
