package com.wrights.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import com.wrights.WrightsClientConfig;
import com.wrights.WrightsConfig;
import com.wrights.blueprint.Shapes;
import com.wrights.research.ResearchNode;

/**
 * What the Shift menu holds right now: every tool the server allows, and the modes inside each.
 * Each level is written in the order its entries can first be unlocked, and {@link #level} then moves
 * the locked ones behind the others, so none stands between two that can be used.
 */
final class HoldMenuTree {
    private static final int JOBS = 1;
    private static final int INFO = 2;
    private static final int LINK = 3;
    private static final int STORAGE = 5;
    private static final int CARRY = 6;

    /** What the menu asks about and does to the game. An entry's path is its ids from the first level: "build/shape/box". */
    interface Source {
        /** The server has it switched on. */
        boolean allowed(String path);

        /** What is missing before it can be picked, or null. */
        String lock(String path);

        /** It is in use, or something inside it is. */
        boolean on(String path);

        /** Id of the entry last used inside a group that is not a tool itself (Build, Wrights, Routines), or null. */
        String last(String path);

        void pick(String path);
    }

    private static final Source GAME = new Game();

    /** Tool last used inside Build, or null before the first one. */
    private static String buildLast;
    /** Copy was last on New template rather than Use template. */
    private static boolean copyNew = true;
    /** The one of Info and Link used last. */
    private static String wrightsLast;
    /** The way to dig used last. Harvest is not one of them. */
    private static int digLast = MineTool.QUARRY;

    private static Component named;
    private static int namedAt;

    private HoldMenuTree() {
    }

    static List<HoldMenu.Entry> build() {
        remember();
        return build(GAME);
    }

    /** The place in the menu of the tool in use: "build/shape/box". */
    static String inUse() {
        HoldMenu menu = new HoldMenu(HoldMenuTree::build);
        menu.open();
        return menu.path();
    }

    /** A tool in the list of those used last. {@code group} is what it lies in, or null. */
    record Recent(String path, String icon, String groupKey, String labelKey) {
        Component name() {
            return groupKey == null ? Component.translatable(labelKey) : Component.translatable(groupKey).append(" > ").append(Component.translatable(labelKey));
        }
    }

    /** That place in the menu, named by the group it was chosen in: "Shape > Box", "Dig > Quarry". Null when it is locked, gone or only holds others. */
    static Recent recent(List<HoldMenu.Entry> tree, String path) {
        List<HoldMenu.Entry> level = tree;
        HoldMenu.Entry group = null;
        HoldMenu.Entry found = null;
        for (String id : path.split("/")) {
            group = found;
            found = level.stream().filter(entry -> entry.id().equals(id) && !entry.locked()).findFirst().orElse(null);
            if (found == null) {
                return null;
            }
            level = found.children();
        }
        return found.children().isEmpty() || path.equals("build/carry")
                ? new Recent(path, found.icon(), group == null ? null : group.labelKey(), found.labelKey()) : null;
    }

    static boolean usable(String path) {
        return recent(build(), path) != null;
    }

    /** The tool in use as the list of those used last keeps it, or empty. Pick up and Drop are one: only one of them is open at a time. */
    static String used() {
        if (WrightsClientState.mode == WrightsClientState.Mode.NONE || ControllerAim.choosing()) {
            return "";
        }
        String path = inUse();
        path = path.startsWith("build/carry/") ? "build/carry" : path;
        return recent(build(), path) == null ? "" : path;
    }

    /** Switches to a tool from anywhere, as going to it in the menu does. */
    static void choose(String path) {
        choose(GAME, path);
    }

    static void choose(Source source, String path) {
        // A form of Shape or Swap and a way to dig are settings of their tool: that comes first.
        String tool = path.startsWith("build/shape/") ? "build/shape" : path.startsWith("build/swap/") ? "build/swap" : path.startsWith("dig/") ? "dig" : null;
        if (tool != null && !source.on(tool)) {
            source.pick(tool);
        }
        source.pick(path);
    }

    /** The tool in use by the names of the menu: "Dig > Quarry". Empty with none. Read once a tick, as it is on the screen all the time. */
    static Component name() {
        var player = Minecraft.getInstance().player;
        int tick = player == null ? -1 : player.tickCount;
        if (named == null || tick != namedAt) {
            named = name(HoldMenuTree::build);
            namedAt = tick;
        }
        return named;
    }

    /** The group the tool in use lies in, itself with it. Empty for a tool that is in none, or alone in it. */
    static List<HoldMenu.Entry> siblings(List<HoldMenu.Entry> tree) {
        HoldMenu menu = new HoldMenu(() -> tree);
        menu.open();
        List<HoldMenu.Entry> entries = menu.entries();
        return menu.level() == 0 || entries.size() < 2 ? List.of() : entries;
    }

    static Component name(Supplier<List<HoldMenu.Entry>> tree) {
        HoldMenu menu = new HoldMenu(tree);
        menu.open();
        return QuickEditScreen.path(menu.names().toArray(String[]::new));
    }

    static List<HoldMenu.Entry> build(Source source) {
        return level(
                folder(source, "wrights", "hud.wrights.hold_wrights", "drone", level(
                        leaf(source, "wrights/info", "hud.wrights.main_info", "tower"),
                        leaf(source, "wrights/link", "hud.wrights.hold_link", "copy"))),
                leaf(source, "jobs", "hud.wrights.main_jobs", "parts"),
                folder(source, "build", "hud.wrights.main_build", "house", level(
                        tool(source, "build/place", "hud.wrights.tool_place", "path", level(
                                leaf(source, "build/place/to_me", "menu.wrights.place_aim_me", "path"),
                                leaf(source, "build/place/bridge", "menu.wrights.place_aim_bridge", "bridge"),
                                leaf(source, "build/place/stairs_up", "hud.wrights.mine_stairs_up", "stairs"),
                                leaf(source, "build/place/stairs_down", "hud.wrights.mine_stairs_down", "stairs_down"))),
                        tool(source, "build/shape", "hud.wrights.tool_shape", "sphere", shapes(source)),
                        tool(source, "build/copy", "hud.wrights.hold_copy", "copy", level(
                                leaf(source, "build/copy/corners", "hud.wrights.mode_corners", "floor"),
                                leaf(source, "build/copy/box", "hud.wrights.mode_box", "box"),
                                // Beside Box: Use template drops the box that Move needs. Locked, it still comes last.
                                leaf(source, "build/copy/move", "hud.wrights.mode_move", "path"),
                                leaf(source, "build/copy/use", "hud.wrights.tool_build", "house"))),
                        tool(source, "build/swap", "hud.wrights.hold_swap", "swap", forms(source)),
                        tool(source, "build/mirror", "hud.wrights.tool_mirror", "mirror", level(
                                leaf(source, "build/mirror/blocks", "menu.wrights.mirror_blocks", "cube"),
                                leaf(source, "build/mirror/blueprints", "menu.wrights.mirror_blueprints", "house"))),
                        // While a wright carries only Drop is open, so the menu stands on it.
                        tool(source, "build/carry", "hud.wrights.main_carry", "cube", level(
                                leaf(source, "build/carry/pick_up", "hud.wrights.carry_pick_up", "cube"),
                                leaf(source, "build/carry/drop", "hud.wrights.carry_drop", "box"))))),
                tool(source, "dig", "hud.wrights.hold_dig", "pit", level(
                        leaf(source, "dig/quarry", "hud.wrights.mine_quarry", icon(MineTool.QUARRY)),
                        leaf(source, "dig/tunnel", "hud.wrights.mine_dig", icon(MineTool.TUNNEL)),
                        leaf(source, "dig/stairs_down", "hud.wrights.mine_stairs_down", icon(MineTool.STAIRS_DOWN)),
                        leaf(source, "dig/stairs_up", "hud.wrights.mine_stairs_up", icon(MineTool.STAIRS_UP)),
                        leaf(source, "dig/scan", "hud.wrights.mine_scan", icon(MineTool.SCAN)),
                        leaf(source, "dig/mine_ores", "hud.wrights.mine_ores", icon(MineTool.MINE_ORES)),
                        leaf(source, "dig/look_ore", "hud.wrights.mine_look_ore", icon(MineTool.LOOK)))),
                // The roles of chests. They are set up here; what is carried between them is a routine.
                tool(source, "storage", "hud.wrights.hold_storage", "box", roles(source)),
                // Work that goes on by itself.
                folder(source, "routines", "hud.wrights.main_routines", "swap", level(
                        leaf(source, "routines/harvest", "hud.wrights.mine_harvest", icon(MineTool.HARVEST)))));
    }

    /** The Build tool used last. */
    static String lastBuild() {
        return GAME.last("build");
    }

    /** The way to dig used last, for the pages and tools of Dig. */
    static int lastDig() {
        int style = MineTool.style();
        return style == MineTool.HARVEST ? digLast : style;
    }

    private static List<HoldMenu.Entry> shapes(Source source) {
        List<HoldMenu.Entry> kinds = new ArrayList<>();
        for (Shapes.Kind kind : ShapeTweakScreen.shapeKindOrder()) {
            String name = kind.name().toLowerCase(Locale.ROOT);
            kinds.add(leaf(source, "build/shape/" + name, "menu.wrights.shape_kind_" + name, icon(kind)));
        }
        return level(kinds.toArray(HoldMenu.Entry[]::new));
    }

    /** The row of roles over a chest, and "No tag" last. */
    private static List<HoldMenu.Entry> roles(Source source) {
        List<HoldMenu.Entry> roles = new ArrayList<>();
        for (com.wrights.logistics.ChestRole role : StorageTool.ROLES) {
            roles.add(leaf(source, "storage/" + role(role), StorageTool.nameKey(role), StorageTool.icon(role)));
        }
        return level(roles.toArray(HoldMenu.Entry[]::new));
    }

    private static String role(@org.jetbrains.annotations.Nullable com.wrights.logistics.ChestRole role) {
        return role == null ? "none" : role.id();
    }

    private static List<HoldMenu.Entry> forms(Source source) {
        List<HoldMenu.Entry> forms = new ArrayList<>();
        for (Shapes.ExchangeForm form : Shapes.ExchangeForm.exchangeForms()) {
            forms.add(leaf(source, "build/swap/" + form.name().toLowerCase(Locale.ROOT), form.langKey(), icon(form)));
        }
        return level(forms.toArray(HoldMenu.Entry[]::new));
    }

    /** One level without the entries that are switched off (null), the locked ones last. */
    private static List<HoldMenu.Entry> level(HoldMenu.Entry... entries) {
        List<HoldMenu.Entry> level = new ArrayList<>();
        for (HoldMenu.Entry entry : entries) {
            if (entry != null) {
                level.add(entry);
            }
        }
        // A stable sort: apart from the locks the order stays as written.
        level.sort(Comparator.comparing(HoldMenu.Entry::locked));
        return List.copyOf(level);
    }

    private static HoldMenu.Entry leaf(Source source, String path, String label, String icon) {
        return source.allowed(path) ? entry(source, path, label, icon, source.lock(path), () -> source.pick(path), List.of()) : null;
    }

    /** A tool with modes inside. Picking it leaves the mode to the tool, which remembers its own. */
    private static HoldMenu.Entry tool(Source source, String path, String label, String icon, List<HoldMenu.Entry> modes) {
        return group(source, path, label, icon, modes, () -> source.pick(path));
    }

    /** Only holds other entries. Picking it picks the one last used, or the first that is open. */
    private static HoldMenu.Entry folder(Source source, String path, String label, String icon, List<HoldMenu.Entry> inside) {
        return group(source, path, label, icon, inside, () -> {
            String last = source.last(path);
            inside.stream().filter(entry -> !entry.locked())
                    .min(Comparator.comparing(entry -> !entry.id().equals(last)))
                    .ifPresent(entry -> entry.select().run());
        });
    }

    private static HoldMenu.Entry group(Source source, String path, String label, String icon, List<HoldMenu.Entry> inside, Runnable select) {
        if (inside.isEmpty() || !source.allowed(path)) {
            return null;
        }
        String lock = source.lock(path);
        // The open ones come first, so a locked first entry means they all are.
        return entry(source, path, label, icon, lock == null ? inside.get(0).lockedKey() : lock, select, inside);
    }

    private static HoldMenu.Entry entry(Source source, String path, String label, String icon, String lock, Runnable select,
            List<HoldMenu.Entry> children) {
        return new HoldMenu.Entry(path.substring(path.lastIndexOf('/') + 1), label, icon, lock, source.on(path), select, children);
    }

    /** Notes what is in use, so Build, Copy and Wrights can go back to it. Called every tick the controller is held. */
    static void remember() {
        String tool = making() || WrightsClientState.blueprintToolActive() ? "copy"
                : WrightsClientState.placeToolActive() ? "place"
                : WrightsClientState.shapeToolActive() ? "shape"
                : WrightsClientState.exchangeToolActive() ? "swap"
                : WrightsClientState.mirrorToolActive() ? "mirror"
                : CarryTool.active() ? "carry" : null;
        if (tool != null) {
            buildLast = tool;
        }
        if (making()) {
            copyNew = true;
        } else if (WrightsClientState.blueprintToolActive()) {
            copyNew = false;
        }
        if (MineTool.active()) {
            if (MineTool.style() != MineTool.HARVEST) {
                digLast = MineTool.style();
            }
        }
        switch (WrightsClientState.currentMainMode()) {
            case INFO -> wrightsLast = "info";
            case LINK -> wrightsLast = "link";
            default -> {
            }
        }
    }

    private static boolean making() {
        return WrightsClientState.mode == WrightsClientState.Mode.CAPTURE
                || WrightsClientState.mode == WrightsClientState.Mode.SAVING;
    }

    /** The menu on the running game. */
    private static final class Game implements Source {
        @Override
        public boolean allowed(String path) {
            return switch (path) {
                case "build/place" -> WrightsConfig.allowPlaceTool();
                case "build/shape" -> WrightsConfig.allowShape();
                case "build/copy/corners", "build/copy/box", "build/copy/move" -> WrightsConfig.allowCapture();
                case "build/copy/use" -> WrightsConfig.allowPlace();
                case "build/swap" -> WrightsConfig.allowExchange();
                case "build/mirror/blocks" -> WrightsConfig.allowMirrorBlocks();
                case "build/mirror/blueprints" -> WrightsConfig.allowMirrorBlueprints();
                case "jobs" -> WrightsConfig.allowJobs();
                case "wrights/info" -> WrightsConfig.allowInfo();
                case "wrights/link" -> WrightsConfig.allowLink();
                case "storage" -> StorageTool.allowed();
                case "routines/harvest" -> WrightsConfig.allowMining();
                case "build/carry" -> CarryTool.allowed();
                case "dig" -> WrightsConfig.allowMining();
                case "dig/scan", "dig/mine_ores", "dig/look_ore" -> WrightsConfig.allowScan();
                default -> true;
            };
        }

        @Override
        public String lock(String path) {
            return switch (path) {
                case "build/shape" -> BuildModes.lockedKey(ResearchNode.SHAPE);
                case "build/copy" -> BuildModes.lockedKey(ResearchNode.BLUEPRINTS);
                // Coming back from another tool starts without a box.
                case "build/copy/move" -> making() && WrightsClientState.hasBox() ? null : "hud.wrights.mode_move_need";
                case "build/swap" -> BuildModes.lockedKey(ResearchNode.EXCHANGE);
                case "build/mirror" -> BuildModes.lockedKey(ResearchNode.MIRROR);
                case "storage" -> StorageTool.lockedKey();
                case "storage/machine" -> BuildModes.lockedKey(com.wrights.logistics.StorageEdits.MACHINES);
                case "build/carry/pick_up" -> CarryTool.carrying() ? "hud.wrights.carry_full" : null;
                case "build/carry/drop" -> CarryTool.carrying() ? null : "hud.wrights.carry_empty";
                case "dig" -> BuildModes.lockedKey(ResearchNode.MINING);
                case "routines/harvest" -> BuildModes.lockedKey(ResearchNode.HARVEST);
                case "dig/scan", "dig/mine_ores" -> MineTool.oresLockedKey();
                case "dig/look_ore" -> BuildModes.lockedKey(ResearchNode.SURVEY);
                default -> null;
            };
        }

        @Override
        public boolean on(String path) {
            int main = WrightsClientState.currentMainMode();
            return switch (path) {
                case "build" -> main == 0 || main == CARRY;
                case "build/place" -> WrightsClientState.placeToolActive();
                case "build/place/to_me" -> placing(1);
                case "build/place/bridge" -> placing(2);
                case "build/place/stairs_up" -> placing(3) && WrightsClientConfig.placeStairsUp();
                case "build/place/stairs_down" -> placing(3) && !WrightsClientConfig.placeStairsUp();
                case "build/shape" -> WrightsClientState.shapeToolActive();
                case "build/copy" -> making() || WrightsClientState.blueprintToolActive();
                case "build/copy/corners" -> capturing(WrightsClientState.CaptureStyle.CORNERS);
                case "build/copy/box" -> capturing(WrightsClientState.CaptureStyle.BOX);
                case "build/copy/move" -> capturing(WrightsClientState.CaptureStyle.MOVE);
                case "build/copy/use" -> WrightsClientState.blueprintToolActive();
                case "build/swap" -> WrightsClientState.exchangeToolActive();
                case "build/mirror" -> WrightsClientState.mirrorToolActive();
                case "build/mirror/blocks" -> WrightsClientConfig.mirrorBlocks();
                case "build/mirror/blueprints" -> !WrightsClientConfig.mirrorBlocks();
                case "wrights" -> main == INFO || main == LINK;
                case "routines" -> harvesting();
                case "routines/harvest" -> harvesting();
                case "jobs" -> main == JOBS;
                case "wrights/info" -> main == INFO;
                case "wrights/link" -> main == LINK;
                case "storage" -> main == STORAGE;
                case "build/carry" -> main == CARRY;
                case "build/carry/pick_up" -> main == CARRY && !CarryTool.carrying();
                case "build/carry/drop" -> main == CARRY && CarryTool.carrying();
                case "dig" -> MineTool.active() && !harvesting();
                default -> path.startsWith("build/shape/") ? kind(path).ordinal() == WrightsClientConfig.SHAPE_KIND.get()
                        : path.startsWith("build/swap/") ? form(path) == exchangeForm()
                        : path.startsWith("storage/") ? main == STORAGE && path.equals("storage/" + role(StorageTool.ROLES[StorageTool.picked()]))
                        : path.startsWith("dig/") && digStyle(path) == MineTool.style();
            };
        }

        @Override
        public String last(String path) {
            if (path.equals("wrights")) {
                return wrightsLast;
            }
            if (path.equals("routines")) {
                return "harvest";
            }
            if (CarryTool.carrying()) {
                return "carry";
            }
            if (buildLast != null) {
                return buildLast;
            }
            // The tool saved from the last time the game ran.
            return switch (WrightsClientConfig.LAST_BUILD_TOOL.get()) {
                case 0 -> "copy";
                case 1 -> "mirror";
                case 2 -> "shape";
                case 4 -> "swap";
                default -> "place";
            };
        }

        @Override
        public void pick(String path) {
            switch (path) {
                case "build/place" -> WrightsClientState.selectPlaceTool();
                case "build/place/to_me" -> WrightsClientState.choosePlaceStyle(1);
                case "build/place/bridge" -> WrightsClientState.choosePlaceStyle(2);
                case "build/place/stairs_up", "build/place/stairs_down" -> {
                    WrightsClientConfig.setPlaceStairsUp(path.equals("build/place/stairs_up"));
                    WrightsClientState.choosePlaceStyle(3);
                }
                case "build/shape" -> WrightsClientState.selectShapeTool();
                case "build/copy" -> {
                    if (WrightsConfig.allowCapture() && (copyNew || !WrightsConfig.allowPlace())) {
                        WrightsClientState.enterNewTemplate();
                    } else {
                        WrightsClientState.selectBlueprintTool();
                    }
                }
                case "build/copy/corners" -> WrightsClientState.chooseCaptureStyle(WrightsClientState.CaptureStyle.CORNERS);
                case "build/copy/box" -> WrightsClientState.chooseCaptureStyle(WrightsClientState.CaptureStyle.BOX);
                case "build/copy/move" -> WrightsClientState.chooseCaptureStyle(WrightsClientState.CaptureStyle.MOVE);
                case "build/copy/use" -> WrightsClientState.selectBlueprintTool();
                case "build/swap" -> WrightsClientState.selectExchangeTool();
                case "build/mirror" -> WrightsClientState.selectMirrorMode(WrightsClientConfig.mirrorBlocks());
                case "build/mirror/blocks" -> WrightsClientState.selectMirrorTool();
                case "build/mirror/blueprints" -> WrightsClientState.selectMirrorPlans();
                case "jobs" -> WrightsClientState.enterJobs();
                case "wrights/info" -> WrightsClientState.enterInfo();
                case "wrights/link" -> WrightsClientState.enterLink();
                case "storage" -> WrightsClientState.enterStorage();
                case "routines/harvest" -> {
                    MineTool.choose(MineTool.HARVEST);
                    WrightsClientState.enterMine();
                }
                case "build/carry", "build/carry/pick_up", "build/carry/drop" -> WrightsClientState.enterCarry();
                case "dig" -> {
                    WrightsClientConfig.setMineStyle(lastDig());
                    WrightsClientState.enterMine();
                }
                default -> {
                    if (path.startsWith("build/shape/")) {
                        WrightsClientConfig.setShapeKind(kind(path).ordinal());
                    } else if (path.startsWith("build/swap/")) {
                        WrightsClientConfig.applyExchangeForm(form(path).ordinal(), Minecraft.getInstance().player);
                    } else if (path.startsWith("storage/")) {
                        for (int i = 0; i < StorageTool.ROLES.length; i++) {
                            if (path.equals("storage/" + role(StorageTool.ROLES[i]))) {
                                StorageTool.pick(i);
                            }
                        }
                        WrightsClientState.enterStorage();
                    } else if (path.startsWith("dig/")) {
                        MineTool.choose(digStyle(path));
                    }
                }
            }
        }

        private static boolean harvesting() {
            return MineTool.active() && MineTool.style() == MineTool.HARVEST;
        }

        private static boolean placing(int style) {
            return WrightsClientState.placeToolActive() && WrightsClientConfig.placeStyle() == style;
        }

        private static boolean capturing(WrightsClientState.CaptureStyle style) {
            return making() && WrightsClientState.captureStyle == style;
        }

        /** Stairs belongs to Place now; Swap shows Floor for an old setting. */
        private static Shapes.ExchangeForm exchangeForm() {
            Shapes.ExchangeForm form = WrightsClientConfig.exchangeForm();
            return form.stairsPath() ? Shapes.ExchangeForm.FLOOR : form;
        }

        private static Shapes.Kind kind(String path) {
            return Shapes.Kind.valueOf(name(path));
        }

        private static Shapes.ExchangeForm form(String path) {
            return Shapes.ExchangeForm.valueOf(name(path));
        }

        private static String name(String path) {
            return path.substring(path.lastIndexOf('/') + 1).toUpperCase(Locale.ROOT);
        }

        private static int digStyle(String path) {
            return switch (path) {
                case "dig/tunnel" -> MineTool.TUNNEL;
                case "dig/stairs_down" -> MineTool.STAIRS_DOWN;
                case "dig/stairs_up" -> MineTool.STAIRS_UP;
                case "dig/scan" -> MineTool.SCAN;
                case "dig/mine_ores" -> MineTool.MINE_ORES;
                case "dig/look_ore" -> MineTool.LOOK;
                default -> MineTool.QUARRY;
            };
        }
    }

    static String icon(Shapes.Kind kind) {
        return switch (kind) {
            case CIRCLE -> "circle";
            case RING -> "ring";
            case SQUARE -> "wall";
            case RECTANGLE -> "floor";
            case BOX -> "box";
            case SPHERE -> "sphere";
            case CUBE -> "cube";
            case CYLINDER -> "cyl";
            case DOME -> "dome";
            case PYRAMID -> "pyramid";
        };
    }

    static String icon(Shapes.ExchangeForm form) {
        return switch (form) {
            case WALL -> "wall";
            case PILLAR -> "cyl";
            case BEAM -> "path";
            case CIRCLE -> "circle";
            default -> "floor";
        };
    }

    /** Icon of a Mining mode. */
    static String icon(int style) {
        return switch (style) {
            case MineTool.TUNNEL -> "tunnel";
            case MineTool.STAIRS_DOWN -> "stairs_down";
            case MineTool.STAIRS_UP -> "stairs";
            case MineTool.HARVEST -> "crystal";
            case MineTool.SCAN -> "cube";
            case MineTool.MINE_ORES -> "ore";
            case MineTool.LOOK -> "drone";
            default -> "pit";
        };
    }
}
