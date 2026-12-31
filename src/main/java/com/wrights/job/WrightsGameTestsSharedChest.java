package com.wrights.job;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.dig.DigMode;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightTier;
import com.wrights.item.WrightItem;
import com.wrights.logistics.BoundChest;
import com.wrights.logistics.ChestFilter;
import com.wrights.logistics.ChestRole;
import com.wrights.logistics.ChestTag;
import com.wrights.logistics.NetKey;
import com.wrights.logistics.StorageIndex;
import com.wrights.logistics.StorageLedger;
import com.wrights.logistics.StorageNets;
import com.wrights.platform.Chunks;
import com.wrights.platform.Ids;
import com.wrights.platform.Players;
import com.wrights.schematic.Schematic;
import com.wrights.schematic.SchematicLibrary;
import com.wrights.platform.Entities;

/** Several placed ports bound to one chest: each uses it as if it were the only one. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsSharedChest {
    private static final int STONES = 6;

    private WrightsGameTestsSharedChest() {
    }

    /** Ports in a row with one wright each, one chest between them, and a column of stone for each to dig. */
    private static final class Site {
        final GameTestHelper helper;
        final ServerLevel level;
        final ServerPlayer player;
        final BlockPos corner;
        final BlockPos chest;
        final List<WrightportBlockEntity> ports = new ArrayList<>();
        final List<BuildJob> jobs = new ArrayList<>();
        /** The port each job got its wright from, in the order of the jobs. */
        final List<BlockPos> homes = new ArrayList<>();

        /** @param floor each test has its own, as several of them stand in the same chunk */
        Site(GameTestHelper helper, int floor, int count, boolean twice) {
            this.helper = helper;
            level = helper.getLevel();
            player = WrightsGameTestsStorage.player(helper, "Sharer");
            BlockPos test = helper.absolutePos(BlockPos.ZERO);
            corner = Chunks.at(test).getBlockAt(2, test.getY() + 60 + floor * 12, 2);
            chest = corner.offset(0, 0, 8);
            Entities.put(player, corner.getX() + 0.5, corner.getY(), corner.getZ() + 5.5);
            if (twice) {
                WrightsGameTestsLogistics.doubleChest(level, chest);
            } else {
                level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
            }
            for (int i = 0; i < count; i++) {
                ports.add(port(i));
            }
            // A full bag: what does not find the chest has nowhere to go.
            for (int slot = 0; slot < Players.items(player.getInventory()).size(); slot++) {
                Players.items(player.getInventory()).set(slot, new ItemStack(Items.DIRT, 64));
            }
        }

        private WrightportBlockEntity port(int index) {
            BlockPos at = corner.offset(index * 4, 0, 4);
            level.setBlockAndUpdate(at, ModBlocks.WRIGHTPORT.get().defaultBlockState());
            var port = (WrightportBlockEntity) level.getBlockEntity(at);
            port.assignOwner(player.getUUID(), "Sharer");
            port.refundEnergy(100_000);
            port.setSwarm(Swarm.EMPTY.addWright(WrightItem.tierStack(WrightTier.SCOUT), null));
            return port;
        }

        void bind(int port, BlockPos to) {
            JobManager.bindPortChest(player, ports.get(port).getBlockPos(), to, to == null);
            check(java.util.Objects.equals(to, ports.get(port).supplyChest()), "Port " + port + " was not bound");
        }

        Container chest() {
            return (Container) level.getBlockEntity(chest);
        }

        void dig(int column) {
            BlockPos foot = corner.offset(column * 4, 0, 0);
            List<Schematic.Entry> entries = new ArrayList<>();
            for (int y = 0; y < STONES; y++) {
                level.setBlockAndUpdate(foot.above(y), Blocks.STONE.defaultBlockState());
                entries.add(new Schematic.Entry((short) 0, (short) y, (short) 0, Blocks.STONE.defaultBlockState(), false));
            }
            var schematic = new Schematic(UUID.randomUUID(), "Mine - Quarry", 1, STONES, 1, entries, foot, foot.above(STONES - 1),
                    Ids.of(level.dimension()).toString(), 0, 0, 0, true);
            check(JobManager.startMine(player, schematic, foot, true, DigMode.KEEP, "Mine - Quarry", 1), "Job " + column + " did not start");
            jobs.add(SchematicLibrary.get(level.getServer()).jobsFor(player.getUUID()).stream().filter(job -> !jobs.contains(job)).findFirst().orElseThrow());
        }

        /** Each job has a wright from its own port. */
        void digAll() {
            for (int i = 0; i < ports.size(); i++) {
                dig(i);
                homes.add(jobs.getLast().hands().getFirst().homePort);
            }
            check(new HashSet<>(homes).size() == ports.size(), "The jobs share a port: " + homes);
        }

        /** Works on the jobs each tick, and then looks. */
        void run(Runnable look) {
            helper.onEachTick(() -> {
                WrightsGameTestsMeasure.online(player, true);
                try {
                    for (BuildJob job : jobs) {
                        if (!job.finished()) {
                            JobManager.tickPaste(level.getServer(), SchematicLibrary.get(level.getServer()), job);
                        }
                    }
                } finally {
                    WrightsGameTestsMeasure.online(player, false);
                }
                look.run();
            });
        }

        boolean done() {
            return jobs.stream().allMatch(BuildJob::finished);
        }

        GlobalPos at(int port) {
            return GlobalPos.of(level.dimension(), ports.get(port).getBlockPos());
        }

        /** Whether the shared chest is one of that port's chests. */
        boolean inNet(int port) {
            var tag = StorageNets.tagAt(level, chest) == null ? StorageNets.tagAt(level, chest.east()) : StorageNets.tagAt(level, chest);
            return tag != null && StorageNets.netOfPort(level, ports.get(port).getBlockPos()).chests().contains(tag);
        }

        int dug() {
            int air = 0;
            for (int job = 0; job < jobs.size(); job++) {
                for (int y = 0; y < STONES; y++) {
                    air += level.getBlockState(corner.offset(job * 4, y, 0)).isAir() ? 1 : 0;
                }
            }
            return air;
        }

        /** Only on this floor: other tests drop things above and below. */
        private List<ItemEntity> lying() {
            return level.getEntitiesOfClass(ItemEntity.class, new AABB(corner).inflate(14.0D, 0.0D, 14.0D).expandTowards(0.0D, 8.0D, 0.0D),
                    item -> item.getItem().is(Items.COBBLESTONE));
        }

        int ground() {
            return lying().stream().mapToInt(item -> item.getItem().getCount()).sum();
        }

        /** Takes away what lies there, before it falls down to another test, and tells how much it was. */
        int sweep() {
            int found = ground();
            lying().forEach(ItemEntity::discard);
            return found;
        }

        /** The job whose wright is from that port. */
        BuildJob jobOf(int port) {
            return jobs.get(homes.indexOf(ports.get(port).getBlockPos()));
        }

        int bag() {
            return player.getInventory().countItem(Items.COBBLESTONE);
        }

        int held() {
            return jobs.stream().flatMap(job -> job.allHeld().stream()).mapToInt(ItemStack::getCount).sum();
        }

        String where() {
            return "dug " + dug() + ", chest " + chest().countItem(Items.COBBLESTONE) + ", bag " + bag() + ", held " + held() + ", ground " + ground()
                    + ", waits " + jobs.stream().map(job -> job.finished() ? "done" : "" + job.waitKind()).toList();
        }

        void check(boolean ok, String otherwise) {
            helper.assertTrue(ok, otherwise);
        }

        /** The chest holds every stone that was dug, once. */
        void allInChest() {
            check(chest().countItem(Items.COBBLESTONE) == dug() && bag() == 0 && held() == 0 && ground() == 0, "Not all is in the chest: " + where());
        }
    }

    private static void share(GameTestHelper helper, int floor, int count) {
        var site = new Site(helper, floor, count, false);
        for (int i = 0; i < count; i++) {
            site.bind(i, site.chest);
        }
        site.digAll();
        site.run(() -> {
            site.allInChest();
            for (BuildJob job : site.jobs) {
                site.check(!DropRoom.waiting(job), "A job says there is no room, and the chest is empty: " + site.where());
            }
            if (site.done()) {
                site.check(site.dug() == count * STONES, "Not all was dug: " + site.where());
                helper.succeed();
            }
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void twoPortsDigIntoOneChest(GameTestHelper helper) {
        share(helper, 0, 2);
    }

    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void threePortsDigIntoOneChest(GameTestHelper helper) {
        share(helper, 1, 3);
    }

    /** One of the ports stops using the chest after a while. The others dig on, and the first goes on when it may. */
    private static void leaves(GameTestHelper helper, int floor, int leaver) {
        var site = new Site(helper, floor, 3, false);
        for (int i = 0; i < 3; i++) {
            site.bind(i, site.chest);
        }
        site.digAll();
        int[] step = {0};
        site.run(() -> {
            site.allInChest();
            if (step[0] == 0 && site.dug() >= 3) {
                step[0] = 1;
                site.bind(leaver, null);
                site.check(StorageNets.tagAt(site.level, site.chest) != null, "The chest lost its tag, and two ports are bound to it");
                for (int i = 0; i < 3; i++) {
                    site.check(site.inNet(i) == (i != leaver), "Port " + i + " has the wrong net after port " + leaver + " was unbound");
                }
            } else if (step[0] == 1 && site.jobs.stream().filter(BuildJob::finished).count() == 2) {
                site.check(!site.jobOf(leaver).finished(), "The port without a chest dug on: " + site.where());
                step[0] = 2;
                site.bind(leaver, site.chest);
            } else if (step[0] == 2 && site.done()) {
                site.check(site.dug() == 3 * STONES, "Not all was dug: " + site.where());
                helper.succeed();
            }
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void theOthersDigOnWhenTheFirstPortIsUnbound(GameTestHelper helper) {
        leaves(helper, 2, 0);
    }

    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void theOthersDigOnWhenTheLastPortIsUnbound(GameTestHelper helper) {
        leaves(helper, 3, 2);
    }

    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void theOthersDigOnWhenTheFirstPortIsBroken(GameTestHelper helper) {
        var site = new Site(helper, 4, 3, false);
        for (int i = 0; i < 3; i++) {
            site.bind(i, site.chest);
        }
        site.digAll();
        boolean[] broken = {false};
        site.run(() -> {
            site.allInChest();
            if (!broken[0] && site.dug() >= 3) {
                broken[0] = true;
                site.level.destroyBlock(site.ports.getFirst().getBlockPos(), true);
                var tag = StorageNets.tagAt(site.level, site.chest);
                site.check(tag != null && site.at(1).equals(tag.port()), "The tag did not go to the next port: " + tag);
                site.check(!site.inNet(0) && site.inNet(1) && site.inNet(2), "Wrong nets after the first port was broken");
            }
            if (broken[0] && site.jobOf(1).finished() && site.jobOf(2).finished()) {
                site.check(site.chest().countItem(Items.COBBLESTONE) >= 2 * STONES, "Not all is there: " + site.where());
                helper.succeed();
            }
        });
    }

    /** Room for four more stones: the three ports put in four and no more, and say that it is full. */
    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void aFullChestStopsEveryPortAndNothingGoesElsewhere(GameTestHelper helper) {
        var site = new Site(helper, 5, 3, false);
        BlockPos beside = site.chest.east(4);
        site.level.setBlockAndUpdate(beside, Blocks.CHEST.defaultBlockState());
        for (int i = 0; i < 3; i++) {
            site.bind(i, site.chest);
        }
        // The net of the second port has an empty chest too.
        site.check(StorageNets.tag(site.player, site.level, beside, ChestRole.STORAGE, null, site.ports.get(1).getBlockPos()).ok(), "Not tagged");
        for (int slot = 0; slot < site.chest().getContainerSize(); slot++) {
            site.chest().setItem(slot, new ItemStack(Items.DIRT, 64));
        }
        site.chest().setItem(5, new ItemStack(Items.COBBLESTONE, 60));
        site.digAll();
        long[] full = {-1};
        site.run(() -> {
            int inside = site.chest().countItem(Items.COBBLESTONE);
            site.check(inside - 60 == site.dug() && site.bag() == 0 && site.held() == 0 && site.ground() == 0, "Items went astray: " + site.where());
            site.check(((Container) site.level.getBlockEntity(beside)).isEmpty(), "A bound port used another chest");
            if (full[0] < 0 && site.jobs.stream().allMatch(job -> job.waitKind() == BuildJob.WAIT_CHEST_FULL)) {
                site.check(inside == 64, "Full with room left: " + site.where());
                full[0] = helper.getTick();
            } else if (full[0] >= 0 && helper.getTick() == full[0] + 100) {
                site.check(inside == 64 && site.jobs.stream().allMatch(job -> job.waitKind() == BuildJob.WAIT_CHEST_FULL), "They do not wait: " + site.where());
                site.chest().setItem(0, ItemStack.EMPTY);
            } else if (site.done()) {
                site.check(full[0] >= 0 && site.dug() == 3 * STONES, "Not all was dug: " + site.where());
                helper.succeed();
            }
        });
    }

    /** With the chest gone nothing is dug and nothing is lost. With a new one in its place they go on. */
    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void aBrokenChestStopsEveryPortUntilThereIsOneAgain(GameTestHelper helper) {
        var site = new Site(helper, 6, 3, false);
        for (int i = 0; i < 3; i++) {
            site.bind(i, site.chest);
        }
        site.digAll();
        long[] gone = {-1};
        int[] before = {0};
        site.run(() -> {
            if (gone[0] < 0) {
                site.allInChest();
                if (site.dug() >= 4) {
                    gone[0] = helper.getTick();
                    before[0] = site.dug();
                    site.level.setBlockAndUpdate(site.chest, Blocks.AIR.defaultBlockState());
                    int fell = site.sweep();
                    site.check(fell == before[0], "What was in the chest does not lie there: " + fell + " of " + before[0]);
                }
                return;
            }
            if (helper.getTick() < gone[0] + 200) {
                site.check(site.dug() == before[0] && site.bag() == 0 && site.held() == 0 && site.ground() == 0, "Dug with nowhere to put it: dug " + site.dug() + " and first " + before[0] + ", bag " + site.bag() + ", held " + site.held() + ", ground " + site.ground());
            } else if (helper.getTick() == gone[0] + 200) {
                for (int i = 0; i < 3; i++) {
                    site.check(BoundChest.ofPort(site.level, site.ports.get(i).getBlockPos()).state() == BoundChest.State.GONE, "Port " + i + " does not say its chest is gone");
                    // Its page tells it, also when the wright went home.
                    BuildJob job = site.jobs.get(i);
                    var text = CrewRoster.waitingText(site.player, SchematicLibrary.get(site.level.getServer()), job);
                    String says = text == null ? "" : text.getString();
                    site.check(job.waitKind() == BuildJob.WAIT_CHEST_GONE || says.contains("chest"),
                            "Job " + i + " does not say why it waits: \"" + says + "\", waits " + job.waitKind() + ", queued " + job.queued() + ", crew " + job.hasCrew());
                }
                site.level.setBlockAndUpdate(site.chest, Blocks.CHEST.defaultBlockState());
            } else if (site.done()) {
                site.check(site.dug() == 3 * STONES && site.chest().countItem(Items.COBBLESTONE) == 3 * STONES - before[0] && site.bag() == 0 && site.ground() == 0,
                        "Not all is there: " + site.where());
                helper.succeed();
            }
        });
    }

    /** One port is bound to each half. Then the half of one of them is broken, and that port uses the half that is left. */
    private static void halves(GameTestHelper helper, int floor, boolean firstHalf) {
        var site = new Site(helper, floor, 2, true);
        BlockPos other = site.chest.east();
        site.bind(0, site.chest);
        site.bind(1, other);
        site.check(site.inNet(0) && site.inNet(1), "The halves are not one chest");
        site.digAll();
        boolean[] broken = {false};
        BlockPos left = firstHalf ? other : site.chest;
        int[] fell = {0};
        site.run(() -> {
            var chest = (Container) site.level.getBlockEntity(broken[0] ? left : site.chest);
            var whole = broken[0] ? chest.countItem(Items.COBBLESTONE) : chest.countItem(Items.COBBLESTONE) + ((Container) site.level.getBlockEntity(other)).countItem(Items.COBBLESTONE);
            site.check(whole + fell[0] == site.dug() && site.bag() == 0 && site.held() == 0, "Not all is in the chest: " + whole + " and " + fell[0] + " of " + site.dug());
            if (!broken[0] && site.dug() >= 3) {
                broken[0] = true;
                site.level.setBlockAndUpdate(firstHalf ? site.chest : other, Blocks.AIR.defaultBlockState());
                fell[0] = site.sweep();
                StorageIndex.look(site.level.getServer(), StorageLedger.get(site.level.getServer()), GlobalPos.of(site.level.dimension(), site.chest));
                for (int i = 0; i < 2; i++) {
                    site.check(left.equals(site.ports.get(i).supplyChest()) && site.inNet(i), "Port " + i + " did not follow to the half that is left: " + site.ports.get(i).supplyChest());
                }
            } else if (site.done()) {
                site.check(broken[0] && site.dug() == 2 * STONES, "Not all was dug");
                helper.succeed();
            }
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void aDoubleChestIsSharedFromBothHalvesAndTheFirstIsBroken(GameTestHelper helper) {
        halves(helper, 7, true);
    }

    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void aDoubleChestIsSharedFromBothHalvesAndTheSecondIsBroken(GameTestHelper helper) {
        halves(helper, 8, false);
    }

    /** Every port builds from the chest, and what is in it is only there once. */
    @GameTest(template = "test_empty")
    public static void everyPortFetchesFromTheChest(GameTestHelper helper) {
        var site = new Site(helper, 9, 3, false);
        for (int i = 0; i < 3; i++) {
            site.bind(i, site.chest);
        }
        site.chest().setItem(0, new ItemStack(Items.GLASS, 3));
        var job = BuildJob.shape(site.player.getUUID(), UUID.randomUUID(), site.level.dimension(), site.corner, site.corner);
        List<JobSupply.Payment> open = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            var hand = BuildJob.Hand.of(site.ports.get(i).getBlockPos());
            site.check(JobSupply.hasAmount(site.player, site.level, job, hand, Items.GLASS, 3 - i) && !JobSupply.hasAmount(site.player, site.level, job, hand, Items.GLASS, 4 - i),
                    "Port " + i + " counts the chest wrong");
            open.add(new JobSupply.Payment());
            site.check(open.getLast().take(site.level, site.player, job, hand, Items.GLASS, List.of()), "Port " + i + " got no glass");
        }
        try (var fourth = new JobSupply.Payment()) {
            site.check(!fourth.take(site.level, site.player, job, BuildJob.Hand.of(site.ports.get(1).getBlockPos()), Items.GLASS, List.of()), "A fourth glass came from somewhere");
        }
        open.get(0).commit();
        open.forEach(JobSupply.Payment::close);
        site.check(site.chest().countItem(Items.GLASS) == 2, "Two were given back, and the chest holds " + site.chest().countItem(Items.GLASS));
        helper.succeed();
    }

    /** The bindings are saved. A world from before them has only the one tag, and the ports tell of the rest as they load. */
    @GameTest(template = "test_empty")
    public static void sharedChestsAreKeptAndOldWorldsWork(GameTestHelper helper) {
        var site = new Site(helper, 10, 3, false);
        var server = site.level.getServer();
        for (int i = 0; i < 3; i++) {
            site.bind(i, site.chest);
        }
        var ledger = StorageLedger.get(server);
        var registries = site.level.registryAccess();
        var saved = ledger.save(new net.minecraft.nbt.CompoundTag(), registries);
        var again = StorageLedger.load(saved, registries);
        var old = saved.copy();
        old.remove("bindings");
        var before = StorageLedger.load(old, registries);
        for (int i = 0; i < 3; i++) {
            NetKey key = NetKey.placed(site.at(i));
            site.check(again.net(key).chests().size() == 1, "Port " + i + " lost the chest when the world was saved");
            site.check(before.net(key).chests().size() == (i == 0 ? 1 : 0), "An old world has one tag for one port");
            // As the world was before: the port knows its chest, and the ledger does not know the port.
            ledger.setBinding(site.at(i), null);
        }
        var job = BuildJob.shape(site.player.getUUID(), UUID.randomUUID(), site.level.dimension(), site.corner, site.corner);
        for (int i = 0; i < 3; i++) {
            site.check(DropRoom.wait(site.level, site.player, job, site.ports.get(i).getBlockPos(), List.of(new ItemStack(Items.COBBLESTONE)), true) == BuildJob.WAIT_NONE,
                    "Port " + i + " finds no room in an empty chest");
            var rest = JobSupply.storeReturns(site.level, site.player, job, BuildJob.Hand.of(site.ports.get(i).getBlockPos()), List.of(new ItemStack(Items.COBBLESTONE)));
            site.check(rest.isEmpty() && site.chest().countItem(Items.COBBLESTONE) == i + 1, "Port " + i + " did not reach the chest");
        }
        for (int i = 0; i < 3; i++) {
            StorageNets.portLoaded(site.level, site.ports.get(i).getBlockPos());
        }
        StorageNets.adoptLoadedPorts(server);
        for (int i = 0; i < 3; i++) {
            site.check(site.inNet(i), "Port " + i + " did not join the chest when it loaded");
        }
        helper.succeed();
    }

    /** The first port was broken in an old world and left its tag behind. The next look gives it to a port that is there. */
    @GameTest(template = "test_empty")
    public static void aTagLeftByAPortThatIsGoneGoesToOneThatIsBound(GameTestHelper helper) {
        var site = new Site(helper, 11, 1, false);
        var ledger = StorageLedger.get(site.level.getServer());
        var spot = GlobalPos.of(site.level.dimension(), site.chest);
        ledger.put(new ChestTag(spot, null, site.player.getUUID(), GlobalPos.of(site.level.dimension(), site.corner.above(3)), ChestRole.STORAGE,
                ChestFilter.any(), 7, "Stone", true));
        site.bind(0, site.chest);
        var tag = StorageNets.tagAt(site.level, site.chest);
        site.check(tag != null && site.at(0).equals(tag.port()) && tag.priority() == 7 && tag.name().equals("Stone"), "The tag is still with the port that is gone: " + tag);
        site.bind(0, null);
        site.check(StorageNets.tagAt(site.level, site.chest) == null, "The tag stayed when the last port was unbound");
        helper.succeed();
    }

    /** Wrights that carry use it the same way: what lies in another port's Dump chest goes to the shared chest. */
    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void theSecondPortCarriesItsDumpChestToTheSharedChest(GameTestHelper helper) {
        var site = new Site(helper, 12, 2, false);
        site.bind(0, site.chest);
        site.bind(1, site.chest);
        // Bound to a chest, a port carries nothing between others unless the player wants it to.
        site.check(StorageNets.pickStorage(site.player, site.ports.get(1).getBlockPos(), com.wrights.logistics.PortStorage.Choice.ALL), "Not picked");
        BlockPos dump = site.chest.east(4);
        site.level.setBlockAndUpdate(dump, Blocks.CHEST.defaultBlockState());
        var full = (Container) site.level.getBlockEntity(dump);
        full.setItem(0, new ItemStack(Items.COBBLESTONE, 12));
        site.check(StorageNets.tag(site.player, site.level, dump, ChestRole.DUMP, null, site.ports.get(1).getBlockPos()).ok(), "Not tagged");
        helper.succeedWhen(() -> {
            site.check(full.isEmpty() && site.chest().countItem(Items.COBBLESTONE) == 12, "Not carried yet: " + site.chest().countItem(Items.COBBLESTONE));
            site.check(site.ports.getFirst().energyStored() == 100_000 && site.ports.getLast().energyStored() < 100_000, "The wrong port paid");
        });
    }
}
