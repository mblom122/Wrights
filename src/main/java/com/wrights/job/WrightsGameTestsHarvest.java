package com.wrights.job;

import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.AmethystClusterBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.blueprint.MineLaunch;
import com.wrights.crew.JobType;
import com.wrights.dig.DigMode;
import com.wrights.drone.Swarm;
import com.wrights.item.ModItems;
import com.wrights.item.WrightItem;
import com.wrights.network.BlueprintPayloads;
import com.wrights.platform.Entities;
import com.wrights.platform.Ids;
import com.wrights.platform.Players;
import com.wrights.research.ResearchLedger;
import com.wrights.research.ResearchNode;
import com.wrights.schematic.Schematic;
import com.wrights.schematic.SchematicLibrary;
import com.wrights.util.KeptBlocks;

/** Harvest crystals: only what is full-grown, again and again, and nothing is lost on the way. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsHarvest {
    private WrightsGameTestsHarvest() {
    }

    /** A budding block high over the test's floor, a port with a chest and power, and a player who has done the research. */
    private static final class Site {
        private static final java.util.concurrent.atomic.AtomicInteger SITES = new java.util.concurrent.atomic.AtomicInteger();
        private static final java.util.Set<String> TAKEN = new java.util.HashSet<>();
        private final GameTestHelper helper;
        private final ServerLevel level;
        private final ServerPlayer player;
        private final SchematicLibrary library;
        private final BlockPos bud;
        private final ChestBlockEntity chest;
        private final WrightportBlockEntity port;
        private int mostWrights;

        Site(GameTestHelper helper) {
            this.helper = helper;
            level = helper.getLevel();
            // Only what a test has grown is there.
            WrightsGameTestsHelp.growth(level, 0);
            library = SchematicLibrary.get(level.getServer());
            // Everything in the middle of one chunk, which the test keeps awake. Tests beside each other can get the same
            // chunk, so each has a height of its own.
            BlockPos corner = helper.absolutePos(BlockPos.ZERO).above(height(helper.absolutePos(BlockPos.ZERO)));
            bud = new BlockPos((corner.getX() & ~15) + 5, corner.getY(), (corner.getZ() & ~15) + 5);
            level.getChunkAt(bud);
            player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "Harvester"));
            Entities.put(player, bud.getX() + 0.5, bud.getY(), bud.getZ() + 4.5);
            Players.items(player.getInventory()).set(Players.slot(player.getInventory()), new ItemStack(ModItems.CONTROLLER.get()));
            var ledger = ResearchLedger.get(level.getServer());
            for (ResearchNode node : List.of(ResearchNode.MINING, ResearchNode.KEEP_BLOCKS, ResearchNode.HARVEST)) {
                ledger.finish(player.getUUID(), node);
            }
            BlockPos home = bud.offset(4, 0, 4);
            level.setBlockAndUpdate(home, ModBlocks.WRIGHTPORT.get().defaultBlockState());
            level.setBlockAndUpdate(home.east(2), Blocks.CHEST.defaultBlockState());
            chest = (ChestBlockEntity) level.getBlockEntity(home.east(2));
            chest.clearContent();
            port = (WrightportBlockEntity) level.getBlockEntity(home);
            port.assignOwner(player.getUUID(), "Harvester");
            port.setSupplyChest(chest.getBlockPos());
            port.refundEnergy(100_000);
            port.setSwarm(Swarm.EMPTY.addWright(WrightItem.tierStack(1), null).addWright(WrightItem.tierStack(1), null));
            level.setBlockAndUpdate(bud, Blocks.BUDDING_AMETHYST.defaultBlockState());
            for (Direction side : Direction.values()) {
                level.setBlockAndUpdate(bud.relative(side), Blocks.AIR.defaultBlockState());
            }
        }

        /** The next height, or the one after it when another test has had that one in this chunk. */
        private static int height(BlockPos corner) {
            int next = SITES.getAndIncrement();
            for (int i = 0; i < 15 && !TAKEN.add((corner.getX() >> 4) + " " + (corner.getZ() >> 4) + " " + next % 15); i++) {
                next = SITES.getAndIncrement();
            }
            return 40 + next % 15 * 20;
        }

        void grow(Direction side, Block crystal) {
            level.setBlockAndUpdate(bud.relative(side), crystal.defaultBlockState().setValue(AmethystClusterBlock.FACING, side));
        }

        boolean is(Direction side, Block block) {
            return level.getBlockState(bud.relative(side)).is(block);
        }

        void start(BlockPos min, BlockPos max) {
            HarvestJobs.start(player, new BlueprintPayloads.HarvestArea(min, max, DigMode.VOID, 0, false));
        }

        BuildJob start() {
            start(bud.offset(-2, -2, -2), bud.offset(2, 2, 2));
            check(jobs().size() == 1, "The harvest did not start");
            return jobs().getFirst();
        }

        /** An empty blueprint for a job that is made by hand. */
        UUID blank() {
            Schematic none = new Schematic(UUID.randomUUID(), MineLaunch.TITLE_HARVEST, 3, 3, 3, List.of(), bud, bud.offset(2, 2, 2), Ids.of(level.dimension()).toString(), 0, 0, 0, true);
            library.putSchematic(none);
            return none.id();
        }

        List<BuildJob> jobs() {
            return library.jobsFor(player.getUUID()).stream().filter(each -> !each.finished()).toList();
        }

        void tick() {
            WrightsGameTestsMeasure.online(player, true);
            try {
                for (BuildJob job : jobs()) {
                    JobManager.tickPaste(level.getServer(), library, job);
                    mostWrights = Math.max(mostWrights, job.crewUnits().size());
                }
            } finally {
                WrightsGameTestsMeasure.online(player, false);
            }
        }

        void each(Runnable look) {
            helper.onEachTick(() -> {
                tick();
                look.run();
            });
        }

        /** Does each step once it can: the wait before it, then what it does. */
        void steps(Object... steps) {
            int[] at = {0};
            each(() -> {
                if (at[0] < steps.length && ((BooleanSupplier) steps[at[0]]).getAsBoolean()) {
                    ((Runnable) steps[at[0] + 1]).run();
                    at[0] += 2;
                    if (at[0] == steps.length) {
                        check(level.getBlockState(bud).is(Blocks.BUDDING_AMETHYST), "The block they grow on is gone");
                        jobs().forEach(job -> JobManager.stop(player, job));
                        helper.succeed();
                    }
                }
            });
        }

        int shards() {
            return chest.countItem(Items.AMETHYST_SHARD) + player.getInventory().countItem(Items.AMETHYST_SHARD);
        }

        void fill(boolean full) {
            for (int i = 0; i < chest.getContainerSize(); i++) {
                chest.setItem(i, full ? new ItemStack(Items.DIRT, 64) : ItemStack.EMPTY);
            }
            var items = Players.items(player.getInventory());
            for (int i = 0; i < items.size(); i++) {
                if (i != Players.slot(player.getInventory())) {
                    items.set(i, full ? new ItemStack(Items.DIRT, 64) : ItemStack.EMPTY);
                }
            }
        }

        /** No crystal and no shard lies here. A test beside this one may let something else fall past, also a wright. */
        boolean nothingOnTheGround() {
            List<ItemStack> lost = level.getEntitiesOfClass(ItemEntity.class, new AABB(bud).inflate(8)).stream().map(ItemEntity::getItem)
                    .filter(stack -> net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath().contains("amethyst")).toList();
            check(lost.isEmpty(), "On the ground: " + lost);
            return true;
        }

        void check(boolean ok, String otherwise) {
            helper.assertTrue(ok, otherwise);
        }
    }

    private static BooleanSupplier when(BooleanSupplier ready) {
        return ready;
    }

    private static Runnable then(Runnable run) {
        return run;
    }

    /** Only the full-grown one goes, the job rests without wrights, and it takes the next when that has grown. */
    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void onlyTheGrownCrystalGoesAndTheNextOneLater(GameTestHelper helper) {
        Site site = new Site(helper);
        site.grow(Direction.UP, Blocks.AMETHYST_CLUSTER);
        site.grow(Direction.NORTH, Blocks.LARGE_AMETHYST_BUD);
        site.grow(Direction.EAST, Blocks.SMALL_AMETHYST_BUD);
        BuildJob job = site.start();
        site.check(job.resting() && CrewRoster.typeOf(site.library, job) == JobType.HARVEST, "It is no harvest");
        site.steps(when(() -> job.resting() && job.harvested() == 1), then(() -> {
            site.check(site.is(Direction.UP, Blocks.AIR), "The crystal still stands");
            site.check(site.is(Direction.NORTH, Blocks.LARGE_AMETHYST_BUD) && site.is(Direction.EAST, Blocks.SMALL_AMETHYST_BUD), "A bud was taken");
            site.check(site.shards() == 4 && site.nothingOnTheGround(), site.shards() + " shards");
            site.check(!job.hasCrew() && !job.finished(), "It holds wrights while it waits");
            site.check(CrewRoster.waitingText(site.player, site.library, job) == null, "It looks for wrights with nothing to take");
            site.grow(Direction.NORTH, Blocks.AMETHYST_CLUSTER);
        }), when(() -> job.hasCrew()), then(() -> {
            // Nobody asked it to look: it sees the crystal by itself within about a second.
            site.check(site.mostWrights == 1, site.mostWrights + " wrights for one crystal");
        }), when(() -> job.resting() && job.harvested() == 2), then(() ->
                site.check(site.is(Direction.NORTH, Blocks.AIR) && site.is(Direction.EAST, Blocks.SMALL_AMETHYST_BUD) && site.shards() == 8, site.shards() + " shards")));
    }

    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void aFullStorageMakesTheHarvestWait(GameTestHelper helper) {
        Site site = new Site(helper);
        site.grow(Direction.UP, Blocks.AMETHYST_CLUSTER);
        site.fill(true);
        BuildJob job = site.start();
        site.steps(when(() -> job.waitKind() == BuildJob.WAIT_CHEST_FULL), then(() -> {
            site.check(job.waitKind() == BuildJob.WAIT_CHEST_FULL, "It does not say that it is full");
            site.check(site.nothingOnTheGround(), "Something fell out");
            site.fill(false);
        }), when(() -> job.resting() && job.harvested() == 1), then(() ->
                site.check(site.shards() == 4 && site.nothingOnTheGround(), site.shards() + " shards")));
    }

    /** The last room goes while the crystal is on its way: the job keeps it, also through a restart, until there is room. */
    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void whatThereIsNoRoomForStaysWithTheJob(GameTestHelper helper) {
        Site site = new Site(helper);
        BuildJob job = site.start();
        site.fill(true);
        HarvestJobs.store(site.level, site.player, job, null, List.of(new ItemStack(Items.AMETHYST_SHARD, 4)));
        site.check(site.shards() == 0 && site.nothingOnTheGround(), "It found room where there is none");
        var access = site.level.registryAccess();
        BuildJob loaded = BuildJob.load(job.save(access), Ids.lookup(BuiltInRegistries.BLOCK), access);
        site.check(loaded.harvestHeld().size() == 1 && loaded.harvestHeld().getFirst().getCount() == 4, "The shards were not saved");
        site.steps(when(() -> job.waitKind() == BuildJob.WAIT_FULL), then(() -> site.fill(false)),
                when(() -> job.harvestHeld().isEmpty()), then(() -> site.check(site.shards() == 4, site.shards() + " shards")),
                when(job::resting), then(() -> {
                    site.fill(true);
                    HarvestJobs.store(site.level, site.player, job, null, List.of(new ItemStack(Items.AMETHYST_SHARD, 4)));
                    site.fill(false);
                    JobManager.stop(site.player, job);
                    site.check(job.finished() && site.shards() == 4 && job.harvestHeld().isEmpty(), "Stop did not give the shards back");
                }));
    }

    /** What is saved is a harvest that looks at once, with the wrights and the count it had. */
    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void aHarvestGoesOnAfterARestart(GameTestHelper helper) {
        Site site = new Site(helper);
        site.grow(Direction.UP, Blocks.AMETHYST_CLUSTER);
        BuildJob before = site.start();
        BuildJob[] after = {null};
        site.steps(when(() -> before.resting() && before.harvested() == 1), then(() -> {
            var access = site.level.registryAccess();
            before.setHarvestCrew(1);
            after[0] = BuildJob.load(before.save(access), Ids.lookup(BuiltInRegistries.BLOCK), access);
            site.check(after[0].resting() && after[0].harvested() == 1 && after[0].harvestCrew() == 1 && after[0].digMode() == DigMode.KEEP, "It is not the same");
            site.library.removeJob(before);
            site.library.putSchematic(new Schematic(before.schematicId(), MineLaunch.TITLE_HARVEST, 5, 5, 5, List.of(), before.min(), before.min().offset(4, 4, 4),
                    Ids.of(site.level.dimension()).toString(), 0, 0, 0, true));
            site.library.addJob(after[0]);
            site.grow(Direction.SOUTH, Blocks.AMETHYST_CLUSTER);
        }), when(() -> after[0].hasCrew()), then(() -> {
            // In the middle of the work too.
            var access = site.level.registryAccess();
            BuildJob working = BuildJob.load(after[0].save(access), Ids.lookup(BuiltInRegistries.BLOCK), access);
            site.check(working.harvests() && !working.resting() && working.total() == 1 && working.crewUnits().size() == 1, "The work was lost");
        }), when(() -> after[0].resting() && after[0].harvested() == 2), then(() -> site.check(site.shards() == 8, site.shards() + " shards")));
    }

    /** A place that is not loaded is left as it is, and nothing loads it. */
    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void aPlaceThatIsNotLoadedWaits(GameTestHelper helper) {
        Site site = new Site(helper);
        BuildJob job = site.start();
        BlockPos far = site.bud.offset(100_000, 0, 0);
        BooleanSupplier asleep = () -> site.level.getChunkSource().getChunkNow(far.getX() >> 4, far.getZ() >> 4) == null;
        site.check(asleep.getAsBoolean(), "The place is loaded");
        site.check(HarvestJobs.find(site.level, far, far.offset(20, 5, 20), HarvestJobs.CLUSTERS).isEmpty() && asleep.getAsBoolean(), "Looking loaded the place");
        BuildJob there = BuildJob.paste(site.player.getUUID(), site.player.getUUID(), site.level.dimension(), far, job.schematicId(), 1);
        there.setMining(true);
        there.setBlueprintName(MineLaunch.TITLE_HARVEST);
        var entry = new Schematic.Entry((short) 0, (short) 0, (short) 0, Blocks.AMETHYST_CLUSTER.defaultBlockState(), false);
        site.check(WorkPicker.satisfied(site.level, there, entry) && asleep.getAsBoolean(), "The wrights would wait there");
        there.setBlueprintName("Mine - Quarry");
        site.check(!WorkPicker.satisfied(site.level, there, entry), "A quarry skips it");
        helper.succeed();
    }

    /** Both cover the crystal. One takes it, nobody waits for the other, and both go on. */
    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void twoAreasThatOverlapDoNotStopEachOther(GameTestHelper helper) {
        Site site = new Site(helper);
        site.grow(Direction.UP, Blocks.AMETHYST_CLUSTER);
        site.grow(Direction.DOWN, Blocks.AMETHYST_CLUSTER);
        site.start();
        site.start(site.bud.offset(-1, -1, -1), site.bud.offset(1, 1, 1));
        site.check(site.jobs().size() == 1, "The same place twice");
        // One that sends its shards elsewhere is a job of its own.
        com.wrights.blueprint.BlueprintSessions.get(site.player).setSupply(site.chest.getBlockPos(), site.level.dimension());
        site.start(site.bud.offset(-3, -1, -1), site.bud.offset(1, 1, 1));
        com.wrights.blueprint.BlueprintSessions.get(site.player).setSupply(null, null);
        site.check(site.jobs().size() == 2, "The second did not start");
        List<BuildJob> both = site.jobs();
        site.steps(when(() -> site.is(Direction.UP, Blocks.AIR) && site.is(Direction.DOWN, Blocks.AIR) && both.stream().allMatch(BuildJob::resting)), then(() -> {
            site.check(site.shards() == 8 && both.stream().mapToInt(BuildJob::harvested).sum() == 2, site.shards() + " shards");
            site.check(both.stream().noneMatch(job -> job.finished() || job.paused()), "One of them stopped");
        }));
    }

    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void aCrystalThePlayerTookIsLeftOut(GameTestHelper helper) {
        Site site = new Site(helper);
        site.grow(Direction.UP, Blocks.AMETHYST_CLUSTER);
        BuildJob job = site.start();
        site.steps(when(job::hasCrew), then(() -> {
            site.check(site.is(Direction.UP, Blocks.AMETHYST_CLUSTER), "It was too fast for the test");
            site.level.setBlockAndUpdate(site.bud.above(), Blocks.AIR.defaultBlockState());
        }), when(job::resting), then(() -> site.check(site.shards() == 0 && job.harvested() == 0 && !job.finished(), site.shards() + " shards")));
    }

    /** A place with nothing that grows is refused, and what crystals grow on is never dug. */
    @GameTest(template = "test_empty")
    public static void itOnlyStartsWhereCrystalsGrow(GameTestHelper helper) {
        Site site = new Site(helper);
        site.start(site.bud.above(3), site.bud.above(5));
        site.check(site.jobs().isEmpty(), "It started in the air");
        site.start(site.bud, site.bud.offset(HarvestJobs.MAX_SPAN, 0, 0));
        site.check(site.jobs().isEmpty(), "It started over too large an area");
        site.start();
        site.check(KeptBlocks.fromDigging(site.level, site.bud), "Budding amethyst can be dug");
        for (Block block : BuiltInRegistries.BLOCK) {
            var state = block.defaultBlockState();
            site.check(!state.is(HarvestJobs.CLUSTERS) || !state.is(HarvestJobs.BUDS), block + " is both");
        }
        BuiltInRegistries.BLOCK.getOptional(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("ae2", "quartz_cluster"))
                .ifPresent(certus -> site.check(certus.defaultBlockState().is(HarvestJobs.CLUSTERS), "AE2's grown crystal is not harvested"));
        BuiltInRegistries.BLOCK.getOptional(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("ae2", "large_quartz_bud"))
                .ifPresent(certus -> site.check(!certus.defaultBlockState().is(HarvestJobs.CLUSTERS), "AE2's bud counts as grown"));
        site.check(!Blocks.LARGE_AMETHYST_BUD.defaultBlockState().is(HarvestJobs.CLUSTERS), "A bud counts as grown");
        JobManager.stop(site.player, site.jobs().getFirst());
        helper.succeed();
    }

    /** One click on one block after the other: one job that looks after them all, and only them. */
    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void blocksPickedOneByOneBecomeOneJob(GameTestHelper helper) {
        Site site = new Site(helper);
        BlockPos second = site.bud.offset(3, 0, 0);
        BlockPos notPicked = site.bud.offset(0, 3, 0);
        BlockPos far = site.bud.offset(0, 12, 0);
        for (BlockPos pos : List.of(second, notPicked, far)) {
            site.level.setBlockAndUpdate(pos, Blocks.BUDDING_AMETHYST.defaultBlockState());
        }
        site.start(site.bud, site.bud);
        site.start(second, second);
        site.check(site.jobs().size() == 1, "Two blocks close together became " + site.jobs().size() + " jobs");
        BuildJob job = site.jobs().getFirst();
        site.check(job.harvestAreas().size() == 2 && HarvestJobs.growing(site.level, job) == 2, "It does not look after both");
        site.start(second, second);
        site.check(job.harvestAreas().size() == 2, "The same block twice");
        site.start(far, far);
        site.check(site.jobs().size() == 2, "One far away did not become a job of its own");
        site.jobs().stream().filter(each -> each != job).forEach(each -> JobManager.stop(site.player, each));
        var access = site.level.registryAccess();
        site.check(BuildJob.load(job.save(access), Ids.lookup(BuiltInRegistries.BLOCK), access).harvestAreas().size() == 2, "The blocks were not saved");
        var up = Blocks.AMETHYST_CLUSTER.defaultBlockState();
        site.grow(Direction.UP, Blocks.AMETHYST_CLUSTER);
        site.level.setBlockAndUpdate(second.above(), up);
        site.level.setBlockAndUpdate(notPicked.above(), up);
        site.steps(when(() -> job.resting() && job.harvested() == 2), then(() -> {
            site.check(site.is(Direction.UP, Blocks.AIR) && site.level.getBlockState(second.above()).isAir(), "One was left");
            site.check(site.level.getBlockState(notPicked.above()).is(Blocks.AMETHYST_CLUSTER), "It took from a block nobody picked");
        }));
    }

    /** A block that is picked while the wrights are at work is looked after too, and the work goes on. */
    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void aBlockCanJoinWhileTheyWork(GameTestHelper helper) {
        Site site = new Site(helper);
        site.grow(Direction.UP, Blocks.AMETHYST_CLUSTER);
        BlockPos second = site.bud.offset(-4, 0, 0);
        site.level.setBlockAndUpdate(second, Blocks.BUDDING_AMETHYST.defaultBlockState());
        site.level.setBlockAndUpdate(second.above(), Blocks.AMETHYST_CLUSTER.defaultBlockState());
        site.start(site.bud, site.bud);
        BuildJob job = site.jobs().getFirst();
        site.steps(when(job::hasCrew), then(() -> {
            site.start(second, second);
            site.check(site.jobs().size() == 1 && job.harvestAreas().size() == 2, "It did not join");
        }), when(() -> job.resting() && job.harvested() == 2), then(() ->
                site.check(site.is(Direction.UP, Blocks.AIR) && site.level.getBlockState(second.above()).isAir() && site.shards() == 8, site.shards() + " shards")));
    }

    /** With no wright free the crystal waits, and it is taken as soon as there is one. */
    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void aGrownCrystalWaitsForAFreeWright(GameTestHelper helper) {
        Site site = new Site(helper);
        BuildJob job = site.start();
        Swarm wrights = site.port.swarm();
        site.port.setSwarm(Swarm.EMPTY);
        site.grow(Direction.UP, Blocks.AMETHYST_CLUSTER);
        long from = site.level.getGameTime();
        site.steps(when(() -> site.level.getGameTime() > from + 100), then(() -> {
            site.check(site.is(Direction.UP, Blocks.AMETHYST_CLUSTER) && !job.finished() && !job.hasCrew(), "Somebody took it");
            site.check(CrewRoster.waitingText(site.player, site.library, job) != null, "It does not say why nobody comes");
            site.port.setSwarm(wrights);
        }), when(() -> job.resting() && job.harvested() == 1), then(() -> site.check(site.shards() == 4, site.shards() + " shards")));
    }

    /** Fifty budding blocks in five jobs: what looking costs the server, printed, and far below what anyone would notice. */
    @GameTest(template = "test_empty")
    public static void watchingALargeFarmCostsAlmostNothing(GameTestHelper helper) {
        Site site = new Site(helper);
        List<List<int[]>> farms = new java.util.ArrayList<>();
        for (int farm = 0; farm < 5; farm++) {
            List<int[]> areas = new java.util.ArrayList<>();
            for (int i = 0; i < 10; i++) {
                BlockPos pos = site.bud.offset(i % 5 * 2 - 4, 3 + farm * 3, i / 5 * 2);
                site.level.setBlockAndUpdate(pos, Blocks.BUDDING_AMETHYST.defaultBlockState());
                areas.add(new int[] {pos.getX(), pos.getY(), pos.getZ(), pos.getX(), pos.getY(), pos.getZ()});
            }
            farms.add(areas);
        }
        List<HarvestSpots> spots = farms.stream().map(farm -> new HarvestSpots()).toList();
        int rounds = 2_000;
        long looking = 0;
        long finding = 0;
        for (int round = -rounds; round < rounds; round++) {
            long start = System.nanoTime();
            int blocks = 0;
            for (int i = 0; i < farms.size(); i++) {
                blocks += spots.get(i).refresh(site.level, farms.get(i), 0);
            }
            long found = System.nanoTime();
            for (int i = 0; i < farms.size(); i++) {
                site.check(spots.get(i).grown(site.level, farms.get(i), 1, pos -> true).isEmpty(), "Something has grown");
            }
            long looked = System.nanoTime();
            site.check(blocks == 50, blocks + " blocks");
            // The first half warms up.
            if (round >= 0) {
                finding += found - start;
                looking += looked - found;
            }
        }
        double look = looking / 1000.0 / rounds;
        double find = finding / 1000.0 / rounds;
        WrightsMod.LOGGER.info("QA: harvest farm of 50 blocks in 5 jobs: a look takes {} us each second, finding the places {} us each 30 seconds", look, find);
        site.check(look < 2_000 && find < 20_000, "Looking takes " + look + " us, finding " + find + " us");
        helper.succeed();
    }

    /** While it waits it is in nobody's way: a quarry in the same place starts at once and takes the crystals too. */
    @GameTest(template = "test_empty")
    public static void aHarvestThatWaitsBlocksNoOtherWork(GameTestHelper helper) {
        Site site = new Site(helper);
        BuildJob job = site.start();
        site.tick();
        site.check(job.resting(), "It does not wait");
        site.grow(Direction.UP, Blocks.AMETHYST_CLUSTER);
        MineLaunch.mine(site.player, new BlueprintPayloads.MineArea(site.bud, site.bud.above(), BlueprintPayloads.MineArea.QUARRY, DigMode.KEEP, 0, false));
        var quarry = site.jobs().stream().filter(each -> !each.harvests()).findFirst().orElse(null);
        site.check(quarry != null && quarry.total() >= 1, "The quarry did not start");
        site.jobs().forEach(each -> JobManager.stop(site.player, each));
        helper.succeed();
    }

    /** Its only wright is taken out of the port while it picks, and put back. */
    @GameTest(template = "test_empty", timeoutTicks = 800)
    public static void aHarvestWaitsForAWrightThatWasTakenOut(GameTestHelper helper) {
        Site site = new Site(helper);
        site.port.setSwarm(Swarm.EMPTY.addWright(WrightItem.tierStack(1), null));
        site.grow(Direction.UP, Blocks.AMETHYST_CLUSTER);
        BuildJob job = site.start();
        Swarm swarm = site.port.swarm();
        int[] ticks = {0};
        helper.onEachTick(() -> {
            if (ticks[0] == 0 && !job.crewUnits().isEmpty()) {
                site.port.setSwarm(Swarm.EMPTY);
                ticks[0] = 1;
            }
            site.tick();
            if (ticks[0] > 0 && ++ticks[0] == 30) {
                site.check(!job.paused() && job.crewUnits().isEmpty(), "It is paused");
                site.port.setSwarm(swarm);
            }
        });
        helper.succeedWhen(() -> site.check(ticks[0] > 30 && !job.paused() && !site.is(Direction.UP, Blocks.AMETHYST_CLUSTER), "It does not go on: " + ticks[0] + ", queued " + job.queued() + ", paused " + job.paused()));
    }

    // ------------------------------------------------------------------ changes to a harvest that goes on

    private static void corners(Site site, BlockPos one, BlockPos other, DigMode mode) {
        HarvestJobs.start(site.player, new BlueprintPayloads.HarvestArea(one, other, mode, 0, true));
    }

    /** All that was taken is there, nobody is still on it, and nothing lies on the ground. */
    private static void whole(Site site, BuildJob job) {
        site.check(site.shards() == 4 * job.harvested() && site.nothingOnTheGround(), site.shards() + " shards for " + job.harvested() + " crystals");
        site.check(site.port.swarm().units().size() == 2 && site.library.jobsFor(site.player.getUUID()).stream().noneMatch(each -> each.finished() && each.hasCrew()), "A wright is missing or hangs");
    }

    /** The area is changed while a wright is on its way: it lets the old crystals be and takes those in the new area. */
    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void anAreaChangesWhileTheWrightsWork(GameTestHelper helper) {
        Site site = new Site(helper);
        site.grow(Direction.UP, Blocks.AMETHYST_CLUSTER);
        site.grow(Direction.DOWN, Blocks.AMETHYST_CLUSTER);
        BlockPos second = site.bud.offset(-4, 0, 0);
        site.level.setBlockAndUpdate(second, Blocks.BUDDING_AMETHYST.defaultBlockState());
        site.level.setBlockAndUpdate(second.above(), Blocks.AMETHYST_CLUSTER.defaultBlockState());
        corners(site, site.bud, site.bud, DigMode.KEEP);
        BuildJob job = site.jobs().getFirst();
        int[] before = {0, 0};
        site.steps(when(job::hasCrew), then(() -> {
            // From the high corner to the low one: the order says nothing.
            site.check(HarvestJobs.move(site.player, job.id(), second.offset(1, 1, 1), second.offset(-1, -1, -1)), "It could not be changed");
            site.check(!job.hasCrew() && job.resting(), "The wrights are still on the old area");
            site.check(job.harvestAreas().size() == 1 && job.harvestAreas().getFirst()[0] == second.getX() - 1 && job.harvestAreas().getFirst()[5] == second.getZ() + 1, "It has another area");
            before[0] = job.harvested();
            before[1] = (site.is(Direction.UP, Blocks.AMETHYST_CLUSTER) ? 1 : 0) + (site.is(Direction.DOWN, Blocks.AMETHYST_CLUSTER) ? 1 : 0);
            site.check(before[0] + before[1] == 2, "A crystal is gone");
        }), when(() -> job.resting() && site.level.getBlockState(second.above()).isAir()), then(() -> {
            site.check(job.harvested() == before[0] + 1, job.harvested() + " taken");
            site.check((site.is(Direction.UP, Blocks.AMETHYST_CLUSTER) ? 1 : 0) + (site.is(Direction.DOWN, Blocks.AMETHYST_CLUSTER) ? 1 : 0) == before[1], "It took from the old area");
            whole(site, job);
        }));
    }

    /** Two harvests, each with its own dig mode. One is changed while its wright is out, and the other keeps what it has. */
    @GameTest(template = "test_empty", timeoutTicks = 1600)
    public static void eachHarvestHasItsOwnDigMode(GameTestHelper helper) {
        Site site = new Site(helper);
        site.grow(Direction.UP, Blocks.AMETHYST_CLUSTER);
        BlockPos second = site.bud.offset(-4, 0, 0);
        site.level.setBlockAndUpdate(second, Blocks.BUDDING_AMETHYST.defaultBlockState());
        corners(site, site.bud, site.bud, DigMode.KEEP);
        corners(site, second, second, DigMode.KEEP);
        site.check(site.jobs().size() == 2, "Two areas from corner to corner are " + site.jobs().size() + " harvests");
        BuildJob job = site.jobs().stream().filter(each -> each.harvestAreas().getFirst()[0] == site.bud.getX()).findFirst().orElseThrow();
        BuildJob other = site.jobs().stream().filter(each -> each != job).findFirst().orElseThrow();
        site.check(!HarvestJobs.dig(site.player, job.id(), DigMode.SILK) && job.digMode() == DigMode.KEEP, "Silk Touch without its research");
        site.check(!HarvestJobs.dig(site.player, job.id(), DigMode.VOID) && job.digMode() == DigMode.KEEP, "It would throw the crystals away");
        site.steps(when(job::hasCrew), then(() -> {
            ResearchLedger.get(site.level.getServer()).finish(site.player.getUUID(), ResearchNode.SILK_TOUCH);
            site.check(HarvestJobs.dig(site.player, job.id(), DigMode.SILK), "The dig mode could not be changed");
            site.check(job.digMode() == DigMode.SILK && other.digMode() == DigMode.KEEP && !job.hasCrew(), "The other one changed too");
        }), when(() -> !job.resting() && CrewRoster.waitingText(site.player, site.library, job) != null), then(() -> {
            // Nobody has the module, and the harvest says so.
            site.check(site.is(Direction.UP, Blocks.AMETHYST_CLUSTER) && site.shards() == 0, "Somebody without the module took it");
            site.check(HarvestJobs.dig(site.player, job.id(), DigMode.KEEP), "It could not be changed back");
        }), when(() -> job.resting() && job.harvested() == 1), then(() -> whole(site, job)));
    }

    /** Pause, name, corners and crew live through changes and a restart. */
    @GameTest(template = "test_empty", timeoutTicks = 800)
    public static void aPausedHarvestStaysPausedWhenItChanges(GameTestHelper helper) {
        Site site = new Site(helper);
        BuildJob job = site.start();
        site.check(job.harvestName().equals("Harvest 1") && JobTitles.jobCardTitle(job, site.library).equals("Harvest 1"), "It is called " + job.harvestName());
        site.check(HarvestJobs.rename(site.player, job.id(), "  Geode  ") && job.harvestName().equals("Geode"), "It is called " + job.harvestName());
        HarvestJobs.control(site.player, List.of(job.id()), BlueprintPayloads.JobControl.PAUSE);
        site.check(HarvestJobs.crew(site.player, job.id(), 1) && job.harvestCrew() == 1 && HarvestJobs.crew(site.player, job.id(), 0) && job.harvestCrew() == 0, "The crew is " + job.harvestCrew());
        site.check(HarvestJobs.move(site.player, job.id(), site.bud, site.bud.above()) && job.paused() && job.harvestCorners(), "It is not paused any more");
        site.grow(Direction.UP, Blocks.AMETHYST_CLUSTER);
        var access = site.level.registryAccess();
        var saved = job.save(access);
        BuildJob loaded = BuildJob.load(saved, Ids.lookup(BuiltInRegistries.BLOCK), access);
        site.check(loaded.harvestName().equals("Geode") && loaded.harvestCorners() && loaded.paused() && loaded.harvestAreas().size() == 1, "It was not saved");
        // One from before harvests had names.
        saved.remove("harvestName");
        saved.remove("harvestCorners");
        BuildJob old = BuildJob.load(saved, Ids.lookup(BuiltInRegistries.BLOCK), access);
        HarvestJobs.nameOld(List.of(old));
        site.check(old.harvestName().equals("Harvest 1") && old.harvests() && !old.finished(), "An old one is called " + old.harvestName());
        long from = site.level.getGameTime();
        site.steps(when(() -> site.level.getGameTime() > from + 80), then(() -> {
            site.check(site.is(Direction.UP, Blocks.AMETHYST_CLUSTER) && !job.hasCrew(), "It works while it is paused");
            HarvestJobs.control(site.player, List.of(job.id()), BlueprintPayloads.JobControl.RESUME);
            site.check(HarvestJobs.rename(site.player, job.id(), "") && job.harvestName().equals("Harvest 1"), "Without a name it is called " + job.harvestName());
        }), when(() -> job.resting() && job.harvested() == 1), then(() -> whole(site, job)));
    }

    /** The menu of another player may ask for anything. */
    @GameTest(template = "test_empty")
    public static void onlyTheOwnerChangesAHarvest(GameTestHelper helper) {
        Site site = new Site(helper);
        BuildJob job = site.start();
        ServerPlayer other = FakePlayerFactory.get(site.level, new GameProfile(UUID.randomUUID(), "Neighbour"));
        Entities.put(other, site.player.position());
        Players.items(other.getInventory()).set(Players.slot(other.getInventory()), new ItemStack(ModItems.CONTROLLER.get()));
        for (ResearchNode node : List.of(ResearchNode.MINING, ResearchNode.KEEP_BLOCKS, ResearchNode.HARVEST)) {
            ResearchLedger.get(site.level.getServer()).finish(other.getUUID(), node);
        }
        int[] area = job.harvestAreas().getFirst().clone();
        for (ServerPlayer player : List.of(other, site.player)) {
            if (player == site.player) {
                // The owner needs the controller too.
                player.getInventory().clearContent();
            }
            HarvestJobs.rename(player, job.id(), "Mine now");
            HarvestJobs.move(player, job.id(), site.bud, site.bud);
            HarvestJobs.crew(player, job.id(), 2);
            for (int action : new int[] {BlueprintPayloads.JobControl.PAUSE, BlueprintPayloads.JobControl.REMOVE}) {
                HarvestJobs.control(player, List.of(job.id()), action);
            }
            site.check(job.harvestName().equals("Harvest 1") && java.util.Arrays.equals(area, job.harvestAreas().getFirst()) && job.harvestCrew() == 0 && !job.paused() && !job.finished()
                    && site.jobs().contains(job), Players.name(player.getGameProfile()) + " changed it");
        }
        Players.items(site.player.getInventory()).set(Players.slot(site.player.getInventory()), new ItemStack(ModItems.CONTROLLER.get()));
        JobManager.stop(site.player, job);
        helper.succeed();
    }

    /** From corner to corner: any two corners, over the edge of a chunk, not too large, and not where nothing grows. */
    @GameTest(template = "test_empty", timeoutTicks = 800)
    public static void anAreaFromCornerToCorner(GameTestHelper helper) {
        Site site = new Site(helper);
        site.grow(Direction.UP, Blocks.AMETHYST_CLUSTER);
        corners(site, site.bud.above(4), site.bud.above(6), DigMode.KEEP);
        site.check(site.jobs().isEmpty(), "It started where nothing grows");
        corners(site, site.bud, site.bud.offset(HarvestJobs.MAX_SPAN, 0, 0), DigMode.KEEP);
        corners(site, site.bud.offset(-20, -20, -20), site.bud.offset(20, 20, 20), DigMode.KEEP);
        site.check(site.jobs().isEmpty(), "It started over too large an area");
        // The budding block is six from the edge of its chunk.
        corners(site, site.bud.offset(2, 3, 2), site.bud.offset(-9, -1, -9), DigMode.KEEP);
        site.check(site.jobs().size() == 1, "It did not start");
        BuildJob job = site.jobs().getFirst();
        int[] area = job.harvestAreas().getFirst();
        site.check(area[0] == site.bud.getX() - 9 && area[4] == site.bud.getY() + 3 && job.harvestCorners(), "It has another area");
        site.check(!HarvestJobs.move(site.player, job.id(), site.bud.above(4), site.bud.above(6)) && java.util.Arrays.equals(area, job.harvestAreas().getFirst()), "It moved to where nothing grows");
        // A click beside it is a harvest of its own.
        BlockPos beside = site.bud.offset(4, 0, 0);
        site.level.setBlockAndUpdate(beside, Blocks.BUDDING_AMETHYST.defaultBlockState());
        site.start(beside, beside);
        site.check(site.jobs().size() == 2 && job.harvestAreas().size() == 1, "The corners were changed by a click beside them");
        site.steps(when(() -> job.resting() && job.harvested() == 1), then(() -> whole(site, job)));
    }

    /** Delete all while the wrights are out: they go home, and what they took is there. */
    @GameTest(template = "test_empty", timeoutTicks = 800)
    public static void deletedWhileTheWrightsWorkNothingIsLost(GameTestHelper helper) {
        Site site = new Site(helper);
        BlockPos second = site.bud.offset(-4, 0, 0);
        site.level.setBlockAndUpdate(second, Blocks.BUDDING_AMETHYST.defaultBlockState());
        corners(site, site.bud, site.bud, DigMode.KEEP);
        corners(site, second, second, DigMode.KEEP);
        for (Direction side : Direction.values()) {
            site.grow(side, Blocks.AMETHYST_CLUSTER);
        }
        List<BuildJob> both = site.jobs();
        long[] at = {0};
        site.steps(when(() -> both.stream().anyMatch(job -> job.harvested() > 0) && both.stream().anyMatch(BuildJob::hasCrew)), then(() -> {
            HarvestJobs.control(site.player, both.stream().map(BuildJob::id).toList(), BlueprintPayloads.JobControl.REMOVE);
            site.check(site.jobs().isEmpty(), "One goes on");
            at[0] = site.level.getGameTime();
        }), when(() -> site.level.getGameTime() > at[0] + 60), then(() -> {
            long stand = java.util.Arrays.stream(Direction.values()).filter(side -> site.is(side, Blocks.AMETHYST_CLUSTER)).count();
            site.check(site.shards() == 4 * (6 - stand) && site.nothingOnTheGround(), site.shards() + " shards, " + stand + " crystals stand");
            site.check(site.port.swarm().units().size() == 2, site.port.swarm().units().size() + " of 2 wrights are in the port");
            site.check(site.port.swarm().units().stream().allMatch(unit -> site.library.jobsFor(site.player.getUUID()).stream().noneMatch(job -> job.crewUnits().contains(unit.id()))), "A wright is still counted as out");
        }));
    }

    /** What a hundred harvests cost: the server each tick, the list it sends each second, and how large that is. */
    @GameTest(template = "test_empty")
    public static void aHundredHarvestsCostLittle(GameTestHelper helper) {
        Site site = new Site(helper);
        for (int i = 0; i < 100; i++) {
            BlockPos pos = site.bud.offset(i % 5 * 2 - 4, 4 + i / 25 * 3, i / 5 % 5 * 2 - 4);
            site.level.setBlockAndUpdate(pos, Blocks.BUDDING_AMETHYST.defaultBlockState());
            BuildJob job = BuildJob.paste(site.player.getUUID(), site.player.getUUID(), site.level.dimension(), pos.offset(-1, -1, -1), site.blank(), 0);
            job.setMining(true);
            job.setDigMode(DigMode.KEEP);
            job.setBlueprintName(MineLaunch.TITLE_HARVEST);
            job.setHarvestName("Harvest " + (i + 1));
            job.harvestAreas().add(new int[] {pos.getX(), pos.getY(), pos.getZ(), pos.getX(), pos.getY(), pos.getZ()});
            job.setHarvestBox(pos.offset(-1, -1, -1), 3, 3, 3);
            job.rest(0);
            site.library.addJob(job);
        }
        List<BuildJob> jobs = site.jobs().stream().filter(BuildJob::harvests).toList();
        site.check(jobs.size() >= 100, jobs.size() + " harvests");
        double[] micros = new double[3];
        WrightsGameTestsMeasure.online(site.player, true);
        try {
            for (int round = -200; round < 400; round++) {
                long start = System.nanoTime();
                jobs.forEach(job -> JobManager.tickPaste(site.level.getServer(), site.library, job));
                long ticked = System.nanoTime();
                com.wrights.network.BlueprintNetwork.syncJobs(site.player, true);
                long sent = System.nanoTime();
                com.wrights.network.BlueprintNetwork.syncJobs(site.player, false);
                long same = System.nanoTime();
                if (round >= 0) {
                    micros[0] += (ticked - start) / 400_000.0;
                    micros[1] += (sent - ticked) / 400_000.0;
                    micros[2] += (same - sent) / 400_000.0;
                }
            }
        } finally {
            WrightsGameTestsMeasure.online(site.player, false);
        }
        var buffer = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), site.level.registryAccess());
        com.wrights.network.RoutinePayloads.HarvestZones.STREAM_CODEC.encode(buffer, HarvestJobs.zones(jobs));
        int zones = buffer.writerIndex();
        site.check(com.wrights.network.RoutinePayloads.HarvestZones.STREAM_CODEC.decode(buffer).equals(HarvestJobs.zones(jobs)), "The list came out as something else");
        WrightsMod.LOGGER.info("QA: 100 harvests: a tick {} us, the list to the player {} us when sent and {} us when nothing changed, their areas {} bytes", micros[0], micros[1], micros[2], zones);
        List.copyOf(site.library.jobsFor(site.player.getUUID())).forEach(site.library::removeJob);
        site.check(micros[0] < 5_000 && micros[1] < 20_000, "It takes " + micros[0] + " us a tick and " + micros[1] + " us a list");
        helper.succeed();
    }
}
