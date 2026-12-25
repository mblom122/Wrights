package com.wrights.job;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.item.ModItems;
import com.wrights.logistics.ChestFilter;
import com.wrights.logistics.ChestFilter.Rule;
import com.wrights.logistics.ChestPlates;
import com.wrights.logistics.ChestRole;
import com.wrights.logistics.HaulPlanner;
import com.wrights.logistics.HaulTrip;
import com.wrights.logistics.HeldCargo;
import com.wrights.logistics.MachineAccess;
import com.wrights.logistics.StorageBoard;
import com.wrights.logistics.StorageBoards;
import com.wrights.logistics.StorageEdits;
import com.wrights.logistics.StorageIndex;
import com.wrights.logistics.StorageLedger;
import com.wrights.logistics.StorageNets;
import com.wrights.logistics.StorageNets.Outcome;
import com.wrights.network.StoragePayloads;

/**
 * What a wright carries and no chest takes is never put on the ground: it waits at the port, in the ledger, until
 * a chest takes it or the owner does. In every test here the owner is away, as a player who has logged off is,
 * and every item is counted on every tick.
 */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsHeld {
    private static final ResourceLocation RAW_IRON = ResourceLocation.parse("minecraft:raw_iron");
    private static final ResourceLocation COAL = ResourceLocation.parse("minecraft:coal");
    private static final ResourceLocation IRON_INGOT = ResourceLocation.parse("minecraft:iron_ingot");
    private static final ResourceLocation COBBLE = ResourceLocation.parse("minecraft:cobblestone");
    private static final BlockPos PORT = new BlockPos(0, 1, 0);
    private static final BlockPos STORE = new BlockPos(2, 1, 0);
    private static final BlockPos MACHINE = new BlockPos(0, 1, 2);
    private static final BlockPos INGOTS = new BlockPos(2, 1, 2);
    /** Ingots that lie in the furnace at the start: more than one load, so that some stay behind. */
    private static final int MADE = 12;

    private WrightsGameTestsHeld() {
    }

    // ------------------------------------------------------------------ helpers

    private static WrightportBlockEntity port(GameTestHelper helper, ServerPlayer owner, int wrights) {
        var port = WrightsGameTestsStorage.port(helper, owner);
        var swarm = port.swarm();
        for (int i = 0; i < wrights; i++) {
            swarm = swarm.addUnit();
        }
        port.setSwarm(swarm);
        port.energyStorage().loadAmount(20000);
        helper.assertTrue(helper.getLevel().getServer().getPlayerList().getPlayer(owner.getUUID()) == null, "The owner is not away");
        return port;
    }

    private static Container chest(GameTestHelper helper, ServerPlayer owner, BlockPos relative, ChestRole role, ChestFilter filter, ItemStack... stacks) {
        var barrel = WrightsGameTestsStorage.barrel(helper, relative, stacks);
        var outcome = StorageNets.tag(owner, helper.getLevel(), helper.absolutePos(relative), role, filter);
        helper.assertTrue(outcome.ok(), "Could not tag " + relative + " as " + role + ": " + outcome.outcome());
        return barrel;
    }

    private static ChestFilter takes(ResourceLocation item) {
        return ChestFilter.rules(List.of(Rule.take(item)));
    }

    /** A furnace tagged as a machine that is fed raw iron, with this many ingots lying in it. */
    private static Container furnace(GameTestHelper helper, ServerPlayer owner, int ingots) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(MACHINE);
        level.setBlockAndUpdate(pos, Blocks.FURNACE.defaultBlockState());
        var outcome = StorageNets.tag(owner, level, pos, ChestRole.MACHINE, takes(RAW_IRON));
        helper.assertTrue(outcome.ok(), "Could not tag the furnace: " + outcome.outcome());
        Container furnace = (Container) level.getBlockEntity(pos);
        if (ingots > 0) {
            furnace.setItem(2, new ItemStack(Items.IRON_INGOT, ingots));
        }
        return furnace;
    }

    private static GlobalPos home(GameTestHelper helper) {
        return GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(PORT));
    }

    private static StorageLedger ledger(GameTestHelper helper) {
        return StorageLedger.get(helper.getLevel().getServer());
    }

    private static int held(GameTestHelper helper, Item item) {
        return ledger(helper).heldCount(home(helper), item);
    }

    private static List<HaulTrip> trips(GameTestHelper helper) {
        GlobalPos home = home(helper);
        return ledger(helper).trips().stream().filter(trip -> trip.port().equals(home)).toList();
    }

    private static int carried(GameTestHelper helper, Item item) {
        int total = 0;
        for (HaulTrip trip : trips(helper)) {
            for (ItemStack stack : trip.cargo()) {
                total += stack.is(item) ? stack.getCount() : 0;
            }
        }
        return total;
    }

    private static int slot(Container container, int slot, Item item) {
        return container.getItem(slot).is(item) ? container.getItem(slot).getCount() : 0;
    }

    private static Container at(GameTestHelper helper, BlockPos relative) {
        return helper.getLevel().getBlockEntity(helper.absolutePos(relative)) instanceof Container container ? container : null;
    }

    private static int in(GameTestHelper helper, BlockPos relative, Item item) {
        Container container = at(helper, relative);
        return container == null ? 0 : container.countItem(item);
    }

    private static int ground(GameTestHelper helper, Item item) {
        int total = 0;
        for (ItemEntity lying : helper.getLevel().getEntitiesOfClass(ItemEntity.class, around(helper))) {
            total += item == null || lying.getItem().is(item) ? lying.getItem().getCount() : 0;
        }
        return total;
    }

    /** The test's own blocks and two blocks around them: not as far as the test that stands next to it. */
    private static AABB around(GameTestHelper helper) {
        return AABB.encapsulatingFullBlocks(helper.absolutePos(new BlockPos(0, 0, 0)), helper.absolutePos(new BlockPos(2, 3, 2))).inflate(2.0D);
    }

    private static String lying(GameTestHelper helper) {
        StringBuilder all = new StringBuilder();
        for (ItemEntity lying : helper.getLevel().getEntitiesOfClass(ItemEntity.class, around(helper))) {
            all.append(lying.getItem()).append(" at ").append(lying.blockPosition().subtract(helper.absolutePos(BlockPos.ZERO)).toShortString()).append("; ");
        }
        return all.toString();
    }

    private static void fill(Container container, Item item) {
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            container.setItem(slot, new ItemStack(item, 64));
        }
    }

    /** A player has the chest open and closes it again: that is when the index looks at it at once. */
    private static void openAndClose(ServerPlayer player, BlockPos pos) {
        ChestPlates.clicked(player, pos);
        ChestPlates.opened(player, player.inventoryMenu);
        ChestPlates.closed(player);
    }

    /** Every ingot of the furnace is in the furnace, a chest, a wright's hold or waiting at the port, and nothing lies on the ground. */
    private static void countIngots(GameTestHelper helper, String when) {
        int furnace = at(helper, MACHINE) == null ? 0 : slot(at(helper, MACHINE), 2, Items.IRON_INGOT);
        int all = furnace + in(helper, INGOTS, Items.IRON_INGOT) + carried(helper, Items.IRON_INGOT) + held(helper, Items.IRON_INGOT);
        helper.assertTrue(ground(helper, null) == 0, "On the ground " + when + ": " + lying(helper));
        helper.assertTrue(all == MADE, "There are " + all + " ingots of " + MADE + " " + when + ": " + furnace + " in the furnace, " + in(helper, INGOTS, Items.IRON_INGOT)
                + " in the chest, " + carried(helper, Items.IRON_INGOT) + " carried, " + held(helper, Items.IRON_INGOT) + " at the port");
    }

    /**
     * A full stop and start of the server, as far as the storage net goes: the ledger is written as it goes into
     * the world's save and read again, the port and the blocks given are read again from what their chunks hold,
     * the flying wrights are gone, since one that carries is not saved, and everything kept in memory is forgotten.
     */
    private static void restart(GameTestHelper helper, BlockPos... blocks) {
        ServerLevel level = helper.getLevel();
        var server = level.getServer();
        var registries = level.registryAccess();
        StorageLedger read = StorageLedger.load(StorageLedger.get(server).save(new CompoundTag(), registries), registries);
        server.overworld().getDataStorage().set(StorageLedger.DATA_ID, read);
        BlockPos home = helper.absolutePos(PORT);
        for (var flyer : level.getEntitiesOfClass(com.wrights.entity.DroneEntity.class, new AABB(home).inflate(24.0D))) {
            flyer.discard();
        }
        WrightsGameTestsBigChestNetworks.reload(level, home, new CompoundTag());
        for (BlockPos relative : blocks) {
            WrightsGameTestsBigChestNetworks.reload(level, helper.absolutePos(relative), new CompoundTag());
        }
        StorageIndex.reset();
        HaulPlanner.reset();
        com.wrights.logistics.StorageSync.reset();
        StorageBoards.reset();
        com.wrights.logistics.ChestSorter.reset();
        helper.assertTrue(StorageLedger.get(server) == read, "The ledger that was read is not the one in use");
    }

    /**
     * The furnace holds twelve ingots and the ingot chest takes them. When the first load is in the air, something
     * happens to the chest. Then the load must wait at the port, the rest must stay in the furnace, and when the
     * chest takes ingots again all twelve must end in it.
     *
     * @param how 0: the chest fills up; 1: it loses its tag; 2: it is broken
     */
    private static void ingotChestFails(GameTestHelper helper, String name, int how) {
        ServerLevel level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, name);
        port(helper, owner, 1);
        chest(helper, owner, INGOTS, ChestRole.STORAGE, takes(IRON_INGOT));
        furnace(helper, owner, MADE);
        BlockPos chest = helper.absolutePos(INGOTS);
        int[] stage = {0, 0, 0};
        Set<UUID> flown = new HashSet<>();
        helper.onEachTick(() -> {
            countIngots(helper, "at stage " + stage[0]);
            int waits = held(helper, Items.IRON_INGOT);
            trips(helper).forEach(trip -> flown.add(trip.id()));
            if (stage[0] == 0 && carried(helper, Items.IRON_INGOT) > 0) {
                stage[2] = carried(helper, Items.IRON_INGOT);
                switch (how) {
                    case 0 -> fill(at(helper, INGOTS), Items.DIRT);
                    case 1 -> helper.assertTrue(StorageNets.untag(owner, level, chest, false).ok(), "Could not take the tag away");
                    default -> level.destroyBlock(chest, false);
                }
                stage[0] = 1;
            } else if (stage[0] == 1 && waits > 0 && trips(helper).isEmpty()) {
                helper.assertTrue(waits == stage[2], waits + " ingots wait at the port, and the wright carried " + stage[2]);
                stage[0] = 2;
                stage[1] = (int) helper.getTick();
                flown.clear();
            } else if (stage[0] == 2 && helper.getTick() == stage[1] + 700) {
                // Longer than a machine's output is left to gather: nothing more was fetched while a load waits.
                helper.assertTrue(waits == stage[2] && slot(at(helper, MACHINE), 2, Items.IRON_INGOT) == MADE - stage[2] && flown.isEmpty(),
                        "More was fetched while a load waited: " + waits + " at the port, " + flown.size() + " hauls flown");
                switch (how) {
                    case 0 -> at(helper, INGOTS).clearContent();
                    case 1 -> helper.assertTrue(StorageNets.tag(owner, level, chest, ChestRole.STORAGE, takes(IRON_INGOT)).ok(), "Could not tag it again");
                    default -> chest(helper, owner, INGOTS, ChestRole.STORAGE, takes(IRON_INGOT));
                }
                // The player who made room has had the chest open: it is looked at when they close it.
                openAndClose(owner, chest);
                stage[0] = 3;
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(stage[0] == 3 && in(helper, INGOTS, Items.IRON_INGOT) == MADE && held(helper, Items.IRON_INGOT) == 0 && trips(helper).isEmpty(),
                    "Not all in the chest yet: stage " + stage[0] + ", " + in(helper, INGOTS, Items.IRON_INGOT) + " of " + MADE + ", " + held(helper, Items.IRON_INGOT) + " at the port");
            WrightsMod.LOGGER.info("Held, {}: {} ingots waited at the port and none lay on the ground; all {} in the chest in the end", name, stage[2], MADE);
        });
    }

    // ------------------------------------------------------------------ what a machine made, and its chest fails

    @GameTest(template = "test_empty", timeoutTicks = 3000)
    public static void theIngotChestFillsWhileTheWrightFlies(GameTestHelper helper) {
        ingotChestFails(helper, "chest filled", 0);
    }

    @GameTest(template = "test_empty", timeoutTicks = 3000)
    public static void theIngotChestLosesItsTagWhileTheWrightFlies(GameTestHelper helper) {
        ingotChestFails(helper, "tag taken away", 1);
    }

    @GameTest(template = "test_empty", timeoutTicks = 3000)
    public static void theIngotChestIsBrokenWhileTheWrightFlies(GameTestHelper helper) {
        ingotChestFails(helper, "chest broken", 2);
    }

    /** Nothing takes what the furnace made: it is never taken out of the furnace at all. */
    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void whatAMachineMadeStaysInItWhileNoChestTakesIt(GameTestHelper helper) {
        var owner = WrightsGameTestsStorage.player(helper, "NoChest");
        port(helper, owner, 2);
        chest(helper, owner, INGOTS, ChestRole.STORAGE, takes(COBBLE));
        var furnace = furnace(helper, owner, MADE);
        helper.onEachTick(() -> {
            countIngots(helper, "with no chest for them");
            helper.assertTrue(trips(helper).isEmpty() && slot(furnace, 2, Items.IRON_INGOT) == MADE, "A wright went for ingots that no chest takes");
        });
        helper.runAfterDelay(900, helper::succeed);
    }

    // ------------------------------------------------------------------ a haul between chests

    /** Every Storage chest fills while the load is in the air, and the Dump chest it came from too: it waits at the port. */
    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void allChestsAreFullWhileTheWrightFlies(GameTestHelper helper) {
        var owner = WrightsGameTestsStorage.player(helper, "AllFull");
        port(helper, owner, 1);
        var dump = chest(helper, owner, STORE, ChestRole.DUMP, null, new ItemStack(Items.COBBLESTONE, 20));
        var store = chest(helper, owner, INGOTS, ChestRole.STORAGE, ChestFilter.any());
        int[] stage = {0, 0, 0};
        helper.onEachTick(() -> {
            int waits = held(helper, Items.COBBLESTONE);
            int all = dump.countItem(Items.COBBLESTONE) + store.countItem(Items.COBBLESTONE) + carried(helper, Items.COBBLESTONE) + waits;
            helper.assertTrue(ground(helper, null) == 0, "On the ground at stage " + stage[0] + ": " + lying(helper));
            helper.assertTrue(all == (stage[0] == 0 ? 20 : stage[2]), "There are " + all + " cobblestone at stage " + stage[0]);
            if (stage[0] == 0 && carried(helper, Items.COBBLESTONE) > 0) {
                // What is left in the Dump chest is taken by hand; both chests are then full of dirt to the last slot.
                stage[2] = carried(helper, Items.COBBLESTONE);
                fill(dump, Items.DIRT);
                fill(store, Items.DIRT);
                stage[0] = 1;
            } else if (stage[0] == 1 && waits > 0 && trips(helper).isEmpty()) {
                helper.assertTrue(waits == stage[2], waits + " cobblestone wait at the port, and the wright carried " + stage[2]);
                stage[0] = 2;
                stage[1] = (int) helper.getTick();
            } else if (stage[0] == 2 && helper.getTick() == stage[1] + 200) {
                helper.assertTrue(waits == stage[2] && trips(helper).isEmpty(), "The load did not stay at the port");
                // One slot of the Storage chest is emptied by hand.
                store.setItem(0, ItemStack.EMPTY);
                openAndClose(owner, helper.absolutePos(INGOTS));
                stage[0] = 3;
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(stage[0] == 3 && store.countItem(Items.COBBLESTONE) == stage[2] && held(helper, Items.COBBLESTONE) == 0 && trips(helper).isEmpty(),
                    "The load is not in the chest yet: " + store.countItem(Items.COBBLESTONE) + " of " + stage[2]);
            WrightsMod.LOGGER.info("Held, all chests full: {} cobblestone waited at the port and went into the slot that was freed", stage[2]);
        });
    }

    // ------------------------------------------------------------------ over a stop of the server, and far away

    @GameTest(template = "test_empty", timeoutTicks = 3000)
    public static void whatWaitsAtThePortIsThereAfterAStopAndStart(GameTestHelper helper) {
        var owner = WrightsGameTestsStorage.player(helper, "HeldStop");
        port(helper, owner, 1);
        chest(helper, owner, INGOTS, ChestRole.STORAGE, takes(IRON_INGOT));
        furnace(helper, owner, MADE);
        int[] stage = {0, 0};
        helper.onEachTick(() -> {
            countIngots(helper, "at stage " + stage[0]);
            int waits = held(helper, Items.IRON_INGOT);
            if (stage[0] == 0 && carried(helper, Items.IRON_INGOT) > 0) {
                stage[1] = carried(helper, Items.IRON_INGOT);
                fill(at(helper, INGOTS), Items.DIRT);
                stage[0] = 1;
            } else if (stage[0] == 1 && waits > 0 && trips(helper).isEmpty()) {
                restart(helper, INGOTS, MACHINE);
                helper.assertTrue(held(helper, Items.IRON_INGOT) == stage[1], held(helper, Items.IRON_INGOT) + " ingots wait at the port after the start, of " + stage[1]);
                at(helper, INGOTS).clearContent();
                stage[0] = 2;
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(stage[0] == 2 && in(helper, INGOTS, Items.IRON_INGOT) == MADE && held(helper, Items.IRON_INGOT) == 0 && trips(helper).isEmpty(),
                    "Not all in the chest yet: " + in(helper, INGOTS, Items.IRON_INGOT) + " of " + MADE);
            WrightsMod.LOGGER.info("Held, stop and start: {} ingots waited over the stop, all {} in the chest in the end", stage[1], MADE);
        });
    }

    /** The server stops while a wright is in the air with what a furnace made: after the start every ingot ends in its chest. */
    @GameTest(template = "test_empty", timeoutTicks = 3000)
    public static void aStopWhileAMachinesLoadIsInTheAirLosesNothing(GameTestHelper helper) {
        var owner = WrightsGameTestsStorage.player(helper, "AirStop");
        port(helper, owner, 1);
        chest(helper, owner, INGOTS, ChestRole.STORAGE, takes(IRON_INGOT));
        furnace(helper, owner, MADE);
        int[] stops = {0, 0};
        helper.onEachTick(() -> {
            countIngots(helper, "after " + stops[0] + " stops");
            if (stops[0] < 2 && carried(helper, Items.IRON_INGOT) > 0) {
                // Twice, each time with ingots in the wright's hold.
                stops[1] = carried(helper, Items.IRON_INGOT);
                restart(helper, INGOTS, MACHINE);
                helper.assertTrue(carried(helper, Items.IRON_INGOT) > 0 && held(helper, Items.IRON_INGOT) == 0, "The load in the air is gone after the start");
                stops[0]++;
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(stops[0] >= 1 && in(helper, INGOTS, Items.IRON_INGOT) == MADE && held(helper, Items.IRON_INGOT) == 0 && trips(helper).isEmpty(),
                    "Not all in the chest yet: " + in(helper, INGOTS, Items.IRON_INGOT) + " of " + MADE + " after " + stops[0] + " stops");
            WrightsMod.LOGGER.info("Held, stop in the air: {} stops, each with {} ingots in the air, all {} in the chest in the end", stops[0], stops[1], MADE);
        });
    }

    /** A port in a chunk that is not loaded keeps what waits at it, untouched, and it is saved and read whole. Also what a version cannot read. */
    @GameTest(template = "test_empty", timeoutTicks = 400)
    public static void whatWaitsAtAPortThatIsNotLoadedIsKept(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos near = helper.absolutePos(PORT);
        GlobalPos far = GlobalPos.of(level.dimension(), new BlockPos(near.getX() + 200_000, near.getY(), near.getZ()));
        helper.assertTrue(!level.isLoaded(far.pos()), "The far port's chunk is loaded");
        ledger(helper).hold(far, new ItemStack(Items.IRON_INGOT, 150));
        ledger(helper).hold(far, new ItemStack(Items.DIAMOND, 3));
        helper.runAfterDelay(200, () -> {
            StorageLedger ledger = ledger(helper);
            helper.assertTrue(ledger.heldCount(far, Items.IRON_INGOT) == 150 && ledger.heldCount(far, Items.DIAMOND) == 3, "What waited at the far port changed");
            helper.assertTrue(ledger.heldStacks(far) == 4, "150 ingots and 3 diamonds are " + ledger.heldStacks(far) + " stacks");
            helper.assertTrue(ledger.trips().stream().noneMatch(trip -> trip.port().equals(far)), "A haul started from a port that is not loaded");
            var registries = level.registryAccess();
            CompoundTag saved = ledger.save(new CompoundTag(), registries);
            // An item of a mod that is not there now, as it would lie in the save.
            ListTag ports = saved.getList("held", Tag.TAG_COMPOUND);
            for (int i = 0; i < ports.size(); i++) {
                if (ports.getCompound(i).toString().contains(Integer.toString(far.pos().getX()))) {
                    CompoundTag gone = new CompoundTag();
                    CompoundTag stack = new CompoundTag();
                    stack.putString("id", "gone_mod:strange_ingot");
                    stack.putInt("count", 1);
                    gone.put("stack", stack);
                    gone.putInt("count", 7);
                    ports.getCompound(i).getList("items", Tag.TAG_COMPOUND).add(gone);
                }
            }
            StorageLedger read = StorageLedger.load(saved, registries);
            helper.assertTrue(read.heldCount(far, Items.IRON_INGOT) == 150 && read.heldCount(far, Items.DIAMOND) == 3, "What waited was not read whole");
            String again = read.save(new CompoundTag(), registries).getList("held", Tag.TAG_COMPOUND).toString();
            helper.assertTrue(again.contains("gone_mod:strange_ingot") && again.contains("count:7"), "An item this version cannot read was dropped from the save: " + again);
            ledger.takeAllHeld(far);
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ the port is taken away, and the bound

    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void aBrokenPortDropsWhatWaitedAtItAsAChestDoes(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "PortGone");
        port(helper, owner, 1);
        chest(helper, owner, INGOTS, ChestRole.STORAGE, takes(IRON_INGOT));
        furnace(helper, owner, MADE);
        int[] stage = {0, 0};
        helper.onEachTick(() -> {
            if (stage[0] < 2) {
                countIngots(helper, "at stage " + stage[0]);
            }
            if (stage[0] == 0 && carried(helper, Items.IRON_INGOT) > 0) {
                stage[1] = carried(helper, Items.IRON_INGOT);
                fill(at(helper, INGOTS), Items.DIRT);
                stage[0] = 1;
            } else if (stage[0] == 1 && held(helper, Items.IRON_INGOT) > 0 && trips(helper).isEmpty()) {
                level.destroyBlock(helper.absolutePos(PORT), true);
                stage[0] = 2;
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(stage[0] == 2, "The port is not broken yet");
            helper.assertTrue(held(helper, Items.IRON_INGOT) == 0 && ledger(helper).held(home(helper)).isEmpty(), "Something still waits at a port that is gone");
            helper.assertTrue(ground(helper, Items.IRON_INGOT) == stage[1], ground(helper, Items.IRON_INGOT) + " ingots lie where the port stood, of " + stage[1]);
            helper.assertTrue(slot(at(helper, MACHINE), 2, Items.IRON_INGOT) == MADE - stage[1], "The furnace lost ingots");
            WrightsMod.LOGGER.info("Held, port broken: the {} ingots that waited lie where it stood", stage[1]);
        });
    }

    /** A port that holds as much as it may starts no haul at all, and starts again when some of it is gone. */
    @GameTest(template = "test_empty", timeoutTicks = 1600)
    public static void aPortThatHoldsItsFillStartsNoHaul(GameTestHelper helper) {
        var owner = WrightsGameTestsStorage.player(helper, "Bound");
        port(helper, owner, 2);
        var dump = chest(helper, owner, STORE, ChestRole.DUMP, null, new ItemStack(Items.COBBLESTONE, 20));
        var store = chest(helper, owner, INGOTS, ChestRole.STORAGE, takes(COBBLE));
        int dirt = HeldCargo.BOUND_STACKS * 64;
        ledger(helper).hold(home(helper), new ItemStack(Items.DIRT, dirt));
        helper.assertTrue(HeldCargo.full(ledger(helper), home(helper)) && ledger(helper).heldStacks(home(helper)) == HeldCargo.BOUND_STACKS, "The port is not at its bound");
        boolean[] freed = {false};
        helper.onEachTick(() -> {
            helper.assertTrue(ground(helper, null) == 0, "Something lies on the ground");
            if (!freed[0]) {
                helper.assertTrue(trips(helper).isEmpty() && dump.countItem(Items.COBBLESTONE) == 20 && held(helper, Items.DIRT) == dirt,
                        "A haul started from a port that holds its fill");
            }
            if (!freed[0] && helper.getTick() == 300) {
                // The owner takes one stack of it.
                helper.assertTrue(ledger(helper).takeHeld(home(helper), Items.DIRT, 64).getFirst().getCount() == 64, "Could not take a stack");
                freed[0] = true;
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(freed[0] && store.countItem(Items.COBBLESTONE) == 20 && trips(helper).isEmpty(), "The cobblestone is not hauled yet: " + store.countItem(Items.COBBLESTONE));
            helper.assertTrue(held(helper, Items.DIRT) == dirt - 64, "The dirt that waits changed: " + held(helper, Items.DIRT));
            ledger(helper).takeAllHeld(home(helper));
        });
    }

    // ------------------------------------------------------------------ the owner, and others

    @GameTest(template = "test_empty")
    public static void theOwnerGetsWhatWaitsAsFarAsThereIsRoomAndNobodyElse(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Keeper");
        var stranger = WrightsGameTestsStorage.player(helper, "Stranger");
        var watcher = WrightsGameTestsStorage.player(helper, "Watcher");
        var port = port(helper, owner, 0);
        chest(helper, owner, INGOTS, ChestRole.STORAGE, takes(COBBLE));
        GlobalPos home = home(helper);
        StorageLedger ledger = ledger(helper);
        ledger.hold(home, new ItemStack(Items.IRON_INGOT, 100));
        ledger.hold(home, new ItemStack(Items.DIAMOND, 5));
        // The page tells the owner, most first, and nobody else.
        var mine = StorageBoards.view(owner, Optional.of(home), false, 0);
        helper.assertTrue(mine.held().equals(List.of(new StorageBoard.Stuck(IRON_INGOT, 100), new StorageBoard.Stuck(ResourceLocation.parse("minecraft:diamond"), 5))),
                "The owner's page says " + mine.held());
        helper.assertTrue(StorageBoards.view(stranger, Optional.of(home), false, 0).held().isEmpty(), "A stranger reads what waits at the port");
        helper.assertTrue(StorageBoards.takeHeld(stranger, new StoragePayloads.PageHeld(home)) == Outcome.NOT_YOURS, "A stranger was not refused as a stranger");
        watcher.setGameMode(GameType.SPECTATOR);
        port.assignOwner(watcher.getUUID(), "Watcher");
        helper.assertTrue(StorageBoards.takeHeld(watcher, new StoragePayloads.PageHeld(home)) == Outcome.LOOK_ONLY, "A spectator was not refused");
        port.assignOwner(owner.getUUID(), "Keeper");
        helper.assertTrue(stranger.getInventory().isEmpty() && watcher.getInventory().isEmpty() && ledger.heldCount(home, Items.IRON_INGOT) == 100
                && ledger.heldCount(home, Items.DIAMOND) == 5, "Someone else got some of it");
        // The owner has one free slot: one stack goes in, and the rest stays.
        for (int slot = 0; slot < 36; slot++) {
            owner.getInventory().setItem(slot, new ItemStack(Items.STONE, 64));
        }
        owner.getInventory().setItem(4, ItemStack.EMPTY);
        helper.assertTrue(StorageBoards.takeHeld(owner, new StoragePayloads.PageHeld(home)) == Outcome.OK, "The owner was refused");
        helper.assertTrue(owner.getInventory().countItem(Items.IRON_INGOT) == 64 && ledger.heldCount(home, Items.IRON_INGOT) == 36 && ledger.heldCount(home, Items.DIAMOND) == 5,
                "With one free slot the owner has " + owner.getInventory().countItem(Items.IRON_INGOT) + " ingots and " + ledger.heldCount(home, Items.IRON_INGOT) + " wait");
        // No room at all: nothing moves, and nothing is dropped at their feet.
        helper.assertTrue(HeldCargo.give(ledger, home, owner) == 0 && ledger.heldCount(home, Items.IRON_INGOT) == 36 && ledger.heldCount(home, Items.DIAMOND) == 5,
                "Something moved into a full inventory");
        // Standing by the port with a slot free again: handed over as it is when they walk up to it.
        helper.assertTrue(HeldCargo.near(owner, level, home.pos()) && !HeldCargo.near(watcher, level, home.pos()), "Who stands by the port is wrong");
        owner.getInventory().setItem(9, ItemStack.EMPTY);
        helper.assertTrue(HeldCargo.give(ledger, home, owner) == 36 && owner.getInventory().countItem(Items.IRON_INGOT) == 100 && ledger.heldCount(home, Items.IRON_INGOT) == 0
                && ledger.heldCount(home, Items.DIAMOND) == 5, "The second slot did not take the 36 ingots that were left");
        helper.assertTrue(ground(helper, null) == 0, "Something was dropped: " + lying(helper));
        ledger.takeAllHeld(home);
        helper.succeed();
    }

    /** The click that sets a role, as a client sends it: refused from a stranger and from a spectator, and the tag stays. */
    @GameTest(template = "test_empty")
    public static void aRoleClickFromAStrangerOrASpectatorChangesNothing(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Hers");
        var stranger = WrightsGameTestsStorage.player(helper, "NotHers");
        var watcher = WrightsGameTestsStorage.player(helper, "Looker");
        var research = com.wrights.research.ResearchLedger.get(level.getServer());
        for (ServerPlayer player : List.of(owner, stranger, watcher)) {
            research.finish(player.getUUID(), com.wrights.research.ResearchNode.MACHINE_FEEDING);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.CONTROLLER.get()));
        }
        port(helper, owner, 0);
        furnace(helper, owner, 0);
        chest(helper, owner, INGOTS, ChestRole.STORAGE, takes(IRON_INGOT));
        BlockPos machine = helper.absolutePos(MACHINE);
        BlockPos chest = helper.absolutePos(INGOTS);
        var before = List.of(StorageNets.tagAt(level, machine), StorageNets.tagAt(level, chest));
        for (ChestRole role : new ChestRole[] {ChestRole.MACHINE, ChestRole.STORAGE, ChestRole.DUMP, ChestRole.REQUEST, ChestRole.SUPPLY, null}) {
            for (BlockPos pos : List.of(machine, chest)) {
                var said = StorageEdits.setRole(stranger, new StoragePayloads.SetRole(pos, role)).outcome();
                helper.assertTrue(said == Outcome.NOT_YOURS || said == Outcome.NOT_MACHINE && role == ChestRole.MACHINE && pos.equals(chest),
                        "A stranger asking for " + role + " was told " + said);
            }
        }
        watcher.setGameMode(GameType.SPECTATOR);
        // A spectator is refused for looking only, also on a block nobody has tagged.
        level.setBlockAndUpdate(helper.absolutePos(STORE), Blocks.FURNACE.defaultBlockState());
        for (BlockPos pos : List.of(machine, chest, helper.absolutePos(STORE))) {
            var said = StorageEdits.setRole(watcher, new StoragePayloads.SetRole(pos, ChestRole.MACHINE)).outcome();
            helper.assertTrue(said == Outcome.LOOK_ONLY, "A spectator asking for the Machine role was told " + said);
        }
        helper.assertTrue(before.equals(List.of(StorageNets.tagAt(level, machine), StorageNets.tagAt(level, chest))) && StorageNets.tagAt(level, helper.absolutePos(STORE)) == null,
                "A tag changed");
        helper.succeed();
    }

    // ------------------------------------------------------------------ a machine's output is fetched in loads

    /** 64 raw iron through one furnace: the ingots are fetched a load at a time, not one by one, and all 64 end in their chest. */
    @GameTest(template = "test_empty", timeoutTicks = 20000)
    public static void aFurnacesIngotsAreFetchedALoadAtATime(GameTestHelper helper) {
        var owner = WrightsGameTestsStorage.player(helper, "Batches");
        var port = port(helper, owner, 2);
        int ore = 64;
        var store = chest(helper, owner, STORE, ChestRole.STORAGE, ChestFilter.rules(List.of(Rule.take(RAW_IRON), Rule.take(COAL))), new ItemStack(Items.RAW_IRON, ore),
                new ItemStack(Items.COAL, 16));
        var ingots = chest(helper, owner, INGOTS, ChestRole.STORAGE, takes(IRON_INGOT));
        var furnace = furnace(helper, owner, 0);
        GlobalPos machine = GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(MACHINE));
        int carry = WrightsConfig.haulCarry(port.swarm().units().getFirst().fabricator());
        Set<UUID> out = new HashSet<>();
        int[] least = {Integer.MAX_VALUE};
        helper.onEachTick(() -> {
            int raw = store.countItem(Items.RAW_IRON) + slot(furnace, 0, Items.RAW_IRON) + carried(helper, Items.RAW_IRON);
            int made = slot(furnace, 2, Items.IRON_INGOT) + ingots.countItem(Items.IRON_INGOT) + carried(helper, Items.IRON_INGOT) + held(helper, Items.IRON_INGOT);
            helper.assertTrue(raw + made == ore && ground(helper, null) == 0, "Iron: " + raw + " raw and " + made + " ingots of " + ore + ", " + ground(helper, null) + " on the ground");
            for (HaulTrip trip : trips(helper)) {
                if (trip.source().equals(machine) && trip.carried() > 0 && out.add(trip.id())) {
                    least[0] = Math.min(least[0], trip.carried());
                }
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(ingots.countItem(Items.IRON_INGOT) == ore && trips(helper).isEmpty(), "Not all smelted and carried yet: " + ingots.countItem(Items.IRON_INGOT) + " of " + ore);
            int most = ore / carry + 2;
            helper.assertTrue(out.size() <= most, out.size() + " flights fetched " + ore + " ingots with " + carry + " to a load: more than " + most);
            WrightsMod.LOGGER.info("Batched output: {} ingots fetched in {} flights of up to {}, the smallest {}", ore, out.size(), carry, least[0]);
        });
    }

    // ------------------------------------------------------------------ the index looks when a player closes a chest

    @GameTest(template = "test_empty")
    public static void aChestIsLookedAtTheMomentAPlayerClosesIt(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Closer");
        var visitor = WrightsGameTestsStorage.player(helper, "Guest");
        port(helper, owner, 0);
        var store = chest(helper, owner, INGOTS, ChestRole.STORAGE, takes(IRON_INGOT));
        BlockPos pos = helper.absolutePos(INGOTS);
        GlobalPos at = GlobalPos.of(level.dimension(), pos);
        StorageIndex.look(level.getServer(), ledger(helper), at);
        helper.assertTrue(StorageIndex.of(at).count(Items.IRON_INGOT) == 0, "The index has ingots in an empty chest");
        // The owner puts ingots in. Nothing has looked yet: the slow round has not come to this chest.
        store.setItem(0, new ItemStack(Items.IRON_INGOT, 40));
        helper.assertTrue(StorageIndex.of(at).count(Items.IRON_INGOT) == 0, "The index knew without looking");
        openAndClose(owner, pos);
        helper.assertTrue(StorageIndex.of(at).count(Items.IRON_INGOT) == 40, "Closing the chest did not make the index look: " + StorageIndex.of(at).count(Items.IRON_INGOT));
        // Another player takes some out: their closing it counts as well.
        store.setItem(0, new ItemStack(Items.IRON_INGOT, 25));
        openAndClose(visitor, pos);
        helper.assertTrue(StorageIndex.of(at).count(Items.IRON_INGOT) == 25, "A visitor closing the chest did not make the index look");
        // Closing some other screen looks at nothing.
        store.setItem(0, new ItemStack(Items.IRON_INGOT, 3));
        ChestPlates.closed(owner);
        helper.assertTrue(StorageIndex.of(at).count(Items.IRON_INGOT) == 25, "The index looked without a chest having been open");
        helper.succeed();
    }

    // ------------------------------------------------------------------ blocks of storage networks are no machines

    /** No block of Applied Energistics 2 or Refined Storage is offered the Machine role. Checks every block of theirs that holds data. */
    @GameTest(template = "test_empty")
    public static void noBlockOfAStorageNetworkModIsAMachine(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Networker");
        port(helper, owner, 0);
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        int checked = 0;
        for (Block block : BuiltInRegistries.BLOCK) {
            String mod = BuiltInRegistries.BLOCK.getKey(block).getNamespace();
            if (!(mod.equals("ae2") || mod.equals("refinedstorage")) || !(block instanceof EntityBlock)) {
                continue;
            }
            try {
                level.setBlockAndUpdate(pos, block.defaultBlockState());
            } catch (RuntimeException cannotStandAlone) {
                continue;
            }
            helper.assertTrue(!MachineAccess.is(level, pos), BuiltInRegistries.BLOCK.getKey(block) + " counts as a machine");
            var said = StorageNets.tag(owner, level, pos, ChestRole.MACHINE, ChestFilter.rules(List.of())).outcome();
            helper.assertTrue(said == Outcome.NOT_MACHINE || said == Outcome.NOT_STORAGE, BuiltInRegistries.BLOCK.getKey(block) + " was tagged as a machine: " + said);
            checked++;
        }
        level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        WrightsMod.LOGGER.info("No machine among {} blocks of storage network mods", checked);
        helper.succeed();
    }
}
