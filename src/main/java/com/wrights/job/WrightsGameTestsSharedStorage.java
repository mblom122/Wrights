package com.wrights.job;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.drone.WrightLedger;
import com.wrights.entity.DroneEntity;
import com.wrights.logistics.ChestFilter;
import com.wrights.logistics.ChestRole;
import com.wrights.logistics.ChestTag;
import com.wrights.logistics.HaulTrip;
import com.wrights.logistics.ItemAccess;
import com.wrights.logistics.NetStock;
import com.wrights.logistics.PortStorage;
import com.wrights.logistics.SharedNets;
import com.wrights.logistics.StorageIndex;
import com.wrights.logistics.StorageLedger;
import com.wrights.logistics.StorageNets;
import com.wrights.logistics.StorageWaits;
import com.wrights.logistics.WaitReason;
import com.wrights.platform.Chunks;
import com.wrights.storage.DigitalLink;

/** Ports that work together use each other's chests: to fetch, to store and to carry between. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsSharedStorage {
    private static final Item COBBLE = Items.COBBLESTONE;

    private WrightsGameTestsSharedStorage() {
    }

    /** Ports and chests in the air over a test, one floor for each test so that none sees another's, and between the floors of the other tests up there. */
    private static final class Camp {
        final GameTestHelper helper;
        final ServerLevel level;
        final MinecraftServer server;
        final ServerPlayer owner;
        final BlockPos corner;
        final List<BlockPos> chests = new ArrayList<>();
        final List<GlobalPos> ports = new ArrayList<>();

        Camp(GameTestHelper helper, int floor) {
            this.helper = helper;
            level = helper.getLevel();
            server = level.getServer();
            owner = WrightsGameTestsStorage.player(helper, "Sharer");
            BlockPos test = helper.absolutePos(BlockPos.ZERO);
            corner = Chunks.at(test).getBlockAt(1, test.getY() + 66 + floor * 12, 1);
        }

        void check(boolean right, String message) {
            helper.assertTrue(right, message);
        }

        WrightportBlockEntity port(int x, int z, int wrights) {
            return port(owner, x, z, wrights);
        }

        WrightportBlockEntity port(ServerPlayer who, int x, int z, int wrights) {
            BlockPos at = corner.offset(x, 0, z);
            level.setBlockAndUpdate(at, ModBlocks.WRIGHTPORT.get().defaultBlockState());
            var port = (WrightportBlockEntity) level.getBlockEntity(at);
            port.assignOwner(who.getUUID(), "Sharer");
            for (int i = 0; i < wrights; i++) {
                port.setSwarm(port.swarm().addUnit());
            }
            port.energyStorage().loadAmount(10_000);
            ports.add(at(at));
            return port;
        }

        Container chest(int x, int z, ItemStack... stacks) {
            BlockPos at = corner.offset(x, 0, z);
            level.setBlockAndUpdate(at, Blocks.BARREL.defaultBlockState());
            var chest = (Container) level.getBlockEntity(at);
            for (int slot = 0; slot < stacks.length; slot++) {
                chest.setItem(slot, stacks[slot]);
            }
            chests.add(at);
            return chest;
        }

        Container tagged(WrightportBlockEntity port, ChestRole role, int x, int z, ItemStack... stacks) {
            var chest = chest(x, z, stacks);
            BlockPos at = corner.offset(x, 0, z);
            var outcome = StorageNets.tag(owner, level, at, role, null, port.getBlockPos());
            check(outcome.ok(), "Not tagged as " + role + ": " + outcome);
            look();
            return chest;
        }

        void priority(int x, int z, int priority) {
            ChestTag tag = tag(x, z);
            ledger().put(new ChestTag(tag.pos(), tag.other(), tag.owner(), tag.port(), tag.role(), tag.filter(), priority, tag.name(), tag.bound(), tag.label()));
        }

        ChestTag tag(int x, int z) {
            return StorageNets.tagAt(level, corner.offset(x, 0, z));
        }

        void want(int x, int z, int count) {
            check(StorageNets.want(owner, level, corner.offset(x, 0, z), ResourceLocation.parse("minecraft:cobblestone"), count, false).ok(), "No request line");
        }

        void look() {
            chests.forEach(chest -> StorageIndex.look(server, ledger(), at(chest)));
        }

        StorageLedger ledger() {
            return StorageLedger.get(server);
        }

        GlobalPos at(BlockPos pos) {
            return GlobalPos.of(level.dimension(), pos.immutable());
        }

        List<HaulTrip> trips() {
            return ledger().trips().stream().filter(trip -> ports.contains(trip.port())).toList();
        }

        /** Everywhere a cobblestone of this test can be. */
        int all() {
            int total = trips().stream().mapToInt(HaulTrip::carried).sum();
            for (GlobalPos port : ports) {
                total += ledger().heldCount(port, COBBLE);
            }
            for (BlockPos chest : chests) {
                total += level.getBlockEntity(chest) instanceof Container container ? container.countItem(COBBLE) : 0;
            }
            return total + level.getEntitiesOfClass(ItemEntity.class, new AABB(corner).inflate(20.0D, 3.0D, 20.0D), item -> item.getItem().is(COBBLE)).stream()
                    .mapToInt(item -> item.getItem().getCount()).sum();
        }

        void nothingLost(int count) {
            helper.onEachTick(() -> check(all() == count, "There are " + all() + " cobblestone, not " + count));
        }

        PortStorage storage(WrightportBlockEntity port) {
            return PortStorage.of(level, port.getBlockPos());
        }

        boolean uses(WrightportBlockEntity port, int x, int z) {
            return storage(port).net().chests().contains(tag(x, z));
        }

        boolean carries(WrightportBlockEntity port, int x, int z) {
            return PortStorage.hauls(server, ledger(), at(port.getBlockPos())).chests().contains(tag(x, z));
        }

        void bind(WrightportBlockEntity port, int x, int z) {
            JobManager.bindPortChest(owner, port.getBlockPos(), corner.offset(x, 0, z), false);
            check(port.supplyChest() != null, "Not bound");
        }
    }

    private static ItemStack cobble(int count) {
        return new ItemStack(COBBLE, count);
    }

    private static ItemStack[] full(ItemStack first) {
        ItemStack[] full = new ItemStack[27];
        java.util.Arrays.setAll(full, slot -> new ItemStack(Items.DIRT, 64));
        full[0] = first;
        return full;
    }

    @GameTest(template = "test_empty")
    public static void aPortFetchesFromAndStoresInTheChestsOfAPortItWorksWith(GameTestHelper helper) {
        var camp = new Camp(helper, 0);
        var one = camp.port(0, 0, 0);
        var other = camp.port(6, 0, 0);
        camp.check(camp.storage(one).missing(DigitalLink.NONE) == PortStorage.Problem.NO_CHEST, "It has storage before there is any");
        camp.tagged(other, ChestRole.SUPPLY, 6, 2, cobble(9));
        var store = camp.tagged(other, ChestRole.STORAGE, 6, 4, cobble(5));
        camp.check(camp.storage(one).missing(DigitalLink.NONE) == PortStorage.Problem.OK, "It sees no storage");
        ItemAccess stock = camp.storage(one).stock();
        camp.check(stock != null && stock.count(COBBLE) == 14, "It does not see all 14 cobblestone");
        camp.check(PortStorage.stock(camp.level, List.of(one.getBlockPos(), other.getBlockPos())).count(COBBLE) == 14, "Two ports count their chests twice");
        camp.check(stock.take(COBBLE, 10) == 10 && store.countItem(COBBLE) == 4, "It could not take 10");
        ItemStack left = NetStock.sortIn(camp.server, camp.storage(one).stores().net(), cobble(20));
        camp.check(left.isEmpty() && store.countItem(COBBLE) == 24, "Not stored at the other port: " + left);
        helper.succeed();
    }

    /** The first port has the wright, the second has all the chests. The port the wright lives in pays. */
    @GameTest(template = "test_empty", timeoutTicks = 1600)
    public static void aWrightCarriesBetweenTheChestsOfAnotherPortAndItsOwnPortPays(GameTestHelper helper) {
        var camp = new Camp(helper, 1);
        var home = camp.port(0, 0, 1);
        var other = camp.port(6, 0, 0);
        var dump = camp.tagged(other, ChestRole.DUMP, 6, 2, cobble(40));
        var request = camp.tagged(other, ChestRole.REQUEST, 8, 2);
        var store = camp.tagged(other, ChestRole.STORAGE, 6, 4);
        camp.want(8, 2, 7);
        camp.nothingLost(40);
        helper.succeedWhen(() -> {
            camp.check(dump.isEmpty() && request.countItem(COBBLE) == 7 && store.countItem(COBBLE) == 33 && camp.trips().isEmpty(),
                    "Not carried yet: " + request.countItem(COBBLE) + " and " + store.countItem(COBBLE));
            camp.check(home.energyStored() < 10_000 && other.energyStored() == 10_000, "The wrong port paid: " + home.energyStored() + " and " + other.energyStored());
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 1600)
    public static void theHighestPriorityIsFilledFirstAlsoWhenItStandsAtAnotherPort(GameTestHelper helper) {
        var camp = new Camp(helper, 2);
        var home = camp.port(0, 0, 1);
        var other = camp.port(12, 0, 0);
        // Beside the wright's port and named for the item, but with a lower priority than a plain chest far away with little room.
        var near = camp.tagged(home, ChestRole.STORAGE, 0, 2, cobble(1));
        var far = camp.tagged(other, ChestRole.STORAGE, 12, 4, full(cobble(24)));
        camp.priority(12, 4, 5);
        ItemStack left = NetStock.sortIn(camp.server, camp.storage(home).net(), cobble(10));
        camp.check(left.isEmpty() && far.countItem(COBBLE) == 34 && near.countItem(COBBLE) == 1, "What is dug does not go to the highest priority first");
        var dump = camp.tagged(home, ChestRole.DUMP, 2, 2, cobble(50));
        camp.nothingLost(85);
        helper.onEachTick(() -> camp.check(near.countItem(COBBLE) == 1
                || far.countItem(COBBLE) + camp.trips().stream().filter(trip -> trip.target().equals(camp.tag(12, 4).pos())).mapToInt(HaulTrip::count).sum() >= 64,
                "The near chest was used while the far one had room"));
        helper.succeedWhen(() -> camp.check(dump.isEmpty() && far.countItem(COBBLE) == 64 && near.countItem(COBBLE) == 21 && camp.trips().isEmpty(),
                "Not carried yet: " + far.countItem(COBBLE) + " and " + near.countItem(COBBLE)));
    }

    /** What a port with a bound chest uses, and what it leaves to the others. */
    @GameTest(template = "test_empty")
    public static void aPortWithABoundChestUsesThatAloneUntilThePlayerPicksEverything(GameTestHelper helper) {
        var camp = new Camp(helper, 3);
        var one = camp.port(0, 0, 0);
        var other = camp.port(6, 0, 0);
        camp.tagged(other, ChestRole.STORAGE, 6, 2, cobble(3));
        // One of the mod's own, that joins the network by itself.
        BlockPos own = camp.corner.offset(0, 0, 2);
        camp.level.setBlockAndUpdate(own, ModBlocks.roleChest(ChestRole.STORAGE).get().defaultBlockState());
        camp.check(StorageNets.tag(camp.owner, camp.level, own, ChestRole.STORAGE, null, one.getBlockPos()).ok(), "Not tagged");
        StorageIndex.look(camp.server, camp.ledger(), camp.at(own));
        camp.check(camp.uses(one, 6, 2) && camp.uses(other, 0, 2), "They do not share from the start");
        camp.bind(one, 0, 2);
        camp.check(one.storage() == PortStorage.Choice.CHEST && camp.uses(one, 0, 2) && !camp.uses(one, 6, 2), "It does not use its bound chest alone");
        camp.check(!camp.carries(one, 6, 2), "It carries between other chests");
        camp.check(camp.uses(other, 0, 2) && camp.carries(other, 0, 2), "The bound chest has left the network");
        camp.check(StorageNets.pickStorage(camp.owner, one.getBlockPos(), PortStorage.Choice.ALL), "Not picked");
        camp.check(camp.uses(one, 0, 2) && camp.uses(one, 6, 2) && camp.carries(one, 6, 2), "Everything is not everything");
        // An ordinary chest that nobody tagged is only there for the port it is bound to.
        camp.chest(6, 4);
        camp.bind(other, 6, 4);
        camp.check(camp.uses(other, 6, 4) && !camp.uses(one, 6, 4) && !camp.carries(one, 6, 4), "An ordinary bound chest is shared");
        camp.check(camp.uses(one, 6, 2), "A chest linked to a port that uses its bound chest has left the network");
        // The storage network without the chosen chest: an ordinary one is left alone, one with a role is still storage for all.
        camp.check(StorageNets.pickStorage(camp.owner, other.getBlockPos(), PortStorage.Choice.NETWORK), "Not picked");
        camp.check(!camp.uses(other, 6, 4) && !camp.carries(other, 6, 4) && camp.storage(other).chest() == null, "It uses the chest that is not ticked");
        camp.check(camp.uses(other, 6, 2) && camp.uses(other, 0, 2) && camp.carries(other, 0, 2), "It does not use the storage network");
        camp.check(StorageNets.pickStorage(camp.owner, other.getBlockPos(), PortStorage.Choice.CHEST_NETWORK), "Not picked");
        camp.check(camp.uses(other, 6, 4) && camp.carries(other, 6, 4) && camp.uses(other, 6, 2), "It does not use both");
        camp.check(StorageNets.pickStorage(camp.owner, one.getBlockPos(), PortStorage.Choice.NETWORK), "Not picked");
        camp.check(camp.uses(one, 0, 2) && camp.carries(one, 0, 2), "A bound chest with a role has left the storage network");
        helper.succeed();
    }

    /** Three wrights at each of two ports, one request and one slot of room: nothing is promised twice. */
    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void twoPortsNeverReserveTheSameItemsOrTheSameRoom(GameTestHelper helper) {
        var camp = new Camp(helper, 4);
        var one = camp.port(0, 0, 3);
        var other = camp.port(6, 0, 3);
        var dump = camp.tagged(one, ChestRole.DUMP, 3, 2, cobble(64), cobble(26));
        var request = camp.tagged(other, ChestRole.REQUEST, 6, 2);
        var small = camp.tagged(other, ChestRole.STORAGE, 8, 2, full(cobble(50)));
        var big = camp.tagged(one, ChestRole.STORAGE, 0, 4);
        camp.want(6, 2, 37);
        camp.priority(8, 2, 9);
        camp.nothingLost(140);
        var senders = new java.util.HashSet<GlobalPos>();
        helper.onEachTick(() -> {
            int leaving = 0;
            int coming = 0;
            int filling = 0;
            for (HaulTrip trip : camp.trips()) {
                senders.add(trip.port());
                int load = trip.phase() == HaulTrip.Phase.TO_SOURCE ? trip.count() : trip.carried();
                leaving += trip.phase() == HaulTrip.Phase.TO_SOURCE && trip.source().equals(camp.tag(3, 2).pos()) ? trip.count() : 0;
                coming += trip.target().equals(camp.tag(6, 2).pos()) ? load : 0;
                filling += trip.target().equals(camp.tag(8, 2).pos()) ? load : 0;
            }
            camp.check(leaving <= dump.countItem(COBBLE), leaving + " are promised of " + dump.countItem(COBBLE));
            camp.check(coming + request.countItem(COBBLE) <= 37, "More than 37 are on their way to the request");
            camp.check(filling + small.countItem(COBBLE) <= 64, "More is on its way than there is room for");
        });
        helper.succeedWhen(() -> {
            camp.check(dump.isEmpty() && request.countItem(COBBLE) == 37 && small.countItem(COBBLE) == 64 && big.countItem(COBBLE) == 39 && camp.trips().isEmpty(),
                    "Not carried yet: " + request.countItem(COBBLE) + ", " + small.countItem(COBBLE) + " and " + big.countItem(COBBLE));
            camp.check(senders.size() == 2, "Only one of the ports sent its wrights");
        });
    }

    /** Two kinds and one empty slot, with a wright at each port: only one of the kinds is sent. */
    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void twoKindsNeverCountOnTheSameEmptySlot(GameTestHelper helper) {
        var camp = new Camp(helper, 12);
        var one = camp.port(0, 0, 1);
        var other = camp.port(6, 0, 1);
        var dump = camp.tagged(one, ChestRole.DUMP, 3, 2, cobble(3), new ItemStack(Items.GRAVEL, 3));
        var store = camp.tagged(other, ChestRole.STORAGE, 6, 2, full(ItemStack.EMPTY));
        helper.onEachTick(() -> camp.check(camp.trips().stream().map(HaulTrip::item).distinct().count() <= 1L, "Two kinds are on their way to one slot"));
        helper.succeedWhen(() -> camp.check(helper.getTick() > 300 && camp.trips().isEmpty() && dump.countItem(COBBLE) + dump.countItem(Items.GRAVEL) == 3
                && store.countItem(COBBLE) + store.countItem(Items.GRAVEL) == 3, "Not carried yet"));
    }

    @GameTest(template = "test_empty", timeoutTicks = 400)
    public static void anotherPlayersChestsAreNeverUsed(GameTestHelper helper) {
        var camp = new Camp(helper, 5);
        var stranger = WrightsGameTestsStorage.player(helper, "Stranger");
        var mine = camp.port(0, 0, 0);
        var theirs = camp.port(stranger, 6, 0, 2);
        var dump = camp.tagged(mine, ChestRole.DUMP, 0, 2, cobble(8));
        camp.tagged(mine, ChestRole.STORAGE, 0, 4);
        camp.check(!camp.uses(theirs, 0, 2) && !camp.uses(theirs, 0, 4) && camp.storage(theirs).stock() == null, "A stranger's port uses the chests");
        helper.runAfterDelay(200, () -> {
            camp.check(dump.countItem(COBBLE) == 8 && camp.trips().isEmpty(), "A stranger's wright carried");
            helper.succeed();
        });
    }

    /** Which ports share follows the ports at once: the switch, a port that goes or comes, and never another world. */
    @GameTest(template = "test_empty")
    public static void sharingFollowsWhichPortsWorkTogether(GameTestHelper helper) {
        var camp = new Camp(helper, 6);
        var one = camp.port(0, 0, 0);
        var other = camp.port(6, 0, 0);
        camp.tagged(other, ChestRole.STORAGE, 6, 2);
        camp.check(camp.uses(one, 6, 2), "Not shared");
        other.setJoins(false);
        camp.check(!camp.uses(one, 6, 2) && camp.uses(other, 6, 2), "Shared with a port that works alone");
        other.setJoins(true);
        camp.check(camp.uses(one, 6, 2), "Not shared again");
        // The same spot in another world, with a chest there.
        var nether = GlobalPos.of(Level.NETHER, one.getBlockPos().above(3));
        var chest = GlobalPos.of(Level.NETHER, one.getBlockPos().above(4));
        WrightLedger.get(camp.server).remember(camp.owner.getUUID(), Level.NETHER, nether.pos(), 0, "", 1, true);
        camp.ledger().put(new ChestTag(chest, null, camp.owner.getUUID(), nether, ChestRole.STORAGE, ChestFilter.any(), 99, "", false));
        camp.check(!camp.storage(one).net().chests().contains(camp.ledger().tag(chest))
                && SharedNets.of(camp.server, camp.ledger(), nether, true).chests().equals(List.of(camp.ledger().tag(chest))), "Ports of two worlds share chests");
        WrightLedger.get(camp.server).forget(Level.NETHER, nether.pos());
        camp.ledger().remove(chest);
        camp.level.removeBlock(other.getBlockPos(), false);
        camp.look();
        // The chest joined the port that is left, which covers it.
        camp.check(camp.uses(one, 6, 2) && camp.tag(6, 2).port().equals(camp.at(one.getBlockPos())), "The chest of the broken port is not the other's");
        var third = camp.port(3, 6, 0);
        camp.check(camp.uses(third, 6, 2), "A new port does not share");
        helper.succeed();
    }

    /** The ports are parted while a loaded wright is in the air to a chest of the other. */
    @GameTest(template = "test_empty", timeoutTicks = 1600)
    public static void nothingIsLostWhenThePortsArePartedWithCargoInTheAir(GameTestHelper helper) {
        var camp = new Camp(helper, 7);
        var home = camp.port(0, 0, 1);
        var other = camp.port(12, 0, 0);
        var dump = camp.tagged(home, ChestRole.DUMP, 0, 2, cobble(8));
        var store = camp.tagged(other, ChestRole.STORAGE, 12, 4);
        boolean[] parted = new boolean[1];
        camp.nothingLost(8);
        helper.onEachTick(() -> {
            if (!parted[0] && camp.trips().stream().anyMatch(trip -> trip.carried() > 0)) {
                parted[0] = true;
                other.setJoins(false);
            }
        });
        helper.succeedWhen(() -> {
            camp.check(parted[0] && camp.trips().isEmpty(), "Still in the air");
            camp.check(store.isEmpty() && dump.countItem(COBBLE) + camp.ledger().heldCount(camp.at(home.getBlockPos()), COBBLE) == 8, "It used the chest of a port it no longer works with");
        });
    }

    /** The other port is broken while a loaded wright is on its way to a chest of it. */
    @GameTest(template = "test_empty", timeoutTicks = 1600)
    public static void nothingIsLostWhenTheOtherPortIsBrokenWithCargoInTheAir(GameTestHelper helper) {
        var camp = new Camp(helper, 8);
        var home = camp.port(0, 0, 1);
        var other = camp.port(12, 0, 0);
        camp.tagged(home, ChestRole.DUMP, 0, 2, cobble(30));
        var store = camp.tagged(other, ChestRole.STORAGE, 12, 4);
        boolean[] broken = new boolean[1];
        camp.nothingLost(30);
        helper.onEachTick(() -> {
            if (!broken[0] && camp.trips().stream().anyMatch(trip -> trip.carried() > 0)) {
                broken[0] = true;
                camp.level.removeBlock(other.getBlockPos(), false);
                camp.look();
            }
        });
        helper.succeedWhen(() -> camp.check(broken[0] && store.countItem(COBBLE) == 30 && camp.trips().isEmpty(), "Not carried yet: " + store.countItem(COBBLE)));
    }

    /** A haul whose port sleeps ends in time without waking it: the chests are free again, and what was carried waits at the port. */
    @GameTest(template = "test_empty")
    public static void aHaulOfAPortThatIsNotLoadedEndsAndKeepsItsItems(GameTestHelper helper) {
        var camp = new Camp(helper, 9);
        var far = GlobalPos.of(camp.level.dimension(), camp.corner.offset(200_000, 0, 200_000));
        var here = camp.at(camp.corner);
        long old = camp.level.getGameTime() - com.wrights.WrightsConfig.haulTripTicks() - 1L;
        var loaded = new HaulTrip(UUID.randomUUID(), far, UUID.randomUUID(), here, here, COBBLE, 12, old);
        loaded.load(cobble(12));
        loaded.phase(HaulTrip.Phase.TO_TARGET);
        var young = new HaulTrip(UUID.randomUUID(), far, UUID.randomUUID(), here, here, COBBLE, 5, camp.level.getGameTime());
        camp.ledger().addTrip(loaded);
        camp.ledger().addTrip(young);
        helper.runAfterDelay(3, () -> {
            camp.check(camp.ledger().trip(loaded.id()) == null && camp.ledger().heldCount(far, COBBLE) == 12, "The old haul has not ended with its 12 cobblestone kept");
            camp.check(camp.ledger().trip(young.id()) != null, "A haul that has time left was ended");
            camp.check(!camp.level.isLoaded(far.pos()), "The port was woken");
            camp.ledger().removeTrip(young.id());
            camp.ledger().takeAllHeld(far);
            helper.succeed();
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 600)
    public static void aChestThatIsNotLoadedIsToldOfAndNotWoken(GameTestHelper helper) {
        var camp = new Camp(helper, 10);
        var one = camp.port(0, 0, 1);
        var home = camp.at(one.getBlockPos());
        var far = GlobalPos.of(camp.level.dimension(), camp.corner.offset(200_000, 0, 200_000));
        camp.ledger().put(new ChestTag(far, null, camp.owner.getUUID(), home, ChestRole.STORAGE, ChestFilter.any(), 0, "", false));
        camp.check(camp.storage(one).missing(DigitalLink.NONE) == PortStorage.Problem.AWAY, "Told " + camp.storage(one).missing(DigitalLink.NONE));
        camp.tagged(one, ChestRole.STORAGE, 0, 2, full(new ItemStack(Items.DIRT, 64)));
        camp.check(camp.storage(one).refusal(DigitalLink.NONE, List.of(cobble(1))) == PortStorage.Problem.AWAY, "A far chest with room counts as full");
        camp.tagged(one, ChestRole.REQUEST, 2, 2);
        camp.want(2, 2, 4);
        helper.onEachTick(camp::look);
        helper.succeedWhen(() -> {
            var wait = StorageWaits.of(camp.tag(2, 2).pos());
            camp.check(wait != null && wait.reason() == WaitReason.NOT_LOADED && wait.item() == COBBLE, "Told " + wait);
            camp.check(!camp.level.isLoaded(far.pos()), "The far chest was woken");
            camp.ledger().remove(far);
        });
    }

    /** Three ports in a row, the first and the last far from each other. With Wormhole the wright goes through portals between them, and carries all. */
    @GameTest(template = "test_empty", timeoutTicks = 2400, batch = "shared_far")
    public static void aWrightCarriesToTheFarEndOfALongRowOfPorts(GameTestHelper helper) {
        farEnd(helper, true);
    }

    /** Without the research it flies all of the way. */
    @GameTest(template = "test_empty", timeoutTicks = 2400, batch = "shared_far_flown")
    public static void aWrightFliesToTheFarEndOfALongRowOfPorts(GameTestHelper helper) {
        farEnd(helper, false);
    }

    private static void farEnd(GameTestHelper helper, boolean wormhole) {
        var camp = new Camp(helper, wormhole ? 11 : 13);
        if (wormhole) {
            WrightsGameTestsPortal.research(camp.level, camp.owner.getUUID(), com.wrights.research.ResearchNode.WORMHOLE);
        }
        int[] row = {0, 90, 180};
        List<ChunkPos> forced = new ArrayList<>();
        for (int x : row) {
            var chunk = Chunks.at(camp.corner.offset(x, 0, 0));
            forced.add(chunk);
            camp.level.setChunkForced(Chunks.x(chunk), Chunks.z(chunk), true);
            camp.level.getChunk(Chunks.x(chunk), Chunks.z(chunk));
        }
        Runnable release = () -> forced.forEach(chunk -> camp.level.setChunkForced(Chunks.x(chunk), Chunks.z(chunk), false));
        BooleanSupplier awake = () -> java.util.Arrays.stream(row).allMatch(x -> camp.level.isPositionEntityTicking(camp.corner.offset(x, 0, 0)));
        Container[] chests = new Container[2];
        boolean[] portal = new boolean[1];
        helper.onEachTick(() -> {
            if (chests[0] == null) {
                WrightsGameTestsLand.awaken(camp.level, awake);
            }
            if (chests[0] == null && awake.getAsBoolean()) {
                var home = camp.port(0, 0, 1);
                camp.port(90, 0, 0);
                var last = camp.port(180, 0, 0);
                chests[0] = camp.tagged(home, ChestRole.DUMP, 0, 2, cobble(20));
                chests[1] = camp.tagged(last, ChestRole.STORAGE, 180, 2);
            }
            if (chests[0] != null) {
                camp.check(camp.all() == 20, "There are " + camp.all() + " cobblestone, not 20");
                portal[0] |= camp.trips().stream().anyMatch(trip -> trip.carried() > 0 && camp.level.getEntity(trip.entityId()) instanceof DroneEntity drone
                        && drone.portalStage() == com.wrights.drone.PortalTrip.Stage.ENTER);
            }
            if (helper.getTick() == 2390) {
                release.run();
            }
        });
        helper.succeedWhen(() -> {
            camp.check(chests[1] != null && chests[1].countItem(COBBLE) == 20 && camp.trips().isEmpty(), "Not carried yet");
            camp.check(portal[0] == wormhole, wormhole ? "It flew all the way" : "It went through a portal without the research");
            release.run();
        });
    }
}
