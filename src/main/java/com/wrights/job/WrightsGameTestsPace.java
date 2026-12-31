package com.wrights.job;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.blueprint.Shapes;
import com.wrights.dig.DigMode;
import com.wrights.drone.Loadout;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightTier;
import com.wrights.item.ModItems;
import com.wrights.network.BlueprintPayloads.JobControl;
import com.wrights.platform.Chunks;
import com.wrights.platform.Ids;
import com.wrights.research.ResearchLedger;
import com.wrights.research.WorkLevels;
import com.wrights.schematic.Schematic;
import com.wrights.schematic.SchematicLibrary;
import com.wrights.platform.Entities;

/** How many blocks a wright of each tier does at a time, what research adds to that, and how fast the work goes. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsPace {
    private WrightsGameTestsPace() {
    }

    private enum Work {
        SHAPE, PASTE, VOID, KEEP;

        boolean digs() {
            return this == VOID || this == KEEP;
        }
    }

    /** One wright, or more, with a box of blocks to build or dig. All of it lies in one chunk, high over the test's own floor. */
    private static final class Site {
        private final GameTestHelper helper;
        private final ServerLevel level;
        private final ServerPlayer player;
        private final BlockPos min;
        private final int sx;
        private final int sy;
        private final int sz;
        private final int crew;
        private final WrightportBlockEntity port;
        private final ChestBlockEntity chest;
        private BuildJob job;
        private int ticks;

        Site(GameTestHelper helper, int floor, int tier, int steps, int crew, int sx, int sy, int sz) {
            this.helper = helper;
            this.level = helper.getLevel();
            this.sx = sx;
            this.sy = sy;
            this.sz = sz;
            this.crew = crew;
            var chunk = Chunks.at(helper.absolutePos(BlockPos.ZERO));
            BlockPos home = new BlockPos(chunk.getMinBlockX() + 4, helper.absolutePos(new BlockPos(0, 40 + 8 * floor, 0)).getY(), chunk.getMinBlockZ() + 2);
            this.min = home.offset(0, 0, 3);
            // An earlier test may have worked in this chunk.
            for (BlockPos pos : BlockPos.betweenClosed(chunk.getMinBlockX(), home.getY() - 1, chunk.getMinBlockZ(), chunk.getMaxBlockX(), home.getY() + 6, chunk.getMaxBlockZ())) {
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS | Block.UPDATE_KNOWN_SHAPE);
            }
            // Its chest spills what was in it.
            var room = new net.minecraft.world.phys.AABB(chunk.getMinBlockX(), home.getY() - 1, chunk.getMinBlockZ(), chunk.getMaxBlockX() + 1, home.getY() + 7, chunk.getMaxBlockZ() + 1);
            level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, room.inflate(1)).forEach(net.minecraft.world.entity.Entity::discard);
            this.player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "Pace"));
            Entities.put(player, home.getX() + 0.5, home.getY(), home.getZ() + 1.5);
            level.setBlockAndUpdate(home, ModBlocks.WRIGHTPORT.get().defaultBlockState());
            level.setBlockAndUpdate(home.east(2), Blocks.CHEST.defaultBlockState());
            port = (WrightportBlockEntity) level.getBlockEntity(home);
            chest = (ChestBlockEntity) level.getBlockEntity(home.east(2));
            port.assignOwner(player.getUUID(), "Pace");
            player.getInventory().add(new ItemStack(ModItems.CONTROLLER.get()));
            port.setSupplyChest(chest.getBlockPos());
            Swarm swarm = Swarm.EMPTY;
            for (int i = 0; i < crew; i++) {
                swarm = swarm.addUnit(new Loadout(tier, tier, tier, tier), "P" + i);
            }
            port.setSwarm(swarm);
            research(tier, steps);
        }

        void research(int tier, int steps) {
            ResearchLedger.get(level.getServer()).finish(player.getUUID(), WorkLevels.of(tier), steps);
        }

        /** @param rows what the layers are made of, from the lowest, and the last for all above it */
        Site start(Work work, Block... rows) {
            List<Schematic.Entry> entries = new ArrayList<>();
            for (int y = 0; y < sy; y++) {
                Block block = rows[Math.min(y, rows.length - 1)];
                for (int x = 0; x < sx; x++) {
                    for (int z = 0; z < sz; z++) {
                        entries.add(new Schematic.Entry((short) x, (short) y, (short) z, block.defaultBlockState(), false));
                        if (y == 0 && work.digs()) {
                            level.setBlock(min.offset(x, -1, z), Blocks.GLASS.defaultBlockState(), Block.UPDATE_CLIENTS);
                        }
                        if (work.digs()) {
                            level.setBlock(min.offset(x, y, z), block.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                        }
                    }
                }
            }
            supply();
            BlockPos max = min.offset(sx - 1, sy - 1, sz - 1);
            var schematic = new Schematic(UUID.randomUUID(), work.digs() ? "Mine - Quarry" : "Pace", sx, sy, sz, entries, min, max,
                    Ids.of(level.dimension()).toString(), 0, 0, 0, true);
            var library = SchematicLibrary.get(level.getServer());
            boolean ok = asOnline(() -> {
                if (work.digs()) {
                    return JobManager.startMine(player, schematic, min, true, work == Work.KEEP ? DigMode.KEEP : DigMode.VOID, "Mine - Quarry", crew, false);
                }
                if (work == Work.PASTE) {
                    library.putSchematic(schematic);
                    return JobManager.startBlueprintBuild(player, schematic.id(), min, sx, sy, sz, crew, true, false, false, false, false, false);
                }
                BlockPos center = min.offset(sx / 2, sy / 2, sz / 2);
                center = center.offset(min.subtract(Shapes.bounds(Shapes.Kind.BOX, center, sx, sy, sz, false, 0, 0).min()));
                var box = Shapes.bounds(Shapes.Kind.BOX, center, sx, sy, sz, false, 0, 0);
                return ShapeJobs.startShapeBuild(player, box.min(), box.max(), center, Shapes.Kind.BOX.ordinal(), sx, sy, sz, 0, 0, Shapes.PIVOT_CENTER,
                        false, false, "minecraft:stone", 0, 1, 1L, "", false, false, "", false, crew, false, false);
            });
            job = library.jobsFor(player.getUUID()).stream().filter(each -> !each.finished()).findFirst().orElse(null);
            helper.assertTrue(ok && job != null, work + " did not start");
            return this;
        }

        /** Jobs only run for players who are on the server's list. */
        private boolean asOnline(java.util.function.BooleanSupplier act) {
            WrightsGameTestsMeasure.online(player, true);
            try {
                return act.getAsBoolean();
            } finally {
                WrightsGameTestsMeasure.online(player, false);
            }
        }

        private void supply() {
            port.refundEnergy(1_000_000);
            for (int i = 0; i < 27; i++) {
                chest.setItem(i, i < 9 ? new ItemStack(Items.STONE, 64) : ItemStack.EMPTY);
            }
        }

        void undo() {
            asOnline(() -> {
                JobManager.control(player, job.id(), JobControl.UNDO_FORCE);
                return true;
            });
            helper.assertTrue(job.undoing(), "Undo did not start");
        }

        /** Works on the job for a tick. True when it is done. */
        boolean tick() {
            if (job.finished() && !job.undoing()) {
                return true;
            }
            ticks++;
            supply();
            asOnline(() -> {
                var library = SchematicLibrary.get(level.getServer());
                if (job.undoing()) {
                    JobManager.tickUndo(level.getServer(), library, job);
                } else if (job.kind() == BuildJob.Kind.SHAPE) {
                    ShapeJobs.tickShape(level.getServer(), library, job);
                } else {
                    JobManager.tickPaste(level.getServer(), library, job);
                }
                return true;
            });
            return false;
        }

        int standing() {
            int n = 0;
            for (BlockPos pos : BlockPos.betweenClosed(min, min.offset(sx - 1, sy - 1, sz - 1))) {
                n += level.getBlockState(pos).isAir() ? 0 : 1;
            }
            return n;
        }
    }

    /** What is seen of one wright: never more than {@code most} blocks in a tick, and then none until {@code rest} ticks later. */
    private static void oneByOne(Site site, int most, int rest, boolean undo) {
        int[] was = {site.standing(), -100, 0};
        boolean[] undone = {!undo};
        site.helper.onEachTick(() -> {
            boolean done = site.tick();
            int now = site.standing();
            int did = Math.abs(now - was[0]);
            if (did > 0) {
                site.helper.assertTrue(did <= most, did + " blocks in one tick");
                site.helper.assertTrue(site.ticks - was[1] >= rest, "Only " + (site.ticks - was[1]) + " ticks after the one before");
                was[0] = now;
                was[1] = site.ticks;
                was[2] += did;
            }
            if (done && !undone[0]) {
                undone[0] = true;
                site.undo();
            } else if (done) {
                int blocks = site.sx * site.sy * site.sz * (undo ? 2 : 1);
                site.helper.assertTrue(was[2] == blocks, "Did " + was[2] + " of " + blocks);
                site.helper.succeed();
            }
        });
    }

    private static Site scout(GameTestHelper helper, int floor, int steps, int sy) {
        return new Site(helper, floor, WrightTier.SCOUT, steps, 1, 4, sy, 4);
    }

    @GameTest(template = "test_empty", batch = "pace1", timeoutTicks = 1200)
    public static void aScoutBuildsAShapeOneByOneAndTakesItBackSo(GameTestHelper helper) {
        oneByOne(scout(helper, 0, 0, 3).start(Work.SHAPE, Blocks.STONE), 1, 4, true);
    }

    @GameTest(template = "test_empty", batch = "pace2", timeoutTicks = 1200)
    public static void aScoutBuildsABlueprintOneByOneAndTakesItBackSo(GameTestHelper helper) {
        oneByOne(scout(helper, 1, 0, 3).start(Work.PASTE, Blocks.STONE), 1, 4, true);
    }

    @GameTest(template = "test_empty", batch = "pace3", timeoutTicks = 1200)
    public static void aScoutClearsBlocksOneByOne(GameTestHelper helper) {
        oneByOne(scout(helper, 2, 0, 3).start(Work.VOID, Blocks.STONE), 1, 4, false);
    }

    /** What grows on a block goes before it, and does not pop off with it. */
    @GameTest(template = "test_empty", batch = "pace4", timeoutTicks = 1200)
    public static void aScoutClearsFlowersBeforeWhatTheyGrowOn(GameTestHelper helper) {
        oneByOne(scout(helper, 3, 0, 2).start(Work.VOID, Blocks.GRASS_BLOCK, Blocks.POPPY), 1, 4, false);
    }

    @GameTest(template = "test_empty", batch = "pace5", timeoutTicks = 1200)
    public static void aScoutDigsFlowersAndDirtOneByOne(GameTestHelper helper) {
        oneByOne(scout(helper, 4, 0, 2).start(Work.KEEP, Blocks.DIRT, Blocks.POPPY), 1, 4, false);
    }

    /** Two wrights reach into each other's blocks, and neither takes what a flower of the other still stands on, nor waits for ever. */
    @GameTest(template = "test_empty", batch = "pace13", timeoutTicks = 1200)
    public static void twoScoutsClearFlowersFirstToo(GameTestHelper helper) {
        oneByOne(new Site(helper, 5, WrightTier.SCOUT, 0, 2, 4, 2, 4).start(Work.VOID, Blocks.GRASS_BLOCK, Blocks.POPPY), 2, 1, false);
    }

    @GameTest(template = "test_empty", batch = "pace6", timeoutTicks = 1200)
    public static void aBoostedScoutDoesTwoAtATime(GameTestHelper helper) {
        oneByOne(scout(helper, 5, 1, 3).start(Work.SHAPE, Blocks.STONE), 2, 4, true);
    }

    /** Like {@link #oneByOne}, for an Apex with all research: in some tick it does a whole 3 x 3 x 3. */
    private static void wholeCubes(GameTestHelper helper, int floor, Work work, boolean undo) {
        cubes(helper, floor, work, undo, WrightTier.actionLevels(WrightTier.APEX), 27);
    }

    /** @param most what an Apex with that many levels does in its best tick, all from one stop */
    private static void cubes(GameTestHelper helper, int floor, Work work, boolean undo, int levels, int most) {
        var site = new Site(helper, floor, WrightTier.APEX, levels, 1, 9, 6, 9).start(work, Blocks.STONE);
        int[] was = {site.standing(), 0};
        boolean[] undone = {!undo};
        helper.onEachTick(() -> {
            boolean done = site.tick();
            int now = site.standing();
            was[1] = Math.max(was[1], Math.abs(now - was[0]));
            was[0] = now;
            if (done) {
                helper.assertTrue(was[1] == most, (undone[0] && undo ? "Undo: " : "") + "The most in one tick is " + was[1]);
                helper.assertTrue(now == (work.digs() || undone[0] && undo ? 0 : 9 * 6 * 9), now + " blocks stand");
                if (undone[0]) {
                    helper.succeed();
                } else {
                    undone[0] = true;
                    was[1] = 0;
                    site.undo();
                }
            }
        });
    }

    @GameTest(template = "test_empty", batch = "pace14", timeoutTicks = 1200)
    public static void anApexWithAllResearchBuildsWholeCubesOfAShapeAndTakesThemBack(GameTestHelper helper) {
        wholeCubes(helper, 0, Work.SHAPE, true);
    }

    @GameTest(template = "test_empty", batch = "pace15", timeoutTicks = 1200)
    public static void anApexWithAllResearchBuildsWholeCubesOfABlueprintAndTakesThemBack(GameTestHelper helper) {
        wholeCubes(helper, 1, Work.PASTE, true);
    }

    @GameTest(template = "test_empty", batch = "pace16", timeoutTicks = 1200)
    public static void anApexWithAllResearchClearsWholeCubes(GameTestHelper helper) {
        wholeCubes(helper, 2, Work.VOID, false);
    }

    @GameTest(template = "test_empty", batch = "pace17", timeoutTicks = 1200)
    public static void anApexWithAllResearchDigsWholeCubes(GameTestHelper helper) {
        wholeCubes(helper, 3, Work.KEEP, false);
    }

    /** With some of the corners it takes no more of them than its level gives, and gets everything done. */
    @GameTest(template = "test_empty", batch = "pace18", timeoutTicks = 1200)
    public static void anApexTakesFourCornersAtLevelSeven(GameTestHelper helper) {
        cubes(helper, 0, Work.SHAPE, true, 7, 23);
    }

    @GameTest(template = "test_empty", batch = "pace19", timeoutTicks = 1200)
    public static void anApexTakesFourCornersOfABlueprintAtLevelSeven(GameTestHelper helper) {
        cubes(helper, 1, Work.PASTE, true, 7, 23);
    }

    @GameTest(template = "test_empty", batch = "pace20", timeoutTicks = 1200)
    public static void anApexDigsFourCornersAtLevelSeven(GameTestHelper helper) {
        cubes(helper, 2, Work.KEEP, false, 7, 23);
    }

    /** A small cube needs three stops without corners, two with half of them and one with all. */
    @GameTest(template = "test_empty", batch = "pace21", timeoutTicks = 1200)
    public static void aSmallCubeTakesFewerStopsWithTheCorners(GameTestHelper helper) {
        List<Site> sites = new ArrayList<>();
        for (int levels : new int[] {3, 7, 11}) {
            sites.add(new Site(helper, sites.size(), WrightTier.APEX, levels, 1, 3, 3, 3).start(Work.SHAPE, Blocks.STONE));
        }
        int[] was = new int[3];
        int[] stops = new int[3];
        helper.onEachTick(() -> {
            boolean done = true;
            for (int i = 0; i < 3; i++) {
                done &= sites.get(i).tick();
                int now = sites.get(i).standing();
                stops[i] += now > was[i] ? 1 : 0;
                was[i] = now;
            }
            if (done) {
                helper.assertTrue(Arrays.equals(was, new int[] {27, 27, 27}), "Standing: " + Arrays.toString(was));
                helper.assertTrue(Arrays.equals(stops, new int[] {3, 2, 1}), "Stops: " + Arrays.toString(stops));
                helper.succeed();
            }
        });
    }

    /** A wright that is out at work does more from the tick its owner has researched it. */
    @GameTest(template = "test_empty", batch = "pace7", timeoutTicks = 1200)
    public static void wrightsAtWorkFollowTheResearch(GameTestHelper helper) {
        var site = new Site(helper, 6, WrightTier.APEX, 0, 1, 8, 4, 8).start(Work.VOID, Blocks.STONE);
        int[] was = {site.standing(), 0, 0};
        helper.onEachTick(() -> {
            boolean done = site.tick();
            int now = site.standing();
            boolean boosted = was[0] < 160;
            was[boosted ? 2 : 1] = Math.max(was[boosted ? 2 : 1], was[0] - now);
            was[0] = now;
            if (now < 160 && !boosted) {
                site.research(WrightTier.APEX, 3);
            }
            if (done) {
                helper.assertTrue(was[1] == 13, "At first " + was[1] + " at a time");
                helper.assertTrue(was[2] > 13 && was[2] <= 19, "After the research " + was[2] + " at a time");
                helper.succeed();
            }
        });
    }

    /** The same work for one wright of each tier side by side. */
    private static void faster(GameTestHelper helper, Work work, boolean researched) {
        List<Site> sites = new ArrayList<>();
        for (int tier = WrightTier.SCOUT; tier <= WrightTier.APEX; tier++) {
            sites.add(new Site(helper, tier, tier, researched ? WrightTier.actionLevels(tier) : 0, 1, 8, 5, 8).start(work, Blocks.STONE));
        }
        helper.onEachTick(() -> {
            boolean done = true;
            for (Site site : sites) {
                done &= site.tick();
            }
            if (done) {
                int[] ticks = sites.stream().mapToInt(site -> site.ticks).toArray();
                for (int i = 1; i < ticks.length; i++) {
                    helper.assertTrue(ticks[i] < ticks[i - 1] * 0.9, "Ticks from Scout to Apex: " + Arrays.toString(ticks));
                }
                helper.succeed();
            }
        });
    }

    @GameTest(template = "test_empty", batch = "pace8", timeoutTicks = 4000)
    public static void eachTierBuildsAShapeFasterThanTheOneBelow(GameTestHelper helper) {
        faster(helper, Work.SHAPE, false);
    }

    @GameTest(template = "test_empty", batch = "pace9", timeoutTicks = 4000)
    public static void eachTierBuildsAShapeFasterWithAllResearch(GameTestHelper helper) {
        faster(helper, Work.SHAPE, true);
    }

    @GameTest(template = "test_empty", batch = "pace10", timeoutTicks = 4000)
    public static void eachTierBuildsABlueprintFasterThanTheOneBelow(GameTestHelper helper) {
        faster(helper, Work.PASTE, false);
    }

    /** A Scout takes 12 ticks for each of the 320 stones. */
    @GameTest(template = "test_empty", batch = "pace11", timeoutTicks = 8000)
    public static void eachTierDigsFasterThanTheOneBelow(GameTestHelper helper) {
        faster(helper, Work.KEEP, false);
    }

    @GameTest(template = "test_empty", batch = "pace12", timeoutTicks = 4000)
    public static void eachTierClearsFasterWithAllResearch(GameTestHelper helper) {
        faster(helper, Work.VOID, true);
    }
}
