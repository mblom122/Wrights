package com.wrights.job;

import static com.wrights.job.WrightsGameTestsOrders.*;

import java.util.Map;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.blueprint.BlueprintSessions;
import com.wrights.blueprint.MineLaunch;
import com.wrights.dig.DigMode;
import com.wrights.job.WrightsGameTestsSurvey.Camp;
import com.wrights.network.BlueprintPayloads;
import com.wrights.ore.OreOrder.State;
import com.wrights.platform.Chunks;
import com.wrights.platform.Players;
import com.wrights.research.ResearchLedger;
import com.wrights.research.ResearchNode;
import com.wrights.schematic.SchematicLibrary;
import com.wrights.storage.DigitalLink;
import com.wrights.storage.DigitalLink.Kind;
import com.wrights.storage.DigitalNetworks;

/** Digging with AE2 or Refined Storage linked, when there is little room or none. No item may go missing. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsFullStorage {
    private static final int WANT = 5;

    private WrightsGameTestsFullStorage() {
    }

    /** A camp with a vein, a small network filled with raw iron, a full chest and a full bag. */
    private static final class Site {
        final Camp camp;
        final boolean order;
        final DigitalLink link;
        /** The block that the network cannot work without. */
        final BlockPos heart;
        final BlockState on;
        long before;

        Site(GameTestHelper helper, Kind kind, int number, boolean order) {
            this.order = order;
            camp = camp(helper, number, 2);
            ResearchLedger.get(camp.level.getServer()).finish(camp.id, ResearchNode.MINING);
            BlockPos pos = camp.at.pos().offset(5, 0, 4);
            boolean ae2 = kind == Kind.AE2;
            if (ae2) {
                WrightsGameTestsAe2Network.build(camp.level, pos, Map.of());
            } else {
                WrightsGameTestsAssembler.place(camp.level, pos, "refinedstorage:creative_controller");
                WrightsGameTestsAssembler.place(camp.level, pos.south(), "refinedstorage:1k_storage_block");
            }
            heart = pos;
            on = camp.level.getBlockState(heart);
            link = new DigitalLink(kind, GlobalPos.of(camp.level.dimension(), pos));
            BlueprintSessions.get(camp.player).setDigitalLink(link);
            SchematicLibrary.get(camp.level.getServer()).setDigital(camp.id, link);
            // A bound chest alone would keep the network out of it.
            camp.port.setStorage(com.wrights.logistics.PortStorage.Choice.ALL);
            chest(camp, camp.at.pos()).clearContent();
            for (int slot = 0; slot < 27; slot++) {
                chest(camp, camp.at.pos()).setItem(slot, new ItemStack(Items.DIRT, 64));
            }
            bag(new ItemStack(Items.DIRT, 64));
            vein(camp);
            survey(camp, 2);
        }

        void bag(ItemStack stack) {
            for (int slot = 1; slot < 36; slot++) {
                Players.items(camp.player.getInventory()).set(slot, stack.copy());
            }
        }

        void ready() {
            camp.check(awake(camp) && camp.count(camp.middle, IRON) == VEIN && DigitalNetworks.online(camp.level, link), "Not ready");
        }

        long network() {
            return DigitalNetworks.count(camp.level, link, Items.RAW_IRON);
        }

        /** Fills the network with raw iron but for so many. */
        void fill(int free) {
            for (int i = 0; i < 200 && DigitalNetworks.insert(camp.player, camp.level, link, new ItemStack(Items.RAW_IRON, 64)) == 64; i++) {
            }
            camp.check(DigitalNetworks.insert(camp.player, camp.level, link, new ItemStack(Items.RAW_IRON)) == 0, "The network does not get full");
            free(free);
            before = network();
        }

        void free(int amount) {
            if (amount > 0) {
                camp.check(DigitalNetworks.extract(camp.player, camp.level, link, Items.RAW_IRON, amount) == amount, "Nothing came out");
            }
        }

        void start() {
            if (order) {
                camp.check(order(camp, camp.at, DigMode.KEEP, Map.of(IRON, (int) before + WANT)), "No order was made");
            } else {
                MineLaunch.mine(camp.player, new BlueprintPayloads.MineArea(vein(camp, 0), vein(camp, VEIN - 1), BlueprintPayloads.MineArea.QUARRY, DigMode.KEEP, 0, false));
                camp.check(job() != null, "The quarry did not start");
            }
        }

        /** How many blocks are dug when it is done. */
        int all() {
            return order ? WANT : VEIN;
        }

        BuildJob job() {
            return SchematicLibrary.get(camp.level.getServer()).jobsFor(camp.id).stream().filter(job -> !job.finished()).findFirst().orElse(null);
        }

        long dug() {
            return VEIN - left(camp);
        }

        void waits(State state, int kind) {
            if (order) {
                say(order(camp).state() == state, () -> "The order says " + order(camp).state() + ", " + where());
            } else {
                say(job() != null && job().waitKind() == kind, () -> "The quarry waits for " + (job() == null ? "nothing, it is over" : job().waitKind()) + ", " + where());
            }
        }

        private String last = "";
        private int asked;

        /** Counting a network takes time, and other tests look at how often it is done. */
        void say(boolean ok, java.util.function.Supplier<String> what) {
            if (!ok && ++asked % 100 == 1) {
                last = what.get();
            }
            camp.check(ok, last);
        }

        void full() {
            waits(State.NET_FULL, BuildJob.WAIT_NET_FULL);
        }

        String where() {
            return "dug " + dug() + ", network " + (network() - before) + ", bag " + camp.player.getInventory().countItem(Items.RAW_IRON) + ", chest " + chest(camp, camp.at.pos()).countItem(Items.RAW_IRON) + ", ground " + ground();
        }

        int ground() {
            return camp.level.getEntitiesOfClass(ItemEntity.class, new AABB(camp.at.pos()).inflate(48), each -> each.getItem().is(Items.RAW_IRON)).stream().mapToInt(each -> each.getItem().getCount()).sum();
        }

        /** So many are dug, and all of it is in the network. {@code taken} is what the test took out since the start. */
        void holds(int dug, int taken) {
            camp.check(dug() == dug && network() == before - taken + dug && ground() == 0, "Not all is there: " + where() + ", taken " + taken);
        }

        void done() {
            if (order) {
                say(order(camp).state() == State.DONE, () -> "The order says " + order(camp).state() + ", " + where());
            } else {
                say(job() == null, () -> "The quarry goes on, " + where());
            }
        }

        void end() {
            camp.level.setBlockAndUpdate(heart, on);
            BlueprintSessions.get(camp.player).setInstantJobs(false);
            over(camp);
        }
    }

    private static boolean missing(GameTestHelper helper, Kind kind) {
        boolean there = kind == Kind.AE2 ? DigitalNetworks.ae2Loaded() : DigitalNetworks.rsLoaded();
        if (!there) {
            helper.succeed();
        }
        return !there;
    }

    /** Nothing fits: nothing is dug. Then there is room, and it goes on. */
    private static void nothingFits(GameTestHelper helper, Kind kind, int number, boolean order) {
        if (missing(helper, kind)) {
            return;
        }
        Site site = new Site(helper, kind, number, order);
        helper.startSequence()
                .thenWaitUntil(site::ready)
                .thenExecute(() -> {
                    site.fill(0);
                    site.start();
                })
                .thenWaitUntil(site::full)
                .thenIdle(200)
                .thenExecute(() -> {
                    site.full();
                    site.holds(0, 0);
                    site.free(40);
                    if (order) {
                        site.camp.check(order(site.camp).text().getString().equals("Waiting: the network is full."), order(site.camp).text().getString());
                        site.camp.check(order(site.camp, site.camp.at, DigMode.KEEP, Map.of(IRON, (int) site.before - 40 + WANT)), "No order was made");
                    }
                })
                .thenIdle(40)
                .thenWaitUntil(site::done)
                .thenExecute(() -> {
                    site.holds(site.all(), 40);
                    site.end();
                })
                .thenSucceed();
    }

    /** Three fit: three are dug, also with several wrights. Then there is room for the rest. */
    private static void someFit(GameTestHelper helper, Kind kind, int number, boolean order) {
        if (missing(helper, kind)) {
            return;
        }
        Site site = new Site(helper, kind, number, order);
        helper.startSequence()
                .thenWaitUntil(site::ready)
                .thenExecute(() -> {
                    site.fill(3);
                    site.start();
                })
                .thenWaitUntil(site::full)
                .thenIdle(100)
                .thenExecute(() -> {
                    site.full();
                    site.holds(3, 0);
                    // The chest gets room this time.
                    for (int slot = 0; slot < 3; slot++) {
                        chest(site.camp, site.camp.at.pos()).setItem(slot, ItemStack.EMPTY);
                    }
                })
                .thenWaitUntil(site::done)
                .thenExecute(() -> {
                    int rest = chest(site.camp, site.camp.at.pos()).countItem(Items.RAW_IRON);
                    site.camp.check(site.dug() == site.all() && rest == site.all() - 3 && site.network() == site.before + 3 && site.ground() == 0, site.where());
                    site.end();
                })
                .thenSucceed();
    }

    /** The network goes off after the first block. What is dug is not lost, and it goes on when the network is back. */
    private static void goesOff(GameTestHelper helper, Kind kind, int number, boolean order) {
        if (missing(helper, kind)) {
            return;
        }
        Site site = new Site(helper, kind, number, order);
        boolean[] off = {false};
        // It goes off between the look for room and the storing of the fourth block, which still stands then.
        Consumer<BlockDropsEvent> cuts = event -> {
            if (!off[0] && Chunks.at(event.getPos()).equals(site.camp.middle) && event.getState().is(Blocks.IRON_ORE) && site.dug() == 3) {
                off[0] = true;
                site.camp.level.setBlockAndUpdate(site.heart, Blocks.AIR.defaultBlockState());
            }
        };
        NeoForge.EVENT_BUS.addListener(BlockDropsEvent.class, cuts);
        long[] dug = {0};
        helper.startSequence()
                .thenWaitUntil(site::ready)
                .thenExecute(() -> {
                    site.fill(40);
                    site.start();
                })
                .thenWaitUntil(() -> site.camp.check(off[0], "Dug " + site.dug()))
                .thenIdle(100)
                .thenExecute(() -> {
                    NeoForge.EVENT_BUS.unregister(cuts);
                    dug[0] = site.dug();
                    int held = site.job() == null ? 0 : site.job().harvestHeld().stream().mapToInt(ItemStack::getCount).sum();
                    site.camp.check(dug[0] == 4 && held == 1 && site.ground() == 0, "The job holds " + held + ", " + site.where());
                    var registries = site.camp.level.registryAccess();
                    var saved = BuildJob.load(site.job().save(registries), com.wrights.schematic.Schematic.lookup(registries), registries).harvestHeld();
                    site.camp.check(saved.size() == 1 && saved.getFirst().is(Items.RAW_IRON) && saved.getFirst().getCount() == 1, "After a restart the job holds " + saved);
                    site.waits(State.NET_OFF, BuildJob.WAIT_NET_OFF);
                })
                .thenIdle(60)
                .thenExecute(() -> {
                    site.camp.check(site.dug() == dug[0], "It digs with nowhere to put it");
                    site.camp.level.setBlockAndUpdate(site.heart, site.on);
                })
                .thenIdle(40)
                .thenWaitUntil(site::done)
                .thenExecute(() -> {
                    site.holds(site.all(), 0);
                    site.end();
                })
                .thenSucceed();
    }

    /** In creative with instant jobs, where the game throws away what does not fit in the bag. */
    private static void instantly(GameTestHelper helper, Kind kind, int number) {
        if (missing(helper, kind)) {
            return;
        }
        Site site = new Site(helper, kind, number, true);
        site.camp.player.setGameMode(GameType.CREATIVE);
        BlueprintSessions.get(site.camp.player).setInstantJobs(true);
        helper.startSequence()
                .thenWaitUntil(site::ready)
                .thenExecute(() -> {
                    site.fill(3);
                    site.start();
                })
                .thenWaitUntil(site::full)
                .thenIdle(100)
                .thenExecute(() -> {
                    site.holds(3, 0);
                    site.free(40);
                    site.camp.check(order(site.camp, site.camp.at, DigMode.KEEP, Map.of(IRON, (int) site.before - 40 + VEIN)), "No order was made");
                })
                .thenIdle(40)
                .thenWaitUntil(site::done)
                .thenExecute(() -> {
                    site.holds(VEIN, 40);
                    site.end();
                })
                .thenSucceed();
    }

    @GameTest(template = "test_empty", timeoutTicks = 3600)
    public static void nothingFitsOrderAe2(GameTestHelper helper) {
        nothingFits(helper, Kind.AE2, 400, true);
    }

    @GameTest(template = "test_empty", timeoutTicks = 3600)
    public static void nothingFitsOrderRefinedStorage(GameTestHelper helper) {
        nothingFits(helper, Kind.RS, 410, true);
    }

    @GameTest(template = "test_empty", timeoutTicks = 3600)
    public static void nothingFitsQuarryAe2(GameTestHelper helper) {
        nothingFits(helper, Kind.AE2, 420, false);
    }

    @GameTest(template = "test_empty", timeoutTicks = 3600)
    public static void nothingFitsQuarryRefinedStorage(GameTestHelper helper) {
        nothingFits(helper, Kind.RS, 430, false);
    }

    @GameTest(template = "test_empty", timeoutTicks = 3600)
    public static void someFitOrderAe2(GameTestHelper helper) {
        someFit(helper, Kind.AE2, 440, true);
    }

    @GameTest(template = "test_empty", timeoutTicks = 3600)
    public static void someFitOrderRefinedStorage(GameTestHelper helper) {
        someFit(helper, Kind.RS, 450, true);
    }

    @GameTest(template = "test_empty", timeoutTicks = 3600)
    public static void someFitQuarryAe2(GameTestHelper helper) {
        someFit(helper, Kind.AE2, 460, false);
    }

    @GameTest(template = "test_empty", timeoutTicks = 3600)
    public static void someFitQuarryRefinedStorage(GameTestHelper helper) {
        someFit(helper, Kind.RS, 470, false);
    }

    @GameTest(template = "test_empty", timeoutTicks = 3600)
    public static void goesOffOrderAe2(GameTestHelper helper) {
        goesOff(helper, Kind.AE2, 480, true);
    }

    @GameTest(template = "test_empty", timeoutTicks = 3600)
    public static void goesOffOrderRefinedStorage(GameTestHelper helper) {
        goesOff(helper, Kind.RS, 490, true);
    }

    @GameTest(template = "test_empty", timeoutTicks = 3600)
    public static void goesOffQuarryAe2(GameTestHelper helper) {
        goesOff(helper, Kind.AE2, 500, false);
    }

    @GameTest(template = "test_empty", timeoutTicks = 3600)
    public static void goesOffQuarryRefinedStorage(GameTestHelper helper) {
        goesOff(helper, Kind.RS, 510, false);
    }

    @GameTest(template = "test_empty", timeoutTicks = 3600)
    public static void instantlyAe2(GameTestHelper helper) {
        instantly(helper, Kind.AE2, 520);
    }

    @GameTest(template = "test_empty", timeoutTicks = 3600)
    public static void instantlyRefinedStorage(GameTestHelper helper) {
        instantly(helper, Kind.RS, 530);
    }
}
