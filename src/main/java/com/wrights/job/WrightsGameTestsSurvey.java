package com.wrights.job;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.crew.CrewBook;
import com.wrights.crew.CrewChoice;
import com.wrights.crew.JobType;
import com.wrights.drone.Loadout;
import com.wrights.drone.ModuleSlot;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightModules;
import com.wrights.item.ModItems;
import com.wrights.logistics.HaulPlanner;
import com.wrights.logistics.StorageLedger;
import com.wrights.ore.OreLedger;
import com.wrights.ore.OrePlace;
import com.wrights.ore.SurveyBook;
import com.wrights.ore.SurveyFleet;
import com.wrights.ore.SurveyFleet.State;
import com.wrights.ore.SurveyJob;
import com.wrights.research.ResearchLedger;
import com.wrights.research.ResearchNode;
import com.wrights.schematic.SchematicLibrary;

/** Wrights that look for ore in the chunks round their port. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsSurvey {
    private static final Loadout FAST = new Loadout(5, 5, 5, 5);

    private WrightsGameTestsSurvey() {
    }

    /** A port of its own far from every other test, in nine chunks that stay loaded. */
    static final class Camp {
        /** Where the first camp stands. The others follow one by one, or the wrights of one test find the ore of another. */
        private static ChunkPos start;
        private static int camps;
        final GameTestHelper helper;
        final ServerLevel level;
        final UUID id;
        final ServerPlayer player;
        final ChunkPos middle;
        final WrightportBlockEntity port;
        final GlobalPos at;

        Camp(GameTestHelper helper, int number, int wrights) {
            this(helper, number, wrights, null);
        }

        /** @param real a player who is on the server, whose jobs run by themselves, or null for a made up one */
        Camp(GameTestHelper helper, int number, int wrights, @org.jetbrains.annotations.Nullable ServerPlayer real) {
            this.helper = helper;
            id = real == null ? UUID.randomUUID() : real.getUUID();
            level = helper.getLevel();
            BlockPos corner = helper.absolutePos(BlockPos.ZERO);
            if (start == null) {
                start = new ChunkPos(new BlockPos(corner.getX(), 0, corner.getZ() + 6000));
            }
            middle = new ChunkPos(start.x, start.z + 20 * camps++);
            hold(true);
            BlockPos home = middle.getBlockAt(8, 100, 8);
            level.setBlockAndUpdate(home, ModBlocks.WRIGHTPORT.get().defaultBlockState());
            port = (WrightportBlockEntity) level.getBlockEntity(home);
            at = GlobalPos.of(level.dimension(), home);
            player = real != null ? real : FakePlayerFactory.get(level, new GameProfile(id, "Surveyor"));
            player.setGameMode(GameType.SURVIVAL);
            player.teleportTo(level, home.getX() + 2, home.getY(), home.getZ(), 0, 0);
            port.assignOwner(id, "Surveyor");
            Swarm swarm = port.swarm();
            for (int i = 0; i < wrights; i++) {
                swarm = swarm.addUnit(FAST, "");
                swarm = swarm.withModules(i, WrightModules.NONE.with(ModuleSlot.MINING, new ItemStack(ModItems.SURVEY_MODULE.get())));
            }
            port.setSwarm(swarm);
            power(1_000_000);
            ResearchLedger.get(level.getServer()).finish(id, ResearchNode.SURVEY);
        }

        void hold(boolean on) {
            // All are held before the first is loaded: things count as running there only once the game has gone through what is held,
            // and it does that when it loads a chunk that is not there yet.
            around(1).forEach(chunk -> level.setChunkForced(chunk.x, chunk.z, on));
            if (on) {
                around(1).forEach(chunk -> level.getChunk(chunk.x, chunk.z));
                awaken();
            }
        }

        /**
         * Waits until things run in all the chunks held. The land round them is made beside the game, and tests go through their ticks
         * so fast that a slow machine could use up all the ticks of a test before that.
         */
        private void awaken() {
            long end = System.nanoTime() + 60_000_000_000L;
            while (!around(1).stream().allMatch(chunk -> level.isPositionEntityTicking(chunk.getWorldPosition())) && System.nanoTime() < end) {
                if (!level.getChunkSource().pollTask()) {
                    java.util.concurrent.locks.LockSupport.parkNanos(100_000L);
                }
            }
        }

        void hold(ChunkPos chunk, boolean on) {
            level.setChunkForced(chunk.x, chunk.z, on);
            if (on) {
                level.getChunk(chunk.x, chunk.z);
            }
        }

        List<ChunkPos> around(int radius) {
            return ChunkPos.rangeClosed(middle, radius).toList();
        }

        void power(int amount) {
            port.energyStorage().loadAmount(amount);
        }

        void put(ChunkPos chunk, int y, Block block) {
            level.setBlock(chunk.getBlockAt(3, y, 3), block.defaultBlockState(), Block.UPDATE_CLIENTS);
        }

        int mapped() {
            return OreLedger.get(level.getServer()).map(id).size();
        }

        int count(ChunkPos chunk, String kind) {
            var ores = OreLedger.get(level.getServer()).map(id).get(OrePlace.of(level, chunk));
            return ores == null ? -1 : ores.counts().getOrDefault(kind, 0);
        }

        SurveyJob job() {
            return SurveyBook.get(level.getServer()).at(at);
        }

        State state() {
            return SurveyFleet.state(level.getServer(), at);
        }

        void start() {
            Component no = SurveyFleet.start(player, port);
            check(no == null, "It did not start: " + no);
        }

        void check(boolean ok, String what) {
            helper.assertTrue(ok, what);
        }

        void over() {
            SurveyFleet.stop(level.getServer(), at);
            level.removeBlock(at.pos(), false);
            hold(false);
        }
    }

    private static String key(Component text) {
        return text != null && text.getContents() instanceof TranslatableContents words ? words.getKey() : String.valueOf(text);
    }

    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void everyChunkRoundThePortIsSurveyedOnceByOneWright(GameTestHelper helper) {
        Camp camp = new Camp(helper, 1, 3);
        ChunkPos corner = new ChunkPos(camp.middle.x + 1, camp.middle.z - 1);
        camp.put(camp.middle, 40, Blocks.IRON_ORE);
        camp.put(corner, 20, Blocks.DIAMOND_ORE);
        camp.start();
        camp.check(camp.job().left().size() == 9 && camp.job().left().getFirst().equals(camp.middle), "It looks at " + camp.job().left());
        camp.check(key(SurveyFleet.start(camp.player, camp.port)).equals("message.wrights.survey_running"), "Two surveys at one port");
        int full = camp.port.energyStored();
        int[] most = {0};
        helper.onEachTick(() -> {
            if (camp.job() == null) {
                return;
            }
            var air = SurveyFleet.inAir(camp.job());
            most[0] = Math.max(most[0], air.size());
            camp.check(air.stream().map(SurveyFleet.InAir::chunk).distinct().count() == air.size(), "Two wrights over one chunk");
            camp.check(full - camp.port.energyStored() == camp.mapped() * WrightsConfig.surveyEnergy(), "Paid for another number of chunks than " + camp.mapped());
        });
        helper.succeedWhen(() -> {
            camp.check(camp.job() == null && camp.mapped() == 9, "Not done: " + camp.mapped());
            camp.check(most[0] == 3, "At most " + most[0] + " were out at once");
            camp.check(full - camp.port.energyStored() == 9 * WrightsConfig.surveyEnergy(), "It cost " + (full - camp.port.energyStored()));
            camp.check(camp.count(camp.middle, "c:ores/iron") == 1 && camp.count(corner, "c:ores/diamond") == 1, "The ores are not on the map");
            camp.check(key(SurveyFleet.start(camp.player, camp.port)).equals("message.wrights.survey_all_done"), "It starts with nothing left to survey");
            camp.over();
        });
    }

    /** A wright shines on the ground while it sweeps, and a big vein is told of once. */
    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void aSweepHasALightAndABigVeinIsTold(GameTestHelper helper) {
        ServerPlayer player = WrightsGameTestsCarryPlayer.join(helper, new GameProfile(UUID.randomUUID(), "Finder"));
        Camp camp = new Camp(helper, 10, 1, player);
        player.setInvulnerable(true);
        var research = ResearchLedger.get(camp.level.getServer());
        research.takeLenses(camp.id);
        research.fitLens(camp.id, 1);
        ChunkPos beside = new ChunkPos(camp.middle.x + 1, camp.middle.z);
        ChunkPos behind = new ChunkPos(camp.middle.x - 1, camp.middle.z);
        camp.check(com.wrights.ore.OreSight.pick(player, "c:ores/iron"), "Iron cannot be picked");
        for (int i = 0; i < 12; i++) {
            // It has a name, but nobody asked for it.
            camp.level.setBlock(behind.getBlockAt(i, 40, 3), Blocks.COPPER_ORE.defaultBlockState(), Block.UPDATE_CLIENTS);
            camp.level.setBlock(camp.middle.getBlockAt(i, 40, 3), Blocks.IRON_ORE.defaultBlockState(), Block.UPDATE_CLIENTS);
            // Nobody without its lens hears of this one.
            camp.level.setBlock(beside.getBlockAt(i, 40, 3), Blocks.DIAMOND_ORE.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        camp.start();
        boolean[] light = {false};
        helper.onEachTick(() -> {
            for (var wright : camp.level.getEntitiesOfClass(com.wrights.entity.DroneEntity.class, new net.minecraft.world.phys.AABB(camp.at.pos()).inflate(48))) {
                camp.check(wright.beam() == 0 || wright.beam() == research.age(camp.id), "The light has the wrong colour");
                light[0] |= wright.beam() > 0;
            }
        });
        helper.succeedWhen(() -> {
            camp.check(camp.job() == null && camp.mapped() == 9, "Not done: " + camp.mapped());
            camp.check(light[0], "There was no light");
            var ledger = OreLedger.get(camp.level.getServer());
            camp.check(ledger.told(camp.id, OrePlace.of(camp.level, camp.middle)), "The iron was not told of");
            camp.check(!ledger.told(camp.id, OrePlace.of(camp.level, beside)), "The diamonds were given away");
            camp.check(!ledger.told(camp.id, OrePlace.of(camp.level, behind)), "The copper was told of, and nobody picked it");
            camp.over();
            camp.level.getServer().getPlayerList().remove(player);
        });
    }

    @GameTest(template = "test_empty")
    public static void aSurveyThatCannotStartSaysWhy(GameTestHelper helper) {
        Camp camp = new Camp(helper, 2, 1);
        var stranger = FakePlayerFactory.get(camp.level, new GameProfile(UUID.randomUUID(), "Stranger"));
        ResearchLedger.get(camp.level.getServer()).finish(stranger.getUUID(), ResearchNode.SURVEY);
        camp.check(key(SurveyFleet.start(stranger, camp.port)).equals("screen.wrights.port_not_yours"), "A stranger sent the wrights out");
        camp.port.setSwarm(camp.port.swarm().withModules(0, WrightModules.NONE));
        camp.check(key(SurveyFleet.start(camp.player, camp.port)).equals("message.wrights.survey_no_module"), "It started without a module");
        ResearchLedger.get(camp.level.getServer()).forget(camp.id, ResearchNode.SURVEY);
        camp.check(key(SurveyFleet.start(camp.player, camp.port)).equals("message.wrights.survey_research"), "It started without the research");
        camp.check(camp.job() == null, "A job was made");
        camp.over();
        helper.succeed();
    }

    /** Review focus 1: a chunk goes away under the wright. Another one is taken, nothing half is kept and nothing is paid for it. */
    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void aChunkThatGoesAwayInTheMiddleWaits(GameTestHelper helper) {
        Camp camp = new Camp(helper, 3, 1);
        ChunkPos[] gone = new ChunkPos[1];
        int full = camp.port.energyStored();
        camp.start();
        helper.startSequence()
                .thenWaitUntil(() -> camp.check(!SurveyFleet.inAir(camp.job()).isEmpty() && !SurveyFleet.inAir(camp.job()).getFirst().chunk().equals(camp.middle)
                        && SurveyFleet.inAir(camp.job()).getFirst().progress() > 0.5F, "Not in the middle of a sweep"))
                .thenExecute(() -> {
                    gone[0] = SurveyFleet.inAir(camp.job()).getFirst().chunk();
                    camp.hold(gone[0], false);
                })
                .thenWaitUntil(() -> camp.check(camp.state() == State.NOT_LOADED, "It says " + camp.state() + " with " + camp.mapped()))
                .thenExecute(() -> {
                    camp.check(camp.mapped() == 8 && camp.count(gone[0], "c:ores/iron") == -1, "Half a chunk was kept");
                    camp.check(camp.job().left().equals(List.of(gone[0])), "Left: " + camp.job().left());
                    camp.check(full - camp.port.energyStored() == 8 * WrightsConfig.surveyEnergy(), "It paid for the chunk that went away");
                    camp.hold(gone[0], true);
                })
                .thenWaitUntil(() -> camp.check(camp.job() == null && camp.mapped() == 9, "It did not go on"))
                .thenExecute(() -> {
                    camp.check(full - camp.port.energyStored() == 9 * WrightsConfig.surveyEnergy(), "Paid twice");
                    camp.over();
                })
                .thenSucceed();
    }

    /** The world is closed and opened with a wright in the middle of a chunk. */
    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void nothingIsPaidTwiceAfterARestart(GameTestHelper helper) {
        Camp camp = new Camp(helper, 4, 1);
        int full = camp.port.energyStored();
        camp.start();
        helper.startSequence()
                .thenWaitUntil(() -> camp.check(camp.mapped() >= 2 && !SurveyFleet.inAir(camp.job()).isEmpty() && SurveyFleet.inAir(camp.job()).getFirst().progress() > 0.3F, "Not in the middle"))
                .thenExecute(() -> {
                    var server = camp.level.getServer();
                    var book = SurveyBook.get(server);
                    CompoundTag saved = book.save(new CompoundTag(), camp.level.registryAccess());
                    int done = camp.mapped();
                    SurveyFleet.stop(server, camp.at);
                    camp.check(camp.job() == null, "It did not stop");
                    book.restore(saved, camp.at);
                    camp.check(camp.job().left().size() == 9 - done && SurveyFleet.inAir(camp.job()).isEmpty(), "Left after loading: " + camp.job().left());
                    camp.check(full - camp.port.energyStored() == done * WrightsConfig.surveyEnergy(), "The chunk in the air was paid for");
                })
                .thenWaitUntil(() -> camp.check(camp.job() == null && camp.mapped() == 9, "It did not go on"))
                .thenExecute(() -> {
                    camp.check(full - camp.port.energyStored() == 9 * WrightsConfig.surveyEnergy(), "It cost " + (full - camp.port.energyStored()));
                    camp.over();
                })
                .thenSucceed();
    }

    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void aPortWithoutPowerWaitsAndGoesOn(GameTestHelper helper) {
        Camp camp = new Camp(helper, 5, 2);
        int cost = WrightsConfig.surveyEnergy();
        camp.power(cost + cost / 2);
        camp.start();
        helper.startSequence()
                .thenWaitUntil(() -> camp.check(camp.mapped() == 1 && camp.state() == State.NO_POWER, "One chunk, then " + camp.state()))
                .thenExecute(() -> camp.check(camp.port.energyStored() == cost / 2 && SurveyFleet.inAir(camp.job()).isEmpty(), "Wrights left that cannot be paid"))
                .thenExecute(() -> camp.power(cost))
                .thenWaitUntil(() -> camp.check(SurveyFleet.inAir(camp.job()).stream().anyMatch(each -> each.progress() > 0.3F), "Nobody left"))
                // Something else takes the power while it is out. It stays where it is until there is more.
                .thenExecute(() -> camp.power(0))
                .thenWaitUntil(() -> camp.check(camp.state() == State.NO_POWER, "It says " + camp.state()))
                .thenExecute(() -> camp.check(camp.mapped() == 1, "It was given for nothing"))
                .thenExecute(() -> camp.power(1_000_000))
                .thenWaitUntil(() -> camp.check(camp.job() == null && camp.mapped() == 9, "It did not go on"))
                .thenExecute(camp::over)
                .thenSucceed();
    }

    /** An ore that goes while a wright is over its chunk is not on the map for long. */
    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void whatIsDugDuringASweepIsPutRight(GameTestHelper helper) {
        Camp camp = new Camp(helper, 6, 1);
        camp.put(camp.middle, 40, Blocks.IRON_ORE);
        camp.start();
        helper.startSequence()
                .thenWaitUntil(() -> camp.check(camp.job() != null && !SurveyFleet.inAir(camp.job()).isEmpty() && SurveyFleet.inAir(camp.job()).getFirst().progress() > 0.8F, "Not near the end"))
                .thenExecute(() -> camp.level.setBlockAndUpdate(camp.middle.getBlockAt(3, 40, 3), Blocks.GOLD_ORE.defaultBlockState()))
                .thenWaitUntil(() -> camp.check(camp.count(camp.middle, "c:ores/gold") == 1 && camp.count(camp.middle, "c:ores/iron") == 0, "The map is wrong"))
                .thenExecute(camp::over)
                .thenSucceed();
    }

    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void aBuildMayTakeTheWrightAndHaulsMayNot(GameTestHelper helper) {
        Camp camp = new Camp(helper, 7, 1);
        var server = camp.level.getServer();
        UUID unit = camp.port.swarm().units().getFirst().id();
        int full = camp.port.energyStored();
        camp.check(HaulPlanner.idleWright(server, StorageLedger.get(server), camp.level, camp.port) != null, "It is not free at first");
        camp.start();
        BuildJob job = BuildJob.shape(camp.id, UUID.randomUUID(), camp.level.dimension(), camp.at.pos().above(9), camp.at.pos().above(9));
        helper.startSequence()
                .thenWaitUntil(() -> camp.check(SurveyFleet.out(server, unit), "Not out"))
                .thenExecute(() -> {
                    camp.check(HaulPlanner.idleWright(server, StorageLedger.get(server), camp.level, camp.port) == null, "A haul takes a wright that is on a survey");
                    job.setCrewUnits(List.of(unit));
                    SchematicLibrary.get(server).addJob(job);
                })
                .thenWaitUntil(() -> camp.check(!SurveyFleet.out(server, unit), "The survey keeps the wright"))
                .thenExecute(() -> {
                    camp.check(camp.job().left().size() == 9 && camp.state() == State.NO_WRIGHT && camp.port.energyStored() == full, "It lost a chunk");
                    SchematicLibrary.get(server).removeJob(job);
                })
                .thenWaitUntil(() -> camp.check(SurveyFleet.out(server, unit), "It does not go on after the build"))
                .thenExecute(camp::over)
                .thenSucceed();
    }

    @GameTest(template = "test_empty", timeoutTicks = 400)
    public static void whoGoesIsUpToThePlayer(GameTestHelper helper) {
        Camp camp = new Camp(helper, 8, 3);
        var server = camp.level.getServer();
        UUID never = camp.port.swarm().units().get(0).id();
        UUID only = camp.port.swarm().units().get(1).id();
        CrewBook.get(server).choose(camp.id, JobType.SURVEY, new CrewChoice(CrewChoice.Mode.EVERYONE, Set.of(), Set.of(never), false));
        camp.start();
        Set<UUID> seen = new HashSet<>();
        helper.onEachTick(() -> camp.port.swarm().units().stream().map(Swarm.Unit::id).filter(id -> SurveyFleet.out(server, id)).forEach(seen::add));
        // How soon they leave is up to when the land is awake. Who leaves is not.
        helper.startSequence()
                .thenWaitUntil(() -> camp.check(seen.size() >= 2, "Out so far: " + seen.size()))
                .thenIdle(20)
                .thenExecute(() -> {
                    camp.check(seen.size() == 2 && !seen.contains(never), "One that never goes went");
                    SurveyFleet.stop(server, camp.at);
                    CrewBook.get(server).answer(camp.player, JobType.SURVEY, new CrewChoice(CrewChoice.Mode.ONLY, Set.of(only), Set.of(), false));
                    camp.start();
                    seen.clear();
                })
                .thenWaitUntil(() -> camp.check(!seen.isEmpty(), "Nobody goes"))
                .thenIdle(20)
                .thenExecute(() -> {
                    camp.check(seen.equals(Set.of(only)), "The answer did not count: " + seen.size());
                    camp.over();
                })
                .thenSucceed();
    }

    @GameTest(template = "test_empty", timeoutTicks = 600)
    public static void aBrokenPortEndsItsSurvey(GameTestHelper helper) {
        Camp camp = new Camp(helper, 9, 2);
        var server = camp.level.getServer();
        camp.start();
        helper.startSequence()
                .thenWaitUntil(() -> camp.check(SurveyFleet.inAir(camp.job()).size() == 2, "Not out: " + SurveyFleet.inAir(camp.job()).size() + ", " + camp.state()))
                .thenExecute(() -> camp.level.removeBlock(camp.at.pos(), false))
                .thenIdle(5)
                .thenExecute(() -> {
                    camp.check(camp.job() == null && camp.state() == State.NONE, "The survey goes on");
                    camp.check(SurveyFleet.flyers(server, camp.id).isEmpty(), "Its wrights still fly");
                    camp.over();
                })
                .thenSucceed();
    }

    /** With the module fitted and its recipe in the game. */
    @GameTest(template = "test_empty")
    public static void theModuleHasItsPlaceAndItsRecipe(GameTestHelper helper) {
        var module = ModItems.SURVEY_MODULE.get();
        helper.assertTrue(module.kind().slot() == ModuleSlot.MINING && module.kind().research() == ResearchNode.SURVEY && module.kind().digs() == null, "It is another kind");
        var recipes = helper.getLevel().getRecipeManager().getRecipes().stream().filter(each -> each.value().getResultItem(helper.getLevel().registryAccess()).is(module)).toList();
        helper.assertTrue(!recipes.isEmpty() && recipes.stream().anyMatch(each -> each.value().getIngredients().stream().anyMatch(need -> need.test(new ItemStack(ModItems.PLATINGS.get(2).get())))), "No recipe with Gold Plating");
        helper.assertTrue(Map.of(1, 400, 2, 280, 3, 200, 4, 120, 5, 80).entrySet().stream().allMatch(each -> WrightsConfig.surveyTicks(each.getKey()) == each.getValue()), "Other times");
        helper.succeed();
    }
}
