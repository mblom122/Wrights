package com.wrights;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.neoforged.neoforge.common.ModConfigSpec;

import com.wrights.blueprint.Mirror;

public final class WrightsClientConfig {
    public static final int[] COLORS = {
            0xF0C420,
            0xC47A3A,
            0x7EB6FF,
            0x6FCF97,
            0xE7EEF4,
            0xE07A7A
    };

    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    public static final ModConfigSpec.IntValue WALL_RED = BUILDER
            .comment("Selection wall color, red channel.")
            .defineInRange("wallRed", 240, 0, 255);
    public static final ModConfigSpec.IntValue WALL_GREEN = BUILDER
            .defineInRange("wallGreen", 196, 0, 255);
    public static final ModConfigSpec.IntValue WALL_BLUE = BUILDER
            .defineInRange("wallBlue", 32, 0, 255);
    public static final ModConfigSpec.IntValue WALL_TRANSPARENCY = BUILDER
            .comment("How see-through the selection walls are, from 0 to 100 percent.")
            .defineInRange("wallTransparency", 20, 0, 100);
    public static final ModConfigSpec.IntValue EDGE_RED = BUILDER
            .defineInRange("edgeRed", 255, 0, 255);
    public static final ModConfigSpec.IntValue EDGE_GREEN = BUILDER
            .defineInRange("edgeGreen", 214, 0, 255);
    public static final ModConfigSpec.IntValue EDGE_BLUE = BUILDER
            .defineInRange("edgeBlue", 64, 0, 255);
    public static final ModConfigSpec.IntValue EDGE_OPACITY = BUILDER
            .comment("How solid the selection outline is, from 0 to 100 percent.")
            .defineInRange("edgeOpacity", 100, 0, 100);
    public static final ModConfigSpec.IntValue QUEUE_EDGE_RED = BUILDER
            .comment("Outline color of a queued build, red channel.")
            .defineInRange("queueEdgeRed", 111, 0, 255);
    public static final ModConfigSpec.IntValue QUEUE_EDGE_GREEN = BUILDER
            .comment("Outline color of a queued build, green channel.")
            .defineInRange("queueEdgeGreen", 207, 0, 255);
    public static final ModConfigSpec.IntValue QUEUE_EDGE_BLUE = BUILDER
            .comment("Outline color of a queued build, blue channel.")
            .defineInRange("queueEdgeBlue", 151, 0, 255);
    public static final ModConfigSpec.IntValue PLACE_EDGE_RED = BUILDER
            .comment("Outline color of the build you are about to place, red channel.")
            .defineInRange("placeEdgeRed", 240, 0, 255);
    public static final ModConfigSpec.IntValue PLACE_EDGE_GREEN = BUILDER
            .comment("Outline color of the build you are about to place, green channel.")
            .defineInRange("placeEdgeGreen", 196, 0, 255);
    public static final ModConfigSpec.IntValue PLACE_EDGE_BLUE = BUILDER
            .comment("Outline color of the build you are about to place, blue channel.")
            .defineInRange("placeEdgeBlue", 32, 0, 255);
    public static final ModConfigSpec.IntValue GHOST_TRANSPARENCY = BUILDER
            .comment("How see-through blueprint blocks are in the world, from 0 to 100 percent. 0 is solid and 100 is invisible.")
            .defineInRange("ghostTransparency", 50, 0, 100);
    public static final ModConfigSpec.BooleanValue CORNER_MARKERS = BUILDER
            .comment("Draw the small blocks on the eight corners of a selection.")
            .define("cornerMarkers", true);
    public static final ModConfigSpec.BooleanValue INSTANT_JOBS = BUILDER
            .comment("When true, building and undoing finish in one step. When false, the drone places and removes a few blocks at a time.")
            .define("instantJobs", false);
    public static final ModConfigSpec.BooleanValue DRONE_MAX = BUILDER
            .comment("When true, a new job uses every free drone. Still limited by useful crew size for the job (not one wright per block), free drones, and maxWrightsPerJob.")
            .define("droneMax", false);
    public static final ModConfigSpec.IntValue DRONE_COUNT = BUILDER
            .comment("How many drones a new job uses when droneMax is false. Still limited by free drones, useful crew size for the job, and maxWrightsPerJob.")
            .defineInRange("droneCount", 5, 1, 512);
    public static final ModConfigSpec.BooleanValue BUILD_MENU = BUILDER
            .comment("When true, right-click in build mode opens the build menu instead of starting the job.")
            .define("buildMenu", false);
    public static final ModConfigSpec.BooleanValue QUEUE_JOBS = BUILDER
            .comment("When true, a new build waits on the job list if no wright is free. It only takes wrights from a port that can reach the build.")
            .define("queueJobs", true);
    public static final ModConfigSpec.BooleanValue COPY_FLUIDS = BUILDER
            .comment("When true, a new blueprint also saves water and lava inside the box.")
            .define("copyFluids", false);
    public static final ModConfigSpec.BooleanValue COPY_NBT_BLOCKS = BUILDER
            .comment("When true, a new blueprint also saves chests and machines as empty / freshly placed blocks (no inventory contents).")
            .define("copyNbtBlocks", false);
    public static final ModConfigSpec.BooleanValue COPY_NBT_SETTINGS = BUILDER
            .comment("When true with copyNbtBlocks, also saves machine settings (sides, modes, filters) but never items, fluids, energy, or upgrades.")
            .define("copyNbtSettings", false);
    public static final ModConfigSpec.BooleanValue COPY_NBT_ALL = BUILDER
            .comment("When true with copyNbtBlocks, saves every tag on the block. Creative only, and the server can turn it off.")
            .define("copyNbtAll", false);
    public static final ModConfigSpec.BooleanValue PLACE_FLUIDS = BUILDER
            .comment("When true, a build places water and lava saved in the blueprint.")
            .define("placeFluids", true);
    public static final ModConfigSpec.BooleanValue PLACE_NBT_BLOCKS = BUILDER
            .comment("When true, a build places chests and machines saved in the blueprint.")
            .define("placeNbtBlocks", true);
    public static final ModConfigSpec.BooleanValue PLACE_NBT_SETTINGS = BUILDER
            .comment("When true, a build applies machine settings saved in the blueprint.")
            .define("placeNbtSettings", true);
    public static final ModConfigSpec.BooleanValue PLACE_NBT_ALL = BUILDER
            .comment("When true, a creative build applies a full NBT copy saved in the blueprint.")
            .define("placeNbtAll", true);
    public static final ModConfigSpec.BooleanValue VOID_BLOCKS = BUILDER
            .comment("When true, a build removes a block that does not match the blueprint before placing.")
            .define("voidBlocks", false);
    public static final ModConfigSpec.BooleanValue VOID_FLUIDS = BUILDER
            .comment("When true, a build removes water or lava that does not match the blueprint before placing.")
            .define("voidFluids", false);
    public static final ModConfigSpec.BooleanValue VOID_NBT = BUILDER
            .comment("When true, voiding may also remove chests and other blocks that store contents. Off leaves those blocks alone.")
            .define("voidNbt", false);
    public static final ModConfigSpec.IntValue PLACE_X = BUILDER
            .comment("Blocks to your right when a paste is not aimed at a block.")
            .defineInRange("placeX", 0, -32, 32);
    public static final ModConfigSpec.IntValue PLACE_Y = BUILDER
            .comment("Blocks up from your feet when a paste is not aimed at a block.")
            .defineInRange("placeY", 0, -32, 32);
    public static final ModConfigSpec.IntValue PLACE_Z = BUILDER
            .comment("Blocks in front of you when a paste is not aimed at a block.")
            .defineInRange("placeZ", 1, -32, 32);
    public static final ModConfigSpec.IntValue LAST_MODE = BUILDER
            .comment("Last controller task. 0 none (resume → new blueprint box), 1 new blueprint, 2 building, 3 jobs, 4 unused (was manage), 5 info, 6 link, 7 mining, 8 carry.")
            .defineInRange("lastMode", 0, 0, 8);
    public static final ModConfigSpec.IntValue MINE_STYLE = BUILDER
            .comment("Mining mode: 0 Quarry, 1 Tunnel, 2 Scan, 3 Mine ores, 4 Stairs down, 5 Stairs up, 6 Harvest crystals, 7 Look for ore. Scan and Mine ores need Ore Ping researched, Look for ore needs Survey.")
            .defineInRange("mineStyle", 0, 0, 7);
    public static final ModConfigSpec.IntValue HARVEST_REACH = BUILDER
            .comment("Harvest crystals: blocks to each side of the block you aim at. 0 picks that block alone. Max 16.")
            .defineInRange("harvestReach", 0, 0, 16);
    public static final ModConfigSpec.BooleanValue HARVEST_CORNERS = BUILDER
            .comment("Harvest crystals: pick the area with two corners instead of around the block you aim at.")
            .define("harvestCorners", false);
    public static final ModConfigSpec.BooleanValue ORE_TUNNEL = BUILDER
            .comment("Find ores also digs a tunnel you can walk from where you stand to each vein. Off mines only the ore.")
            .define("oreTunnel", false);
    public static final ModConfigSpec.IntValue MINE_WIDTH = BUILDER
            .comment("Quarry: blocks across the face you aim at. Max 64.")
            .defineInRange("mineWidth", 5, 1, 64);
    public static final ModConfigSpec.IntValue MINE_HEIGHT = BUILDER
            .comment("Quarry: blocks up the face you aim at, or away from you when you aim at the ground. Max 64.")
            .defineInRange("mineHeight", 5, 1, 64);
    public static final ModConfigSpec.IntValue MINE_DEPTH = BUILDER
            .comment("Quarry: blocks dug into the face you aim at. Max 64.")
            .defineInRange("mineDepth", 5, 1, 64);
    public static final ModConfigSpec.IntValue DIG_WIDTH = BUILDER
            .comment("Dig with me: tunnel width. Max 9.")
            .defineInRange("digWidth", 3, 1, 9);
    public static final ModConfigSpec.IntValue DIG_HEIGHT = BUILDER
            .comment("Dig with me: tunnel height from your feet. Max 9.")
            .defineInRange("digHeight", 3, 1, 9);
    public static final ModConfigSpec.IntValue DIG_AHEAD = BUILDER
            .comment("Dig with me: blocks cleared in front of you. Max 12.")
            .defineInRange("digAhead", 4, 1, 12);
    public static final ModConfigSpec.IntValue STAIRS_WIDTH = BUILDER
            .comment("Mining Stairs: staircase width. Max 9.")
            .defineInRange("stairsWidth", 1, 1, 9);
    public static final ModConfigSpec.IntValue STAIRS_HEIGHT = BUILDER
            .comment("Mining Stairs: headroom over each step, from 3 to 9.")
            .defineInRange("stairsHeight", 3, 3, 9);
    public static final ModConfigSpec.IntValue STAIRS_STEPS = BUILDER
            .comment("Mining Stairs: steps dug per click. Max 32.")
            .defineInRange("stairsSteps", 8, 1, 32);
    public static final ModConfigSpec.BooleanValue MINE_VOID = BUILDER
            .comment("Mining mode removes blocks with no drops.")
            .define("mineVoid", false);
    public static final ModConfigSpec.IntValue DIG_MODE = BUILDER
            .comment("Mining mode: what happens to the blocks. 0 void, 1 keep, 2 Fortune, 3 Silk Touch. -1 follows mineVoid, from before there were four.")
            .defineInRange("digMode", -1, -1, 3);
    public static final ModConfigSpec.IntValue LAST_STYLE = BUILDER
            .comment("Last new-blueprint tool. 0 corners, 1 box, 2 move.")
            .defineInRange("lastStyle", 1, 0, 2);
    public static final ModConfigSpec.IntValue LAST_BUILD_TOOL = BUILDER
            .comment("Last build sub-tool. 0 use template, 1 mirror, 2 shape, 3 bind inventory, 4 exchange, 5 place.")
            .defineInRange("lastBuildTool", 0, 0, 5);
    public static final ModConfigSpec.IntValue PLACE_STYLE = BUILDER
            .comment("Place build mode: 0 legacy Look (opens Shape; Look is an aim, not a tool), 1 To me, 2 Bridge, 3 Stairs.")
            .defineInRange("placeStyle", 0, 0, 3);
    public static final ModConfigSpec.IntValue PLACE_BRIDGE_OFFSET = BUILDER
            .comment("Blocks in front of the player for Bridge / Stairs path modes. Max 12.")
            .defineInRange("placeBridgeOffset", 3, 1, 12);
    public static final ModConfigSpec.IntValue PLACE_BRIDGE_WIDTH = BUILDER
            .comment("How wide Bridge / Stairs / To me paths are across the fill. Max 12.")
            .defineInRange("placeBridgeWidth", 1, 1, 12);
    public static final ModConfigSpec.IntValue PLACE_TO_ME_HEIGHT = BUILDER
            .comment("To me path: cross-section height (vertical when filling sideways). Max 12.")
            .defineInRange("placeToMeHeight", 1, 1, 12);
    public static final ModConfigSpec.BooleanValue PLACE_STAIRS_UP = BUILDER
            .comment("Stairs path: true builds a step up ahead, false builds a step down.")
            .define("placeStairsUp", true);
    public static final ModConfigSpec.BooleanValue PLACE_REPLACE = BUILDER
            .comment("Bridge: when true, replace a block that is already in the path. Off skips that cell, and an all-solid path is not queued.")
            .define("placeReplace", false);
    public static final ModConfigSpec.ConfigValue<String> LAST_BUILD = BUILDER
            .comment("Last blueprint that was being built.")
            .define("lastBuild", "");
    public static final ModConfigSpec.ConfigValue<String> RECENT_BLOCKS = BUILDER
            .comment("Blocks recently picked while editing a blueprint.")
            .define("recentBlocks", "");
    public static final ModConfigSpec.ConfigValue<String> LIST_SORT = BUILDER
            .comment("Sort for each blueprint tab: key and direction. Keys are manual, name, size, blocks, used, last used.")
            .define("listSort", "0:1,5:0,4:0,1:1");
    public static final ModConfigSpec.ConfigValue<String> LIST_MANUAL = BUILDER
            .comment("Last hand-ordered blueprint list for each tab, kept when another sort is chosen.")
            .define("listManual", "");
    public static final ModConfigSpec.BooleanValue PORT_PLAYER_FIRST = BUILDER
            .comment("When true, a job takes wrights from you before a wrightport block. When false, the block is used first.")
            .define("portPlayerFirst", true);
    public static final ModConfigSpec.BooleanValue SUPPLY_PLAYER_FIRST = BUILDER
            .comment("When true, a build takes blocks from your inventory before a bound chest. When false, the chest is used first.")
            .define("supplyPlayerFirst", true);
    public static final ModConfigSpec.IntValue JOB_DONE_MIN_SECONDS = BUILDER
            .comment("Minimum job length in seconds before a Job done toast is shown. 0 shows every finish. Default 3.")
            .defineInRange("jobDoneMinSeconds", 3, 0, 120);
    public static final ModConfigSpec.IntValue HUD_HINT = BUILDER
            .comment("Where the mode title and short help sit. 0 top, 1 above hotbar and health/hunger (default), 2 left, 3 right, 4 middle, 5 a dragged spot.")
            .defineInRange("hudHint", 1, 0, 5);
    public static final ModConfigSpec.IntValue HUD_HINT_X = BUILDER
            .defineInRange("hudHintX", 500, 0, 1000);
    public static final ModConfigSpec.IntValue HUD_HINT_Y = BUILDER
            .defineInRange("hudHintY", 820, 0, 1000);
    public static final ModConfigSpec.IntValue HUD_TOAST = BUILDER
            .comment("Where job toasts sit. Same spots as hudHint.")
            .defineInRange("hudToast", 3, 0, 5);
    public static final ModConfigSpec.IntValue HUD_TOAST_X = BUILDER
            .defineInRange("hudToastX", 900, 0, 1000);
    public static final ModConfigSpec.IntValue HUD_TOAST_Y = BUILDER
            .defineInRange("hudToastY", 80, 0, 1000);
    public static final ModConfigSpec.IntValue HUD_MODE = BUILDER
            .comment("Where Ctrl/Shift mode menus sit. 0 top, 1 above hotbar, 2 left of hotbar (default: menu's right edge meets the hotbar), 3 right of hotbar, 4 middle, 5 dragged.")
            .defineInRange("hudMode", 2, 0, 5);
    public static final ModConfigSpec.IntValue HUD_MODE_X = BUILDER
            .defineInRange("hudModeX", 900, 0, 1000);
    public static final ModConfigSpec.IntValue HUD_MODE_Y = BUILDER
            .defineInRange("hudModeY", 720, 0, 1000);
    public static final ModConfigSpec.BooleanValue MIRROR_ON = BUILDER
            .comment("When true, a placed blueprint also starts the mirrored copies.")
            .define("mirrorOn", true);
    public static final ModConfigSpec.BooleanValue MIRROR_BLOCKS = BUILDER
            .comment("When true, mirror places the block in the other hand. When false, it mirrors a blueprint.")
            .define("mirrorBlocks", true);
    public static final ModConfigSpec.BooleanValue MIRROR_SET = BUILDER
            .define("mirrorSet", false);
    public static final ModConfigSpec.BooleanValue MIRROR_SHAPES = BUILDER
            .comment("When true, stairs, slabs and facing are flipped to match the copy.")
            .define("mirrorShapes", true);
    public static final ModConfigSpec.BooleanValue MIRROR_REPLACE = BUILDER
            .comment("When true, a mirrored block copy replaces whatever is already there. When false, that spot is skipped unless it is air.")
            .define("mirrorReplace", false);
    public static final ModConfigSpec.BooleanValue MIRROR_MINE = BUILDER
            .comment("When true, breaking a block queues the mirrored copies as one wright mining job.")
            .define("mirrorMine", false);
    public static final ModConfigSpec.BooleanValue MIRROR_MINE_ANY = BUILDER
            .comment("When true, mirror mining breaks any plain block. When false, only the same block.")
            .define("mirrorMineAny", false);
    public static final ModConfigSpec.BooleanValue MIRROR_MINE_VOID = BUILDER
            .comment("When true, mirrored mining removes the blocks and drops nothing.")
            .define("mirrorMineVoid", false);
    public static final ModConfigSpec.IntValue MIRROR_PATTERN = BUILDER
            .comment("How many copies, from 1 to 32, spaced around the anchored face.")
            .defineInRange("mirrorCopies", 2, 1, 32);
    public static final ModConfigSpec.IntValue MIRROR_AXES = BUILDER
            .comment("0 uses the clicked face and the pattern. Otherwise bit 1 is X, bit 2 is Y, and bit 4 is Z, mirrored through the middle of the anchor block.")
            .defineInRange("mirrorAxes", 0, 0, 7);
    public static final ModConfigSpec.IntValue MIRROR_AXIS_PICK = BUILDER
            .comment("Last X, Y, and Z mix. Restored when Axis mode is chosen again. Bit 1 is X, bit 2 is Y, bit 4 is Z.")
            .defineInRange("mirrorAxisPick", 1, 0, 7);
    public static final ModConfigSpec.IntValue MIRROR_FACE = BUILDER
            .defineInRange("mirrorFace", 0, 0, 5);
    public static final ModConfigSpec.IntValue MIRROR_X = BUILDER
            .defineInRange("mirrorX", 0, -30000000, 30000000);
    public static final ModConfigSpec.IntValue MIRROR_Y = BUILDER
            .defineInRange("mirrorY", 0, -30000000, 30000000);
    public static final ModConfigSpec.IntValue MIRROR_Z = BUILDER
            .defineInRange("mirrorZ", 0, -30000000, 30000000);
    public static final ModConfigSpec.ConfigValue<String> MIRROR_DIM = BUILDER
            .define("mirrorDim", "");
    public static final ModConfigSpec.IntValue SHAPE_KIND = BUILDER
            .comment("0 circle, 1 ring, 2 square, 3 box, 4 sphere, 5 cube, 6 cylinder, 7 dome, 8 pyramid, 9 rectangle.")
            .defineInRange("shapeKind", 0, 0, 9);
    public static final ModConfigSpec.IntValue SHAPE_SIZE = BUILDER
            .comment("Radius or half-width of the shape. Server maxShapeAxis still caps the real build.")
            .defineInRange("shapeSize", 3, 1, 4096);
    public static final ModConfigSpec.IntValue SHAPE_HEIGHT = BUILDER
            .comment("Height for cylinders, pyramids, and ring/donut extrusion. Server maxShapeAxis still caps the real build.")
            .defineInRange("shapeHeight", 6, 1, 4096);
    public static final ModConfigSpec.IntValue SHAPE_THICKNESS = BUILDER
            .comment("Ring band / line width, or cube depth in blocks on local Z. Server maxShapeAxis still caps the real build.")
            .defineInRange("shapeThickness", 1, 1, 4096);
    public static final ModConfigSpec.IntValue SHAPE_PLANE = BUILDER
            .comment("Shape height axis. 0 = Y upright, 1 = Z, 2 = X.")
            .defineInRange("shapePlane", 0, 0, 2);
    public static final ModConfigSpec.IntValue SHAPE_YAW = BUILDER
            .comment("Quarter-turns around world Y (0–3). Ctrl+scroll yaws the whole footprint around the look/anchor pin so the bounding box orbits that cell.")
            .defineInRange("shapeYaw", 0, 0, 3);
    public static final ModConfigSpec.BooleanValue SHAPE_HOLLOW = BUILDER
            .define("shapeHollow", false);
    public static final ModConfigSpec.BooleanValue SHAPE_RANDOMIZE = BUILDER
            .comment("Legacy. Prefer shapeFillMode.")
            .define("shapeRandomize", false);
    public static final ModConfigSpec.IntValue SHAPE_FILL_MODE = BUILDER
            .comment("0 random (weights), 1 priority (left-to-right until stock runs out), 2 order (alternate in batches).")
            .defineInRange("shapeFillMode", 0, 0, 2);
    public static final ModConfigSpec.IntValue SHAPE_ORDER_BATCH = BUILDER
            .comment("In order mode, how many of each material to place before moving to the next.")
            .defineInRange("shapeOrderBatch", 1, 1, 64);
    public static final ModConfigSpec.BooleanValue SHAPE_USE_ANCHOR = BUILDER
            .comment("When true, builds on the shape anchor. When false, builds where you look.")
            .define("shapeUseAnchor", false);
    public static final ModConfigSpec.BooleanValue SHAPE_LOOK_LOCK = BUILDER
            .comment("In look mode: when true, right-click locks the snap first and a second right-click builds. When false, right-click builds immediately.")
            .define("shapeLookLock", false);
    public static final ModConfigSpec.IntValue SHAPE_AIR_OFFSET = BUILDER
            .comment("Blocks in front of you when a shape aims at air (no block under the crosshair). Keeps the preview clear of your view while flying.")
            .defineInRange("shapeAirOffset", 3, 0, 32);
    public static final ModConfigSpec.IntValue SHAPE_PIVOT = BUILDER
            .comment("Which point on the shape AABB pins to the look/anchor cell. Default is the bottom min corner so Ctrl+scroll swings the box around you; 54 = whole-shape center.")
            .defineInRange("shapePivot", com.wrights.blueprint.Shapes.pivotId(0, 0), 0, com.wrights.blueprint.Shapes.PIVOT_CENTER);
    public static final ModConfigSpec.IntValue EXCHANGE_PIVOT = BUILDER
            .comment("Exchange footprint pin: bottom-face 3×3 (0–8 as face*9+slot). Default is the face center.")
            .defineInRange("exchangePivot", com.wrights.blueprint.Shapes.pivotId(0, 4), 0, com.wrights.blueprint.Shapes.PIVOT_CENTER);
    public static final ModConfigSpec.BooleanValue SHAPE_VOID = BUILDER
            .comment("When true, Wrights void the existing block at each placement cell before placing, like blueprints.")
            .define("shapeVoid", false);
    public static final ModConfigSpec.BooleanValue SHAPE_SET = BUILDER
            .define("shapeSet", false);
    public static final ModConfigSpec.IntValue SHAPE_X = BUILDER
            .defineInRange("shapeX", 0, -30000000, 30000000);
    public static final ModConfigSpec.IntValue SHAPE_Y = BUILDER
            .defineInRange("shapeY", 0, -30000000, 30000000);
    public static final ModConfigSpec.IntValue SHAPE_Z = BUILDER
            .defineInRange("shapeZ", 0, -30000000, 30000000);
    public static final ModConfigSpec.ConfigValue<String> SHAPE_DIM = BUILDER
            .define("shapeDim", "");
    public static final ModConfigSpec.ConfigValue<String> SHAPE_SUPPLY = BUILDER
            .comment("Priority list for materials. 0 main, 1 offhand, 2 hotbar, 3 inventory, 4 bound chest, 5 digital. Default keeps main/offhand last.")
            .define("shapeSupply", com.wrights.blueprint.ShapeSupply.DEFAULT_ORDER);
    public static final ModConfigSpec.ConfigValue<String> SHAPE_MATERIALS = BUILDER
            .comment("Weighted blocks used by Shape mode. Format id=weight;id=weight. At least one is required.")
            .define("shapeMaterials", "");
    public static final ModConfigSpec.ConfigValue<String> EXCHANGE_FROM = BUILDER
            .comment("Blocks Exchange replaces. Empty = any non-air block in the volume. Format id=weight;… (weights ignored).")
            .define("exchangeFrom", "");
    public static final ModConfigSpec.BooleanValue EXCHANGE_SILK = BUILDER
            .comment("When true, Exchange breaks replaced blocks with silk touch and returns the drops.")
            .define("exchangeSilk", false);
    public static final ModConfigSpec.IntValue EXCHANGE_MATCH = BUILDER
            .comment("Exchange Replace filter: 0 = Match look (exact block under crosshair), 1 = Similar blocks (same item-tag family, e.g. all planks / cobblestones), 2 = Any exchangeable solid.")
            .defineInRange("exchangeMatch", 0, 0, 2);
    public static final ModConfigSpec.IntValue EXCHANGE_FORM = BUILDER
            .comment("Form preset: 0 floor, 1 wall, 2 pillar, 3 beam, 4 circle, 5 stairs (Place Look path). Legacy 6 (square) maps to floor.")
            .defineInRange("exchangeForm", 0, 0, 6);
    public static final ModConfigSpec.BooleanValue EXCHANGE_FLOOR_EQUAL = BUILDER
            .comment("When true, Floor uses one Size for both sides. When false, Width and Height are separate.")
            .define("exchangeFloorEqual", true);
    public static final ModConfigSpec.BooleanValue EXCHANGE_WALL_EQUAL = BUILDER
            .comment("When true, Wall uses one Size for both sides. When false, Width and Height are separate.")
            .define("exchangeWallEqual", true);
    public static final ModConfigSpec.BooleanValue SHAPE_EQUAL_SIDES = BUILDER
            .comment("When true, Shape Square and Box use one Size for every edge. When false, Width / Depth / Height stay separate.")
            .define("shapeEqualSides", true);
    public static final ModConfigSpec.ConfigValue<String> MENU_FOLDS = BUILDER
            .comment("Menu groups the player has opened, as a comma-separated list of ids. Groups not listed stay folded away.")
            .define("menuFolds", "options.building");
    public static final ModConfigSpec.BooleanValue MAP_MOVED = BUILDER
            .comment("Whether you have moved the research map. The hint about it shows until then.")
            .define("mapMoved", false);

    public static final ModConfigSpec.BooleanValue MENU_INTRO_SEEN = BUILDER
            .comment("False until the 'Start here' card on the menu has been dismissed once.")
            .define("menuIntroSeen", false);
    public static final ModConfigSpec.BooleanValue KEY_HINTS = BUILDER
            .comment("When true, a small list of controller hotkeys shows while you hold the controller.")
            .define("keyHints", true);
    public static final ModConfigSpec.BooleanValue MENU_RETURN = BUILDER
            .comment("The menu key opens the page you had open last, instead of the front page")
            .define("menuReturn", false);
    public static final ModConfigSpec.BooleanValue FUSION_CORE_WORN = BUILDER
            .comment("Show the Fusion Core on the chest of players who wear a Personal Wrightport with one.")
            .define("fusionCoreWorn", true);
    public static final ModConfigSpec.IntValue FUSION_CORE_DISTANCE = BUILDER
            .comment("How many pixels further out from the chest the Fusion Core sits. It moves out by itself over a chestplate. Raise this if other armor covers it.")
            .defineInRange("fusionCoreDistance", 0, 0, 4);

    static final ModConfigSpec SPEC = BUILDER.build();

    private WrightsClientConfig() {
    }

    public static int wallRgb() {
        return (WALL_RED.get() << 16) | (WALL_GREEN.get() << 8) | WALL_BLUE.get();
    }

    public static int edgeRgb() {
        return (EDGE_RED.get() << 16) | (EDGE_GREEN.get() << 8) | EDGE_BLUE.get();
    }

    public static int queueEdgeRgb() {
        return (QUEUE_EDGE_RED.get() << 16) | (QUEUE_EDGE_GREEN.get() << 8) | QUEUE_EDGE_BLUE.get();
    }

    public static int placeEdgeRgb() {
        return (PLACE_EDGE_RED.get() << 16) | (PLACE_EDGE_GREEN.get() << 8) | PLACE_EDGE_BLUE.get();
    }

    public static float wallAlpha() {
        return 1.0F - WALL_TRANSPARENCY.get() / 100.0F;
    }

    public static float ghostAlpha() {
        return 1.0F - GHOST_TRANSPARENCY.get() / 100.0F;
    }

    public static float edgeAlpha() {
        return EDGE_OPACITY.get() / 100.0F;
    }

    public static float channel(int rgb, int shift) {
        return ((rgb >> shift) & 255) / 255.0F;
    }

    public static void setWallRgb(int rgb) {
        WALL_RED.set((rgb >> 16) & 255);
        WALL_GREEN.set((rgb >> 8) & 255);
        WALL_BLUE.set(rgb & 255);
        save();
    }

    public static void setEdgeRgb(int rgb) {
        EDGE_RED.set((rgb >> 16) & 255);
        EDGE_GREEN.set((rgb >> 8) & 255);
        EDGE_BLUE.set(rgb & 255);
        save();
    }

    public static void setQueueEdgeRgb(int rgb) {
        QUEUE_EDGE_RED.set((rgb >> 16) & 255);
        QUEUE_EDGE_GREEN.set((rgb >> 8) & 255);
        QUEUE_EDGE_BLUE.set(rgb & 255);
        save();
    }

    public static void setPlaceEdgeRgb(int rgb) {
        PLACE_EDGE_RED.set((rgb >> 16) & 255);
        PLACE_EDGE_GREEN.set((rgb >> 8) & 255);
        PLACE_EDGE_BLUE.set(rgb & 255);
        save();
    }

    public static void setWallTransparency(int value) {
        WALL_TRANSPARENCY.set(clamp(value, 0, 100));
    }

    public static void setGhostTransparency(int value) {
        GHOST_TRANSPARENCY.set(clamp(value, 0, 100));
    }

    public static void setEdgeOpacity(int value) {
        EDGE_OPACITY.set(clamp(value, 0, 100));
    }

    public static void setPlace(int x, int y, int z) {
        PLACE_X.set(clamp(x, -32, 32));
        PLACE_Y.set(clamp(y, -32, 32));
        PLACE_Z.set(clamp(z, -32, 32));
        save();
    }

    public static void setCornerMarkers(boolean enabled) {
        CORNER_MARKERS.set(enabled);
        save();
    }

    public static void setInstantJobs(boolean enabled) {
        INSTANT_JOBS.set(enabled);
        save();
    }

    public static void setDroneMax(boolean enabled) {
        DRONE_MAX.set(enabled);
        save();
    }

    public static void setDroneCount(int count) {
        DRONE_MAX.set(false);
        DRONE_COUNT.set(clamp(count, 1, Math.min(1024, WrightsConfig.maxWrightsPerJob(true))));
        save();
    }

    /** The amount a new blueprint / Shape job asks for. Max in the options sets this to the job cap. */
    public static int droneCount() {
        return droneCountFor(false);
    }

    /**
     * Wrights to send. Exchange / Place use a doubled server cap when {@code boosted} is true.
     */
    public static int droneCountFor(boolean boosted) {
        int cap = Math.min(1024, WrightsConfig.maxWrightsPerJob(boosted));
        if (DRONE_MAX.get()) {
            return cap;
        }
        return clamp(DRONE_COUNT.get(), 1, cap);
    }

    public static void setBuildMenu(boolean enabled) {
        BUILD_MENU.set(enabled);
        save();
    }

    public static int jobDoneMinSeconds() {
        return clamp(JOB_DONE_MIN_SECONDS.get(), 0, 120);
    }

    public static void setJobDoneMinSeconds(int seconds) {
        JOB_DONE_MIN_SECONDS.set(clamp(seconds, 0, 120));
        save();
    }

    public static void setKeyHints(boolean enabled) {
        KEY_HINTS.set(enabled);
        save();
    }


    public static void setQueueJobs(boolean enabled) {
        QUEUE_JOBS.set(enabled);
        save();
    }

    public static void setCopyFluids(boolean enabled) {
        COPY_FLUIDS.set(enabled);
        save();
    }

    public static void setCopyNbtBlocks(boolean enabled) {
        COPY_NBT_BLOCKS.set(enabled);
        if (!enabled) {
            COPY_NBT_SETTINGS.set(false);
            COPY_NBT_ALL.set(false);
        }
        save();
    }

    public static void setCopyNbtSettings(boolean enabled) {
        if (enabled && !COPY_NBT_BLOCKS.get()) {
            COPY_NBT_BLOCKS.set(true);
        }
        if (enabled) {
            COPY_NBT_ALL.set(false);
        }
        COPY_NBT_SETTINGS.set(enabled);
        save();
    }

    public static void setCopyNbtAll(boolean enabled) {
        if (enabled && !COPY_NBT_BLOCKS.get()) {
            COPY_NBT_BLOCKS.set(true);
        }
        if (enabled) {
            COPY_NBT_SETTINGS.set(false);
        }
        COPY_NBT_ALL.set(enabled);
        save();
    }

    public static void setPlaceFluids(boolean enabled) {
        PLACE_FLUIDS.set(enabled);
        save();
    }

    public static void setPlaceNbtBlocks(boolean enabled) {
        PLACE_NBT_BLOCKS.set(enabled);
        save();
    }

    public static void setPlaceNbtSettings(boolean enabled) {
        if (enabled) {
            PLACE_NBT_ALL.set(false);
        }
        PLACE_NBT_SETTINGS.set(enabled);
        save();
    }

    public static void setPlaceNbtAll(boolean enabled) {
        if (enabled) {
            PLACE_NBT_SETTINGS.set(false);
        }
        PLACE_NBT_ALL.set(enabled);
        save();
    }

    public static void setVoidBlocks(boolean enabled) {
        VOID_BLOCKS.set(enabled);
        save();
    }

    public static void setVoidFluids(boolean enabled) {
        VOID_FLUIDS.set(enabled);
        save();
    }

    public static void setVoidNbt(boolean enabled) {
        VOID_NBT.set(enabled);
        save();
    }

    public static void setPortPlayerFirst(boolean enabled) {
        PORT_PLAYER_FIRST.set(enabled);
        save();
    }

    public static void setSupplyPlayerFirst(boolean enabled) {
        SUPPLY_PLAYER_FIRST.set(enabled);
        save();
    }

    public static void setHudSpot(boolean hint, int spot) {
        (hint ? HUD_HINT : HUD_TOAST).set(clamp(spot, 0, 5));
        save();
    }

    public static void setHudCustom(boolean hint, int x, int y) {
        (hint ? HUD_HINT : HUD_TOAST).set(5);
        (hint ? HUD_HINT_X : HUD_TOAST_X).set(clamp(x, 0, 1000));
        (hint ? HUD_HINT_Y : HUD_TOAST_Y).set(clamp(y, 0, 1000));
    }

    public static void setHudModeSpot(int spot) {
        HUD_MODE.set(clamp(spot, 0, 5));
        save();
    }

    public static void setHudModeCustom(int x, int y) {
        HUD_MODE.set(5);
        HUD_MODE_X.set(clamp(x, 0, 1000));
        HUD_MODE_Y.set(clamp(y, 0, 1000));
    }

    public static int deployTarget(int freeDrones, int blocks) {
        return deployTarget(freeDrones, blocks, 1, 1, 1, false);
    }

    public static int deployTarget(int freeDrones, int blocks, boolean exchangeOrPlace) {
        return deployTarget(freeDrones, blocks, 1, 1, 1, exchangeOrPlace);
    }

    public static int deployTarget(int freeDrones, int blocks, int sizeX, int sizeY, int sizeZ, boolean exchangeOrPlace) {
        if (freeDrones <= 0 || blocks <= 0) {
            return 0;
        }
        int wanted = droneCountFor(exchangeOrPlace);
        int useful = WrightsConfig.usefulCrewFor(blocks, sizeX, sizeY, sizeZ, com.wrights.drone.WrightTier.APEX);
        return Math.max(1, Math.min(wanted, Math.min(freeDrones, Math.min(useful, WrightsConfig.maxWrightsPerJob(exchangeOrPlace)))));
    }

    public static void save() {
        SPEC.save();
    }

    /** Whether the menu group {@code id} is open. Groups start folded away unless listed in the default. */
    public static boolean foldOpen(String id) {
        String open = MENU_FOLDS.get();
        if (open == null || open.isEmpty()) {
            return false;
        }
        for (String part : open.split(",")) {
            if (part.equals(id)) {
                return true;
            }
        }
        return false;
    }

    /** Opens or closes the menu group {@code id} and remembers it. */
    public static void toggleFold(String id) {
        if (id == null || id.isEmpty() || id.indexOf(',') >= 0) {
            return;
        }
        String open = MENU_FOLDS.get();
        StringBuilder kept = new StringBuilder();
        boolean was = false;
        if (open != null && !open.isEmpty()) {
            for (String part : open.split(",")) {
                if (part.equals(id)) {
                    was = true;
                } else if (!part.isEmpty()) {
                    if (kept.length() > 0) {
                        kept.append(',');
                    }
                    kept.append(part);
                }
            }
        }
        if (!was) {
            if (kept.length() > 0) {
                kept.append(',');
            }
            kept.append(id);
        }
        MENU_FOLDS.set(kept.toString());
        save();
    }

    public static boolean mapMoved() {
        return MAP_MOVED.get();
    }

    public static void setMapMoved(boolean moved) {
        if (MAP_MOVED.get() != moved) {
            MAP_MOVED.set(moved);
            save();
        }
    }

    public static boolean menuIntroSeen() {
        return MENU_INTRO_SEEN.get();
    }

    public static void setMenuIntroSeen(boolean seen) {
        if (MENU_INTRO_SEEN.get() != seen) {
            MENU_INTRO_SEEN.set(seen);
            save();
        }
    }

    public static int sortKey(int tab) {
        return sortPair(tab)[0];
    }

    public static boolean sortAscending(int tab) {
        return sortPair(tab)[1] == 1;
    }

    public static void setListSort(int tab, int key, boolean ascending) {
        int[][] pairs = new int[4][];
        for (int i = 0; i < pairs.length; i++) {
            pairs[i] = sortPair(i);
        }
        int index = clamp(tab, 0, pairs.length - 1);
        pairs[index][0] = clamp(key, 0, 5);
        pairs[index][1] = ascending ? 1 : 0;
        StringBuilder joined = new StringBuilder();
        for (int i = 0; i < pairs.length; i++) {
            if (i > 0) {
                joined.append(',');
            }
            joined.append(pairs[i][0]).append(':').append(pairs[i][1]);
        }
        LIST_SORT.set(joined.toString());
        save();
    }

    public static List<UUID> manualOrder(int tab) {
        String raw = LIST_MANUAL.get();
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        String prefix = clamp(tab, 0, 3) + ":";
        for (String part : raw.split("\\|")) {
            if (!part.startsWith(prefix)) {
                continue;
            }
            String body = part.substring(prefix.length());
            if (body.isEmpty()) {
                return List.of();
            }
            List<UUID> ids = new ArrayList<>();
            for (String token : body.split(",")) {
                try {
                    ids.add(UUID.fromString(token));
                } catch (IllegalArgumentException ignored) {
                    // A damaged entry is skipped so the rest of the order still loads.
                }
            }
            return ids;
        }
        return List.of();
    }

    public static void setManualOrder(int tab, List<UUID> ids) {
        String[] parts = new String[] {"0:", "1:", "2:", "3:"};
        String raw = LIST_MANUAL.get();
        if (raw != null && !raw.isEmpty()) {
            for (String part : raw.split("\\|")) {
                int colon = part.indexOf(':');
                if (colon != 1) {
                    continue;
                }
                int which = part.charAt(0) - '0';
                if (which >= 0 && which < parts.length) {
                    parts[which] = part;
                }
            }
        }
        int index = clamp(tab, 0, parts.length - 1);
        StringBuilder body = new StringBuilder();
        body.append(index).append(':');
        for (int i = 0; i < ids.size(); i++) {
            if (i > 0) {
                body.append(',');
            }
            body.append(ids.get(i));
        }
        parts[index] = body.toString();
        LIST_MANUAL.set(String.join("|", parts));
        save();
    }

    private static int[] sortPair(int tab) {
        int[][] defaults = {{0, 1}, {5, 0}, {4, 0}, {1, 1}};
        int index = clamp(tab, 0, defaults.length - 1);
        int[] pair = defaults[index].clone();
        String raw = LIST_SORT.get();
        if (raw == null || raw.isEmpty()) {
            return pair;
        }
        String[] parts = raw.split(",");
        if (index >= parts.length) {
            return pair;
        }
        String[] bits = parts[index].split(":");
        if (bits.length < 2) {
            return pair;
        }
        try {
            pair[0] = clamp(Integer.parseInt(bits[0].trim()), 0, 5);
            pair[1] = "1".equals(bits[1].trim()) ? 1 : 0;
        } catch (NumberFormatException ignored) {
            return defaults[index].clone();
        }
        return pair;
    }

    public static void setRecentBlocks(String ids) {
        RECENT_BLOCKS.set(ids == null ? "" : ids);
        save();
    }

    public static void setLastMode(int mode, int style, String buildId) {
        setLastMode(mode, style, LAST_BUILD_TOOL.get(), buildId);
    }

    public static void setLastMode(int mode, int style, int buildTool, String buildId) {
        LAST_MODE.set(clamp(mode, 0, 8));
        LAST_STYLE.set(clamp(style, 0, 2));
        LAST_BUILD_TOOL.set(clamp(buildTool, 0, 5));
        LAST_BUILD.set(buildId == null ? "" : buildId);
        save();
    }

    /**
     * Place build mode: 0 legacy Look (not a tool; Shape places at look or anchor), 1 To me, 2 Bridge, 3 Stairs.
     * A saved Look + Stairs form (the old box) reads as Stairs too.
     */
    public static int placeStyle() {
        int raw = PLACE_STYLE.get();
        if (raw == 3) {
            return 3;
        }
        int clamped = clamp(raw, 0, 2);
        if (clamped == 0 && exchangeForm().stairsPath()) {
            return 3;
        }
        return clamped;
    }

    public static void setPlaceStyle(int style) {
        int next = clamp(style, 0, 3);
        if (next != 3 && exchangeForm().stairsPath()) {
            applyExchangeForm(com.wrights.blueprint.Shapes.ExchangeForm.FLOOR.ordinal(),
                    net.minecraft.client.Minecraft.getInstance().player);
        }
        PLACE_STYLE.set(next);
        if (next != 2) {
            com.wrights.client.WrightsClientState.bridgeActive = false;
        }
        save();
    }

    /** Bridge build mode — flat walking path. */
    public static boolean placeBridgeStyle() {
        return placeStyle() == 2;
    }

    /** Stairs style — a stepped run ahead of you, up or down. Not a walking toggle. */
    public static boolean placeStairsStyle() {
        return placeStyle() == 3;
    }

    /** Bridge mode — RMB toggles continuous path placing while you walk. */
    public static boolean placePathStyle() {
        return placeBridgeStyle();
    }

    /** Place Look Floor / Wall / Beam / Circle — Left/Right yaw around the look pin. */
    public static boolean placeFormYawRotatable() {
        if (placeStyle() != 0) {
            return false;
        }
        com.wrights.blueprint.Shapes.ExchangeForm form = exchangeForm();
        return form == com.wrights.blueprint.Shapes.ExchangeForm.FLOOR
                || form == com.wrights.blueprint.Shapes.ExchangeForm.WALL
                || form == com.wrights.blueprint.Shapes.ExchangeForm.BEAM
                || form == com.wrights.blueprint.Shapes.ExchangeForm.CIRCLE;
    }

    /** Active form is Circle (shared by Exchange and Place Look). */
    public static boolean circleForm() {
        return exchangeForm() == com.wrights.blueprint.Shapes.ExchangeForm.CIRCLE;
    }

    /** Place Look Circle form — Flat (floor) vs upright (wall) mount. */
    public static boolean placeCircleForm() {
        return placeStyle() == 0 && circleForm();
    }

    /** True when Circle is tipped onto a vertical plane (Floor mount = false). */
    public static boolean circleWallMount() {
        return circleForm() && SHAPE_PLANE.get() != com.wrights.blueprint.Shapes.AXIS_Y;
    }

    /** @deprecated prefer {@link #circleWallMount()} */
    @Deprecated
    public static boolean placeCircleWall() {
        return placeCircleForm() && circleWallMount();
    }

    /**
     * Flat: disk on the floor (Y up). Wall: disk stands across the player's look,
     * same facing snap as the Wall form. Used by Exchange and Place Circle.
     */
    public static void setCircleWall(boolean wall, net.minecraft.world.entity.player.Player player) {
        if (wall) {
            net.minecraft.core.Direction facing = player == null
                    ? net.minecraft.core.Direction.NORTH
                    : player.getDirection();
            setShapePlane(facing.getAxis() == net.minecraft.core.Direction.Axis.X
                    ? com.wrights.blueprint.Shapes.AXIS_X
                    : com.wrights.blueprint.Shapes.AXIS_Z);
        } else {
            setShapePlane(com.wrights.blueprint.Shapes.AXIS_Y);
        }
    }

    /** @deprecated prefer {@link #setCircleWall} */
    @Deprecated
    public static void setPlaceCircleWall(boolean wall, net.minecraft.world.entity.player.Player player) {
        setCircleWall(wall, player);
    }

    /** Nudge shape yaw by quarter-turns (positive = left / CCW). */
    public static void nudgeShapeYaw(int delta) {
        setShapeYaw(SHAPE_YAW.get() + delta);
    }

    public static int placeBridgeOffset() {
        return PLACE_BRIDGE_OFFSET.get();
    }

    public static void setPlaceBridgeOffset(int offset) {
        PLACE_BRIDGE_OFFSET.set(clamp(offset, 1, 12));
        save();
    }

    public static int placeBridgeWidth() {
        return PLACE_BRIDGE_WIDTH.get();
    }

    public static boolean placeReplace() {
        return PLACE_REPLACE.get();
    }

    public static void setPlaceReplace(boolean replace) {
        PLACE_REPLACE.set(replace);
        save();
    }

    public static void setPlaceBridgeWidth(int width) {
        PLACE_BRIDGE_WIDTH.set(clamp(width, 1, 12));
        save();
    }

    public static int placeToMeHeight() {
        return PLACE_TO_ME_HEIGHT.get();
    }

    public static void setPlaceToMeHeight(int height) {
        PLACE_TO_ME_HEIGHT.set(clamp(height, 1, 12));
        save();
    }

    public static boolean placeStairsUp() {
        return PLACE_STAIRS_UP.get();
    }

    public static void setPlaceStairsUp(boolean up) {
        PLACE_STAIRS_UP.set(up);
        save();
    }

    /** Mining mode as saved (see {@link com.wrights.client.MineTool}). Ask MineTool for the one in use. */
    public static int mineStyle() {
        return clamp(MINE_STYLE.get(), 0, 7);
    }

    public static void setMineStyle(int style) {
        MINE_STYLE.set(clamp(style, 0, 7));
        if (mineStyle() != 1) {
            com.wrights.client.MineTool.digActive = false;
        }
        save();
    }

    /** Find ores also digs a walkable tunnel to each vein. */
    public static boolean oreTunnel() {
        return ORE_TUNNEL.get();
    }

    public static void setOreTunnel(boolean tunnel) {
        if (ORE_TUNNEL.get() != tunnel) {
            ORE_TUNNEL.set(tunnel);
            save();
        }
    }

    public static int harvestReach() {
        return HARVEST_REACH.get();
    }

    public static void setHarvestReach(int blocks) {
        HARVEST_REACH.set(clamp(blocks, 0, 16));
        save();
    }

    public static boolean harvestCorners() {
        return HARVEST_CORNERS.get();
    }

    public static void setHarvestCorners(boolean corners) {
        if (HARVEST_CORNERS.get() != corners) {
            HARVEST_CORNERS.set(corners);
            save();
        }
    }

    public static int mineWidth() {
        return MINE_WIDTH.get();
    }

    public static void setMineWidth(int width) {
        MINE_WIDTH.set(clamp(width, 1, WrightsConfig.MAX_MINE_AXIS));
        save();
    }

    public static int mineHeight() {
        return MINE_HEIGHT.get();
    }

    public static void setMineHeight(int height) {
        MINE_HEIGHT.set(clamp(height, 1, WrightsConfig.MAX_MINE_AXIS));
        save();
    }

    public static int mineDepth() {
        return MINE_DEPTH.get();
    }

    public static void setMineDepth(int depth) {
        MINE_DEPTH.set(clamp(depth, 1, WrightsConfig.MAX_MINE_AXIS));
        save();
    }

    public static int digWidth() {
        return DIG_WIDTH.get();
    }

    public static void setDigWidth(int width) {
        DIG_WIDTH.set(clamp(width, 1, 9));
        save();
    }

    public static int digHeight() {
        return DIG_HEIGHT.get();
    }

    public static void setDigHeight(int height) {
        DIG_HEIGHT.set(clamp(height, 1, 9));
        save();
    }

    public static int digAhead() {
        return DIG_AHEAD.get();
    }

    public static void setDigAhead(int ahead) {
        DIG_AHEAD.set(clamp(ahead, 1, 12));
        save();
    }

    public static int stairsWidth() {
        return STAIRS_WIDTH.get();
    }

    public static void setStairsWidth(int width) {
        STAIRS_WIDTH.set(clamp(width, 1, 9));
        save();
    }

    public static int stairsHeight() {
        return STAIRS_HEIGHT.get();
    }

    public static void setStairsHeight(int height) {
        STAIRS_HEIGHT.set(clamp(height, 3, 9));
        save();
    }

    public static int stairsSteps() {
        return STAIRS_STEPS.get();
    }

    public static void setStairsSteps(int steps) {
        STAIRS_STEPS.set(clamp(steps, 1, 32));
        save();
    }

    public static boolean mineVoid() {
        return digMode() == com.wrights.dig.DigMode.VOID;
    }

    public static void setMineVoid(boolean voiding) {
        setDigMode(voiding ? com.wrights.dig.DigMode.VOID : com.wrights.dig.DigMode.KEEP);
    }

    /** The way of digging the player picked last, as far as it is open to them. */
    public static com.wrights.dig.DigMode digMode() {
        int picked = DIG_MODE.get();
        com.wrights.dig.DigMode mode = picked >= 0 ? com.wrights.dig.DigMode.at(picked)
                : MINE_VOID.get() ? com.wrights.dig.DigMode.VOID : com.wrights.dig.DigMode.KEEP;
        // There is no game in a unit test.
        var game = net.minecraft.client.Minecraft.getInstance();
        return com.wrights.dig.DigRules.allowed(game == null ? null : game.player, mode);
    }

    public static void setDigMode(com.wrights.dig.DigMode mode) {
        DIG_MODE.set(mode.ordinal());
        save();
    }

    public static boolean mirrorPlaced(String dimension) {
        return MIRROR_SET.get() && dimension != null && !dimension.isEmpty() && dimension.equals(MIRROR_DIM.get());
    }

    public static boolean mirrorArmed(String dimension) {
        return MIRROR_ON.get() && mirrorPlaced(dimension);
    }

    public static BlockPos mirrorAnchor() {
        return new BlockPos(MIRROR_X.get(), MIRROR_Y.get(), MIRROR_Z.get());
    }

    public static void setMirrorFace(int face) {
        MIRROR_FACE.set(clamp(face, 0, 5));
        save();
    }

    public static void setMirror(BlockPos pos, int face, String dimension) {
        MIRROR_SET.set(true);
        MIRROR_ON.set(true);
        MIRROR_X.set(pos.getX());
        MIRROR_Y.set(pos.getY());
        MIRROR_Z.set(pos.getZ());
        MIRROR_FACE.set(clamp(face, 0, 5));
        MIRROR_DIM.set(dimension == null ? "" : dimension);
        save();
    }

    public static void setMirrorOn(boolean on) {
        MIRROR_ON.set(on);
        save();
    }

    public static boolean mirrorBlocks() {
        return MIRROR_BLOCKS.get();
    }

    public static void setMirrorBlocks(boolean blocks) {
        MIRROR_BLOCKS.set(blocks);
        save();
    }

    public static void setMirrorShapes(boolean shapes) {
        MIRROR_SHAPES.set(shapes);
        save();
    }

    public static boolean mirrorReplace() {
        return MIRROR_REPLACE.get();
    }

    public static void setMirrorReplace(boolean replace) {
        MIRROR_REPLACE.set(replace);
        save();
    }

    public static boolean mirrorMine() {
        return MIRROR_MINE.get();
    }

    public static void setMirrorMine(boolean mine) {
        MIRROR_MINE.set(mine);
        save();
    }

    public static boolean mirrorMineAny() {
        return MIRROR_MINE_ANY.get();
    }

    public static void setMirrorMineAny(boolean any) {
        MIRROR_MINE_ANY.set(any);
        save();
    }

    public static boolean mirrorMineVoid() {
        return MIRROR_MINE_VOID.get();
    }

    public static void setMirrorMineVoid(boolean voiding) {
        MIRROR_MINE_VOID.set(voiding);
        save();
    }

    public static void setMirrorPattern(int copies) {
        MIRROR_PATTERN.set(Mirror.clampCopies(copies));
        save();
    }

    public static void setMirrorAxes(int axes) {
        int mask = axes & 7;
        MIRROR_AXES.set(mask);
        if (mask != 0) {
            MIRROR_AXIS_PICK.set(mask);
        }
        save();
    }

    /** Anchored face. The last axis mix is kept for the next time Axis mode is chosen. */
    public static void setMirrorStyleAnchored() {
        rememberAxes();
        MIRROR_AXES.set(0);
        save();
    }

    /** Axis mode. Restores the last X, Y, and Z mix, or X when none was chosen. */
    public static void setMirrorStyleAxes() {
        int mask = MIRROR_AXES.get() & 7;
        if (mask == 0) {
            mask = MIRROR_AXIS_PICK.get() & 7;
            if (mask == 0) {
                mask = Mirror.AXIS_X;
            }
            MIRROR_AXES.set(mask);
            MIRROR_AXIS_PICK.set(mask);
        }
        save();
    }

    public static void toggleMirrorAxis(int bit) {
        int next = (MIRROR_AXES.get() ^ (bit & 7)) & 7;
        if (next == 0) {
            return;
        }
        setMirrorAxes(next);
    }

    private static void rememberAxes() {
        int mask = MIRROR_AXES.get() & 7;
        if (mask != 0) {
            MIRROR_AXIS_PICK.set(mask);
        }
    }

    public static void cycleMirrorPattern() {
        int next = MIRROR_PATTERN.get() + 1;
        if (next > 32) {
            next = 1;
        }
        setMirrorPattern(next);
    }

    public static void clearMirror() {
        MIRROR_SET.set(false);
        save();
    }

    public static boolean shapePlaced(String dimension) {
        return SHAPE_SET.get() && dimension != null && !dimension.isEmpty() && dimension.equals(SHAPE_DIM.get());
    }

    public static BlockPos shapeAnchor() {
        return new BlockPos(SHAPE_X.get(), SHAPE_Y.get(), SHAPE_Z.get());
    }

    public static void setShapeAnchor(BlockPos pos, String dimension) {
        SHAPE_SET.set(true);
        SHAPE_X.set(pos.getX());
        SHAPE_Y.set(pos.getY());
        SHAPE_Z.set(pos.getZ());
        SHAPE_DIM.set(dimension == null ? "" : dimension);
        save();
    }

    public static void clearShapeAnchor() {
        SHAPE_SET.set(false);
        save();
    }

    public static void setShapeKind(int kind) {
        SHAPE_KIND.set(clamp(kind, 0, com.wrights.blueprint.Shapes.Kind.values().length - 1));
        if (shapeEqualSides()) {
            syncEqualSideDims();
        }
        save();
    }

    public static void setShapeSize(int size) {
        SHAPE_SIZE.set(com.wrights.blueprint.Shapes.clampSize(size));
        // Only lock matching edges for Square/Box or Exchange Floor/Wall equal-sides.
        // Ring/Cylinder/etc. must never inherit a leftover Floor equal-sides flag.
        if (dimsLockedEqual()) {
            syncEqualSideDims();
        }
        save();
    }

    /**
     * True when Size should copy onto Height (and Box Depth). Ring and other free-form
     * shapes stay independent even if Exchange Floor/Wall equal-sides is still on.
     */
    private static boolean dimsLockedEqual() {
        if (shapeEqualSides()) {
            return true;
        }
        if (!exchangeEqualSides()) {
            return false;
        }
        com.wrights.blueprint.Shapes.Kind kind = com.wrights.blueprint.Shapes.Kind.byId(SHAPE_KIND.get());
        // Exchange plates use RECTANGLE when equal and SQUARE when free.
        return kind == com.wrights.blueprint.Shapes.Kind.RECTANGLE
                || kind == com.wrights.blueprint.Shapes.Kind.SQUARE;
    }

    public static void setShapeHeight(int height) {
        SHAPE_HEIGHT.set(com.wrights.blueprint.Shapes.clampHeight(height));
        save();
    }

    public static void setShapeThickness(int thickness) {
        SHAPE_THICKNESS.set(com.wrights.blueprint.Shapes.clampHeight(thickness));
        save();
    }

    public static void setShapePlane(int plane) {
        SHAPE_PLANE.set(com.wrights.blueprint.Shapes.clampPlane(plane));
        save();
    }

    public static void setShapeYaw(int yaw) {
        SHAPE_YAW.set(com.wrights.blueprint.Shapes.clampYaw(yaw));
        save();
    }

    public static void setShapeHollow(boolean hollow) {
        SHAPE_HOLLOW.set(hollow);
        save();
    }

    public static void setShapeRandomize(boolean randomize) {
        SHAPE_RANDOMIZE.set(randomize);
        save();
    }

    public static void setShapeFillMode(int mode) {
        SHAPE_FILL_MODE.set(clamp(mode, 0, 2));
        save();
    }

    public static void setShapeOrderBatch(int batch) {
        SHAPE_ORDER_BATCH.set(com.wrights.blueprint.ShapeMaterials.clampBatch(batch));
        save();
    }

    public static com.wrights.blueprint.ShapeMaterials.FillMode shapeFillMode() {
        return com.wrights.blueprint.ShapeMaterials.FillMode.byId(SHAPE_FILL_MODE.get());
    }

    public static void setShapeUseAnchor(boolean useAnchor) {
        SHAPE_USE_ANCHOR.set(useAnchor);
        save();
    }

    public static void setShapeLookLock(boolean lookLock) {
        SHAPE_LOOK_LOCK.set(lookLock);
        save();
    }

    public static void setShapeAirOffset(int blocks) {
        SHAPE_AIR_OFFSET.set(clamp(blocks, 0, 32));
        save();
    }

    public static void setShapePivot(int pivot) {
        SHAPE_PIVOT.set(com.wrights.blueprint.Shapes.clampPivot(pivot));
        save();
    }

    /**
     * Logical pivot control value for the Exchange menu.
     * Plates use a 3×3 slot (0–8); Pillar/Beam use a line index (0–2).
     */
    public static int exchangePivotSlot() {
        int slot = com.wrights.blueprint.Shapes.pivotSlot(EXCHANGE_PIVOT.get());
        if (slot < 0) {
            slot = 4;
        }
        if (exchangeForm().line()) {
            return com.wrights.blueprint.Shapes.exchangeLineIndex(slot);
        }
        return slot;
    }

    /**
     * Resolved AABB pivot for the active Exchange form.
     * Floor/Circle: bottom 3×3. Wall: vertical plate face. Pillar/Beam: three points along the length.
     */
    public static int exchangePivot() {
        return com.wrights.blueprint.Shapes.exchangePivotId(
                exchangeForm(),
                SHAPE_PLANE.get(),
                com.wrights.blueprint.Shapes.pivotSlot(EXCHANGE_PIVOT.get()),
                SHAPE_SIZE.get(),
                SHAPE_THICKNESS.get());
    }

    public static void setExchangePivot(int pivot) {
        int slot = com.wrights.blueprint.Shapes.pivotSlot(pivot);
        if (slot < 0) {
            slot = exchangeForm().line() ? 1 : 4;
        }
        if (exchangeForm().line()) {
            slot = com.wrights.blueprint.Shapes.exchangeLineIndex(slot);
        }
        // Store the logical control value; {@link #exchangePivot()} maps it to the form’s cell.
        EXCHANGE_PIVOT.set(com.wrights.blueprint.Shapes.pivotId(0, slot));
        save();
    }

    public static void setShapeVoid(boolean voiding) {
        SHAPE_VOID.set(voiding);
        save();
    }

    public static java.util.List<Integer> shapeSupplyOrder() {
        String raw = SHAPE_SUPPLY.get();
        // Migrate the old main-first default once so Mirror/Shape pick up hands-last.
        if (com.wrights.blueprint.ShapeSupply.LEGACY_DEFAULT_ORDER.equals(raw)) {
            setShapeSupplyOrder(com.wrights.blueprint.ShapeSupply.parse(com.wrights.blueprint.ShapeSupply.DEFAULT_ORDER));
            return com.wrights.blueprint.ShapeSupply.parse(com.wrights.blueprint.ShapeSupply.DEFAULT_ORDER);
        }
        return com.wrights.blueprint.ShapeSupply.parse(raw);
    }

    public static void setShapeSupplyOrder(java.util.List<Integer> order) {
        String encoded = com.wrights.blueprint.ShapeSupply.encode(order);
        SHAPE_SUPPLY.set(encoded);
        // Keep the legacy flag in sync for any leftover readers.
        SUPPLY_PLAYER_FIRST.set(com.wrights.blueprint.ShapeSupply.playerSourcesFirst(com.wrights.blueprint.ShapeSupply.parse(encoded)));
        save();
    }

    /** Compact Main › Off › … line for place / options / shape menus. */
    public static String supplyOrderSummary() {
        java.util.List<Integer> order = shapeSupplyOrder();
        StringBuilder summary = new StringBuilder();
        for (int i = 0; i < order.size(); i++) {
            if (i > 0) {
                summary.append(" › ");
            }
            summary.append(net.minecraft.network.chat.Component.translatable(
                    com.wrights.blueprint.ShapeSupply.shortLabelKey(order.get(i))).getString());
        }
        return summary.toString();
    }

    public static void shapeSupplyRemove(int index) {
        java.util.List<Integer> order = new java.util.ArrayList<>(shapeSupplyOrder());
        if (index < 0 || index >= order.size() || order.size() <= 1) {
            return;
        }
        order.remove(index);
        setShapeSupplyOrder(order);
    }

    public static void shapeSupplyAdd(int source) {
        java.util.List<Integer> order = new java.util.ArrayList<>(shapeSupplyOrder());
        int id = com.wrights.blueprint.ShapeSupply.clamp(source);
        if (order.contains(id)) {
            return;
        }
        order.add(id);
        setShapeSupplyOrder(order);
    }

    public static void shapeSupplyMove(int index, int delta) {
        java.util.List<Integer> order = new java.util.ArrayList<>(shapeSupplyOrder());
        int next = index + delta;
        if (index < 0 || index >= order.size() || next < 0 || next >= order.size()) {
            return;
        }
        int value = order.remove(index);
        order.add(next, value);
        setShapeSupplyOrder(order);
    }

    public static java.util.List<com.wrights.blueprint.ShapeMaterials.Entry> shapeMaterials() {
        return com.wrights.blueprint.ShapeMaterials.parse(SHAPE_MATERIALS.get());
    }

    public static void setShapeMaterials(java.util.List<com.wrights.blueprint.ShapeMaterials.Entry> entries) {
        SHAPE_MATERIALS.set(com.wrights.blueprint.ShapeMaterials.encode(entries));
        save();
    }

    public static void shapeMaterialAdd(net.minecraft.world.item.Item item) {
        setShapeMaterials(com.wrights.blueprint.ShapeMaterials.add(shapeMaterials(), item));
    }

    public static void shapeMaterialRemove(int index) {
        java.util.List<com.wrights.blueprint.ShapeMaterials.Entry> entries = shapeMaterials();
        if (entries.size() <= 1) {
            return;
        }
        setShapeMaterials(com.wrights.blueprint.ShapeMaterials.remove(entries, index));
    }

    public static void shapeMaterialWeight(int index, int weight) {
        setShapeMaterials(com.wrights.blueprint.ShapeMaterials.setWeight(shapeMaterials(), index, weight));
    }

    public static void shapeMaterialMove(int index, int delta) {
        setShapeMaterials(com.wrights.blueprint.ShapeMaterials.move(shapeMaterials(), index, delta));
    }

    public static java.util.List<com.wrights.blueprint.ShapeMaterials.Entry> exchangeFrom() {
        return com.wrights.blueprint.ShapeMaterials.parse(EXCHANGE_FROM.get());
    }

    public static void setExchangeFrom(java.util.List<com.wrights.blueprint.ShapeMaterials.Entry> entries) {
        EXCHANGE_FROM.set(com.wrights.blueprint.ShapeMaterials.encode(entries == null ? java.util.List.of() : entries));
        save();
    }

    public static void exchangeFromRemove(int index) {
        java.util.List<com.wrights.blueprint.ShapeMaterials.Entry> entries = exchangeFrom();
        if (index < 0 || index >= entries.size()) {
            return;
        }
        setExchangeFrom(com.wrights.blueprint.ShapeMaterials.remove(entries, index));
    }

    public static boolean exchangeSilk() {
        return EXCHANGE_SILK.get();
    }

    public static void setExchangeSilk(boolean silk) {
        EXCHANGE_SILK.set(silk);
        save();
    }

    public static com.wrights.util.ExchangeFamilies.Match exchangeMatch() {
        return com.wrights.util.ExchangeFamilies.Match.byId(EXCHANGE_MATCH.get());
    }

    public static void setExchangeMatch(com.wrights.util.ExchangeFamilies.Match match) {
        EXCHANGE_MATCH.set(match == null ? 0 : match.ordinal());
        save();
    }

    /**
     * Encodes the looked-at (or pin) block as the exchange from-filter when Match look / Similar is on.
     * Similar expands via item-tag families. Empty string means any exchangeable solid.
     */
    public static String exchangeFromFilter(net.minecraft.world.level.Level level, net.minecraft.core.BlockPos pin) {
        com.wrights.util.ExchangeFamilies.Match match = exchangeMatch();
        if (match == com.wrights.util.ExchangeFamilies.Match.ANY) {
            return "";
        }
        net.minecraft.core.BlockPos sample = pin;
        net.minecraft.world.phys.BlockHitResult aim = com.wrights.client.WrightsClientState.shapeLookHit();
        if (aim != null) {
            sample = aim.getBlockPos();
        }
        if (level == null || sample == null) {
            return "";
        }
        net.minecraft.world.level.block.state.BlockState state = level.getBlockState(sample);
        net.minecraft.world.item.Item item = state.getBlock().asItem();
        if (!(item instanceof net.minecraft.world.item.BlockItem)) {
            return "";
        }
        if (match == com.wrights.util.ExchangeFamilies.Match.SIMILAR) {
            return com.wrights.blueprint.ShapeMaterials.encode(
                    com.wrights.util.ExchangeFamilies.similarEntries(item));
        }
        return com.wrights.blueprint.ShapeMaterials.encode(
                java.util.List.of(new com.wrights.blueprint.ShapeMaterials.Entry(item, 1)));
    }

    public static com.wrights.blueprint.Shapes.ExchangeForm exchangeForm() {
        return com.wrights.blueprint.Shapes.ExchangeForm.byId(EXCHANGE_FORM.get());
    }

    public static boolean exchangeFloorEqual() {
        return EXCHANGE_FLOOR_EQUAL.get();
    }

    public static boolean exchangeWallEqual() {
        return EXCHANGE_WALL_EQUAL.get();
    }

    public static boolean exchangeEqualSides() {
        return switch (exchangeForm()) {
            case FLOOR -> exchangeFloorEqual();
            case WALL -> exchangeWallEqual();
            case PILLAR, BEAM, CIRCLE, STAIRS -> false;
        };
    }

    /** Shape Square / Box Equal sides. Other kinds ignore this flag. */
    public static boolean shapeEqualSides() {
        com.wrights.blueprint.Shapes.Kind kind = com.wrights.blueprint.Shapes.Kind.byId(SHAPE_KIND.get());
        return kind.equalSidesOption() && SHAPE_EQUAL_SIDES.get();
    }

    public static void setShapeEqualSides(boolean equal) {
        SHAPE_EQUAL_SIDES.set(equal);
        if (equal) {
            syncShapeEqualDims();
        }
        save();
    }

    public static void setExchangeFloorEqual(boolean equal) {
        EXCHANGE_FLOOR_EQUAL.set(equal);
        if (equal) {
            setShapeHeight(SHAPE_SIZE.get());
        }
        save();
        refreshExchangeKind();
    }

    public static void setExchangeWallEqual(boolean equal) {
        EXCHANGE_WALL_EQUAL.set(equal);
        if (equal) {
            setShapeHeight(SHAPE_SIZE.get());
        }
        save();
        refreshExchangeKind();
    }

    public static void setExchangeForm(int form) {
        EXCHANGE_FORM.set(com.wrights.blueprint.Shapes.ExchangeForm.byId(form).ordinal());
        if (!placePathStyle()) {
            com.wrights.client.WrightsClientState.bridgeActive = false;
        }
        save();
    }

    /** Kind for the active Exchange form, including Floor/Wall equal-sides. */
    public static com.wrights.blueprint.Shapes.Kind exchangeKind() {
        com.wrights.blueprint.Shapes.ExchangeForm form = exchangeForm();
        return form.kind(exchangeEqualSides());
    }

    private static void refreshExchangeKind() {
        setShapeKind(exchangeKind().ordinal());
    }

    /**
     * Pick an Exchange preset and snap Kind / Axis / light defaults so Wall is vertical,
     * Floor is flat, Pillar stands upright, Beam runs horizontal — no Orientation panel needed.
     */
    public static void applyExchangeForm(int formId, net.minecraft.world.entity.player.Player player) {
        com.wrights.blueprint.Shapes.ExchangeForm form = com.wrights.blueprint.Shapes.ExchangeForm.byId(formId);
        setExchangeForm(form.ordinal());
        // Legacy rectangle/square → Floor, with equal sides on for old Square.
        if (formId == 6) {
            EXCHANGE_FLOOR_EQUAL.set(true);
            setShapeHeight(SHAPE_SIZE.get());
        }
        setShapeKind(exchangeKind().ordinal());
        setShapeYaw(0);
        setShapeHollow(false);
        net.minecraft.core.Direction facing = player == null
                ? net.minecraft.core.Direction.NORTH
                : player.getDirection();
        switch (form) {
            case FLOOR -> {
                setShapePlane(com.wrights.blueprint.Shapes.AXIS_Y);
                // Equal sides → Size×Size plate; bump a leftover 1×1 (e.g. after Pillar) to 3×3.
                if (exchangeEqualSides() && SHAPE_SIZE.get() <= 1) {
                    setShapeSize(3);
                } else if (SHAPE_HEIGHT.get() < 1) {
                    setShapeHeight(1);
                }
                syncExchangeEqualDims();
            }
            case WALL -> {
                // Wall faces the player: plate stands in the plane across their look.
                setShapePlane(facing.getAxis() == net.minecraft.core.Direction.Axis.X
                        ? com.wrights.blueprint.Shapes.AXIS_X
                        : com.wrights.blueprint.Shapes.AXIS_Z);
                if (exchangeEqualSides() && SHAPE_SIZE.get() <= 1) {
                    setShapeSize(3);
                } else if (SHAPE_HEIGHT.get() < 2) {
                    setShapeHeight(3);
                }
                syncExchangeEqualDims();
            }
            case PILLAR -> {
                setShapePlane(com.wrights.blueprint.Shapes.AXIS_Y);
                setShapeSize(1);
                setShapeThickness(1);
                // Default post height is 5 (plates use Size 3).
                if (SHAPE_HEIGHT.get() < 5) {
                    setShapeHeight(5);
                }
            }
            case BEAM -> {
                // Horizontal 1-thick line across the player's look (perpendicular to facing).
                setShapePlane(com.wrights.blueprint.Shapes.AXIS_Y);
                setShapeHeight(1);
                // Default run length is 5 when coming from a smaller plate Size.
                int length = Math.max(SHAPE_SIZE.get(), SHAPE_THICKNESS.get());
                if (length < 5) {
                    length = 5;
                }
                if (facing.getAxis() == net.minecraft.core.Direction.Axis.X) {
                    setShapeSize(1);
                    setShapeThickness(length);
                } else {
                    setShapeSize(length);
                    setShapeThickness(1);
                }
            }
            case CIRCLE -> {
                // Keep wall mount if already tipped; otherwise flat on the floor.
                if (SHAPE_PLANE.get() != com.wrights.blueprint.Shapes.AXIS_Y) {
                    setShapePlane(facing.getAxis() == net.minecraft.core.Direction.Axis.X
                            ? com.wrights.blueprint.Shapes.AXIS_X
                            : com.wrights.blueprint.Shapes.AXIS_Z);
                } else {
                    setShapePlane(com.wrights.blueprint.Shapes.AXIS_Y);
                }
                if (SHAPE_SIZE.get() <= 1) {
                    setShapeSize(5);
                }
            }
            case STAIRS -> {
                // Manual Place form — same footprint controls as Floor / Wall.
                setShapePlane(com.wrights.blueprint.Shapes.AXIS_Y);
                if (SHAPE_SIZE.get() <= 1) {
                    setShapeSize(3);
                }
                if (SHAPE_HEIGHT.get() < 1) {
                    setShapeHeight(1);
                }
            }
        }
    }

    /** Keep Height = Size while Floor/Wall equal-sides is on for that plate kind. */
    public static void syncExchangeEqualDims() {
        if (dimsLockedEqual()) {
            syncEqualSideDims();
        }
    }

    /** Keep Square / Box edges matched while Shape Equal sides is on. */
    public static void syncShapeEqualDims() {
        if (dimsLockedEqual()) {
            syncEqualSideDims();
        }
    }

    /** Copy Size onto Height (and Box Depth) without re-entering {@link #setShapeSize}. */
    private static void syncEqualSideDims() {
        if (!dimsLockedEqual()) {
            return;
        }
        int size = SHAPE_SIZE.get();
        if (SHAPE_HEIGHT.get() != size) {
            SHAPE_HEIGHT.set(size);
        }
        com.wrights.blueprint.Shapes.Kind kind = com.wrights.blueprint.Shapes.Kind.byId(SHAPE_KIND.get());
        // Box cube lock only — Ring thickness must stay independent of diameter.
        if (kind == com.wrights.blueprint.Shapes.Kind.BOX && SHAPE_THICKNESS.get() != size) {
            SHAPE_THICKNESS.set(size);
        }
    }

    /** Pillar stays 1×1; Beam stays 1 tall and 1 thick on the short axis. */
    public static void enforceExchangeLineFootprint() {
        com.wrights.blueprint.Shapes.ExchangeForm form = exchangeForm();
        if (form == com.wrights.blueprint.Shapes.ExchangeForm.PILLAR) {
            if (SHAPE_SIZE.get() != 1) {
                setShapeSize(1);
            }
            if (SHAPE_THICKNESS.get() != 1) {
                setShapeThickness(1);
            }
            return;
        }
        if (form == com.wrights.blueprint.Shapes.ExchangeForm.BEAM) {
            if (SHAPE_HEIGHT.get() != 1) {
                setShapeHeight(1);
            }
            // Keep the short horizontal axis at 1; length lives on the other.
            if (SHAPE_SIZE.get() == 1) {
                if (SHAPE_THICKNESS.get() < 1) {
                    setShapeThickness(1);
                }
            } else if (SHAPE_THICKNESS.get() == 1) {
                if (SHAPE_SIZE.get() < 1) {
                    setShapeSize(1);
                }
            } else {
                // Recover a valid beam if both axes grew: keep the longer as length.
                if (SHAPE_SIZE.get() >= SHAPE_THICKNESS.get()) {
                    setShapeThickness(1);
                } else {
                    setShapeSize(1);
                }
            }
        }
    }

    /** Length of the active Exchange line form (pillar height or beam run). */
    public static int exchangeLineLength() {
        return switch (exchangeForm()) {
            case PILLAR -> SHAPE_HEIGHT.get();
            case BEAM -> Math.max(SHAPE_SIZE.get(), SHAPE_THICKNESS.get());
            default -> SHAPE_SIZE.get();
        };
    }

    public static void setExchangeLineLength(int length) {
        int value = com.wrights.blueprint.Shapes.clampSize(length);
        switch (exchangeForm()) {
            case PILLAR -> setShapeHeight(value);
            case BEAM -> {
                if (SHAPE_SIZE.get() >= SHAPE_THICKNESS.get()) {
                    setShapeSize(value);
                    setShapeThickness(1);
                } else {
                    setShapeThickness(value);
                    setShapeSize(1);
                }
                setShapeHeight(1);
            }
            default -> setShapeSize(value);
        }
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
