package com.wrights;

import java.util.List;
import java.util.Locale;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.common.ModConfigSpec;

import com.wrights.blueprint.Mirror;
import com.wrights.drone.WrightTier;
import com.wrights.util.Messages;

public final class WrightsConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();
    /** The most a Crystal Generator can be set to make in a tick. What a fuel item gives in all is counted in a long. */
    private static final int CRYSTAL_RATE_MOST = 10_000_000;

    public static final ModConfigSpec.IntValue MAX_WRIGHTS_PER_JOB = BUILDER
            .comment(
                    "Most wrights one job may use at once (blueprints, Shape, Mirror).",
                    "Exchange and Place may use twice this many.",
                    "Each working wright is an entity. Raising this can lag the server.")
            .defineInRange("maxWrightsPerJob", 10, 1, 512);

    public static final ModConfigSpec.IntValue MAX_WRIGHTS_CARRIED = BUILDER
            .comment(
                    "Most wrights one wrightport can hold, worn or placed (hangar is 5×2).",
                    "Each hangar slot holds one wright. Raising this above 10 needs a larger hangar UI.")
            .defineInRange("maxWrightsCarried", 10, 1, 1024);

    public static final ModConfigSpec.IntValue MAX_WRIGHTS_OWNED = BUILDER
            .comment(
                    "Most wrights one player may store in total.",
                    "This counts every personal wrightport they carry and every wrightport block they placed.",
                    "Each port is still limited by maxWrightsCarried.")
            .defineInRange("maxWrightsOwned", 200, 1, 1_000_000);

    public static final ModConfigSpec.IntValue MAX_JOBS = BUILDER
            .comment(
                    "Most unfinished jobs one player may have at once (working + queued). It is one limit for all kinds:",
                    "builds, shapes, copies, digging, ore jobs, and harvests that go on all the time.",
                    "New jobs are refused while at this cap. Max 500.",
                    "Quarries that wait for a better wright are not counted. There can be as many of them.",
                    "Jobs that only wait cost the server little. The number that work at once, maxWorkingJobs, counts for much more.",
                    "The default was 50 before. A file that has 50 in it from then keeps it until you change it.")
            .defineInRange("maxJobs", 200, 1, 500);

    public static final ModConfigSpec.IntValue MAX_WORKING_JOBS = BUILDER
            .comment(
                    "Most jobs of one player that may have wrights assigned at once.",
                    "A job started past this waits in the queue, or is refused when the player has queueing switched off,",
                    "and starts when another of their jobs finishes.")
            .defineInRange("maxWorkingJobs", 16, 1, 500);

    public static final ModConfigSpec.BooleanValue HELP_CLOSING = BUILDER
            .comment(
                    "Keeps the world from hanging at \"Saving worlds\" when it is closed right after a far trip.",
                    "Minecraft itself can wait forever there for a chunk that is not finished. Turn this off if another mod does the same.")
            .define("helpClosing", true);

    public static final ModConfigSpec.BooleanValue JOB_CREDITS = BUILDER
            .comment(
                    "Job credits. Each player has a pool of credits that refills over time, and every block a job",
                    "places, mines or swaps past its free blocks costs one. A job stalls while its owner's pool is empty",
                    "and carries on by itself as the pool refills. Creative mode and the Creative Wright Controller pay nothing.")
            .define("jobCredits", true);

    public static final ModConfigSpec.IntValue CREDIT_POOL = BUILDER
            .comment(
                    "Credits in one player's full pool. 0 uses maxBlocks, so that one job of the largest size",
                    "this server allows costs exactly one full pool. Set a smaller number to make big jobs wait sooner.")
            .defineInRange("creditPool", 0, 0, 1_000_000_000);

    public static final ModConfigSpec.IntValue CREDIT_REFILL_MINUTES = BUILDER
            .comment(
                    "Minutes of server time an empty pool takes to refill completely. Default 1440 (24 hours).",
                    "The pool refills while its owner is offline too.")
            .defineInRange("creditRefillMinutes", 1_440, 1, 10_080);

    public static final ModConfigSpec.IntValue CREDIT_FREE_BLOCKS = BUILDER
            .comment("The first blocks of every job that cost no credits, so small jobs are always free.")
            .defineInRange("creditFreeBlocks", 256, 0, 1_000_000);

    public static final ModConfigSpec.IntValue CREDIT_CREW_PERCENT = BUILDER
            .comment(
                    "Extra cost per block for each wright on the job after the first, in percent. Default 0.",
                    "At 10, a job with 5 wrights pays 1.4 credits per block.")
            .defineInRange("creditCrewPercent", 0, 0, 1_000);

    public static final ModConfigSpec.IntValue MAX_JOB_HISTORY = BUILDER
            .comment(
                    "Most finished jobs kept in one player's Jobs history.",
                    "Older finished jobs are dropped when a new one finishes. Max 50.")
            .defineInRange("maxJobHistory", 32, 1, 50);

    public static final ModConfigSpec.IntValue MAX_AXIS = BUILDER
            .comment(
                    "Largest selection length on one axis, in blocks. Default 512.",
                    "A larger box uses more memory and can lag the server while it is copied or built.")
            .defineInRange("maxAxis", 512, 1, 4096);

    public static final ModConfigSpec.IntValue MAX_SHAPE_AXIS = BUILDER
            .comment(
                    "Largest size, height, or thickness a Shape may use, in blocks. Default 512.",
                    "Separate from maxAxis (blueprints). Effective cap is min(maxShapeAxis, maxAxis).",
                    "Huge solid shapes are still capped by maxBlocks — preview uses a wire box when over shapePreviewListCap.")
            .defineInRange("maxShapeAxis", 512, 1, 4096);

    public static final ModConfigSpec.IntValue MAX_BLOCKS = BUILDER
            .comment(
                    "Largest AABB volume for blueprints and Shape builds. Separate from maxShapeAxis (slider length).",
                    "Default 512³ (134217728) — a full box at the default max axis on every side.",
                    "Shape mode streams cells during the job — it does not allocate the full list up front.")
            .defineInRange("maxBlocks", 512 * 512 * 512, 1, 512 * 512 * 512);

    /** Longest side of one Quarry or Dig with me box. The client sliders stop here too. */
    public static final int MAX_MINE_AXIS = 64;

    public static final ModConfigSpec.IntValue MAX_MINE_BLOCKS = BUILDER
            .comment(
                    "Largest volume one Quarry or Dig with me job may cover, in blocks. Default 32768 (32 x 32 x 32).",
                    "No side may be longer than 64. The server keeps one entry per block, so raising this uses more memory.")
            .defineInRange("maxMineBlocks", 32_768, 1, MAX_MINE_AXIS * MAX_MINE_AXIS * MAX_MINE_AXIS);

    public static final ModConfigSpec.IntValue BLOCKS_PER_TICK = BUILDER
            .comment(
                    "How many blocks one wright may place in one server tick. Its tier can place fewer than this.",
                    "Raising this can lag the server.")
            .defineInRange("blocksPerTick", 16, 1, 1024);

    public static final ModConfigSpec.IntValue COPY_POSITIONS_PER_TICK = BUILDER
            .comment(
                    "How many positions a copy may read in one tick.",
                    "Raising this finishes copies faster and can lag the server.")
            .defineInRange("copyPositionsPerTick", 1024, 1, 262_144);

    public static final ModConfigSpec.IntValue MAX_RANGE = BUILDER
            .comment("The job pauses while you are farther than this many blocks from the block it is working on.")
            .defineInRange("maxRange", 96, 8, 4096);

    public static final ModConfigSpec.EnumValue<Travel> TRAVEL_TO_JOB = BUILDER
            .comment(
                    "How a wright reaches a job.",
                    "FLY leaves the wrightport, or your back, and flies to the job. With the Wormhole research it goes by the portals of two wrightports when that is clearly quicker. An Apex with the Apex Wormhole research takes a portal there.",
                    "TELEPORT appears at the job.")
            .defineEnum("travelToJob", Travel.FLY);

    public static final ModConfigSpec.IntValue APEX_WORMHOLE_BLOCKS = BUILDER
            .comment(
                    "With the Apex Wormhole research an Apex goes through a wormhole of its own when it has farther than this many blocks to go.",
                    "An Apex flies 28 blocks in 6 ticks, and a wormhole takes 6 however far it is, so for a shorter way flying is as quick or quicker.")
            .defineInRange("apexWormholeBlocks", 28, 4, 512);
    public static final ModConfigSpec.IntValue APEX_WORMHOLE_LEVELS = BUILDER
            .comment("Leave this alone. It remembers that apexWormholeBlocks has been moved from its old default (32) to the new one once.")
            .defineInRange("apexWormholeLevels", 0, 0, 1);

    public static final ModConfigSpec.EnumValue<Travel> TRAVEL_HOME = BUILDER
            .comment(
                    "How a wright comes home when the job is done.",
                    "FLY returns from the job to the wrightport, or to your back. With the Wormhole research it goes by the portals of two wrightports when that is clearly quicker. An Apex with the Apex Wormhole research takes a portal, however far it is.",
                    "TELEPORT appears above the wrightport, or above you, and docks.",
                    "Even on FLY, a return farther than about 160 blocks (outside tracking / render range) snaps high above the dock.")
            .defineEnum("travelHome", Travel.FLY);

    public static final ModConfigSpec.IntValue MAX_PREVIEW_BLOCKS = BUILDER
            .comment(
                    "Most blocks in a server preview. Larger blueprints are sampled. Set to 0 for bounds only. Network previews cap at 90000 blocks.",
                    "Raising this can lag the client.")
            .defineInRange("maxPreviewBlocks", 48_000, 0, 1_000_000);

    public static final ModConfigSpec.IntValue GHOST_BUDGET = BUILDER
            .comment(
                    "Most blueprint blocks drawn in the world at once, nearest first.",
                    "Raising this can lag the client.")
            .defineInRange("ghostBudget", 4096, 0, 1_000_000);

    public static final ModConfigSpec.IntValue GHOST_RANGE = BUILDER
            .comment(
                    "Blueprint blocks farther than this many blocks are not drawn in the world.",
                    "Raising this can lag the client.")
            .defineInRange("ghostRange", 48, 8, 512);

    public static final ModConfigSpec.IntValue SHAPE_PREVIEW_LIST_CAP = BUILDER
            .comment(
                    "Most shape cells the client may materialize for ghost previews.",
                    "Above this, Shape mode draws only the wire box. 0 uses ghostBudget-derived default.",
                    "Raising this can lag the client on large shapes.")
            .defineInRange("shapePreviewListCap", 0, 0, 1_000_000);

    public static final ModConfigSpec.BooleanValue REQUIRE_CHUNKS_LOADED = BUILDER
            .comment("While true, a job waits for the chunk to load. While false, unloaded positions are skipped.")
            .define("requireChunksLoaded", true);

    public static final ModConfigSpec.BooleanValue COPY_SETTINGS = BUILDER
            .comment(
                    "When false, Copy settings is unavailable. Machines are saved as freshly placed blocks.",
                    "Copy settings keeps sides and modes. It tries to drop items, fluids, energy, and upgrades, but a mod can store those under a name the filter does not know.")
            .define("copySettings", true);

    public static final ModConfigSpec.BooleanValue COPY_ALL = BUILDER
            .comment(
                    "When false, Copy all is unavailable.",
                    "Copy all saves every tag on the block, including items and energy, and can duplicate them. It only works in creative, even when this is true.")
            .define("copyAll", true);

    public static final ModConfigSpec.BooleanValue COPY_SETTINGS_WHITELIST = BUILDER
            .comment(
                    "When true, Copy settings only keeps data for blocks from copySettingsMods.",
                    "Other machines are saved as freshly placed blocks. Copy all ignores this list. Off by default, so every mod can use Copy settings.")
            .define("copySettingsWhitelist", false);

    public static final ModConfigSpec.ConfigValue<List<? extends String>> COPY_SETTINGS_MODS = BUILDER
            .comment(
                    "Mod ids that may keep settings while copySettingsWhitelist is true.",
                    "mekanism is energy cubes and machines. ae2 is Applied Energistics 2. Add other ids, such as mekanismgenerators, when you want those too.")
            .defineListAllowEmpty("copySettingsMods", List.of("mekanism", "ae2"), () -> "", WrightsConfig::modId);

    static {
        BUILDER.comment(
                "Turn features off for a modpack. A parent that is off also turns off its parts.",
                "The menu hides what is off. The server still refuses the action.")
                .push("features");
    }

    public static final ModConfigSpec.BooleanValue ALLOW_BUILDING = BUILDER
            .comment("Building, including blueprints and mirroring.")
            .define("building", true);
    public static final ModConfigSpec.BooleanValue ALLOW_BLUEPRINTS = BUILDER
            .comment("The blueprint library, capturing, placing, and editing.")
            .define("blueprints", true);
    public static final ModConfigSpec.BooleanValue ALLOW_CAPTURE = BUILDER
            .comment("Copying a box of the world into a new blueprint.")
            .define("capture", true);
    public static final ModConfigSpec.BooleanValue ALLOW_PLACE = BUILDER
            .comment("Sending wrights to build a blueprint.")
            .define("place", true);
    public static final ModConfigSpec.BooleanValue ALLOW_EDIT = BUILDER
            .comment("Changing a saved blueprint, including recapture.")
            .define("edit", true);
    public static final ModConfigSpec.BooleanValue ALLOW_UNDO = BUILDER
            .comment("Taking a finished build back apart and returning the items.")
            .define("undo", true);
    public static final ModConfigSpec.BooleanValue ALLOW_GLOBAL = BUILDER
            .comment("The global library, shared outside this world.")
            .define("globalLibrary", true);
    public static final ModConfigSpec.BooleanValue ALLOW_TRANSFER = BUILDER
            .comment("Importing and exporting blueprints through the clipboard.")
            .define("transfer", true);
    public static final ModConfigSpec.BooleanValue ALLOW_COPY_FLUIDS = BUILDER
            .comment("Saving water and lava into a blueprint.")
            .define("copyFluids", true);
    public static final ModConfigSpec.BooleanValue ALLOW_PLACE_FLUIDS = BUILDER
            .comment("Placing water and lava from a blueprint.")
            .define("placeFluids", true);
    public static final ModConfigSpec.BooleanValue ALLOW_VOID_BLOCKS = BUILDER
            .comment("Removing blocks that do not match the blueprint before placing.")
            .define("voidBlocks", true);
    public static final ModConfigSpec.BooleanValue ALLOW_VOID_FLUIDS = BUILDER
            .comment("Removing water or lava that does not match the blueprint before placing.")
            .define("voidFluids", true);
    public static final ModConfigSpec.BooleanValue ALLOW_VOID_NBT = BUILDER
            .comment("Voiding may also remove chests and machines that are new and empty. One that holds anything always stays.")
            .define("voidNbt", true);
    public static final ModConfigSpec.BooleanValue ALLOW_MIRROR = BUILDER
            .comment("Mirroring. Off hides the mirror page and refuses mirrored copies.")
            .define("mirror", true);
    public static final ModConfigSpec.BooleanValue ALLOW_SHAPE = BUILDER
            .comment("Shape building. Off hides the shape page and refuses shape jobs.")
            .define("shape", true);
    public static final ModConfigSpec.BooleanValue ALLOW_SHAPE_HOLLOW = BUILDER
            .comment("Shape builds may use Hollow (shell only).")
            .define("shapeHollow", true);
    public static final ModConfigSpec.BooleanValue ALLOW_SHAPE_VOID = BUILDER
            .comment("Shape builds may void existing blocks at placement cells before placing. Also needs voidBlocks.")
            .define("shapeVoid", true);
    public static final ModConfigSpec.BooleanValue ALLOW_SHAPE_ANCHOR = BUILDER
            .comment("Shape builds may use On anchor / Set under me. Off forces Where I look.")
            .define("shapeAnchor", true);
    public static final ModConfigSpec.BooleanValue ALLOW_EXCHANGE = BUILDER
            .comment("Exchange mode. Replaces matching blocks inside a shape volume with chosen materials.")
            .define("exchange", true);
    public static final ModConfigSpec.BooleanValue ALLOW_PLACE_TOOL = BUILDER
            .comment("Place mode. Builds Exchange-style forms where you look, to your feet, or as a walking bridge.")
            .define("placeTool", true);
    public static final ModConfigSpec.BooleanValue ALLOW_MIRROR_BLOCKS = BUILDER
            .comment("Mirroring the block in the other hand.")
            .define("mirrorBlocks", true);
    public static final ModConfigSpec.BooleanValue ALLOW_MIRROR_BLUEPRINTS = BUILDER
            .comment("Mirroring a queued blueprint.")
            .define("mirrorBlueprints", true);
    public static final ModConfigSpec.BooleanValue ALLOW_MIRROR_REPLACE = BUILDER
            .comment("Mirrored block copies may replace a block that is already there.")
            .define("mirrorReplace", true);
    public static final ModConfigSpec.BooleanValue ALLOW_MIRROR_MINE = BUILDER
            .comment("Breaking a block can also break the mirrored copies.")
            .define("mirrorMine", true);
    public static final ModConfigSpec.BooleanValue ALLOW_MIRROR_AXES = BUILDER
            .comment("Choosing X, Y, and Z in the mirror menu. Off keeps the axis from the anchor face.")
            .define("mirrorAxes", true);
    public static final ModConfigSpec.BooleanValue ALLOW_PATTERN_4 = BUILDER
            .comment("Copies above 2. Off caps the mirror slider at 2.")
            .define("mirrorPattern4", true);
    public static final ModConfigSpec.BooleanValue ALLOW_PATTERN_8 = BUILDER
            .comment("Copies above 4. Off caps the mirror slider at 4.")
            .define("mirrorPattern8", true);
    public static final ModConfigSpec.BooleanValue ALLOW_PATTERN_16 = BUILDER
            .comment("Copies above 8. Off caps the mirror slider at 8. On allows up to 32.")
            .define("mirrorPattern16", true);
    public static final ModConfigSpec.BooleanValue ALLOW_JOBS = BUILDER
            .comment("The jobs page.")
            .define("jobs", true);
    public static final ModConfigSpec.BooleanValue ALLOW_MANAGE = BUILDER
            .comment("The manage page for wrightports.")
            .define("manage", true);
    public static final ModConfigSpec.BooleanValue ALLOW_INFO = BUILDER
            .comment("The info page for supply and stock.")
            .define("info", true);
    public static final ModConfigSpec.BooleanValue ALLOW_LINK = BUILDER
            .comment("Binding a digital storage network.")
            .define("link", true);
    public static final ModConfigSpec.BooleanValue ALLOW_MINING = BUILDER
            .comment("Mining mode on the controller: Quarry and Dig with me. Mirror mining has its own switch.")
            .define("mining", true);
    public static final ModConfigSpec.BooleanValue ALLOW_SCAN = BUILDER
            .comment("Scan and Mine ores in Mining mode. Needs mining to be on.")
            .define("scanning", true);
    public static final ModConfigSpec.BooleanValue RESEARCH = BUILDER
            .comment(
                    "Research at the Research Lab. While on, Mining mode, Scanning,",
                    "the Personal Wrightport, wrightport upgrades and generator modules are locked for each player until",
                    "that player has researched them. Off unlocks everything for everyone.")
            .define("research", true);
    public static final ModConfigSpec.IntValue RESEARCH_SAMPLE_SECONDS = BUILDER
            .comment("Seconds a Research Lab takes to work through one Research Sample.")
            .defineInRange("researchSampleSeconds", 15, 1, 3_600);
    public static final ModConfigSpec.IntValue CRYSTAL_GROW_SECONDS = BUILDER
            .comment("Seconds a Crystal Grower takes to grow one Resonance Crystal.")
            .defineInRange("crystalGrowSeconds", 300, 1, 3_600);
    public static final ModConfigSpec.IntValue LESSON_EXPERIENCE_PERCENT = BUILDER
            .comment("Scales the experience a player gets the first time they finish each lesson on the Learn page. 100 is the normal amount, 0 gives none.")
            .defineInRange("lessonExperiencePercent", 100, 0, 1_000);
    public static final ModConfigSpec.IntValue RESEARCH_COST_PERCENT = BUILDER
            .comment("Scales how many Research Samples every project needs. 100 is the normal cost, 50 is half, 200 is double.")
            .defineInRange("researchCostPercent", 100, 1, 10_000);
    public static final ModConfigSpec.IntValue AGE_RESEARCH_PERCENT = BUILDER
            .comment("How much of an age's research has to be done before the next age can be opened, in percent.")
            .defineInRange("ageResearchPercent", 75, 0, 100);
    public static final ModConfigSpec.ConfigValue<List<? extends Integer>> AGE_BLOCKS = BUILDER
            .comment("Blocks a player's wrights have to place in the Scout, Ranger, Vector and Tempest age before the next age can be opened.")
            .defineList("ageBlocks", List.of(500, 1500, 4000, 8000), () -> 0, WrightsConfig::ageNumber);
    public static final ModConfigSpec.ConfigValue<List<? extends Integer>> AGE_LEVELS = BUILDER
            .comment("Experience levels it costs to leave the Scout, Ranger, Vector and Tempest age.")
            .defineList("ageLevels", List.of(5, 15, 25, 30), () -> 0, WrightsConfig::ageNumber);
    public static final ModConfigSpec.IntValue ASSEMBLER_TICKS = BUILDER
            .comment("Ticks the Basic Assembler takes to build or upgrade a wright (20 ticks are one second).")
            .defineInRange("assemblerTicks", 400, 20, 72_000);
    public static final ModConfigSpec.IntValue ASSEMBLER_FAST_1_TICKS = BUILDER
            .comment("The same for a player who has researched Faster Assembly I.")
            .defineInRange("assemblerFast1Ticks", 240, 20, 72_000);
    public static final ModConfigSpec.IntValue ASSEMBLER_FAST_2_TICKS = BUILDER
            .comment("The same for a player who has researched Faster Assembly II.")
            .defineInRange("assemblerFast2Ticks", 160, 20, 72_000);
    public static final ModConfigSpec.IntValue ASSEMBLER_MATERIAL_TICKS = BUILDER
            .comment("Ticks the Basic Assembler takes to make a batch of a material: a plating, Lift Coils or Swarm Thread. A wright part takes as long as a wright.")
            .defineInRange("assemblerMaterialTicks", 200, 20, 72_000);
    public static final ModConfigSpec.IntValue ASSEMBLER_MATERIAL_FAST_1_TICKS = BUILDER
            .comment("The same for a player who has researched Faster Assembly I.")
            .defineInRange("assemblerMaterialFast1Ticks", 120, 20, 72_000);
    public static final ModConfigSpec.IntValue ASSEMBLER_MATERIAL_FAST_2_TICKS = BUILDER
            .comment("The same for a player who has researched Faster Assembly II.")
            .defineInRange("assemblerMaterialFast2Ticks", 60, 20, 72_000);
    public static final ModConfigSpec.IntValue ASSEMBLER_ADVANCED_TICKS = BUILDER
            .comment("Ticks the Advanced Assembler works on a wright, a part or a module. A material takes half of it.")
            .defineInRange("assemblerAdvancedTicks", 100, 20, 72_000);
    public static final ModConfigSpec.IntValue ASSEMBLER_HYPER_TICKS = BUILDER
            .comment("The same for an owner who has researched Hyper Assembly.")
            .defineInRange("assemblerHyperTicks", 40, 20, 72_000);
    public static final ModConfigSpec.IntValue ASSEMBLER_ENERGY = BUILDER
            .comment("Forge Energy the Advanced Assembler uses on a wright, for each tier: a Scout costs it once, an Apex five times.")
            .defineInRange("assemblerEnergy", 10_000, 0, 10_000_000);
    public static final ModConfigSpec.IntValue ASSEMBLER_ENERGY_STORE = BUILDER
            .comment("Forge Energy the Advanced Assembler holds.")
            .defineInRange("assemblerEnergyStore", 1_000_000, 1, Integer.MAX_VALUE);
    public static final ModConfigSpec.IntValue SCAN_RADIUS = BUILDER
            .comment("How far a scan pulse reaches from the player, in blocks.")
            .defineInRange("scanRadius", 24, 4, 48);
    public static final ModConfigSpec.IntValue PING_RADIUS = BUILDER
            .comment("How far an ore ping reaches from the player, in blocks. It is the scan before Scanning is researched.")
            .defineInRange("pingRadius", 12, 4, 48);
    public static final ModConfigSpec.ConfigValue<List<? extends Integer>> ORE_PICKS = BUILDER
            .comment("How many kinds of ore a player can pick to look for at once: with no lens, and with the Metals, Minerals, Gems and Deep Lens.", "-1 is no limit.")
            .defineList("orePicks", List.of(0, 1, 2, 3, -1), () -> 0, value -> value instanceof Integer number && number >= -1);
    public static final ModConfigSpec.IntValue ORE_MAP_CHUNKS = BUILDER
            .comment("How many surveyed chunks are kept in a player's ore map. With more, the oldest goes.")
            .defineInRange("oreMapChunks", 1024, 16, 16_384);
    public static final ModConfigSpec.ConfigValue<List<? extends Integer>> SURVEY_SECONDS = BUILDER
            .comment("Seconds a wright takes to survey one chunk, by its rotors: Scout, Ranger, Vector, Tempest, Apex.")
            .defineList("surveySeconds", List.of(20, 14, 10, 6, 4), () -> 20, value -> value instanceof Integer number && number >= 1 && number <= 3600);
    public static final ModConfigSpec.IntValue SURVEY_ENERGY = BUILDER
            .comment("Forge Energy the wrightport pays for each chunk its wrights survey, when the chunk is done.")
            .defineInRange("surveyEnergy", 5_000, 0, 10_000_000);
    public static final ModConfigSpec.IntValue SCAN_MARK_SECONDS = BUILDER
            .comment("How long the ores found by a scan stay marked, in seconds. Default 300 (5 minutes).")
            .defineInRange("scanMarkSeconds", 300, 10, 3600);

    public static final ModConfigSpec.BooleanValue ENERGY = BUILDER
            .comment("Placed and worn wrightports spend Forge Energy for each block a wright places, swaps, mines, or voids.")
            .define("energy", true);
    public static final ModConfigSpec.IntValue PORT_ENERGY = BUILDER
            .comment(
                    "Forge Energy store of a wrightport, placed or personal, with every Energy Upgrade it can take (six).",
                    "A port with none stores a quarter of this, and each upgrade adds an eighth. A newly placed port starts empty.")
            .defineInRange("portEnergy", 1_000_000, 1_000, 1_000_000_000);
    public static final ModConfigSpec.IntValue PORT_ENERGY_TRANSFER = BUILDER
            .comment("Forge Energy a wrightport item or placed port can accept or emit per transfer, for cables, batteries, and wireless item chargers.")
            .defineInRange("portEnergyTransfer", 10_000, 1, 1_000_000_000);
    public static final ModConfigSpec.IntValue GROWER_FE_PER_TICK = BUILDER
            .comment("Forge Energy a Crystal Grower uses each tick while a crystal grows, at the full price. 0 turns the power need off.",
                    "With the standard 1,000 and 300 seconds a crystal costs 6,000,000. The low price is a fifth of it: 200 and 1,200,000.")
            .defineInRange("crystalGrowerFePerTick", 1_000, 0, 1_000_000);
    public static final ModConfigSpec.EnumValue<com.wrights.block.GrowerPrice.Mode> GROWER_PRICE = BUILDER
            .comment("Which price a Crystal Grower uses.",
                    "AUTO: the full price when a mod from crystalGrowerPowerMods is installed on the server, and the low price when none is.",
                    "FULL: always the full price. LOW: always the low price.")
            .defineEnum("crystalGrowerPrice", com.wrights.block.GrowerPrice.Mode.AUTO);
    /** Ids checked in each mod's own source for Minecraft 1.21.1. Only mods that make power, not those that store or move it. */
    private static final List<String> POWER_MODS = List.of("powah", "mekanismgenerators", "immersiveengineering", "enderio", "bigreactors",
            "industrialforegoing", "draconicevolution", "solarflux", "generatorgalore", "rftoolspower", "oritech", "actuallyadditions",
            "createaddition", "create_new_age", "modern_industrialization");
    public static final ModConfigSpec.ConfigValue<List<? extends String>> GROWER_POWER_MODS = BUILDER
            .comment("Ids of mods that make Forge Energy. One of them is enough for the full price. Add others your pack has.",
                    "bigreactors is Extreme Reactors.")
            .defineListAllowEmpty("crystalGrowerPowerMods", POWER_MODS, () -> "", WrightsConfig::modId);
    public static final ModConfigSpec.IntValue GROWER_CAPACITY = BUILDER
            .comment("Forge Energy a Crystal Grower can store.")
            .defineInRange("crystalGrowerCapacity", 1_000_000, 1_000, 1_000_000_000);
    public static final ModConfigSpec.IntValue GROWER_MAX_INPUT = BUILDER
            .comment("Forge Energy a Crystal Grower can take in each tick.")
            .defineInRange("crystalGrowerMaxInput", 10_000, 1, 1_000_000_000);
    public static final ModConfigSpec.ConfigValue<List<? extends Integer>> RESEARCH_FE_PER_TICK = BUILDER
            .comment("Forge Energy a lab uses each tick it works on a project of the Scout, Ranger, Vector, Tempest and Apex age. 0 means no power for that age.",
                    "Each lab pays the whole of it, also when several work on the same project. A sample takes researchSampleSeconds, 300 ticks as standard.")
            .defineList("researchFePerTick", List.of(0, 20, 80, 300, 1_000), () -> 0, WrightsConfig::ageNumber);
    public static final ModConfigSpec.IntValue LAB_CAPACITY = BUILDER
            .comment("Forge Energy a Basic Research Lab or a Research Lab can store.")
            .defineInRange("labCapacity", 200_000, 1_000, 1_000_000_000);
    public static final ModConfigSpec.IntValue LAB_MAX_INPUT = BUILDER
            .comment("Forge Energy a lab can take in each tick.")
            .defineInRange("labMaxInput", 10_000, 1, 1_000_000_000);
    public static final ModConfigSpec.IntValue PERSONAL_ENERGY_RATE = BUILDER
            .comment("Forge Energy one personal-port block may pull from inventory energy items.")
            .defineInRange("personalEnergyRate", 10_000, 1, 1_000_000_000);
    public static final ModConfigSpec.IntValue ENERGY_PLACE = BUILDER
            .comment("Forge Energy to place one block.")
            .defineInRange("energyPlace", 75, 0, 1_000_000);
    public static final ModConfigSpec.IntValue ENERGY_MIRROR_PLACE = BUILDER
            .comment("Forge Energy to place one mirrored copy.")
            .defineInRange("energyMirrorPlace", 100, 0, 1_000_000);
    public static final ModConfigSpec.IntValue ENERGY_EXCHANGE = BUILDER
            .comment("Forge Energy to exchange one block.")
            .defineInRange("energyExchange", 150, 0, 1_000_000);
    public static final ModConfigSpec.IntValue ENERGY_MINE = BUILDER
            .comment("Forge Energy to dig one block and keep it.")
            .defineInRange("energyMine", 200, 0, 1_000_000);
    public static final ModConfigSpec.IntValue ENERGY_VOID = BUILDER
            .comment("Forge Energy to void one block. Added on top of a place when the cell is cleared first.")
            .defineInRange("energyVoid", 100, 0, 1_000_000);
    public static final ModConfigSpec.ConfigValue<List<? extends Integer>> ENERGY_FORTUNE = BUILDER
            .comment("Forge Energy to dig one block with Fortune I, II and III.")
            .defineList("energyFortune", List.of(500, 600, 700), () -> 0, WrightsConfig::ageNumber);
    public static final ModConfigSpec.IntValue ENERGY_SILK = BUILDER
            .comment("Forge Energy to dig one block with Silk Touch.")
            .defineInRange("energySilk", 800, 0, 1_000_000);
    public static final ModConfigSpec.IntValue ENERGY_PRICES = BUILDER
            .comment("Leave this alone. It remembers that energyMine and energyVoid have been moved to their new defaults once.")
            .defineInRange("energyPrices", 0, 0, 1);
    public static final ModConfigSpec.IntValue ENERGY_PING = BUILDER
            .comment("Forge Energy for one ore ping, paid like a scan pulse.")
            .defineInRange("energyPing", 5_000, 0, 100_000_000);
    public static final ModConfigSpec.IntValue ENERGY_SCAN = BUILDER
            .comment(
                    "Forge Energy for one scan pulse. Paid at once from the energy the player carries:",
                    "a personal wrightport or any charged battery in the inventory or a Curios slot.")
            .defineInRange("energyScan", 20_000, 0, 100_000_000);

    public static final ModConfigSpec.IntValue SOLAR_ENERGY = BUILDER
            .comment("Forge Energy per tick a Solar Module makes in daylight under open sky. Rain halves it.")
            .defineInRange("solarEnergyPerTick", 10, 0, 1_000_000);
    public static final ModConfigSpec.IntValue FUEL_ENERGY = BUILDER
            .comment("Forge Energy per tick a Fuel Generator Module makes while it burns. One coal burns for 1,600 ticks.")
            .defineInRange("fuelEnergyPerTick", 40, 0, 1_000_000);
    public static final ModConfigSpec.IntValue KINETIC_ENERGY = BUILDER
            .comment("Forge Energy a Kinetic Charger Module makes for each block the player moves.")
            .defineInRange("kineticEnergyPerBlock", 25, 0, 1_000_000);
    public static final ModConfigSpec.BooleanValue CARRY_ENABLED = BUILDER
            .comment("Carry: a wright of the personal wrightport lifts one block with everything in it and follows the player. A block that is carried can be set down also when this is off.")
            .define("carryEnabled", true);
    public static final ModConfigSpec.IntValue CARRY_ENERGY = BUILDER
            .comment("Forge Energy for lifting a block with Carry. Carrying and setting down cost nothing.")
            .defineInRange("carryEnergy", 500_000, 0, 1_000_000_000);
    public static final ModConfigSpec.BooleanValue FUSION_CORE = BUILDER
            .comment(
                    "A Fusion Core in a personal wrightport starts when the port holds fusionCoreStart, and from then on the wrights of that port work without Forge Energy.",
                    "When false, a Fusion Core does nothing and says so.")
            .define("fusionCore", true);
    public static final ModConfigSpec.IntValue FUSION_CORE_START = BUILDER
            .comment("Forge Energy a personal wrightport must hold for its Fusion Core to start. None of it is used. A port that cannot hold this much starts it when it is full.")
            .defineInRange("fusionCoreStart", 50_000, 0, 1_000_000_000);

    public static final ModConfigSpec.IntValue COAL_GENERATOR_FE_PER_TICK = BUILDER
            .comment("Forge Energy per tick a Coal Generator makes while it burns, without research.")
            .defineInRange("coalGeneratorFePerTick", 40, 0, 1_000_000);
    public static final ModConfigSpec.IntValue COAL_GENERATOR_FE_PER_COAL = BUILDER
            .comment("Forge Energy a Coal Generator gets from one coal, without research. Other fuels give more or less by how long they burn in a furnace.")
            .defineInRange("coalGeneratorFePerCoal", 64_000, 1, 100_000_000);
    public static final ModConfigSpec.IntValue HOTTER_BURN_1_FE_PER_TICK = BUILDER
            .comment("The same two for an owner who has researched Hotter Burn I.")
            .defineInRange("hotterBurn1FePerTick", 80, 0, 1_000_000);
    public static final ModConfigSpec.IntValue HOTTER_BURN_1_FE_PER_COAL = BUILDER
            .defineInRange("hotterBurn1FePerCoal", 80_000, 1, 100_000_000);
    public static final ModConfigSpec.IntValue HOTTER_BURN_2_FE_PER_TICK = BUILDER
            .comment("The same two for Hotter Burn II.")
            .defineInRange("hotterBurn2FePerTick", 160, 0, 1_000_000);
    public static final ModConfigSpec.IntValue HOTTER_BURN_2_FE_PER_COAL = BUILDER
            .defineInRange("hotterBurn2FePerCoal", 100_000, 1, 100_000_000);
    public static final ModConfigSpec.IntValue HOTTER_BURN_3_FE_PER_TICK = BUILDER
            .comment("The same two for Hotter Burn III.")
            .defineInRange("hotterBurn3FePerTick", 320, 0, 1_000_000);
    public static final ModConfigSpec.IntValue HOTTER_BURN_3_FE_PER_COAL = BUILDER
            .defineInRange("hotterBurn3FePerCoal", 125_000, 1, 100_000_000);
    public static final ModConfigSpec.IntValue COAL_GENERATOR_CAPACITY = BUILDER
            .comment("Forge Energy a Coal Generator can hold. It stops burning while this is full.")
            .defineInRange("coalGeneratorCapacity", 100_000, 1_000, 1_000_000_000);
    public static final ModConfigSpec.IntValue GENERATOR_CHARGE_PER_TICK = BUILDER
            .comment("Forge Energy per tick a Coal Generator, Crystal Generator or Solar Panel puts into the item in its charging slot. An item that takes less at a time gets less. 0 switches charging off.")
            .defineInRange("generatorChargePerTick", 10_000, 0, 1_000_000_000);
    public static final ModConfigSpec.BooleanValue HOTTER_BURN_FUEL_MODULE = BUILDER
            .comment("Hotter Burn research also lifts the Fuel Generator Module of a wrightport, by as much as it lifts a Coal Generator.")
            .define("hotterBurnFuelModule", true);
    public static final ModConfigSpec.IntValue ENERGY_CABLE_TRANSFER = BUILDER
            .comment("Forge Energy one run of Energy Cables carries each tick.")
            .defineInRange("energyCableTransfer", 10_000, 1, 1_000_000_000);
    public static final ModConfigSpec.IntValue RESONANCE_CABLE_TRANSFER = BUILDER
            .comment("Forge Energy one run of only Resonance Cables carries each tick. A run with an Energy Cable in it carries energyCableTransfer.")
            .defineInRange("resonanceCableTransfer", 1_000_000, 1, 1_000_000_000);
    public static final ModConfigSpec.IntValue CRYSTAL_GENERATOR_FE_PER_TICK = BUILDER
            .comment(
                    "Forge Energy per tick a Crystal Generator makes while it burns amethyst (shards or blocks). 0 switches it off.",
                    "What a fuel item gives in all is this times the time it burns, so no setting holds that number.")
            .defineInRange("crystalGeneratorFePerTick", 2_000, 0, CRYSTAL_RATE_MOST);
    public static final ModConfigSpec.IntValue RESONANCE_OVERDRIVE_1_FE_PER_TICK = BUILDER
            .comment("The same with Resonance Overdrive, and with level 1 and 2 of Stronger Overdrive. The last also needs an Overdrive Core fitted to the generator.")
            .defineInRange("resonanceOverdrive1FePerTick", 5_000, 0, CRYSTAL_RATE_MOST);
    public static final ModConfigSpec.IntValue RESONANCE_OVERDRIVE_FE_PER_TICK = BUILDER
            .defineInRange("resonanceOverdriveFePerTick", 20_000, 0, CRYSTAL_RATE_MOST);
    public static final ModConfigSpec.IntValue RESONANCE_OVERDRIVE_3_FE_PER_TICK = BUILDER
            .defineInRange("resonanceOverdrive3FePerTick", 100_000, 0, CRYSTAL_RATE_MOST);
    public static final ModConfigSpec.IntValue CRYSTAL_GENERATOR_CRYSTAL_FE_PER_TICK = BUILDER
            .comment("Forge Energy per tick a Crystal Generator makes while it burns a Resonance Crystal: without research, with Resonance Overdrive, and with level 1 and 2 of Stronger Overdrive.")
            .defineInRange("crystalGeneratorCrystalFePerTick", 10_000, 0, CRYSTAL_RATE_MOST);
    public static final ModConfigSpec.IntValue RESONANCE_OVERDRIVE_1_CRYSTAL_FE_PER_TICK = BUILDER
            .defineInRange("resonanceOverdrive1CrystalFePerTick", 25_000, 0, CRYSTAL_RATE_MOST);
    public static final ModConfigSpec.IntValue RESONANCE_OVERDRIVE_2_CRYSTAL_FE_PER_TICK = BUILDER
            .defineInRange("resonanceOverdrive2CrystalFePerTick", 100_000, 0, CRYSTAL_RATE_MOST);
    public static final ModConfigSpec.IntValue RESONANCE_OVERDRIVE_3_CRYSTAL_FE_PER_TICK = BUILDER
            .defineInRange("resonanceOverdrive3CrystalFePerTick", 500_000, 0, CRYSTAL_RATE_MOST);
    public static final ModConfigSpec.IntValue CRYSTAL_GENERATOR_SHARD_SECONDS = BUILDER
            .comment("Seconds one Amethyst Shard burns in a Crystal Generator, at every level.")
            .defineInRange("crystalGeneratorShardSeconds", 30, 1, 3_600);
    public static final ModConfigSpec.IntValue CRYSTAL_GENERATOR_CRYSTAL_SECONDS = BUILDER
            .comment("Seconds one Resonance Crystal burns in a Crystal Generator, at every level. 0: it does not burn.")
            .defineInRange("crystalGeneratorCrystalSeconds", 120, 0, 3_600);
    public static final ModConfigSpec.IntValue CRYSTAL_GENERATOR_BLOCK_SHARDS = BUILDER
            .comment("How many Amethyst Shards an Amethyst Block is worth as fuel in a Crystal Generator: it burns that many times as long. 0: it does not burn.")
            .defineInRange("crystalGeneratorBlockShards", 4, 0, 64);
    public static final ModConfigSpec.IntValue CRYSTAL_GENERATOR_BUFFER_SECONDS = BUILDER
            .comment("A Crystal Generator holds what it makes from Resonance Crystals in this many seconds at its level, until a neighbour or a cable takes it.")
            .defineInRange("crystalGeneratorBufferSeconds", 10, 0, 3_600);
    public static final ModConfigSpec.IntValue CRYSTAL_LEVELS = BUILDER
            .comment("Leave this alone. It remembers that resonanceOverdriveFePerTick has been moved to its new default once.")
            .defineInRange("crystalLevels", 0, 0, 1);
    public static final ModConfigSpec.IntValue BEAM_LINK_RANGE = BUILDER
            .comment("How many blocks one beam of a Send Beam Link reaches, with the Beam Links research of the Tempest age.")
            .defineInRange("beamLinkRange", 32, 1, 256);
    public static final ModConfigSpec.IntValue BEAM_LINK_FE_PER_TICK = BUILDER
            .comment("Forge Energy per tick each beam of a Send Beam Link carries. 0 switches Beam Links off.")
            .defineInRange("beamLinkFePerTick", 10_000, 0, 1_000_000_000);
    public static final ModConfigSpec.IntValue BEAM_LINK_2_RANGE = BUILDER
            .comment("The same two for a Send Beam Link whose owner has level 1 of the Stronger Beams research of the Apex age.")
            .defineInRange("beamLink2Range", 64, 1, 256);
    public static final ModConfigSpec.IntValue BEAM_LINK_2_FE_PER_TICK = BUILDER
            .defineInRange("beamLink2FePerTick", 100_000, 0, 1_000_000_000);
    public static final ModConfigSpec.IntValue BEAM_LINK_3_RANGE = BUILDER
            .comment("The same two for a Send Beam Link whose owner has level 2 of it.")
            .defineInRange("beamLink3Range", 64, 1, 256);
    public static final ModConfigSpec.IntValue BEAM_LINK_3_FE_PER_TICK = BUILDER
            .defineInRange("beamLink3FePerTick", 500_000, 0, 1_000_000_000);
    public static final ModConfigSpec.IntValue BEAM_LINK_LEVELS = BUILDER
            .comment("Set by the mod, once: 1 when what a beam carried in older versions (4,000 and 16,000) has been moved to 10,000 and 100,000.")
            .defineInRange("beamLinkLevels", 0, 0, 1);
    public static final ModConfigSpec.IntValue SCOUT_SOLAR_PANEL_FE_PER_TICK = BUILDER
            .comment("Forge Energy per tick a Solar Panel of each age makes in daylight under open sky. Rain halves it. 0 switches that panel off.")
            .defineInRange("scoutSolarPanelFePerTick", 10, 0, 1_000_000);
    public static final ModConfigSpec.IntValue RANGER_SOLAR_PANEL_FE_PER_TICK = BUILDER
            .defineInRange("rangerSolarPanelFePerTick", 25, 0, 1_000_000);
    public static final ModConfigSpec.IntValue VECTOR_SOLAR_PANEL_FE_PER_TICK = BUILDER
            .defineInRange("vectorSolarPanelFePerTick", 60, 0, 1_000_000);
    public static final ModConfigSpec.IntValue TEMPEST_SOLAR_PANEL_FE_PER_TICK = BUILDER
            .defineInRange("tempestSolarPanelFePerTick", 150, 0, 1_000_000);
    public static final ModConfigSpec.IntValue APEX_SOLAR_PANEL_FE_PER_TICK = BUILDER
            .defineInRange("apexSolarPanelFePerTick", 400, 0, 1_000_000);
    public static final ModConfigSpec.IntValue SOLAR_PANEL_BUFFER_SECONDS = BUILDER
            .comment("A Solar Panel holds what it makes in this many seconds of full sun, until a neighbour or a cable takes it.")
            .defineInRange("solarPanelBufferSeconds", 10, 0, 3_600);
    public static final ModConfigSpec.BooleanValue CHEST_SORTING = BUILDER
            .comment(
                    "Chest sorting. Players tag chests as dump, storage, supply or request, and the wrights of a placed",
                    "wrightport carry items between them. When false, tags are kept but nothing is moved and builds",
                    "only use the bound chest and the digital store, as before.")
            .define("chestSorting", true);
    public static final ModConfigSpec.IntValue LOGISTICS_SCANS_PER_TICK = BUILDER
            .comment(
                    "Tagged chests the server looks into each tick to keep its item index fresh. Chests are taken in turn,",
                    "and one a wright has just used is looked at straight away. Chests in unloaded chunks are never opened.")
            .defineInRange("logisticsScansPerTick", 2, 1, 64);
    public static final ModConfigSpec.ConfigValue<List<? extends Integer>> HAUL_CARRY = BUILDER
            .comment(
                    "Items one wright carries on a haul between tagged chests, by its fabricator:",
                    "Basic, Scout, Ranger, Vector, Tempest, Apex.")
            .defineList("haulCarry", List.of(4, 8, 16, 32, 64, 256), () -> 8, WrightsConfig::haulNumber);
    public static final ModConfigSpec.IntValue HAUL_ENERGY_TRIP = BUILDER
            .comment("Forge Energy the wrightport pays for one haul, when the wright picks the items up.")
            .defineInRange("haulEnergyTrip", 50, 0, 1_000_000);
    public static final ModConfigSpec.IntValue HAUL_ENERGY_ITEM = BUILDER
            .comment("Forge Energy added to a haul for each item carried.")
            .defineInRange("haulEnergyItem", 1, 0, 1_000_000);
    public static final ModConfigSpec.IntValue HAUL_TRIPS_PER_TICK = BUILDER
            .comment("Most new hauls the server plans in one tick, over all wrightports.")
            .defineInRange("haulTripsPerTick", 1, 1, 64);
    public static final ModConfigSpec.IntValue HAUL_TRIP_SECONDS = BUILDER
            .comment(
                    "A haul that is not done after this many seconds is ended. What the wright carries is put in a chest",
                    "at once, and what it had reserved is free again.")
            .defineInRange("haulTripSeconds", 120, 10, 3_600);

    public static final ModConfigSpec.BooleanValue WAKE_PORTS = BUILDER
            .comment(
                    "A job that finds no free wright may call one from a connected wrightport in a chunk that is not loaded, and",
                    "wrights may fill a Storage Chest there when it has the highest priority. Only that one chunk is loaded, for a short",
                    "time, and nothing in it runs. Only while the owner is in the game. Off: only what is loaded is used.")
            .define("wakePorts", true);
    public static final ModConfigSpec.IntValue WAKE_PORTS_PLAYER = BUILDER
            .comment("Most chunks that are kept loaded that way at once for one player. The others wait in line.")
            .defineInRange("wakePortsPlayer", 2, 1, 16);
    public static final ModConfigSpec.IntValue WAKE_PORTS_TOTAL = BUILDER
            .comment("Most chunks that are kept loaded that way at once for all players together.")
            .defineInRange("wakePortsTotal", 8, 1, 64);

    static {
        BUILDER.pop();
    }

    static final ModConfigSpec SPEC = BUILDER.build();

    private WrightsConfig() {
    }

    public enum Travel {
        FLY,
        TELEPORT
    }

    public static int apexWormholeBlocks() {
        return read(APEX_WORMHOLE_BLOCKS, 28);
    }

    public static boolean flyToJob() {
        return travel(TRAVEL_TO_JOB) == Travel.FLY;
    }

    public static boolean flyHome() {
        return travel(TRAVEL_HOME) == Travel.FLY;
    }

    private static Travel travel(ModConfigSpec.EnumValue<Travel> value) {
        try {
            return value.get();
        } catch (IllegalStateException exception) {
            return Travel.FLY;
        }
    }

    public static int maxWrightsPerJob() {
        return read(MAX_WRIGHTS_PER_JOB, 10);
    }

    /**
     * Per-job wright cap. Exchange and Place may use twice {@link #maxWrightsPerJob()}.
     */
    public static int maxWrightsPerJob(boolean exchangeOrPlace) {
        int base = maxWrightsPerJob();
        if (!exchangeOrPlace) {
            return base;
        }
        return Math.min(1024, base * 2);
    }

    public static int maxWrightsPerJob(com.wrights.job.BuildJob job) {
        if (job == null) {
            return maxWrightsPerJob();
        }
        return maxWrightsPerJob(job.exchangeJob() || job.placeTool());
    }

    /** Cells along a straight line one hover can cover at this fabricator tier. Basic is 1; every other tier is 3. */
    public static int placeAoeLine(int fabricator) {
        return WrightTier.clamp(fabricator) <= WrightTier.BASIC ? 1 : 3;
    }

    /**
     * Actions/tick one hover of this fabricator tier can spend on this footprint.
     * A beam is limited to the line length (3 above Basic). A plate uses the tier's full actions/tick.
     */
    public static int placeAoeCapacity(int sizeX, int sizeY, int sizeZ, int fabricator) {
        // The corners an Apex learns to take leave this as it is.
        int burst = Math.min(WrightTier.actionsPerTick(fabricator), WrightTier.operationReachCells(fabricator));
        int sx = Math.max(1, sizeX);
        int sy = Math.max(1, sizeY);
        int sz = Math.max(1, sizeZ);
        int ones = (sx == 1 ? 1 : 0) + (sy == 1 ? 1 : 0) + (sz == 1 ? 1 : 0);
        if (ones >= 2) {
            return Math.min(burst, placeAoeLine(fabricator));
        }
        return burst;
    }

    public static int placeAoeCapacity(int sizeX, int sizeY, int sizeZ) {
        return placeAoeCapacity(sizeX, sizeY, sizeZ, WrightTier.APEX);
    }

    /**
     * True when dense hover scoring is worth it. If {@code blocks} already need more than a couple
     * full AOE waves from {@code wrights}, prefer closest-first and skip the extra math.
     * {@code shareBlocks} is this wright's slice when known (else pass the full job size).
     */
    public static boolean optimizePlaceRoute(int blocks, int sizeX, int sizeY, int sizeZ, int wrights, int shareBlocks, int fabricator) {
        if (blocks <= 0) {
            return false;
        }
        int aoe = Math.max(1, placeAoeCapacity(sizeX, sizeY, sizeZ, fabricator));
        int crew = Math.max(1, wrights);
        int share = shareBlocks > 0 ? shareBlocks : blocks;
        // Own strip fits in ~2 hovers, or the whole job fits in ~2 crew-wide AOE waves.
        long wave = (long) aoe * (long) crew * 2L;
        return share <= aoe * 2L || (long) blocks <= wave;
    }

    /**
     * How many wrights can usefully work this job in parallel. Sized by fabricator hover stations.
     * At Apex a 1×9 beam is three stations (3+3+3). Basic covers only the cell it occupies.
     */
    public static int usefulCrewFor(int blocks, int sizeX, int sizeY, int sizeZ, int fabricator) {
        if (blocks <= 0) {
            return 0;
        }
        long safeBlocks = Math.max(1L, blocks);
        int sx = Math.max(1, sizeX);
        int sy = Math.max(1, sizeY);
        int sz = Math.max(1, sizeZ);
        int station = placeAoeLine(fabricator);
        int nx = (sx + station - 1) / station;
        int ny = (sy + station - 1) / station;
        int nz = (sz + station - 1) / station;
        int stations = Math.max(1, nx * ny * nz);
        int columns = Math.max(1, Math.max(sx, sz));
        int blockCap = (int) Math.min(Integer.MAX_VALUE, safeBlocks);
        return Math.max(1, Math.min(blockCap, Math.min(stations, columns)));
    }

    /**
     * Once for each settings file: a price that is still the old default (125 to mine, 250 to void) becomes the new one. A
     * price the owner of the server chose stays. Each time the file is read, before anything else sees it, and only in
     * memory: the loader reads a file that is written again half a second later, and that undoes what was set since.
     */
    public static void movePrices() {
        unsaved |= movedPrices();
        unsaved |= movedCrystalLevels();
        unsaved |= movedBeamLinkLevels();
        unsaved |= movedApexWormhole();
    }

    /**
     * As {@link #movedPrices()}, for the way from which an Apex takes its own wormhole: still the old default (32) becomes the new
     * one. One the owner of the server chose stays. False when that was done before.
     */
    public static boolean movedApexWormhole() {
        if (APEX_WORMHOLE_LEVELS.get() > 0) {
            return false;
        }
        if (APEX_WORMHOLE_BLOCKS.get() == 32) {
            APEX_WORMHOLE_BLOCKS.set(APEX_WORMHOLE_BLOCKS.getDefault());
        }
        APEX_WORMHOLE_LEVELS.set(1);
        return true;
    }

    /**
     * As {@link #movedPrices()}, for what a beam of a Beam Link carries: still the old default (4,000, and 16,000 with Beam Links
     * II) becomes the new one. One the owner of the server chose stays. False when that was done before.
     */
    public static boolean movedBeamLinkLevels() {
        if (BEAM_LINK_LEVELS.get() > 0) {
            return false;
        }
        if (BEAM_LINK_FE_PER_TICK.get() == 4_000) {
            BEAM_LINK_FE_PER_TICK.set(BEAM_LINK_FE_PER_TICK.getDefault());
        }
        if (BEAM_LINK_2_FE_PER_TICK.get() == 16_000) {
            BEAM_LINK_2_FE_PER_TICK.set(BEAM_LINK_2_FE_PER_TICK.getDefault());
        }
        BEAM_LINK_LEVELS.set(1);
        return true;
    }

    private static volatile boolean unsaved;
    private static final SettingsFile FILE = new SettingsFile();

    static void onRead(net.neoforged.fml.event.config.ModConfigEvent event) {
        if (event.getConfig().getSpec() == SPEC && !(event instanceof net.neoforged.fml.event.config.ModConfigEvent.Unloading)) {
            FILE.read(file(event.getConfig()));
            movePrices();
        }
    }

    /** Null on a client that has the settings of its server. */
    @org.jetbrains.annotations.Nullable
    private static java.nio.file.Path file(net.neoforged.fml.config.ModConfig config) {
        try {
            return config.getFullPath();
        } catch (IllegalStateException noFile) {
            return null;
        }
    }

    /**
     * Writes the moved prices, when the server stops and nothing is set any more. Not over an edit the loader has not read
     * yet: then they move again at the next start.
     */
    static void saveMoved() {
        if (unsaved && !FILE.edited()) {
            SPEC.save();
        }
        unsaved = false;
    }

    /** Moves them without writing the file. False when that was done before. */
    public static boolean movedPrices() {
        if (ENERGY_PRICES.get() > 0) {
            return false;
        }
        if (ENERGY_MINE.get() == 125) {
            ENERGY_MINE.set(ENERGY_MINE.getDefault());
        }
        if (ENERGY_VOID.get() == 250) {
            ENERGY_VOID.set(ENERGY_VOID.getDefault());
        }
        ENERGY_PRICES.set(1);
        return true;
    }

    /**
     * Once for each settings file, as {@link #movedPrices}: Resonance Overdrive, now the second of three levels, made 4,000 FE per
     * tick and makes 20,000. A number the owner of the server chose stays. False when that was done before.
     */
    public static boolean movedCrystalLevels() {
        if (CRYSTAL_LEVELS.get() > 0) {
            return false;
        }
        if (RESONANCE_OVERDRIVE_FE_PER_TICK.get() == 4_000) {
            RESONANCE_OVERDRIVE_FE_PER_TICK.set(RESONANCE_OVERDRIVE_FE_PER_TICK.getDefault());
        }
        CRYSTAL_LEVELS.set(1);
        return true;
    }

    /**
     * Forge Energy to dig one block that way, before the wright's parts count. For the client too.
     *
     * @param level how strong the Fortune is
     */
    public static int digEnergy(com.wrights.dig.DigMode mode, int level) {
        if (!read(ENERGY, true)) {
            return 0;
        }
        return switch (mode) {
            case VOID -> read(ENERGY_VOID, 100);
            case KEEP -> read(ENERGY_MINE, 200);
            case FORTUNE -> {
                int listed = ENERGY_FORTUNE.getDefault().size();
                int last = ofAge(ENERGY_FORTUNE, listed);
                // A pickaxe can have more than the best module; the price goes on in the last step.
                yield level <= listed ? ofAge(ENERGY_FORTUNE, Math.max(1, level))
                        : (int) Math.min(1_000_000, last + (long) (level - listed) * Math.max(0, last - ofAge(ENERGY_FORTUNE, listed - 1)));
            }
            case SILK -> read(ENERGY_SILK, 800);
        };
    }

    /** What the next block costs this wright, before its parts count. */
    public static int energyCost(com.wrights.job.BuildJob job, com.wrights.job.BuildJob.Hand hand, boolean voided, boolean mirrorPlace) {
        if (job == null || hand == null || job.digMode() == null || !job.mining()) {
            return energyCost(job, voided, mirrorPlace);
        }
        return digEnergy(job.digMode(), com.wrights.dig.DigGear.level(hand.modules(), job.digMode()));
    }

    /** Forge Energy for the next block. Voiding before a place adds the void cost. Mining-void is void alone. */
    public static int energyCost(com.wrights.job.BuildJob job, boolean voided, boolean mirrorPlace) {
        if (job == null || !ENERGY.get()) {
            return 0;
        }
        if (job.mining()) {
            if (job.digMode() != null) {
                return digEnergy(job.digMode(), 1);
            }
            return job.mineVoid() ? ENERGY_VOID.get() : ENERGY_MINE.get();
        }
        if (job.exchangeJob()) {
            return ENERGY_EXCHANGE.get();
        }
        int place = mirrorPlace ? ENERGY_MIRROR_PLACE.get() : ENERGY_PLACE.get();
        return voided ? place + ENERGY_VOID.get() : place;
    }

    /** The client can build a tooltip before a world's server config has arrived. */
    public static int placementEnergy() {
        return read(ENERGY, true) ? read(ENERGY_PLACE, 75) : 0;
    }

    /** Forge Energy for the cheapest thing a wright does with a block. */
    public static int leastEnergy() {
        return !read(ENERGY, true) ? 0
                : Math.min(Math.min(read(ENERGY_PLACE, 75), read(ENERGY_EXCHANGE, ENERGY_EXCHANGE.getDefault())), Math.min(read(ENERGY_MINE, 200), read(ENERGY_VOID, 100)));
    }

    public static int portEnergyCapacity() {
        return read(PORT_ENERGY, 1_000_000);
    }

    public static int portEnergyTransfer() {
        return read(PORT_ENERGY_TRANSFER, 10_000);
    }

    /** Generators make nothing while energy is switched off: there is nothing to pay for. */
    public static int solarEnergy() {
        return read(ENERGY, true) ? read(SOLAR_ENERGY, 10) : 0;
    }

    public static int fuelEnergy() {
        return read(ENERGY, true) ? read(FUEL_ENERGY, 40) : 0;
    }

    public static int kineticEnergy() {
        return read(ENERGY, true) ? read(KINETIC_ENERGY, 25) : 0;
    }

    public static boolean carryEnabled() {
        return read(CARRY_ENABLED, true);
    }

    public static int carryEnergy() {
        return read(ENERGY, true) ? Math.max(0, read(CARRY_ENERGY, 500_000)) : 0;
    }

    /** Whether Fusion Cores work on this server. */
    public static boolean fusionCore() {
        return read(FUSION_CORE, true);
    }

    /** Forge Energy a port must hold for its Fusion Core to start. */
    public static int fusionCoreStart() {
        return read(FUSION_CORE_START, 50_000);
    }

    /** Forge Energy per tick a Coal Generator makes at a research level, 0 (none) to 3 (Hotter Burn III). */
    public static int coalGeneratorPerTick(int level) {
        if (!read(ENERGY, true)) {
            return 0;
        }
        return switch (com.wrights.power.CoalBurn.level(level)) {
            case 1 -> read(HOTTER_BURN_1_FE_PER_TICK, 80);
            case 2 -> read(HOTTER_BURN_2_FE_PER_TICK, 160);
            case 3 -> read(HOTTER_BURN_3_FE_PER_TICK, 320);
            default -> read(COAL_GENERATOR_FE_PER_TICK, 40);
        };
    }

    /** Forge Energy one coal gives in a Coal Generator at a research level. */
    public static int coalGeneratorPerCoal(int level) {
        return switch (com.wrights.power.CoalBurn.level(level)) {
            case 1 -> read(HOTTER_BURN_1_FE_PER_COAL, 80_000);
            case 2 -> read(HOTTER_BURN_2_FE_PER_COAL, 100_000);
            case 3 -> read(HOTTER_BURN_3_FE_PER_COAL, 125_000);
            default -> read(COAL_GENERATOR_FE_PER_COAL, 64_000);
        };
    }

    public static int coalGeneratorCapacity() {
        return read(COAL_GENERATOR_CAPACITY, 100_000);
    }

    public static int generatorChargePerTick() {
        return read(GENERATOR_CHARGE_PER_TICK, 10_000);
    }

    public static boolean hotterBurnFuelModule() {
        return read(HOTTER_BURN_FUEL_MODULE, true);
    }

    /**
     * Forge Energy per tick a Crystal Generator makes at a level of Resonance Overdrive, 0 to 3, from amethyst or from a Resonance
     * Crystal. The one place these numbers are read; {@code CrystalLevels} is what the rest of the game asks.
     */
    public static int crystalGeneratorRate(boolean crystal, int level) {
        if (crystal) {
            return switch (level) {
                case 1 -> read(RESONANCE_OVERDRIVE_1_CRYSTAL_FE_PER_TICK, 25_000);
                case 2 -> read(RESONANCE_OVERDRIVE_2_CRYSTAL_FE_PER_TICK, 100_000);
                case 3 -> read(RESONANCE_OVERDRIVE_3_CRYSTAL_FE_PER_TICK, 500_000);
                default -> read(CRYSTAL_GENERATOR_CRYSTAL_FE_PER_TICK, 10_000);
            };
        }
        return switch (level) {
            case 1 -> read(RESONANCE_OVERDRIVE_1_FE_PER_TICK, 5_000);
            case 2 -> read(RESONANCE_OVERDRIVE_FE_PER_TICK, 20_000);
            case 3 -> read(RESONANCE_OVERDRIVE_3_FE_PER_TICK, 100_000);
            default -> read(CRYSTAL_GENERATOR_FE_PER_TICK, 2_000);
        };
    }

    /** False when energy is switched off: then no generator makes any. */
    public static boolean energyOn() {
        return read(ENERGY, true);
    }

    public static int crystalGeneratorShardSeconds() {
        return read(CRYSTAL_GENERATOR_SHARD_SECONDS, 30);
    }

    public static int crystalGeneratorCrystalSeconds() {
        return read(CRYSTAL_GENERATOR_CRYSTAL_SECONDS, 120);
    }

    public static int crystalGeneratorBlockShards() {
        return read(CRYSTAL_GENERATOR_BLOCK_SHARDS, 4);
    }

    public static int crystalGeneratorBufferSeconds() {
        return read(CRYSTAL_GENERATOR_BUFFER_SECONDS, 10);
    }

    /** Blocks one beam of a Send Beam Link reaches: level 1 in the Tempest age, 2 and 3 with the second and third research. */
    public static int beamLinkRange(int tier) {
        return tier >= 3 ? read(BEAM_LINK_3_RANGE, 64) : tier == 2 ? read(BEAM_LINK_2_RANGE, 64) : read(BEAM_LINK_RANGE, 32);
    }

    /** Forge Energy per tick one beam of a Send Beam Link carries. 0 when energy is switched off. */
    public static int beamLinkPerTick(int tier) {
        if (!read(ENERGY, true)) {
            return 0;
        }
        return tier >= 3 ? read(BEAM_LINK_3_FE_PER_TICK, 500_000) : tier == 2 ? read(BEAM_LINK_2_FE_PER_TICK, 100_000) : read(BEAM_LINK_FE_PER_TICK, 10_000);
    }

    public static int energyCableTransfer() {
        return read(ENERGY_CABLE_TRANSFER, 10_000);
    }

    public static int resonanceCableTransfer() {
        return read(RESONANCE_CABLE_TRANSFER, 1_000_000);
    }

    /** Forge Energy per tick a Solar Panel of that tier makes in full sun. 0 when energy is switched off. */
    public static int solarPanelPerTick(com.wrights.power.SolarTier tier) {
        if (!read(ENERGY, true)) {
            return 0;
        }
        return read(switch (tier) {
            case SCOUT -> SCOUT_SOLAR_PANEL_FE_PER_TICK;
            case RANGER -> RANGER_SOLAR_PANEL_FE_PER_TICK;
            case VECTOR -> VECTOR_SOLAR_PANEL_FE_PER_TICK;
            case TEMPEST -> TEMPEST_SOLAR_PANEL_FE_PER_TICK;
            case APEX -> APEX_SOLAR_PANEL_FE_PER_TICK;
        }, tier.standard);
    }

    public static int solarPanelBufferSeconds() {
        return read(SOLAR_PANEL_BUFFER_SECONDS, 10);
    }

    /** 0 when it needs none, as when energy is switched off for the whole mod. What it really uses is in {@link com.wrights.block.GrowerPrice}. */
    public static int crystalGrowerFullPrice() {
        return read(ENERGY, true) ? read(GROWER_FE_PER_TICK, 1_000) : 0;
    }

    public static com.wrights.block.GrowerPrice.Mode crystalGrowerPrice() {
        try {
            return GROWER_PRICE.get();
        } catch (IllegalStateException exception) {
            return com.wrights.block.GrowerPrice.Mode.AUTO;
        }
    }

    public static List<? extends String> crystalGrowerPowerMods() {
        try {
            return GROWER_POWER_MODS.get();
        } catch (IllegalStateException exception) {
            return POWER_MODS;
        }
    }

    /** Never less than one tick needs, or it could not grow at all. */
    public static int crystalGrowerCapacity() {
        return Math.max(read(GROWER_CAPACITY, 1_000_000), crystalGrowerFullPrice());
    }

    public static int crystalGrowerMaxInput() {
        return read(GROWER_MAX_INPUT, 10_000);
    }

    /** What a lab uses each tick on a project of that age. 0 when it needs none, as when energy or research is switched off. */
    public static int researchPerTick(int age) {
        return read(ENERGY, true) && research() ? Math.min(1_000_000, ofAge(RESEARCH_FE_PER_TICK, age)) : 0;
    }

    /** The most a lab uses in a tick when it can do projects up to that age. 0 when it never needs power. */
    public static int researchMostPerTick(int highestAge) {
        if (highestAge < 1 || !read(ENERGY, true) || !research()) {
            return 0;
        }
        List<? extends Integer> list;
        try {
            list = RESEARCH_FE_PER_TICK.get();
        } catch (IllegalStateException exception) {
            list = RESEARCH_FE_PER_TICK.getDefault();
        }
        LabNeed need = labNeed;
        if (need == null || need.from != list) {
            // Every lab asks for this many times a tick, so it is worked out once for each list the setting has had.
            int[] most = new int[RESEARCH_FE_PER_TICK.getDefault().size() + 1];
            for (int age = 1; age < most.length; age++) {
                most[age] = Math.max(most[age - 1], researchPerTick(age));
            }
            need = new LabNeed(list, most);
            labNeed = need;
        }
        return need.most[Math.min(highestAge, need.most.length - 1)];
    }

    /** The most a lab uses in a tick up to each age, and the setting it was worked out from. */
    private record LabNeed(List<? extends Integer> from, int[] most) {
    }

    private static volatile LabNeed labNeed;

    /** Never less than one tick needs, or it could not work at all. */
    public static int labCapacity() {
        return Math.max(read(LAB_CAPACITY, 200_000), researchMostPerTick(com.wrights.research.Ages.LAST));
    }

    public static int labMaxInput() {
        return read(LAB_MAX_INPUT, 10_000);
    }

    public static int personalEnergyRate() {
        return read(PERSONAL_ENERGY_RATE, 10_000);
    }

    public static int maxWrightsCarried() {
        return read(MAX_WRIGHTS_CARRIED, 10);
    }

    public static int maxWrightsOwned() {
        return read(MAX_WRIGHTS_OWNED, 200);
    }

    public static int maxWorkingJobs() {
        return Math.max(1, read(MAX_WORKING_JOBS, 16));
    }

    public static boolean jobCredits() {
        return read(JOB_CREDITS, true);
    }

    /** Credits in a full pool. With creditPool at 0 this is maxBlocks: one job of the largest size allowed. */
    public static long creditPool() {
        int set = read(CREDIT_POOL, 0);
        return set > 0 ? set : Math.max(1, read(MAX_BLOCKS, 512 * 512 * 512));
    }

    public static int creditRefillMinutes() {
        return Math.max(1, read(CREDIT_REFILL_MINUTES, 1_440));
    }

    public static int creditFreeBlocks() {
        return Math.max(0, read(CREDIT_FREE_BLOCKS, 256));
    }

    public static int creditCrewPercent() {
        return Math.max(0, read(CREDIT_CREW_PERCENT, 0));
    }

    public static int maxJobs() {
        return read(MAX_JOBS, 200);
    }

    public static int maxJobHistory() {
        return read(MAX_JOB_HISTORY, 32);
    }

    public static int maxPreviewBlocks() {
        return read(MAX_PREVIEW_BLOCKS, 48_000);
    }

    /** Three shorts and a VarInt use at most 11 bytes per cell. Leave space for headers below 1 MiB. */
    public static int networkPreviewLimit() {
        return Math.min(90_000, maxPreviewBlocks());
    }

    public static int ghostBudget() {
        return read(GHOST_BUDGET, 4096);
    }

    /**
     * How many ghost cells to bake/send for large shapes and blueprints.
     * Prefer a silhouette sample over blanking the preview.
     */
    public static int previewSampleBudget() {
        return Math.max(256, Math.min(maxPreviewBlocks(), ghostBudget()));
    }

    public static int ghostRange() {
        return read(GHOST_RANGE, 48);
    }

    public static boolean copySettings() {
        return read(COPY_SETTINGS, true);
    }

    public static boolean copyAll() {
        return read(COPY_ALL, true);
    }

    public static boolean copySettingsWhitelist() {
        return read(COPY_SETTINGS_WHITELIST, false);
    }

    public static boolean allowBuilding() {
        return read(ALLOW_BUILDING, true);
    }

    public static boolean allowBlueprints() {
        return allowBuilding() && read(ALLOW_BLUEPRINTS, true);
    }

    public static boolean allowCapture() {
        return allowBlueprints() && read(ALLOW_CAPTURE, true);
    }

    public static boolean allowPlace() {
        return allowBlueprints() && read(ALLOW_PLACE, true);
    }

    public static boolean allowEdit() {
        return allowBlueprints() && read(ALLOW_EDIT, true);
    }

    public static boolean allowUndo() {
        return allowBlueprints() && read(ALLOW_UNDO, true);
    }

    public static boolean allowGlobal() {
        return allowBlueprints() && read(ALLOW_GLOBAL, true);
    }

    public static boolean allowTransfer() {
        return allowBlueprints() && read(ALLOW_TRANSFER, true);
    }

    public static boolean allowCopyFluids() {
        return allowBlueprints() && read(ALLOW_COPY_FLUIDS, true);
    }

    public static boolean allowPlaceFluids() {
        return allowPlace() && read(ALLOW_PLACE_FLUIDS, true);
    }

    public static boolean allowVoidBlocks() {
        return allowPlace() && read(ALLOW_VOID_BLOCKS, true);
    }

    public static boolean allowVoidFluids() {
        return allowPlace() && read(ALLOW_VOID_FLUIDS, true);
    }

    public static boolean allowVoidNbt() {
        return allowVoidBlocks() && read(ALLOW_VOID_NBT, true);
    }

    public static boolean allowMirror() {
        return allowBuilding() && read(ALLOW_MIRROR, true) && (read(ALLOW_MIRROR_BLOCKS, true) || read(ALLOW_MIRROR_BLUEPRINTS, true));
    }

    public static boolean allowMirrorBlocks() {
        return allowMirror() && read(ALLOW_MIRROR_BLOCKS, true);
    }

    public static boolean allowMirrorBlueprints() {
        return allowMirror() && read(ALLOW_MIRROR_BLUEPRINTS, true);
    }

    public static boolean allowMirrorReplace() {
        return allowMirrorBlocks() && read(ALLOW_MIRROR_REPLACE, true);
    }

    public static boolean allowMirrorMine() {
        return allowMirrorBlocks() && read(ALLOW_MIRROR_MINE, true);
    }

    public static boolean allowMirrorAxes() {
        return allowMirror() && read(ALLOW_MIRROR_AXES, true);
    }

    public static boolean allowShape() {
        return allowBuilding() && read(ALLOW_SHAPE, true);
    }

    public static boolean allowShapeHollow() {
        return allowShape() && read(ALLOW_SHAPE_HOLLOW, true);
    }

    public static boolean allowShapeVoid() {
        return allowShape() && allowVoidBlocks() && read(ALLOW_SHAPE_VOID, true);
    }

    public static boolean allowShapeAnchor() {
        return allowShape() && read(ALLOW_SHAPE_ANCHOR, true);
    }

    public static boolean allowExchange() {
        return allowBuilding() && read(ALLOW_EXCHANGE, true);
    }

    /** Standard Place build tool (Look / To me / Bridge). Separate from blueprint place. */
    public static boolean allowPlaceTool() {
        return allowBuilding() && read(ALLOW_PLACE_TOOL, true);
    }

    /**
     * Cap for shape size / height / thickness. Never above {@link #MAX_AXIS}.
     */
    public static int maxShapeAxis() {
        int shape = Math.max(1, read(MAX_SHAPE_AXIS, 512));
        int axis = Math.max(1, read(MAX_AXIS, 512));
        return Math.min(shape, axis);
    }

    /**
     * Soft cap for materializing shape cell lists on the client.
     * Above this, Wrights draws the wire box only (no per-block ghost list).
     */
    public static int shapePreviewListCap() {
        int configured = read(SHAPE_PREVIEW_LIST_CAP, 0);
        if (configured > 0) {
            return configured;
        }
        return Math.max(4_096, Math.min(65_536, previewSampleBudget() * 8));
    }

    public static boolean allowJobs() {
        return read(ALLOW_JOBS, true);
    }

    public static boolean allowManage() {
        return read(ALLOW_MANAGE, true);
    }

    public static boolean allowInfo() {
        return read(ALLOW_INFO, true);
    }

    public static boolean allowLink() {
        return read(ALLOW_LINK, true);
    }

    /** Mining mode on the controller (Quarry, Dig with me). */
    public static boolean allowMining() {
        return read(ALLOW_MINING, true);
    }

    /** Mining may remove blocks with no drops. Shares the voidBlocks switch with building. */
    public static boolean allowMineVoid() {
        return allowMining() && read(ALLOW_VOID_BLOCKS, true);
    }

    public static int maxMineBlocks() {
        return Math.max(1, read(MAX_MINE_BLOCKS, 32_768));
    }

    /** Scan and Mine ores may be used. */
    public static boolean allowScan() {
        return allowMining() && read(ALLOW_SCAN, true);
    }

    public static boolean research() {
        return read(RESEARCH, true);
    }

    /** Tagged chests are used: wrights haul between them and builds draw on them. */
    public static boolean chestSorting() {
        return read(CHEST_SORTING, true);
    }

    public static int logisticsScansPerTick() {
        return Math.max(1, read(LOGISTICS_SCANS_PER_TICK, 2));
    }

    /** Items a wright with this fabricator carries on one haul. */
    public static int haulCarry(int fabricator) {
        List<? extends Integer> sizes;
        try {
            sizes = HAUL_CARRY.get();
        } catch (IllegalStateException exception) {
            sizes = List.of(4, 8, 16, 32, 64, 256);
        }
        if (sizes.isEmpty()) {
            return 8;
        }
        return Math.max(1, sizes.get(Math.clamp(fabricator, 0, sizes.size() - 1)));
    }

    /** Forge Energy for a haul of {@code items} items. */
    public static int haulEnergy(int items) {
        return read(HAUL_ENERGY_TRIP, 50) + read(HAUL_ENERGY_ITEM, 1) * Math.max(0, items);
    }

    public static boolean wakePorts() {
        return read(WAKE_PORTS, true);
    }

    public static int wakePortsPlayer() {
        return read(WAKE_PORTS_PLAYER, 2);
    }

    public static int wakePortsTotal() {
        return read(WAKE_PORTS_TOTAL, 8);
    }

    public static int haulTripsPerTick() {
        return Math.max(1, read(HAUL_TRIPS_PER_TICK, 1));
    }

    public static int haulTripTicks() {
        return Math.max(10, read(HAUL_TRIP_SECONDS, 120)) * 20;
    }

    /** Ticks a Research Lab spends on one sample. */
    public static int researchSampleTicks() {
        return Math.max(1, read(RESEARCH_SAMPLE_SECONDS, 15)) * 20;
    }

    /** Ticks a Crystal Grower takes to grow one Resonance Crystal. */
    public static int crystalGrowTicks() {
        return Math.max(1, read(CRYSTAL_GROW_SECONDS, 300)) * 20;
    }

    public static int lessonExperiencePercent() {
        return Math.max(0, read(LESSON_EXPERIENCE_PERCENT, 100));
    }

    public static int researchCostPercent() {
        return Math.max(1, read(RESEARCH_COST_PERCENT, 100));
    }

    public static int ageResearchPercent() {
        return read(AGE_RESEARCH_PERCENT, 75);
    }

    /** Blocks to build in that age before the next one opens. */
    public static int ageBlocks(int age) {
        return ofAge(AGE_BLOCKS, age);
    }

    /** Levels it costs to leave that age. */
    public static int ageLevels(int age) {
        return ofAge(AGE_LEVELS, age);
    }

    private static boolean ageNumber(Object value) {
        return value instanceof Integer number && number >= 0;
    }

    /** The number for an age (or a Fortune level) in a list with one for each, or its default when the list is too short. 0 in the last age. */
    private static int ofAge(ModConfigSpec.ConfigValue<List<? extends Integer>> value, int age) {
        List<? extends Integer> normal = value.getDefault();
        if (age < 1 || age > normal.size()) {
            return 0;
        }
        List<? extends Integer> list;
        try {
            list = value.get();
        } catch (IllegalStateException exception) {
            list = normal;
        }
        return (age <= list.size() ? list : normal).get(age - 1);
    }

    public static int assemblerTicks() {
        return Math.max(1, read(ASSEMBLER_TICKS, 400));
    }

    public static int assemblerFast1Ticks() {
        return Math.max(1, read(ASSEMBLER_FAST_1_TICKS, 240));
    }

    public static int assemblerFast2Ticks() {
        return Math.max(1, read(ASSEMBLER_FAST_2_TICKS, 160));
    }

    public static int assemblerMaterialTicks() {
        return Math.max(1, read(ASSEMBLER_MATERIAL_TICKS, 200));
    }

    public static int assemblerMaterialFast1Ticks() {
        return Math.max(1, read(ASSEMBLER_MATERIAL_FAST_1_TICKS, 120));
    }

    public static int assemblerMaterialFast2Ticks() {
        return Math.max(1, read(ASSEMBLER_MATERIAL_FAST_2_TICKS, 60));
    }

    public static int assemblerAdvancedTicks() {
        return Math.max(1, read(ASSEMBLER_ADVANCED_TICKS, 100));
    }

    public static int assemblerHyperTicks() {
        return Math.max(1, read(ASSEMBLER_HYPER_TICKS, 40));
    }

    /** What a wright of that tier costs the Advanced Assembler. */
    public static int assemblerEnergy(int tier) {
        return (int) Math.min(Integer.MAX_VALUE, (long) read(ASSEMBLER_ENERGY, 10_000) * Math.max(0, tier));
    }

    public static int assemblerEnergyStore() {
        return Math.max(1, read(ASSEMBLER_ENERGY_STORE, 1_000_000));
    }

    public static int scanRadius() {
        return Math.max(1, read(SCAN_RADIUS, 24));
    }

    /** How far an ore ping reaches, in blocks. */
    public static int pingRadius() {
        return Math.max(1, read(PING_RADIUS, 12));
    }

    /** Forge Energy one ore ping costs. Nothing when jobs need no energy. */
    public static int pingEnergy() {
        return read(ENERGY, true) ? Math.max(0, read(ENERGY_PING, 5_000)) : 0;
    }

    /** Surveyed chunks kept in a player's ore map. */
    public static int oreMapChunks() {
        return read(ORE_MAP_CHUNKS, 1024);
    }

    /** Ticks a wright with these rotors takes to survey one chunk. */
    public static int surveyTicks(int rotor) {
        List<? extends Integer> seconds = SURVEY_SECONDS.getDefault();
        int place = Math.clamp(rotor - 1, 0, seconds.size() - 1);
        try {
            seconds = place < SURVEY_SECONDS.get().size() ? SURVEY_SECONDS.get() : seconds;
        } catch (IllegalStateException exception) {
            // The settings are not read yet: the default counts.
        }
        return Math.max(1, seconds.get(place)) * 20;
    }

    /** Forge Energy for one surveyed chunk. */
    public static int surveyEnergy() {
        return read(SURVEY_ENERGY, 5_000);
    }

    /** Kinds of ore a player with that lens level can pick at once. {@code Integer.MAX_VALUE} when there is no limit. */
    public static int orePicks(int level) {
        List<? extends Integer> picks = ORE_PICKS.getDefault();
        int place = Math.clamp(level, 0, picks.size() - 1);
        try {
            picks = place < ORE_PICKS.get().size() ? ORE_PICKS.get() : picks;
        } catch (IllegalStateException exception) {
            // The settings are not read yet: the default counts.
        }
        int most = picks.get(place);
        return most < 0 ? Integer.MAX_VALUE : most;
    }

    /** Ticks the marks from one scan last. */
    public static int scanMarkTicks() {
        return Math.max(1, read(SCAN_MARK_SECONDS, 300)) * 20;
    }

    /** Forge Energy for one scan pulse. Nothing when energy is switched off. */
    public static int scanEnergy() {
        return read(ENERGY, true) ? Math.max(0, read(ENERGY_SCAN, 20_000)) : 0;
    }

    /** Highest copy count the server still allows. */
    public static int maxMirrorCopies() {
        if (!read(ALLOW_PATTERN_4, true)) {
            return 2;
        }
        if (!read(ALLOW_PATTERN_8, true)) {
            return 4;
        }
        if (!read(ALLOW_PATTERN_16, true)) {
            return 8;
        }
        return 32;
    }

    public static int allowedPattern(int copies) {
        return Math.min(Mirror.clampCopies(copies), maxMirrorCopies());
    }

    public static int allowedAxes(int axes) {
        return allowMirrorAxes() ? (axes & 7) : 0;
    }

    /** Tells the player and returns true when the feature is off. */
    public static boolean refuse(ServerPlayer player, boolean allowed) {
        if (allowed || player == null) {
            return !allowed;
        }
        Messages.actionBar(player, "message.wrights.feature_off");
        return true;
    }

    /** Copy settings may keep this block's data. Copy all does not ask. */
    public static boolean settingsAllowed(Block block) {
        if (!copySettingsWhitelist()) {
            return true;
        }
        String namespace = BuiltInRegistries.BLOCK.getKey(block).getNamespace();
        try {
            for (String id : COPY_SETTINGS_MODS.get()) {
                if (namespace.equals(id.toLowerCase(Locale.ROOT))) {
                    return true;
                }
            }
        } catch (IllegalStateException exception) {
            return true;
        }
        return false;
    }

    private static boolean haulNumber(Object value) {
        return value instanceof Integer number && number >= 1 && number <= 4096;
    }

    private static boolean modId(Object value) {
        if (!(value instanceof String id) || id.isEmpty() || id.length() > 64) {
            return false;
        }
        for (int i = 0; i < id.length(); i++) {
            char c = id.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '_' || c == '-' || c == '.';
            if (!ok) {
                return false;
            }
        }
        return true;
    }

    private static boolean read(ModConfigSpec.BooleanValue value, boolean fallback) {
        try {
            return value.getAsBoolean();
        } catch (IllegalStateException exception) {
            return fallback;
        }
    }

    private static int read(ModConfigSpec.IntValue value, int fallback) {
        try {
            return value.getAsInt();
        } catch (IllegalStateException exception) {
            return fallback;
        }
    }
}
