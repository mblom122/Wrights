package com.wrights.job;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.platform.Ids;
import com.wrights.schematic.Schematic;
import com.wrights.schematic.SchematicLibrary;

/** Many jobs on one server: what is remembered about them is always what going through all of them would say. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsManyJobs {
    private WrightsGameTestsManyJobs() {
    }

    private static BuildJob job(UUID owner, ResourceKey<Level> dimension, BlockPos min, int x, int y, int z) {
        BuildJob job = BuildJob.paste(owner, owner, dimension, min, UUID.randomUUID(), 1);
        job.setClip(x, y, z);
        return job;
    }

    private static boolean touches(BuildJob job, ResourceKey<Level> dimension, BlockPos min, BlockPos max) {
        BlockPos one = job.min();
        BlockPos two = job.boxMax();
        return job.dimension().equals(dimension) && min.getX() <= two.getX() && max.getX() >= one.getX() && min.getY() <= two.getY() && max.getY() >= one.getY()
                && min.getZ() <= two.getZ() && max.getZ() >= one.getZ();
    }

    /** Small and huge boxes, on both sides of zero, in two worlds, and boxes that change. */
    @GameTest(template = "test_empty")
    public static void theJobsAtAPlaceAreFoundInOrder(GameTestHelper helper) {
        Random random = new Random(7);
        SchematicLibrary library = new SchematicLibrary();
        List<UUID> owners = List.of(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
        List<BuildJob> all = new ArrayList<>();
        for (int i = 0; i < 300; i++) {
            int most = i % 40 == 0 ? 2000 : i % 7 == 0 ? 200 : 12;
            all.add(job(owners.get(i % 3), i % 5 == 0 ? Level.NETHER : Level.OVERWORLD, new BlockPos(random.nextInt(400) - 200, random.nextInt(100), random.nextInt(400) - 200),
                    1 + random.nextInt(most), 1 + random.nextInt(12), 1 + random.nextInt(most)));
            library.addJob(all.getLast());
        }
        int found = 0;
        for (int i = 0; i < 400; i++) {
            if (i % 50 == 10) {
                library.removeJob(all.remove(random.nextInt(all.size())));
            } else if (i % 50 == 20) {
                all.get(random.nextInt(all.size())).setHarvestBox(new BlockPos(random.nextInt(400) - 200, 5, random.nextInt(400) - 200), 30, 30, 30);
            } else if (i % 50 == 30) {
                all.add(job(owners.get(i % 3), Level.OVERWORLD, new BlockPos(random.nextInt(400) - 200, 5, random.nextInt(400) - 200), 9, 9, 9));
                library.addJob(all.getLast());
            }
            var world = i % 4 == 0 ? Level.NETHER : Level.OVERWORLD;
            BlockPos min = new BlockPos(random.nextInt(400) - 200, random.nextInt(100), random.nextInt(400) - 200);
            BlockPos max = min.offset(random.nextInt(i % 90 == 0 ? 3000 : 70), random.nextInt(20), random.nextInt(70));
            List<BuildJob> right = all.stream().filter(job -> touches(job, world, min, max)).toList();
            List<BuildJob> near = library.jobsNear(world, min, max).stream().filter(job -> touches(job, world, min, max)).toList();
            helper.assertTrue(right.equals(near), "From " + min + " to " + max + " there are " + right.size() + " jobs, and " + near.size() + " were found, or in another order");
            found += near.size();
        }
        helper.assertTrue(found > 200, "Only " + found + " jobs were found in all");
        helper.succeed();
    }

    /** Who is busy, and how many jobs work, is known in the same tick it changes. */
    @GameTest(template = "test_empty")
    public static void aWrightIsBusyAsSoonAsItHasAJob(GameTestHelper helper) {
        SchematicLibrary library = new SchematicLibrary();
        UUID owner = UUID.randomUUID();
        UUID wright = UUID.randomUUID();
        BuildJob one = job(owner, Level.OVERWORLD, BlockPos.ZERO, 1, 1, 1);
        BuildJob two = job(owner, Level.OVERWORLD, BlockPos.ZERO, 1, 1, 1);
        BuildJob other = job(UUID.randomUUID(), Level.OVERWORLD, BlockPos.ZERO, 1, 1, 1);
        other.setCrewUnits(List.of(wright));
        library.addJob(one);
        library.addJob(other);
        List<BuildJob> before = library.jobsFor(owner);
        look(helper, library, owner, wright, 0, "before");
        one.setCrewUnits(List.of(wright));
        look(helper, library, owner, wright, 1, "with a job", one);
        library.addJob(two);
        two.setCrewUnits(List.of(UUID.randomUUID(), wright));
        look(helper, library, owner, wright, 2, "with two", one, two);
        helper.assertTrue(before.equals(List.of(one)) && library.jobsFor(owner).equals(List.of(one, two)), "The list of jobs is wrong");
        one.clearAssigned();
        look(helper, library, owner, wright, 1, "off the first", two);
        one.setDroneId(UUID.randomUUID());
        look(helper, library, owner, wright, 2, "with one that flies alone", two);
        one.setDroneId(null);
        two.markFinished(1, false);
        look(helper, library, owner, wright, 0, "after the second ended");
        two.restart();
        two.setCrew(List.of(1), 1, 1, 1);
        two.setCrewUnits(List.of(wright));
        look(helper, library, owner, wright, 1, "after it began again", two);
        library.removeJob(two);
        look(helper, library, owner, wright, 0, "after it was removed");
        helper.assertTrue(library.jobsFor(owner).equals(List.of(one)), "The removed job is on the list");
        helper.succeed();
    }

    private static void look(GameTestHelper helper, SchematicLibrary library, UUID owner, UUID wright, int working, String when, BuildJob... jobs) {
        helper.assertTrue(library.jobsWith(owner, wright).equals(List.of(jobs)), when + " it is on " + library.jobsWith(owner, wright).size() + " jobs");
        helper.assertTrue(library.workingJobCount(owner) == working, when + " " + library.workingJobCount(owner) + " jobs work");
    }

    /** Two stone blocks beside the port, which has one wright, power and an empty barrel. */
    private static final class Site {
        final GameTestHelper helper;
        final ServerLevel level;
        final ServerPlayer player;
        final WrightportBlockEntity port;
        final Container barrel;
        final BuildJob job;
        final BlockPos first;

        Site(GameTestHelper helper) {
            this.helper = helper;
            level = helper.getLevel();
            player = WrightsGameTestsStorage.player(helper, "Waiter");
            port = WrightsGameTestsStorage.port(helper, player);
            barrel = WrightsGameTestsStorage.barrel(helper, new BlockPos(2, 1, 0));
            port.setSupplyChest(helper.absolutePos(new BlockPos(2, 1, 0)));
            port.setSwarm(port.swarm().addUnit());
            port.energyStorage().loadAmount(100_000);
            first = helper.absolutePos(new BlockPos(1, 1, 2));
            Schematic plan = new Schematic(UUID.randomUUID(), "Two stones", 2, 1, 1, List.of(
                    new Schematic.Entry((short) 0, (short) 0, (short) 0, Blocks.STONE.defaultBlockState(), false),
                    new Schematic.Entry((short) 1, (short) 0, (short) 0, Blocks.STONE.defaultBlockState(), false)),
                    first, first.east(), Ids.of(level.dimension()).toString());
            library().putSchematic(plan);
            job = BuildJob.paste(player.getUUID(), player.getUUID(), level.dimension(), first, plan.id(), 2);
            job.setClip(2, 1, 1);
            job.setBlueprintName("Two stones");
            job.setCrewQuota(1);
            job.setQueued(true);
            library().addJob(job);
        }

        SchematicLibrary library() {
            return SchematicLibrary.get(level.getServer());
        }

        void tick() {
            WrightsGameTestsMeasure.online(player, true);
            try {
                if (!job.finished()) {
                    JobManager.tickPaste(level.getServer(), library(), job);
                }
            } finally {
                WrightsGameTestsMeasure.online(player, false);
            }
        }
    }

    /** What it lacks is only looked up now and then, but the chests are looked at every tick. */
    @GameTest(template = "test_empty", timeoutTicks = 200)
    public static void aBuildThatWaitsForBlocksStartsWhenTheyCome(GameTestHelper helper) {
        Site site = new Site(helper);
        helper.onEachTick(() -> {
            site.tick();
            if (helper.getTick() < 31) {
                helper.assertTrue(!site.job.holdsWrights() && site.job.waitKind() == BuildJob.WAIT_ITEMS, "Without stone it does not wait for items: " + site.job.waitKind());
                if (helper.getTick() == 30) {
                    site.barrel.setItem(0, new ItemStack(Items.STONE, 2));
                }
            } else if (helper.getTick() == 31) {
                helper.assertTrue(site.job.holdsWrights(), "The stone is there, and nobody went");
                DroneFleet.discardDrone(site.level.getServer(), site.job);
                site.library().removeJob(site.job);
                helper.succeed();
            }
        });
    }

    /** Somebody builds it by hand: it ends by itself within the time one look is used for. */
    @GameTest(template = "test_empty", timeoutTicks = 200)
    public static void aBuildThatWaitsEndsWhenSomebodyElseBuiltIt(GameTestHelper helper) {
        Site site = new Site(helper);
        helper.onEachTick(() -> {
            site.tick();
            if (helper.getTick() == 10) {
                helper.assertTrue(!site.job.finished(), "It ended before it was built");
                site.level.setBlockAndUpdate(site.first, Blocks.STONE.defaultBlockState());
                site.level.setBlockAndUpdate(site.first.east(), Blocks.STONE.defaultBlockState());
            } else if (helper.getTick() > 10 && site.job.finished()) {
                site.library().removeJob(site.job);
                helper.succeed();
            } else {
                helper.assertTrue(helper.getTick() < 32, "It still waits a second after it was built");
            }
        });
    }

    /** A queue of any length has every job looked at in the same tick, and never waits longer than a second for it. */
    @GameTest(template = "test_empty")
    public static void aLongQueueLooksLessOften(GameTestHelper helper) {
        UUID owner = UUID.randomUUID();
        int[][] counts = {{0, 100}, {1, 100}, {25, 100}, {26, 50}, {100, 25}, {200, 12}, {500, 5}, {5000, 5}};
        for (int[] count : counts) {
            int looks = 0;
            int last = -1;
            for (int tick = 0; tick < 100; tick++) {
                if (JobManager.queueLooks(tick, owner, count[0])) {
                    helper.assertTrue(tick - last <= 20, count[0] + " jobs waited " + (tick - last) + " ticks");
                    last = tick;
                    looks++;
                }
            }
            helper.assertTrue(looks >= count[1] && looks <= count[1] + 1, count[0] + " jobs looked " + looks + " times in 100 ticks");
        }
        helper.succeed();
    }

    /** Sixty builds wait for the same stone. When there is enough for one, the first in the queue gets it. */
    @GameTest(template = "test_empty", timeoutTicks = 200)
    public static void theFirstOfALongQueueGoesFirst(GameTestHelper helper) {
        Site site = new Site(helper);
        List<BuildJob> all = new ArrayList<>(List.of(site.job));
        for (int i = 1; i < 60; i++) {
            BuildJob next = BuildJob.paste(site.player.getUUID(), site.player.getUUID(), site.level.dimension(), site.first.above(i), site.job.schematicId(), 2);
            next.setClip(2, 1, 1);
            next.setBlueprintName("Two stones");
            next.setCrewQuota(1);
            next.setQueued(true);
            site.library().addJob(next);
            all.add(next);
        }
        helper.onEachTick(() -> {
            WrightsGameTestsMeasure.online(site.player, true);
            try {
                JobManager.tick(site.level.getServer());
            } finally {
                WrightsGameTestsMeasure.online(site.player, false);
            }
            if (helper.getTick() == 20) {
                helper.assertTrue(all.stream().noneMatch(BuildJob::holdsWrights) && all.stream().allMatch(job -> job.waitKind() == BuildJob.WAIT_ITEMS), "They do not all wait for stone");
                site.barrel.setItem(0, new ItemStack(Items.STONE, 2));
            }
            if (helper.getTick() > 20 && all.stream().anyMatch(BuildJob::holdsWrights)) {
                helper.assertTrue(site.job.holdsWrights() && all.stream().filter(BuildJob::holdsWrights).count() == 1, "Another build went first");
                DroneFleet.discardDrone(site.level.getServer(), site.job);
                all.forEach(site.library()::removeJob);
                helper.succeed();
            } else {
                helper.assertTrue(helper.getTick() < 26, "The stone is there, and nobody went");
            }
        });
    }

    /** Nobody can see what stands in chunks that are not loaded, but the blocks for them are known to be missing. */
    @GameTest(template = "test_empty")
    public static void aBuildInUnloadedChunksWaitsForItsBlocks(GameTestHelper helper) {
        Site site = new Site(helper);
        // Where no other test has been.
        BlockPos away = site.first.offset(-61_000, 0, 37_000);
        helper.assertTrue(!site.level.isLoaded(away), "The chunk is loaded");
        Schematic plan = site.library().schematic(site.job.schematicId()).orElseThrow();
        BuildJob far = BuildJob.paste(site.player.getUUID(), site.player.getUUID(), site.level.dimension(), away, plan.id(), 2);
        DroneFleet.Owed owed = DroneFleet.owed(site.level, plan, far);
        BlockPos home = site.port.getBlockPos();
        helper.assertTrue(!owed.idle() && !owed.allows(site.player, site.level, far, home), "A wright would leave without any stone");
        site.barrel.setItem(0, new ItemStack(Items.STONE, 1));
        helper.assertTrue(owed.allows(site.player, site.level, far, home), "With stone it does not leave");
        far.setMining(true);
        site.barrel.setItem(0, ItemStack.EMPTY);
        helper.assertTrue(DroneFleet.owed(site.level, plan, far).allows(site.player, site.level, far, home), "Digging needs no stone");
        site.library().removeJob(site.job);
        helper.succeed();
    }
}
