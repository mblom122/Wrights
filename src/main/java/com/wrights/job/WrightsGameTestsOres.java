package com.wrights.job;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;
import com.wrights.blueprint.BlueprintSessions;
import com.wrights.blueprint.OreScan;
import com.wrights.energy.PortEnergy;
import com.wrights.item.ModItems;
import com.wrights.network.BlueprintPayloads;
import com.wrights.ore.OreChunk;
import com.wrights.ore.OreKinds;
import com.wrights.ore.OreLedger;
import com.wrights.ore.OreLens;
import com.wrights.ore.OrePlace;
import com.wrights.ore.OreReader;
import com.wrights.ore.OreSight;
import com.wrights.ore.OreSurvey;
import com.wrights.platform.Chunks;
import com.wrights.platform.Players;
import com.wrights.platform.Recipes;
import com.wrights.research.ResearchLedger;
import com.wrights.research.ResearchNode;
import com.wrights.platform.Entities;
import com.wrights.platform.Ids;

/** Finding ores: what a kind is, the lenses, the ping and the scanner, the filter and the map. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsOres {
    private WrightsGameTestsOres() {
    }

    /** High over the test's floor, with a survival player who holds a controller and carries a full port. */
    private static final class Site {
        private final GameTestHelper helper;
        private final ServerLevel level;
        private final ServerPlayer player;
        private final UUID id = UUID.randomUUID();
        private final BlockPos at;
        private final ResearchLedger ledger;
        private final ItemStack port = new ItemStack(ModItems.PERSONAL_WRIGHTPORT.get());

        Site(GameTestHelper helper) {
            this.helper = helper;
            level = helper.getLevel();
            at = helper.absolutePos(new BlockPos(0, 60, 0));
            ledger = ResearchLedger.get(level.getServer());
            player = FakePlayerFactory.get(level, new GameProfile(id, "Prospector"));
            player.setGameMode(GameType.SURVIVAL);
            Entities.put(player, at.getX() + 0.5, at.getY(), at.getZ() + 1.5);
            Players.items(player.getInventory()).set(Players.slot(player.getInventory()), new ItemStack(ModItems.CONTROLLER.get()));
            PortEnergy.writeItem(port, PortEnergy.itemCapacity(port));
            Players.items(player.getInventory()).set(9, port);
            BlueprintSessions.get(player).setInstantJobs(true);
        }

        void knows(ResearchNode... nodes) {
            for (ResearchNode node : nodes) {
                ledger.finish(id, node);
            }
        }

        BlockPos set(int x, Block block) {
            level.setBlockAndUpdate(at.east(x), block.defaultBlockState());
            return at.east(x);
        }

        void check(boolean ok, String what) {
            helper.assertTrue(ok, what);
        }

        /** Right-clicks with that item in the other hand. */
        ItemStack use(ItemStack stack) {
            player.setItemInHand(InteractionHand.OFF_HAND, stack);
            player.gameMode.useItem(player, level, stack, InteractionHand.OFF_HAND);
            return player.getItemInHand(InteractionHand.OFF_HAND);
        }
    }

    // ------------------------------------------------------------------ kinds

    @GameTest(template = "test_empty")
    public static void everyVanillaOreHasItsKindAndItsLens(GameTestHelper helper) {
        Map<OreLens, List<Block>> lenses = Map.of(
                OreLens.METALS, List.of(Blocks.IRON_ORE, Blocks.DEEPSLATE_IRON_ORE, Blocks.COPPER_ORE, Blocks.GOLD_ORE, Blocks.NETHER_GOLD_ORE),
                OreLens.MINERALS, List.of(Blocks.REDSTONE_ORE, Blocks.DEEPSLATE_REDSTONE_ORE, Blocks.LAPIS_ORE, Blocks.COAL_ORE, Blocks.DEEPSLATE_COAL_ORE, Blocks.NETHER_QUARTZ_ORE),
                OreLens.GEMS, List.of(Blocks.DIAMOND_ORE, Blocks.DEEPSLATE_DIAMOND_ORE, Blocks.EMERALD_ORE),
                OreLens.DEEP, List.of(Blocks.ANCIENT_DEBRIS));
        lenses.forEach((lens, blocks) -> {
            for (Block block : blocks) {
                String kind = OreKinds.of(block.defaultBlockState());
                helper.assertTrue(kind != null && OreKinds.exists(kind), block + " is no kind");
                helper.assertTrue(OreKinds.lens(kind) == lens, block + " takes " + OreKinds.lens(kind));
            }
        });
        helper.assertTrue(OreKinds.of(Blocks.IRON_ORE.defaultBlockState()).equals(OreKinds.of(Blocks.DEEPSLATE_IRON_ORE.defaultBlockState())), "Two kinds of iron");
        helper.assertTrue(OreKinds.of(Blocks.GOLD_ORE.defaultBlockState()).equals(OreKinds.of(Blocks.NETHER_GOLD_ORE.defaultBlockState())), "Two kinds of gold");
        helper.assertTrue(OreKinds.of(Blocks.STONE.defaultBlockState()) == null, "Stone is an ore");
        helper.assertTrue(!OreKinds.exists("c:ores/from_a_mod_that_is_gone") && !OreKinds.exists("gone_mod:odd_ore") && !OreKinds.exists("not an id"), "A kind that is not there");
        helper.assertTrue(OreKinds.known(0).isEmpty() && OreKinds.known(1).containsAll(List.of("c:ores/iron", "c:ores/copper", "c:ores/gold"))
                && !OreKinds.known(1).contains("c:ores/diamond") && OreKinds.known(4).contains("c:ores/netherite_scrap"), "Known: " + OreKinds.known(1));
        helper.assertTrue(OreKinds.known(4).subList(0, 3).equals(List.of("c:ores/iron", "c:ores/copper", "c:ores/gold")), "Order: " + OreKinds.known(4));
        helper.succeed();
    }

    /** Every ore of every mod in the test pack gets a kind and a lens, and tin and lead go with the metals. */
    @GameTest(template = "test_empty")
    public static void modOresHaveAKindToo(GameTestHelper helper) {
        for (Block block : BuiltInRegistries.BLOCK) {
            if (com.wrights.blueprint.OreScan.ore(block.defaultBlockState())) {
                String kind = OreKinds.of(block.defaultBlockState());
                helper.assertTrue(kind != null && OreKinds.lens(kind) != null, block + " has no kind or lens");
            }
        }
        if (ModList.get().isLoaded("mekanism")) {
            for (String id : List.of("tin_ore", "deepslate_tin_ore", "lead_ore", "osmium_ore")) {
                Block block = Ids.block(ResourceLocation.fromNamespaceAndPath("mekanism", id));
                helper.assertTrue(OreKinds.lens(OreKinds.of(block.defaultBlockState())) == OreLens.METALS, id + " is no metal");
            }
        }
        helper.succeed();
    }

    // ------------------------------------------------------------------ lenses

    @GameTest(template = "test_empty")
    public static void aLensIsFittedForGoodAndInOrder(GameTestHelper helper) {
        Site site = new Site(helper);
        site.check(OreSight.level(site.player) == 0 && OreSight.picks(site.player) == 0, "A new player sees names");
        site.check(site.use(new ItemStack(ModItems.lens(OreLens.METALS), 2)).getCount() == 2 && site.ledger.lens(site.id) == 0, "Fitted without the research");
        site.knows(ResearchNode.METALS_LENS, ResearchNode.MINERALS_LENS);
        site.check(site.use(new ItemStack(ModItems.lens(OreLens.MINERALS))).getCount() == 1 && site.ledger.lens(site.id) == 0, "Fitted without the one below");
        site.check(site.use(new ItemStack(ModItems.lens(OreLens.METALS), 2)).getCount() == 1 && site.ledger.lens(site.id) == 1, "The first was not fitted, or not used up");
        site.check(site.use(new ItemStack(ModItems.lens(OreLens.METALS), 2)).getCount() == 2, "A second one was used up");
        site.check(site.use(new ItemStack(ModItems.lens(OreLens.MINERALS))).isEmpty() && site.ledger.lens(site.id) == 2, "The next was not fitted");
        site.check(OreSight.level(site.player) == 2 && OreSight.picks(site.player) == 2, "Level " + OreSight.level(site.player));
        site.check(OreSight.names(site.player, "c:ores/coal") && !OreSight.names(site.player, "c:ores/diamond"), "It names the wrong ores");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void researchOffAndCreativeSeeEveryOre(GameTestHelper helper) {
        Site site = new Site(helper);
        Players.items(site.player.getInventory()).set(20, new ItemStack(ModItems.CREATIVE_CONTROLLER.get()));
        site.check(OreSight.level(site.player) == 4 && OreSight.picks(site.player) == Integer.MAX_VALUE, "Not with a Creative Controller");
        Players.items(site.player.getInventory()).set(20, ItemStack.EMPTY);
        site.check(OreSight.level(site.player) == 0, "It stayed");
        site.player.setGameMode(GameType.CREATIVE);
        site.check(OreSight.names(site.player, "c:ores/netherite_scrap"), "Not in creative");
        site.player.setGameMode(GameType.SURVIVAL);
        boolean research = WrightsConfig.RESEARCH.get();
        WrightsConfig.RESEARCH.set(false);
        try {
            site.check(OreSight.level(site.player) == 4, "Not with research off");
            site.check(site.use(new ItemStack(ModItems.lens(OreLens.METALS))).getCount() == 1, "A lens was used up for nothing");
        } finally {
            WrightsConfig.RESEARCH.set(research);
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aLensHasARecipeAndItsResearch(GameTestHelper helper) {
        for (OreLens lens : OreLens.values()) {
            var item = ModItems.lens(lens);
            helper.assertTrue(com.wrights.research.ResearchCrafting.nodeFor(new ItemStack(item)) == lens.node(), lens + " opens with something else");
            var recipe = Recipes.named(helper.getLevel(), BuiltInRegistries.ITEM.getKey(item)).orElse(null);
            helper.assertTrue(recipe != null && Recipes.result(recipe.value(), helper.getLevel()).is(item), lens + " has no recipe");
            boolean crystal = Recipes.ingredients(recipe.value()).stream().anyMatch(each -> each.test(new ItemStack(ModItems.RESONANCE_CRYSTAL.get())));
            helper.assertTrue(crystal == (lens.level() >= 3), lens + ", crystal " + crystal);
        }
        helper.succeed();
    }

    // ------------------------------------------------------------------ looking

    private static final ResearchNode[] SCANNER = {ResearchNode.MINING, ResearchNode.ORE_PING, ResearchNode.SCANNING};

    /** Which mark that block got in the packet, or -1. */
    private static int mark(BlueprintPayloads.OreMarks marks, BlockPos pos) {
        for (int i = 0; i < marks.cells().length; i++) {
            if (marks.cells()[i] == pos.asLong()) {
                return i;
            }
        }
        return -1;
    }

    /** A ping is short and cheap, and tells no ore from another whatever lens and picks there are. Mine ores works with it. */
    @GameTest(template = "test_empty")
    public static void aPingMarksWithoutNames(GameTestHelper helper) {
        Site site = new Site(helper);
        BlockPos near = site.set(5, Blocks.DIAMOND_ORE);
        BlockPos iron = site.set(7, Blocks.IRON_ORE);
        BlockPos far = site.set(20, Blocks.IRON_ORE);
        site.knows(ResearchNode.MINING);
        site.check(OreScan.scan(site.player) == null && PortEnergy.itemStored(site.port) == PortEnergy.itemCapacity(site.port), "It pinged without the research");
        site.knows(ResearchNode.ORE_PING);
        site.ledger.fitLens(site.id, 1);
        OreSight.pick(site.player, "c:ores/iron");
        var marks = OreScan.scan(site.player);
        site.check(marks != null && mark(marks, near) >= 0 && mark(marks, iron) >= 0 && mark(marks, far) < 0, "The wrong ores were marked");
        site.check(marks.kinds().isEmpty() && marks.kind(mark(marks, iron)).isEmpty(), "The ping told what it is: " + marks.kinds());
        site.check(PortEnergy.itemCapacity(site.port) - PortEnergy.itemStored(site.port) == WrightsConfig.pingEnergy(), "It cost something else");
        com.wrights.blueprint.MineLaunch.ores(site.player, new BlueprintPayloads.MineOres(new long[] {near.asLong()}, false, com.wrights.dig.DigMode.VOID, 0, true));
        site.check(com.wrights.schematic.SchematicLibrary.get(site.level.getServer()).jobsFor(site.id).stream().anyMatch(job -> !job.finished()), "The vein was not mined");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void theScannerNamesOnlyWhatTheLensTellsApart(GameTestHelper helper) {
        Site site = new Site(helper);
        BlockPos diamond = site.set(5, Blocks.DIAMOND_ORE);
        BlockPos iron = site.set(20, Blocks.DEEPSLATE_IRON_ORE);
        site.knows(SCANNER);
        site.ledger.fitLens(site.id, 1);
        var marks = OreScan.scan(site.player);
        site.check(marks != null && mark(marks, iron) >= 0 && marks.kind(mark(marks, iron)).equals("c:ores/iron"), "Iron has no name");
        site.check(mark(marks, diamond) >= 0 && marks.kind(mark(marks, diamond)).isEmpty(), "The diamond has a name");
        site.check(OreKinds.known(1).containsAll(marks.kinds()), "The packet names more than the player knows: " + marks.kinds());
        site.check(PortEnergy.itemCapacity(site.port) - PortEnergy.itemStored(site.port) == WrightsConfig.scanEnergy(), "It cost something else");
        site.check(OreScan.live(site.player, site.level).contains(diamond), "An unknown ore cannot be mined");
        var buffer = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), site.level.registryAccess());
        marks.write(buffer);
        var read = BlueprintPayloads.OreMarks.read(buffer);
        site.check(!buffer.isReadable() && read.kinds().equals(marks.kinds()) && read.kind(mark(marks, iron)).equals("c:ores/iron")
                && read.kind(mark(marks, diamond)).isEmpty() && read.kind(-1).isEmpty() && read.kind(99_999).isEmpty(), "The packet lost something");
        buffer.release();
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aPickIsAllThatIsMarkedAndSent(GameTestHelper helper) {
        Site site = new Site(helper);
        BlockPos diamond = site.set(5, Blocks.DIAMOND_ORE);
        BlockPos copper = site.set(6, Blocks.COPPER_ORE);
        BlockPos iron = site.set(9, Blocks.IRON_ORE);
        site.knows(SCANNER);
        site.check(!OreSight.pick(site.player, "c:ores/iron") && OreSight.picked(site.player).isEmpty(), "Picked without a lens");
        site.ledger.fitLens(site.id, 1);
        for (String no : List.of("c:ores/diamond", "c:ores/not_there", "", "???", "gone_mod:odd_ore")) {
            site.check(!OreSight.pick(site.player, no) && OreSight.picked(site.player).isEmpty(), "Picked " + no);
        }
        OreSight.pick(site.player, "c:ores/copper");
        OreSight.pick(site.player, "c:ores/iron");
        site.check(OreSight.picked(site.player).equals(List.of("c:ores/iron")), "Picked " + OreSight.picked(site.player));
        var marks = OreScan.scan(site.player);
        site.check(marks != null && mark(marks, iron) >= 0 && mark(marks, copper) < 0 && mark(marks, diamond) < 0 && marks.kinds().equals(List.of("c:ores/iron")), "The filter let more through");
        site.check(!OreScan.live(site.player, site.level).contains(diamond), "The server marks what was not picked");
        var sight = OreSight.view(site.player);
        site.check(sight.scanner() && sight.level() == 1 && sight.most() == 1 && sight.known().equals(OreKinds.known(1)) && sight.picks().equals(List.of("c:ores/iron")), "The client is told " + sight);
        site.check(sight.known().stream().noneMatch(kind -> kind.contains("diamond")), "The client is told of diamond");
        OreSight.pickAll(site.player);
        site.check(OreSight.picked(site.player).isEmpty(), "All signals kept a pick");
        helper.succeed();
    }

    /** More coal than there are marks, all of it nearer than the iron. */
    @GameTest(template = "test_empty", batch = "wrights_ores_many")
    public static void aPickIsNeverCrowdedOut(GameTestHelper helper) {
        Site site = new Site(helper);
        site.knows(SCANNER);
        site.ledger.fitLens(site.id, 1);
        BlockPos iron = site.set(22, Blocks.IRON_ORE);
        List<BlockPos> coal = new ArrayList<>();
        BlockPos.betweenClosed(site.at.offset(1, 0, 2), site.at.offset(14, 13, 15)).forEach(pos -> coal.add(pos.immutable()));
        coal.forEach(pos -> site.level.setBlock(pos, Blocks.COAL_ORE.defaultBlockState(), Block.UPDATE_CLIENTS));
        try {
            OreSight.pick(site.player, "c:ores/iron");
            var marks = OreScan.scan(site.player);
            site.check(coal.size() > BlueprintPayloads.OreMarks.MAX && marks != null && mark(marks, iron) >= 0, "Coal took its place");
        } finally {
            coal.forEach(pos -> site.level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS));
        }
        helper.succeed();
    }

    // ------------------------------------------------------------------ the map

    /** A chunk of its own, far from every other test and kept loaded while the test runs. */
    private static ChunkPos ground(Site site, int number) {
        ChunkPos chunk = Chunks.at(new BlockPos(site.at.getX(), 0, site.at.getZ() - 4000 - number * 160));
        site.level.setChunkForced(Chunks.x(chunk), Chunks.z(chunk), true);
        site.level.getChunk(Chunks.x(chunk), Chunks.z(chunk));
        return chunk;
    }

    private static int count(Site site, ChunkPos chunk, String kind) {
        OreChunk ores = OreLedger.get(site.level.getServer()).map(site.id).get(OrePlace.of(site.level, chunk));
        return ores == null ? -1 : ores.counts().getOrDefault(kind, 0);
    }

    private static void put(Site site, BlockPos pos, Block block) {
        site.level.setBlock(pos, block.defaultBlockState(), Block.UPDATE_CLIENTS);
    }

    @GameTest(template = "test_empty", timeoutTicks = 300)
    public static void aSurveyKnowsEveryOreAndTellsOnlyWhatHasAName(GameTestHelper helper) {
        Site site = new Site(helper);
        site.ledger.fitLens(site.id, 1);
        ChunkPos chunk = ground(site, 1);
        put(site, chunk.getBlockAt(1, 100, 1), Blocks.IRON_ORE);
        put(site, chunk.getBlockAt(1, 20, 1), Blocks.DEEPSLATE_IRON_ORE);
        put(site, chunk.getBlockAt(15, 200, 15), Blocks.DIAMOND_ORE);
        List<Boolean> done = new ArrayList<>();
        OreSurvey.survey(site.level, chunk, site.id, done::add);
        helper.succeedWhen(() -> {
            site.check(done.equals(List.of(true)), "Not read yet");
            site.check(count(site, chunk, "c:ores/iron") == 2 && count(site, chunk, "c:ores/diamond") == 1, "It counted wrong");
            var seen = OreSight.map(site.player).get(OrePlace.of(site.level, chunk));
            site.check(seen.counts().equals(Map.of("c:ores/iron", 2, "", 1)) && !seen.toString().contains("diamond"), "The player is told " + seen);
            site.ledger.fitLens(site.id, 3);
            site.check(OreSight.map(site.player).get(OrePlace.of(site.level, chunk)).counts().containsKey("c:ores/diamond"), "A new lens needs a new survey");
            site.level.setChunkForced(Chunks.x(chunk), Chunks.z(chunk), false);
        });
    }

    /** However an ore goes, the map is right soon after: a player, a wright that voids, an explosion, another mod. */
    @GameTest(template = "test_empty", timeoutTicks = 900)
    public static void theMapFollowsWhatIsDug(GameTestHelper helper) {
        Site site = new Site(helper);
        ChunkPos chunk = ground(site, 2);
        for (int x = 2; x < 14; x += 3) {
            put(site, chunk.getBlockAt(x, 100, 8), Blocks.IRON_ORE);
        }
        site.player.setGameMode(GameType.CREATIVE);
        Entities.put(site.player, chunk.getBlockX(8) + 0.5, 100, chunk.getBlockZ(5) + 0.5);
        OreSurvey.survey(site.level, chunk, site.id, saved -> {
        });
        helper.startSequence()
                .thenWaitUntil(() -> site.check(count(site, chunk, "c:ores/iron") == 4, "Four at first"))
                .thenExecute(() -> site.player.gameMode.destroyBlock(chunk.getBlockAt(2, 100, 8)))
                .thenWaitUntil(() -> site.check(count(site, chunk, "c:ores/iron") == 3, "After the player"))
                .thenExecute(() -> {
                    BlockPos next = chunk.getBlockAt(5, 100, 8);
                    OreScan.scan(site.player);
                    com.wrights.blueprint.MineLaunch.ores(site.player, new BlueprintPayloads.MineOres(new long[] {next.asLong()}, false, com.wrights.dig.DigMode.VOID, 0, true));
                    var library = com.wrights.schematic.SchematicLibrary.get(site.level.getServer());
                    var job = library.jobsFor(site.id).stream().filter(each -> !each.finished()).findFirst().orElse(null);
                    site.check(job != null, "No job");
                    CellPlacement.placeAll(site.level, site.player, library, job, library.schematic(job.schematicId()).orElseThrow());
                    site.check(site.level.getBlockState(next).isAir(), "The wright did not dig");
                })
                .thenWaitUntil(() -> site.check(count(site, chunk, "c:ores/iron") == 2, "After the wright"))
                .thenExecute(() -> {
                    BlockPos next = chunk.getBlockAt(8, 100, 8);
                    site.level.explode(null, next.getX() + 0.5, next.getY() + 1.2, next.getZ() + 0.5, 2F, net.minecraft.world.level.Level.ExplosionInteraction.TNT);
                    site.check(site.level.getBlockState(next).isAir(), "It did not explode");
                })
                .thenWaitUntil(() -> site.check(count(site, chunk, "c:ores/iron") == 1, "After the explosion"))
                .thenExecute(() -> site.level.removeBlock(chunk.getBlockAt(11, 100, 8), false))
                .thenWaitUntil(() -> site.check(count(site, chunk, "c:ores/iron") == 0, "After another mod"))
                .thenExecute(() -> site.level.setBlockAndUpdate(chunk.getBlockAt(11, 100, 8), Blocks.GOLD_ORE.defaultBlockState()))
                .thenWaitUntil(() -> site.check(count(site, chunk, "c:ores/gold") == 1, "After one was placed"))
                .thenExecute(() -> site.level.setChunkForced(Chunks.x(chunk), Chunks.z(chunk), false))
                .thenSucceed();
    }

    /** Nothing is loaded for a survey, and nothing is saved for a chunk that is not there. All tests share one line of chunks to read, so it can take a while. */
    @GameTest(template = "test_empty", timeoutTicks = 2000)
    public static void aChunkThatIsNotLoadedIsLeftAlone(GameTestHelper helper) {
        Site site = new Site(helper);
        ChunkPos chunk = Chunks.at(new BlockPos(site.at.getX() + 9000, 0, site.at.getZ()));
        List<Boolean> done = new ArrayList<>();
        OreSurvey.survey(site.level, chunk, site.id, done::add);
        helper.succeedWhen(() -> {
            site.check(done.equals(List.of(false)), "No answer yet: " + done);
            site.check(count(site, chunk, "c:ores/iron") == -1, "It was saved");
            site.check(site.level.getChunkSource().getChunkNow(Chunks.x(chunk), Chunks.z(chunk)) == null, "It was loaded");
        });
    }

    /** One section a tick, from the start again when the chunk was loaded anew, and nothing when it goes away half read. */
    @GameTest(template = "test_empty")
    public static void aChunkIsReadWholeOrNotAtAll(GameTestHelper helper) {
        Site site = new Site(helper);
        ChunkPos chunk = ground(site, 3);
        ChunkPos other = ground(site, 4);
        for (int y = 0; y < 5; y++) {
            put(site, chunk.getBlockAt(3, 40 + y * 16, 3), Blocks.IRON_ORE);
            put(site, other.getBlockAt(3, 40 + y * 16, 3), Blocks.GOLD_ORE);
        }
        var one = site.level.getChunk(Chunks.x(chunk), Chunks.z(chunk));
        var two = site.level.getChunk(Chunks.x(other), Chunks.z(other));
        net.minecraft.world.level.chunk.LevelChunk[] there = {one};
        List<OreChunk> read = new ArrayList<>();
        OreReader reader = new OreReader((level, pos) -> there[0]);
        OrePlace place = OrePlace.of(site.level, chunk);

        reader.add(site.level, place, (ores, touched) -> read.add(ores));
        int steps = 0;
        while (read.isEmpty() && steps < 50) {
            reader.step();
            steps++;
        }
        site.check(steps >= 5 && read.getFirst().counts().equals(Map.of("c:ores/iron", 5)), steps + " steps, " + read);

        read.clear();
        reader.add(site.level, place, (ores, touched) -> read.add(ores));
        reader.step();
        reader.step();
        there[0] = null;
        reader.step();
        site.check(read.size() == 1 && read.getFirst() == null, "Half a chunk was kept: " + read);

        read.clear();
        there[0] = one;
        List<Boolean> changed = new ArrayList<>();
        reader.add(site.level, place, (ores, touched) -> {
            read.add(ores);
            changed.add(touched);
        });
        reader.step();
        reader.step();
        there[0] = two;
        reader.touched(place);
        for (int i = 0; i < 50; i++) {
            reader.step();
        }
        site.check(read.size() == 1 && read.getFirst().counts().equals(Map.of("c:ores/gold", 5)), "Two chunks were mixed: " + read);
        site.check(changed.equals(List.of(true)), "Nobody was told that it changed on the way");
        site.level.setChunkForced(Chunks.x(chunk), Chunks.z(chunk), false);
        site.level.setChunkForced(Chunks.x(other), Chunks.z(other), false);
        helper.succeed();
    }
}
