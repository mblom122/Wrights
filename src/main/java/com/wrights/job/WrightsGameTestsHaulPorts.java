package com.wrights.job;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.crew.CrewBook;
import com.wrights.crew.CrewChoice;
import com.wrights.crew.JobType;
import com.wrights.drone.Swarm;
import com.wrights.logistics.ChestRole;
import com.wrights.logistics.ChestTag;
import com.wrights.logistics.HaulDispatch;
import com.wrights.logistics.HaulTrip;
import com.wrights.logistics.NetKey;
import com.wrights.logistics.StorageIndex;
import com.wrights.logistics.StorageLedger;
import com.wrights.logistics.StorageNet;
import com.wrights.logistics.StorageNets;
import com.wrights.logistics.StorageWaits;
import com.wrights.logistics.WaitReason;

/** Hauling with more than one port: a port that is broken with cargo in the air, and another answer in {@link HaulDispatch}. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsHaulPorts {
    private static final BlockPos SECOND_PORT = new BlockPos(2, 1, 2);
    private static final BlockPos DUMP = new BlockPos(2, 1, 0);
    private static final BlockPos STORE = new BlockPos(0, 1, 2);
    private static final BlockPos BOUND = new BlockPos(1, 1, 1);

    private WrightsGameTestsHaulPorts() {
    }

    private static WrightportBlockEntity port(GameTestHelper helper, ServerPlayer owner, BlockPos relative, int wrights) {
        var level = helper.getLevel();
        var at = helper.absolutePos(relative);
        level.setBlockAndUpdate(at, ModBlocks.WRIGHTPORT.get().defaultBlockState());
        var port = (WrightportBlockEntity) level.getBlockEntity(at);
        port.assignOwner(owner.getUUID(), owner.getGameProfile().getName());
        for (int i = 0; i < wrights; i++) {
            port.setSwarm(port.swarm().addUnit());
        }
        port.energyStorage().loadAmount(10000);
        return port;
    }

    private static Container tagged(GameTestHelper helper, ServerPlayer owner, BlockPos relative, ChestRole role, WrightportBlockEntity port, ItemStack... stacks) {
        var barrel = WrightsGameTestsStorage.barrel(helper, relative, stacks);
        var outcome = StorageNets.tag(owner, helper.getLevel(), helper.absolutePos(relative), role, null, port == null ? null : port.getBlockPos());
        helper.assertTrue(outcome.ok(), "Could not tag " + relative + " as " + role + ": " + outcome);
        return barrel;
    }

    private static GlobalPos at(GameTestHelper helper, BlockPos relative) {
        return GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(relative));
    }

    private static StorageLedger ledger(GameTestHelper helper) {
        return StorageLedger.get(helper.getLevel().getServer());
    }

    private static List<HaulTrip> trips(GameTestHelper helper, BlockPos port) {
        return ledger(helper).trips().stream().filter(trip -> trip.port().equals(at(helper, port))).toList();
    }

    private static int lying(GameTestHelper helper) {
        return helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(helper.absolutePos(BlockPos.ZERO)).inflate(6.0D),
                item -> item.getItem().is(Items.COBBLESTONE)).stream().mapToInt(item -> item.getItem().getCount()).sum();
    }

    /** The port is broken with a loaded wright in the air. The other port takes the chests over, and every item is there all the way. */
    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void cargoInTheAirIsKeptWhenItsPortIsBrokenAndTheChestsJoinAnother(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Breaker");
        var first = port(helper, owner, BlockPos.ZERO.above(), 1);
        var second = port(helper, owner, SECOND_PORT, 1);
        var dump = tagged(helper, owner, DUMP, ChestRole.DUMP, first, new ItemStack(Items.COBBLESTONE, 40));
        var store = tagged(helper, owner, STORE, ChestRole.STORAGE, first);
        boolean[] broken = new boolean[1];
        helper.onEachTick(() -> {
            int air = ledger(helper).trips().stream().filter(trip -> trip.port().equals(at(helper, BlockPos.ZERO.above())) || trip.port().equals(at(helper, SECOND_PORT)))
                    .mapToInt(HaulTrip::carried).sum();
            if (!broken[0] && air > 0) {
                broken[0] = true;
                level.removeBlock(first.getBlockPos(), false);
                // The chests are looked at before the haul is: they have another port while the cargo is still in the air.
                StorageIndex.look(level.getServer(), ledger(helper), at(helper, STORE));
                StorageIndex.look(level.getServer(), ledger(helper), at(helper, DUMP));
                helper.assertTrue(at(helper, SECOND_PORT).equals(ledger(helper).tag(at(helper, STORE)).port()) && at(helper, SECOND_PORT).equals(ledger(helper).tag(at(helper, DUMP)).port()),
                        "The chests did not join the other port");
            }
            int all = dump.countItem(Items.COBBLESTONE) + store.countItem(Items.COBBLESTONE) + air + lying(helper);
            helper.assertTrue(all == 40, "There are " + all + " cobblestone, not 40");
        });
        helper.succeedWhen(() -> helper.assertTrue(broken[0] && store.countItem(Items.COBBLESTONE) == 40 && trips(helper, SECOND_PORT).isEmpty()
                && trips(helper, BlockPos.ZERO.above()).isEmpty() && second.energyStored() < 10000,
                "The other port has not finished: " + store.countItem(Items.COBBLESTONE) + " of 40 in the Storage chest"));
    }

    /** A chest that lost its port still waits for one after it became the other half of a double chest, and after a save. */
    @GameTest(template = "test_empty", timeoutTicks = 400)
    public static void aChestWithoutItsPortStillWaitsForOneAsADoubleChestAndAfterASave(GameTestHelper helper) {
        var level = helper.getLevel();
        var server = level.getServer();
        var owner = WrightsGameTestsStorage.player(helper, "Joiner");
        var port = port(helper, owner, BlockPos.ZERO.above(), 0);
        // Tried with the tag on either half: one of the two is the half a tag moves to.
        for (BlockPos[] pair : new BlockPos[][] {{new BlockPos(1, 1, 1), new BlockPos(2, 1, 1)}, {new BlockPos(2, 1, 2), new BlockPos(1, 1, 2)}}) {
            helper.setBlock(pair[0], Blocks.CHEST);
            helper.assertTrue(StorageNets.tag(owner, level, helper.absolutePos(pair[0]), ChestRole.STORAGE, null).ok(), "Not tagged");
        }
        level.removeBlock(port.getBlockPos(), false);
        for (BlockPos[] pair : new BlockPos[][] {{new BlockPos(1, 1, 1), new BlockPos(2, 1, 1)}, {new BlockPos(2, 1, 2), new BlockPos(1, 1, 2)}}) {
            StorageIndex.look(server, ledger(helper), at(helper, pair[0]));
            helper.assertTrue(ledger(helper).portless().contains(at(helper, pair[0])), "It does not wait for a port");
            boolean east = pair[1].getX() > pair[0].getX();
            var chest = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, net.minecraft.core.Direction.NORTH);
            level.setBlock(helper.absolutePos(pair[0]), chest.setValue(ChestBlock.TYPE, east ? ChestType.LEFT : ChestType.RIGHT), 2);
            level.setBlock(helper.absolutePos(pair[1]), chest.setValue(ChestBlock.TYPE, east ? ChestType.RIGHT : ChestType.LEFT), 2);
            StorageIndex.look(server, ledger(helper), at(helper, pair[0]));
            ChestTag tag = StorageNets.tagAt(level, helper.absolutePos(pair[0]));
            helper.assertTrue(tag != null && tag.other() != null && ledger(helper).portless().contains(tag.pos()), "As a double chest it no longer waits: " + tag);
        }
        var registries = level.registryAccess();
        var saved = ledger(helper).save(new CompoundTag(), registries);
        helper.assertTrue(StorageLedger.load(saved, registries).portless().equals(ledger(helper).portless()), "Not the same after a save");
        // A world from before knows nothing of it.
        saved.remove("portless");
        helper.assertTrue(StorageLedger.load(saved, registries).portless().isEmpty() && StorageLedger.load(saved, registries).all().size() == ledger(helper).all().size(), "An old world does not load");
        var next = port(helper, owner, BlockPos.ZERO.above(), 0);
        helper.succeedWhen(() -> {
            for (BlockPos chest : List.of(new BlockPos(1, 1, 1), new BlockPos(2, 1, 2))) {
                ChestTag tag = StorageNets.tagAt(level, helper.absolutePos(chest));
                helper.assertTrue(tag != null && tag.port() != null && tag.port().pos().equals(next.getBlockPos()), "It did not join the new port: " + tag);
            }
        });
    }

    /** Ports that share their chests, for this test's two ports only. A port the player bound a chest to brings things to that chest alone. */
    private record Shared(HaulDispatch others, List<GlobalPos> ports) implements HaulDispatch {
        @Override
        public List<NetKey> ports(StorageLedger ledger) {
            List<NetKey> all = new ArrayList<>(others.ports(ledger));
            ports.stream().map(NetKey::placed).filter(key -> !all.contains(key)).forEach(all::add);
            return all;
        }

        @Override
        public StorageNet together(StorageLedger ledger, NetKey net) {
            if (!ports.contains(net.port())) {
                return others.together(ledger, net);
            }
            List<ChestTag> chests = new ArrayList<>();
            ports.forEach(port -> chests.addAll(ledger.net(NetKey.placed(port)).chests()));
            boolean bound = chests.stream().anyMatch(chest -> chest.bound() && net.port().equals(chest.port()));
            chests.removeIf(chest -> bound && chest.role() == ChestRole.STORAGE && !(chest.bound() && net.port().equals(chest.port())));
            return new StorageNet(net, chests);
        }

        @Override
        public List<Swarm.Unit> carriers(MinecraftServer server, StorageLedger ledger, ServerLevel level, WrightportBlockEntity port) {
            List<Swarm.Unit> all = new ArrayList<>(others.carriers(server, ledger, level, port));
            for (GlobalPos other : ports) {
                if (ports.contains(GlobalPos.of(level.dimension(), port.getBlockPos())) && !other.pos().equals(port.getBlockPos())
                        && level.getBlockEntity(other.pos()) instanceof WrightportBlockEntity home) {
                    all.addAll(others.carriers(server, ledger, level, home));
                }
            }
            return all;
        }

        @Override
        public WrightportBlockEntity payer(ServerLevel level, WrightportBlockEntity port, Swarm.Unit wright) {
            for (GlobalPos other : ports) {
                if (level.getBlockEntity(other.pos()) instanceof WrightportBlockEntity home && home.swarm().units().stream().anyMatch(unit -> unit.id().equals(wright.id()))) {
                    return home;
                }
            }
            return others.payer(level, port, wright);
        }
    }

    /**
     * Another answer can be put in: a port with a chest bound to it uses that chest alone, also when it is full, and
     * a port with no chest of its own works on the chests of the whole network, with its own wrights and energy.
     */
    @GameTest(template = "test_empty", timeoutTicks = 2400, batch = "haul_dispatch")
    public static void portsThatShareChestsFollowTheirOwnBoundChest(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Sharer");
        var own = port(helper, owner, BlockPos.ZERO.above(), 1);
        var other = port(helper, owner, SECOND_PORT, 0);
        ItemStack[] full = new ItemStack[27];
        java.util.Arrays.setAll(full, slot -> new ItemStack(Items.DIRT, 64));
        full[0] = new ItemStack(Items.COBBLESTONE, 60);
        var bound = WrightsGameTestsStorage.barrel(helper, BOUND, full);
        StorageNets.portChestBound(level, own.getBlockPos(), helper.absolutePos(BOUND), owner.getUUID());
        var dump = tagged(helper, owner, DUMP, ChestRole.DUMP, own, new ItemStack(Items.COBBLESTONE, 20));
        var store = tagged(helper, owner, STORE, ChestRole.STORAGE, own);
        HaulDispatch before = HaulDispatch.get();
        HaulDispatch.set(new Shared(before, List.of(at(helper, BlockPos.ZERO.above()), at(helper, SECOND_PORT))));
        helper.onEachTick(() -> {
            if (helper.getTick() == 2390) {
                HaulDispatch.set(before);
            }
        });
        long[] filled = {-1L};
        int[] paid = new int[1];
        helper.succeedWhen(() -> {
            if (filled[0] < 0L) {
                helper.assertTrue(bound.countItem(Items.COBBLESTONE) == 64 && trips(helper, BlockPos.ZERO.above()).isEmpty(), "The bound chest is not full yet");
                filled[0] = helper.getTick();
                paid[0] = own.energyStored();
            }
            // The bound chest is full. For a while nothing goes anywhere else, though the other chest is empty.
            if (helper.getTick() < filled[0] + 200L) {
                helper.assertTrue(store.isEmpty(), "A port with a bound chest used another");
                helper.assertTrue(false, "Waiting to see that nothing moves");
            }
            if (other.swarm().units().isEmpty()) {
                helper.assertTrue(dump.countItem(Items.COBBLESTONE) == 16, "The Dump chest holds " + dump.countItem(Items.COBBLESTONE) + ", not 16");
                other.setSwarm(other.swarm().addUnit());
            }
            helper.assertTrue(store.countItem(Items.COBBLESTONE) == 16 && dump.isEmpty() && trips(helper, SECOND_PORT).isEmpty(), "The other port has not emptied the Dump chest");
            helper.assertTrue(own.energyStored() == paid[0] && other.energyStored() < 10000, "The wrong port paid: " + own.energyStored() + " and " + other.energyStored());
            HaulDispatch.set(before);
        });
    }

    private static void watch(GameTestHelper helper, BlockPos... chests) {
        helper.onEachTick(() -> {
            for (BlockPos chest : chests) {
                StorageIndex.look(helper.getLevel().getServer(), ledger(helper), at(helper, chest));
            }
        });
    }

    private static WaitReason reason(GameTestHelper helper, BlockPos chest) {
        var wait = StorageWaits.of(at(helper, chest));
        return wait == null ? null : wait.reason();
    }

    /** Energy for one item is not energy for the load that waits: the port sends nobody, and the chest says why. */
    @GameTest(template = "test_empty", timeoutTicks = 1600)
    public static void aPortThatCannotPayForTheWholeLoadIsToldOf(GameTestHelper helper) {
        var owner = WrightsGameTestsStorage.player(helper, "Nearly");
        var port = port(helper, owner, BlockPos.ZERO.above(), 1);
        port.energyStorage().loadAmount(com.wrights.WrightsConfig.haulEnergy(1));
        var dump = tagged(helper, owner, DUMP, ChestRole.DUMP, port, new ItemStack(Items.COBBLESTONE, 64));
        var store = tagged(helper, owner, STORE, ChestRole.STORAGE, port);
        watch(helper, DUMP);
        boolean[] told = new boolean[1];
        helper.succeedWhen(() -> {
            if (!told[0]) {
                helper.assertTrue(reason(helper, DUMP) == WaitReason.NO_POWER, "Told " + reason(helper, DUMP));
                told[0] = true;
                port.energyStorage().loadAmount(10000);
            }
            helper.assertTrue(dump.isEmpty() && store.countItem(Items.COBBLESTONE) == 64 && reason(helper, DUMP) == null, "Not all carried yet, told " + reason(helper, DUMP));
        });
    }

    /** Tagged first and the port set down after: a port covers it, so the chest says to tag it again, and that helps. */
    @GameTest(template = "test_empty", timeoutTicks = 1600)
    public static void aChestTaggedBeforeItsPortSaysToTagItAgain(GameTestHelper helper) {
        var owner = WrightsGameTestsStorage.player(helper, "Early");
        var dump = tagged(helper, owner, DUMP, ChestRole.DUMP, null, new ItemStack(Items.COBBLESTONE, 5));
        var port = port(helper, owner, BlockPos.ZERO.above(), 1);
        var store = tagged(helper, owner, STORE, ChestRole.STORAGE, port);
        watch(helper, DUMP);
        boolean[] told = new boolean[1];
        helper.succeedWhen(() -> {
            if (!told[0]) {
                helper.assertTrue(reason(helper, DUMP) == WaitReason.NOT_JOINED, "Told " + reason(helper, DUMP));
                told[0] = true;
                helper.assertTrue(StorageNets.untag(owner, helper.getLevel(), helper.absolutePos(DUMP), false).ok()
                        && StorageNets.tag(owner, helper.getLevel(), helper.absolutePos(DUMP), ChestRole.DUMP, null).ok(), "Could not tag it again");
            }
            helper.assertTrue(dump.isEmpty() && store.countItem(Items.COBBLESTONE) == 5 && reason(helper, DUMP) == null, "Not carried yet, told " + reason(helper, DUMP));
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 1600)
    public static void wrightsThatMayNotCarryAreToldOf(GameTestHelper helper) {
        var owner = WrightsGameTestsStorage.player(helper, "Strict");
        var port = port(helper, owner, BlockPos.ZERO.above(), 1);
        var book = CrewBook.get(helper.getLevel().getServer());
        book.choose(owner.getUUID(), JobType.HAUL, new CrewChoice(CrewChoice.Mode.EVERYONE, java.util.Set.of(), java.util.Set.of(port.swarm().units().getFirst().id()), false));
        var dump = tagged(helper, owner, DUMP, ChestRole.REQUEST, port);
        helper.assertTrue(StorageNets.want(owner, helper.getLevel(), helper.absolutePos(DUMP), ResourceLocation.parse("minecraft:cobblestone"), 5, false).ok(), "No request line");
        tagged(helper, owner, STORE, ChestRole.STORAGE, port, new ItemStack(Items.COBBLESTONE, 9));
        watch(helper, DUMP, STORE);
        boolean[] told = new boolean[1];
        helper.succeedWhen(() -> {
            if (!told[0]) {
                helper.assertTrue(reason(helper, DUMP) == WaitReason.NOT_ALLOWED, "Told " + reason(helper, DUMP));
                told[0] = true;
                book.choose(owner.getUUID(), JobType.HAUL, CrewChoice.EVERYONE);
            }
            helper.assertTrue(dump.countItem(Items.COBBLESTONE) == 5 && reason(helper, DUMP) == null, "Not carried yet, told " + reason(helper, DUMP));
        });
    }
}
