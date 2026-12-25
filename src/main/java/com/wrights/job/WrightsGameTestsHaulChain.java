package com.wrights.job;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.drone.WrightTier;
import com.wrights.entity.DroneEntity;
import com.wrights.logistics.ChestFilter;
import com.wrights.logistics.ChestRole;
import com.wrights.logistics.HaulTrip;
import com.wrights.logistics.StorageLedger;
import com.wrights.logistics.StorageNets;
import com.wrights.schematic.SchematicLibrary;

/**
 * A wright that has delivered goes straight for the next load from where it is. It flies home only when its net has
 * nothing more for it, a job takes it, or the port cannot pay. Every test counts the items in the chests and in the
 * air on every tick, and the exact counts at the end.
 */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsHaulChain {
    private static final ResourceLocation COBBLE = ResourceLocation.parse("minecraft:cobblestone");

    // The port stands at 0, 1, 0. These are the three other corners of the test, all inside its 3 by 3 by 3.
    private static final BlockPos FIRST = new BlockPos(2, 1, 0);
    private static final BlockPos SECOND = new BlockPos(0, 1, 2);
    private static final BlockPos THIRD = new BlockPos(2, 1, 2);

    private WrightsGameTestsHaulChain() {
    }

    /** A port with this many scout wrights in it and this much energy. */
    private static WrightportBlockEntity crewedPort(GameTestHelper helper, ServerPlayer owner, int wrights, int energy) {
        var port = WrightsGameTestsStorage.port(helper, owner);
        var swarm = port.swarm();
        for (int i = 0; i < wrights; i++) {
            swarm = swarm.addUnit();
        }
        port.setSwarm(swarm);
        port.energyStorage().loadAmount(energy);
        return port;
    }

    private static Container tagged(GameTestHelper helper, ServerPlayer owner, BlockPos relative, ChestRole role, ChestFilter filter,
            ItemStack... stacks) {
        var barrel = WrightsGameTestsStorage.barrel(helper, relative, stacks);
        var outcome = StorageNets.tag(owner, helper.getLevel(), helper.absolutePos(relative), role, filter);
        helper.assertTrue(outcome.ok(), "Could not tag " + relative + " as " + role + ": " + outcome);
        return barrel;
    }

    private static List<HaulTrip> trips(ServerLevel level, WrightportBlockEntity port) {
        var home = GlobalPos.of(level.dimension(), port.getBlockPos());
        return StorageLedger.get(level.getServer()).trips().stream().filter(trip -> trip.port().equals(home)).toList();
    }

    /** What a test sees of the trips of one port, tick by tick. */
    private static final class Watch {
        /** The flying wrights each unit has had: more than one means it docked and left the port again. */
        final Map<UUID, Set<UUID>> flyers = new HashMap<>();
        /** The trips each unit has flown. */
        final Map<UUID, Set<UUID>> flown = new HashMap<>();

        void see(List<HaulTrip> out) {
            for (HaulTrip trip : out) {
                flown.computeIfAbsent(trip.unit(), unit -> new HashSet<>()).add(trip.id());
                if (trip.entityId() != null) {
                    flyers.computeIfAbsent(trip.unit(), unit -> new HashSet<>()).add(trip.entityId());
                }
            }
        }

        int trips() {
            return flown.values().stream().mapToInt(Set::size).sum();
        }

        int mostFlyers() {
            return flyers.values().stream().mapToInt(Set::size).max().orElse(0);
        }

        int mostTrips() {
            return flown.values().stream().mapToInt(Set::size).max().orElse(0);
        }
    }

    private static int carried(List<HaulTrip> out) {
        return out.stream().mapToInt(HaulTrip::carried).sum();
    }

    /**
     * Micke's case: a Request chest wants 64, a chest holds 64, three wrights carry 8 each. Eight loads, and no
     * wright goes back into the port between two of its loads.
     */
    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void threeWrightsCarrySixtyFourWithoutDockingBetweenLoads(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Chainer");
        var port = crewedPort(helper, owner, 3, 5000);
        int carry = WrightsConfig.haulCarry(WrightTier.SCOUT);
        var store = tagged(helper, owner, FIRST, ChestRole.STORAGE, null, new ItemStack(Items.COBBLESTONE, 64));
        var request = tagged(helper, owner, SECOND, ChestRole.REQUEST, ChestFilter.request(Map.of(COBBLE, 64)));
        Watch watch = new Watch();
        helper.onEachTick(() -> {
            var out = trips(level, port);
            watch.see(out);
            helper.assertTrue(out.stream().map(HaulTrip::unit).distinct().count() == out.size(), "One wright flies two hauls");
            helper.assertTrue(store.countItem(Items.COBBLESTONE) + request.countItem(Items.COBBLESTONE) + carried(out) == 64,
                    "Items were lost or made: " + store.countItem(Items.COBBLESTONE) + " + " + request.countItem(Items.COBBLESTONE) + " + " + carried(out));
            helper.assertTrue(request.countItem(Items.COBBLESTONE) <= 64, "The request chest got more than it asked for");
            int promised = out.stream().filter(trip -> trip.phase() == HaulTrip.Phase.TO_SOURCE).mapToInt(HaulTrip::count).sum();
            helper.assertTrue(promised <= store.countItem(Items.COBBLESTONE), "Wrights were sent for " + promised + " items, the chest holds " + store.countItem(Items.COBBLESTONE));
        });
        int loads = (64 + carry - 1) / carry;
        helper.succeedWhen(() -> {
            helper.assertTrue(request.countItem(Items.COBBLESTONE) == 64 && store.isEmpty() && trips(level, port).isEmpty(),
                    "Not all there yet: " + request.countItem(Items.COBBLESTONE) + " of 64, trips " + trips(level, port).size());
            helper.assertTrue(watch.trips() == loads, watch.trips() + " loads were flown for 64 items, " + loads + " are enough");
            helper.assertTrue(watch.mostFlyers() == 1, "A wright went back into the port between two loads: " + watch.flyers);
            helper.assertTrue(watch.mostTrips() >= 2, "No wright flew two loads in a row: " + watch.flown);
            helper.assertTrue(port.energyStored() == 5000 - loads * WrightsConfig.haulEnergy(0) - 64 * (WrightsConfig.haulEnergy(1) - WrightsConfig.haulEnergy(0)),
                    "Every load is paid for at its pick-up, no more and no less: " + port.energyStored() + " left of 5000");
        });
    }

    /** Two Request chests after the same items: each gets what it asked for and no more, and the rest stays. */
    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void twoRequestChestsAfterTheSameItemsBothGetExactlyTheirCount(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Rivals");
        var port = crewedPort(helper, owner, 2, 5000);
        var store = tagged(helper, owner, FIRST, ChestRole.STORAGE, null, new ItemStack(Items.COBBLESTONE, 41));
        var one = tagged(helper, owner, SECOND, ChestRole.REQUEST, ChestFilter.request(Map.of(COBBLE, 17)));
        var two = tagged(helper, owner, THIRD, ChestRole.REQUEST, ChestFilter.request(Map.of(COBBLE, 19)));
        Watch watch = new Watch();
        helper.onEachTick(() -> {
            var out = trips(level, port);
            watch.see(out);
            helper.assertTrue(store.countItem(Items.COBBLESTONE) + one.countItem(Items.COBBLESTONE) + two.countItem(Items.COBBLESTONE) + carried(out) == 41,
                    "Items were lost or made");
            helper.assertTrue(one.countItem(Items.COBBLESTONE) <= 17 && two.countItem(Items.COBBLESTONE) <= 19,
                    "A request chest got too much: " + one.countItem(Items.COBBLESTONE) + " and " + two.countItem(Items.COBBLESTONE));
        });
        long[] since = { -1L };
        helper.succeedWhen(() -> {
            boolean done = one.countItem(Items.COBBLESTONE) == 17 && two.countItem(Items.COBBLESTONE) == 19 && trips(level, port).isEmpty();
            if (!done) {
                since[0] = -1L;
            } else if (since[0] < 0L) {
                since[0] = level.getGameTime();
            }
            helper.assertTrue(done && level.getGameTime() - since[0] >= 60L, "Not filled and settled yet: " + one.countItem(Items.COBBLESTONE) + " and "
                    + two.countItem(Items.COBBLESTONE));
            helper.assertTrue(store.countItem(Items.COBBLESTONE) == 5, "The chest should keep 5, it holds " + store.countItem(Items.COBBLESTONE));
            helper.assertTrue(watch.mostFlyers() == 1, "A wright went back into the port between two loads: " + watch.flyers);
        });
    }

    /** The chest is emptied by someone else while a wright is on its way for its second load: it flies home with nothing, and nothing is lost. */
    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void aChestThatRunsDryInTheMiddleSendsTheWrightHomeWithNothingLost(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Dry");
        var port = crewedPort(helper, owner, 1, 5000);
        int carry = WrightsConfig.haulCarry(WrightTier.SCOUT);
        var store = tagged(helper, owner, FIRST, ChestRole.STORAGE, null, new ItemStack(Items.COBBLESTONE, carry * 3));
        var request = tagged(helper, owner, SECOND, ChestRole.REQUEST, ChestFilter.request(Map.of(COBBLE, 64)));
        Watch watch = new Watch();
        long[] emptied = { -1L };
        helper.onEachTick(() -> {
            var out = trips(level, port);
            watch.see(out);
            if (emptied[0] < 0L && watch.trips() == 2 && !out.isEmpty() && out.getFirst().phase() == HaulTrip.Phase.TO_SOURCE) {
                // Someone takes the rest out of the chest while the wright flies back for it.
                helper.assertTrue(store.countItem(Items.COBBLESTONE) == carry * 2, "The chest holds " + store.countItem(Items.COBBLESTONE) + " before it is emptied");
                store.clearContent();
                store.setChanged();
                emptied[0] = level.getGameTime();
            }
            helper.assertTrue(request.countItem(Items.COBBLESTONE) + carried(out) <= carry * 3, "Items were made");
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(emptied[0] >= 0L && level.getGameTime() >= emptied[0] + 100L && trips(level, port).isEmpty(), "Not settled yet");
            helper.assertTrue(request.countItem(Items.COBBLESTONE) == carry && store.isEmpty(),
                    "The request chest holds " + request.countItem(Items.COBBLESTONE) + ", one load of " + carry + " was all there was");
            helper.assertTrue(watch.trips() == 2 && watch.mostFlyers() == 1, "Trips " + watch.trips() + ", flyers " + watch.flyers);
        });
    }

    /** A build takes the wright while it carries its second load: the load is put away, and the wright hauls no more. */
    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void aJobThatTakesTheWrightInTheMiddleOfAChainEndsItWithNothingLost(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Foreman");
        var port = crewedPort(helper, owner, 1, 5000);
        int carry = WrightsConfig.haulCarry(WrightTier.SCOUT);
        int all = carry * 4;
        var store = tagged(helper, owner, FIRST, ChestRole.STORAGE, null, new ItemStack(Items.COBBLESTONE, all));
        var request = tagged(helper, owner, SECOND, ChestRole.REQUEST, ChestFilter.request(Map.of(COBBLE, all)));
        var library = SchematicLibrary.get(level.getServer());
        var site = helper.absolutePos(new BlockPos(1, 1, 1));
        var job = BuildJob.shape(owner.getUUID(), UUID.randomUUID(), level.dimension(), site, site);
        Watch watch = new Watch();
        long[] claimed = { -1L };
        UUID[] flyer = new UUID[1];
        helper.onEachTick(() -> {
            var out = trips(level, port);
            watch.see(out);
            if (claimed[0] < 0L && watch.trips() == 2 && !out.isEmpty() && out.getFirst().phase() == HaulTrip.Phase.TO_TARGET) {
                flyer[0] = out.getFirst().entityId();
                job.setCrewUnits(List.of(out.getFirst().unit()));
                library.addJob(job);
                claimed[0] = level.getGameTime();
            } else if (claimed[0] >= 0L && level.getGameTime() > claimed[0] + 1L) {
                helper.assertTrue(out.isEmpty(), "A haul goes on with a wright that a job has taken");
            }
            if (claimed[0] < 0L) {
                helper.assertTrue(store.countItem(Items.COBBLESTONE) + request.countItem(Items.COBBLESTONE) + carried(out) == all, "Items were lost or made");
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(claimed[0] >= 0L && level.getGameTime() >= claimed[0] + 60L, "The job has not had the wright for three seconds");
            helper.assertTrue(store.countItem(Items.COBBLESTONE) + request.countItem(Items.COBBLESTONE) == all,
                    "The cobblestone is not all in the chests: " + store.countItem(Items.COBBLESTONE) + " and " + request.countItem(Items.COBBLESTONE));
            helper.assertTrue(request.countItem(Items.COBBLESTONE) == carry * 2, "Two loads were picked up, the request chest holds " + request.countItem(Items.COBBLESTONE));
            helper.assertTrue(watch.trips() == 2 && watch.mostFlyers() == 1, "Trips " + watch.trips() + ", flyers " + watch.flyers);
            helper.assertTrue(!(level.getEntity(flyer[0]) instanceof DroneEntity drone) || !drone.isAlive(), "The hauling wright is still in the air");
            library.removeJob(job);
        });
    }

    /** The port can pay for two loads and not a third: the wright flies home after the second, and the rest stays in its chest. */
    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void aPortThatCannotPayForTheNextLoadCallsTheWrightHome(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Thrifty");
        int carry = WrightsConfig.haulCarry(WrightTier.SCOUT);
        int left = WrightsConfig.haulEnergy(carry) - 1;
        var port = crewedPort(helper, owner, 1, WrightsConfig.haulEnergy(carry) * 2 + left);
        var store = tagged(helper, owner, FIRST, ChestRole.STORAGE, null, new ItemStack(Items.COBBLESTONE, carry * 4));
        var request = tagged(helper, owner, SECOND, ChestRole.REQUEST, ChestFilter.request(Map.of(COBBLE, carry * 4)));
        Watch watch = new Watch();
        helper.onEachTick(() -> {
            var out = trips(level, port);
            watch.see(out);
            helper.assertTrue(store.countItem(Items.COBBLESTONE) + request.countItem(Items.COBBLESTONE) + carried(out) == carry * 4, "Items were lost or made");
        });
        long[] since = { -1L };
        helper.succeedWhen(() -> {
            boolean done = request.countItem(Items.COBBLESTONE) == carry * 2 && trips(level, port).isEmpty();
            if (!done) {
                since[0] = -1L;
            } else if (since[0] < 0L) {
                since[0] = level.getGameTime();
            }
            helper.assertTrue(done && level.getGameTime() - since[0] >= 100L, "Not two loads and settled yet: " + request.countItem(Items.COBBLESTONE));
            helper.assertTrue(store.countItem(Items.COBBLESTONE) == carry * 2 && port.energyStored() == left,
                    "The chest keeps " + store.countItem(Items.COBBLESTONE) + ", the port has " + port.energyStored() + " energy left of " + left);
            helper.assertTrue(watch.trips() == 2 && watch.mostFlyers() == 1, "Trips " + watch.trips() + ", flyers " + watch.flyers);
        });
    }

    /**
     * The world is saved and loaded while a wright carries its second load: the load is in the saved haul, the
     * wright leaves the port again as after any restart, and every item arrives.
     */
    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void aChainSavedAndLoadedInTheMiddleStillDeliversEveryItem(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Saver");
        var port = crewedPort(helper, owner, 1, 5000);
        int carry = WrightsConfig.haulCarry(WrightTier.SCOUT);
        int all = carry * 3 + 1;
        var store = tagged(helper, owner, FIRST, ChestRole.STORAGE, null, new ItemStack(Items.COBBLESTONE, all));
        var request = tagged(helper, owner, SECOND, ChestRole.REQUEST, ChestFilter.request(Map.of(COBBLE, all)));
        Watch watch = new Watch();
        boolean[] saved = new boolean[1];
        helper.onEachTick(() -> {
            var out = trips(level, port);
            watch.see(out);
            helper.assertTrue(store.countItem(Items.COBBLESTONE) + request.countItem(Items.COBBLESTONE) + carried(out) == all, "Items were lost or made");
            if (!saved[0] && watch.trips() == 2 && !out.isEmpty() && out.getFirst().phase() == HaulTrip.Phase.TO_TARGET) {
                HaulTrip trip = out.getFirst();
                var ledger = StorageLedger.get(level.getServer());
                var loaded = StorageLedger.load(ledger.save(new CompoundTag(), level.registryAccess()), level.registryAccess()).trip(trip.id());
                helper.assertTrue(loaded != null && loaded.carried() == carry && loaded.unit().equals(trip.unit()) && loaded.phase() == HaulTrip.Phase.TO_TARGET
                        && loaded.source().equals(trip.source()) && loaded.target().equals(trip.target()), "The second load of the chain changed in saving");
                // The flying wright is not saved with the haul: after a restart it is gone and the haul sends a new one.
                if (level.getEntity(trip.entityId()) instanceof DroneEntity drone) {
                    drone.discard();
                }
                saved[0] = true;
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(saved[0] && request.countItem(Items.COBBLESTONE) == all && store.isEmpty() && trips(level, port).isEmpty(),
                    "Not all there yet: " + request.countItem(Items.COBBLESTONE) + " of " + all);
            helper.assertTrue(watch.trips() == 4, watch.trips() + " loads were flown, 4 are enough");
        });
    }

    /** The owner takes the wright out of carrying on the crew page while it is out: it brings its load in and flies home. */
    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void aWrightKeptOutOfCarryingInTheMiddleOfAChainFinishesItsLoadAndFliesHome(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Chooser");
        var port = crewedPort(helper, owner, 1, 5000);
        int carry = WrightsConfig.haulCarry(WrightTier.SCOUT);
        int all = carry * 4;
        var store = tagged(helper, owner, FIRST, ChestRole.STORAGE, null, new ItemStack(Items.COBBLESTONE, all));
        var request = tagged(helper, owner, SECOND, ChestRole.REQUEST, ChestFilter.request(Map.of(COBBLE, all)));
        var book = com.wrights.crew.CrewBook.get(level.getServer());
        Watch watch = new Watch();
        long[] kept = { -1L };
        helper.onEachTick(() -> {
            var out = trips(level, port);
            watch.see(out);
            helper.assertTrue(store.countItem(Items.COBBLESTONE) + request.countItem(Items.COBBLESTONE) + carried(out) == all, "Items were lost or made");
            if (kept[0] < 0L && watch.trips() == 2 && !out.isEmpty() && out.getFirst().phase() == HaulTrip.Phase.TO_TARGET) {
                book.choose(owner.getUUID(), com.wrights.crew.JobType.HAUL,
                        new com.wrights.crew.CrewChoice(com.wrights.crew.CrewChoice.Mode.EVERYONE, Set.of(), Set.of(out.getFirst().unit()), false));
                kept[0] = level.getGameTime();
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(kept[0] >= 0L && level.getGameTime() >= kept[0] + 100L && trips(level, port).isEmpty(), "Not settled yet");
            helper.assertTrue(request.countItem(Items.COBBLESTONE) == carry * 2 && store.countItem(Items.COBBLESTONE) == carry * 2,
                    "Two loads were under way or done, the request chest holds " + request.countItem(Items.COBBLESTONE));
            helper.assertTrue(watch.trips() == 2 && watch.mostFlyers() == 1, "Trips " + watch.trips() + ", flyers " + watch.flyers);
            book.choose(owner.getUUID(), com.wrights.crew.JobType.HAUL, com.wrights.crew.CrewChoice.EVERYONE);
        });
    }
}
