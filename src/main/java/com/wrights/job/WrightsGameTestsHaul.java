package com.wrights.job;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.drone.WrightTier;
import com.wrights.entity.DroneEntity;
import com.wrights.logistics.ChestFilter;
import com.wrights.logistics.ChestRole;
import com.wrights.logistics.ChestTag;
import com.wrights.logistics.HaulTrip;
import com.wrights.logistics.StorageLedger;
import com.wrights.logistics.StorageNets;
import com.wrights.platform.Chunks;
import com.wrights.schematic.SchematicLibrary;

/** Wrights flying items between tagged chests. Uses live Minecraft registries. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsHaul {
    private static final ResourceLocation COBBLE = ResourceLocation.parse("minecraft:cobblestone");
    private static final ResourceLocation DIRT = ResourceLocation.parse("minecraft:dirt");

    // The port stands at 0, 1, 0. These are the three other corners of the test, all inside its 3 by 3 by 3.
    private static final BlockPos FIRST = new BlockPos(2, 1, 0);
    private static final BlockPos SECOND = new BlockPos(0, 1, 2);
    private static final BlockPos THIRD = new BlockPos(2, 1, 2);

    /** A powered port with this many scout wrights in it. */
    private static WrightportBlockEntity crewedPort(GameTestHelper helper, ServerPlayer owner, int wrights) {
        var port = WrightsGameTestsStorage.port(helper, owner);
        var swarm = port.swarm();
        for (int i = 0; i < wrights; i++) {
            swarm = swarm.addUnit();
        }
        port.setSwarm(swarm);
        port.energyStorage().loadAmount(1000);
        return port;
    }

    private static Container tagged(GameTestHelper helper, ServerPlayer owner, BlockPos relative, ChestRole role, ChestFilter filter,
            ItemStack... stacks) {
        var barrel = WrightsGameTestsStorage.barrel(helper, relative, stacks);
        var outcome = StorageNets.tag(owner, helper.getLevel(), helper.absolutePos(relative), role, filter);
        helper.assertTrue(outcome.ok(), "Could not tag " + relative + " as " + role + ": " + outcome);
        return barrel;
    }

    private static GlobalPos at(ServerLevel level, BlockPos pos) {
        return GlobalPos.of(level.dimension(), pos);
    }

    private static List<HaulTrip> trips(ServerLevel level, WrightportBlockEntity port) {
        var home = at(level, port.getBlockPos());
        return StorageLedger.get(level.getServer()).trips().stream().filter(trip -> trip.port().equals(home)).toList();
    }

    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void aDumpChestIsEmptiedIntoTheRightStorageChests(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Sorter");
        var port = crewedPort(helper, owner, 2);
        var dump = tagged(helper, owner, FIRST, ChestRole.DUMP, null, new ItemStack(Items.COBBLESTONE, 6), new ItemStack(Items.DIRT, 3));
        var stone = tagged(helper, owner, SECOND, ChestRole.STORAGE, ChestFilter.pick(List.of(COBBLE), List.of()));
        var earth = tagged(helper, owner, THIRD, ChestRole.STORAGE, ChestFilter.pick(List.of(DIRT), List.of()));
        helper.succeedWhen(() -> {
            helper.assertTrue(dump.isEmpty() && trips(level, port).isEmpty(), "The dump chest still holds items or a wright is still out");
            helper.assertTrue(stone.countItem(Items.COBBLESTONE) == 6 && stone.countItem(Items.DIRT) == 0
                    && earth.countItem(Items.DIRT) == 3 && earth.countItem(Items.COBBLESTONE) == 0,
                    "Items went to the wrong chest: " + stone.countItem(Items.COBBLESTONE) + " cobblestone, " + earth.countItem(Items.DIRT) + " dirt");
            helper.assertTrue(port.energyStored() < 1000, "Hauling was free");
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void theCrewPageDecidesWhichWrightsCarry(GameTestHelper helper) {
        var level = helper.getLevel();
        var server = level.getServer();
        var owner = WrightsGameTestsStorage.player(helper, "Chooser");
        var port = crewedPort(helper, owner, 3);
        var ledger = StorageLedger.get(server);
        var book = com.wrights.crew.CrewBook.get(server);
        var kind = com.wrights.crew.JobType.HAUL;
        var units = port.swarm().units();
        java.util.UUID a = units.get(0).id();
        java.util.UUID b = units.get(1).id();
        java.util.UUID c = units.get(2).id();
        java.util.function.Supplier<java.util.UUID> next = () -> {
            var unit = com.wrights.logistics.HaulPlanner.idleWright(server, ledger, level, port);
            return unit == null ? null : unit.id();
        };
        var everyone = com.wrights.crew.CrewChoice.Mode.EVERYONE;
        var firstMode = com.wrights.crew.CrewChoice.Mode.FIRST;
        var only = com.wrights.crew.CrewChoice.Mode.ONLY;
        // Nothing chosen: as before, the first of three wrights that carry the same.
        helper.assertTrue(book.choice(owner.getUUID(), kind).plain() && a.equals(next.get()), "With nothing chosen " + next.get() + " goes, not the first");
        // Everyone, but the first never: the second goes.
        book.choose(owner.getUUID(), kind, new com.wrights.crew.CrewChoice(everyone, java.util.Set.of(), java.util.Set.of(a), false));
        helper.assertTrue(b.equals(next.get()), "A wright that never carries was picked, or the wrong one: " + next.get());
        // These first: the third goes before the others, and the others still may.
        book.choose(owner.getUUID(), kind, new com.wrights.crew.CrewChoice(firstMode, java.util.Set.of(c), java.util.Set.of(), false));
        helper.assertTrue(c.equals(next.get()), "The wright chosen to go first did not: " + next.get());
        // Only these, with a wright that is not in this port: nobody of this port carries.
        book.choose(owner.getUUID(), kind, new com.wrights.crew.CrewChoice(only, java.util.Set.of(new java.util.UUID(7, 7)), java.util.Set.of(), false));
        helper.assertTrue(next.get() == null, "A wright that is not chosen would carry: " + next.get());
        // Only the second: every haul of 20 items, more than two loads, is flown by that one wright, and all 20 arrive.
        book.choose(owner.getUUID(), kind, new com.wrights.crew.CrewChoice(only, java.util.Set.of(b), java.util.Set.of(), false));
        int all = WrightsConfig.haulCarry(WrightTier.SCOUT) * 2 + 4;
        var dump = tagged(helper, owner, FIRST, ChestRole.DUMP, null, new ItemStack(Items.COBBLESTONE, all));
        var store = tagged(helper, owner, SECOND, ChestRole.STORAGE, null);
        int[] hauls = new int[1];
        java.util.Set<java.util.UUID> seen = new java.util.HashSet<>();
        helper.onEachTick(() -> {
            for (HaulTrip trip : trips(level, port)) {
                helper.assertTrue(trip.unit().equals(b), "A wright that was not chosen carries: " + trip.unit());
                if (seen.add(trip.id())) {
                    hauls[0]++;
                }
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(store.countItem(Items.COBBLESTONE) == all && dump.isEmpty() && trips(level, port).isEmpty(),
                    store.countItem(Items.COBBLESTONE) + " of " + all + " arrived");
            helper.assertTrue(hauls[0] >= 3, "The one wright flew " + hauls[0] + " hauls for three loads");
            book.choose(owner.getUUID(), kind, com.wrights.crew.CrewChoice.EVERYONE);
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void twoWrightsNeverGoForTheSameItems(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Pair");
        var port = crewedPort(helper, owner, 2);
        // Several loads: the server starts one haul a tick, so with many ports at work the second wright may leave long after the first.
        int all = WrightsConfig.haulCarry(WrightTier.SCOUT) * 5 + 2;
        var dump = tagged(helper, owner, FIRST, ChestRole.DUMP, null, new ItemStack(Items.COBBLESTONE, all));
        var store = tagged(helper, owner, SECOND, ChestRole.STORAGE, null);
        boolean[] together = new boolean[1];
        helper.onEachTick(() -> {
            var out = trips(level, port);
            int promised = out.stream().filter(trip -> trip.phase() == HaulTrip.Phase.TO_SOURCE).mapToInt(HaulTrip::count).sum();
            helper.assertTrue(promised <= dump.countItem(Items.COBBLESTONE),
                    "Wrights were sent for " + promised + " items, the chest holds " + dump.countItem(Items.COBBLESTONE));
            helper.assertTrue(out.stream().map(HaulTrip::unit).distinct().count() == out.size(), "One wright flies two hauls");
            int carried = out.stream().mapToInt(HaulTrip::carried).sum();
            helper.assertTrue(dump.countItem(Items.COBBLESTONE) + store.countItem(Items.COBBLESTONE) + carried == all, "Items were lost or made");
            together[0] |= out.size() == 2;
        });
        helper.succeedWhen(() -> helper.assertTrue(store.countItem(Items.COBBLESTONE) == all && trips(level, port).isEmpty() && together[0],
                "Not all arrived (" + store.countItem(Items.COBBLESTONE) + " of " + all + "), or the two wrights never flew at the same time"));
    }

    /** The chest with the highest priority is filled first, though a nearer chest is set aside for the very item. */
    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void theHighestPriorityIsFilledFirstWhereverTheChestStands(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "First");
        var port = crewedPort(helper, owner, 1);
        var dump = tagged(helper, owner, FIRST, ChestRole.DUMP, null, new ItemStack(Items.COBBLESTONE, 7));
        // Two blocks from the dump chest, and it names cobblestone itself.
        var near = tagged(helper, owner, THIRD, ChestRole.STORAGE, ChestFilter.pick(List.of(COBBLE), List.of()));
        // Farther off, and it takes anything.
        var far = tagged(helper, owner, SECOND, ChestRole.STORAGE, null);
        helper.assertTrue(StorageNets.setPriority(owner, level, helper.absolutePos(SECOND), 5, false).ok(), "The priority could not be set");
        helper.onEachTick(() -> helper.assertTrue(near.countItem(Items.COBBLESTONE) == 0, "The near chest got " + near.countItem(Items.COBBLESTONE)
                + " though a chest with a higher priority has room"));
        helper.succeedWhen(() -> helper.assertTrue(far.countItem(Items.COBBLESTONE) == 7 && dump.countItem(Items.COBBLESTONE) == 0 && trips(level, port).isEmpty(),
                "The chest with the highest priority holds " + far.countItem(Items.COBBLESTONE) + " of 7"));
    }

    /** Request chests that are short come before storage whatever its priority, and among themselves the highest priority first. */
    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void amongRequestChestsTheHighestPriorityIsFilledFirst(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Asker");
        var port = crewedPort(helper, owner, 1);
        var dump = tagged(helper, owner, FIRST, ChestRole.DUMP, null, new ItemStack(Items.COBBLESTONE, 6));
        var low = tagged(helper, owner, THIRD, ChestRole.REQUEST, ChestFilter.request(Map.of(COBBLE, 6)));
        var high = tagged(helper, owner, SECOND, ChestRole.REQUEST, ChestFilter.request(Map.of(COBBLE, 6)));
        BlockPos shelf = new BlockPos(1, 1, 2);
        var store = tagged(helper, owner, shelf, ChestRole.STORAGE, null);
        helper.assertTrue(StorageNets.setPriority(owner, level, helper.absolutePos(SECOND), 3, false).ok()
                && StorageNets.setPriority(owner, level, helper.absolutePos(shelf), 9, false).ok(), "The priorities could not be set");
        helper.onEachTick(() -> helper.assertTrue(low.countItem(Items.COBBLESTONE) == 0 && store.countItem(Items.COBBLESTONE) == 0,
                "The request chest with the lower priority got " + low.countItem(Items.COBBLESTONE) + " and the storage chest " + store.countItem(Items.COBBLESTONE)));
        helper.succeedWhen(() -> helper.assertTrue(high.countItem(Items.COBBLESTONE) == 6 && dump.countItem(Items.COBBLESTONE) == 0 && trips(level, port).isEmpty(),
                "The request chest with the highest priority holds " + high.countItem(Items.COBBLESTONE) + " of 6"));
    }

    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void itemsForAChestThatFilledUpGoToTheNextOne(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Late");
        var port = crewedPort(helper, owner, 1);
        var dump = tagged(helper, owner, FIRST, ChestRole.DUMP, null, new ItemStack(Items.COBBLESTONE, 4));
        var best = tagged(helper, owner, SECOND, ChestRole.STORAGE, ChestFilter.pick(List.of(COBBLE), List.of()));
        var other = tagged(helper, owner, THIRD, ChestRole.STORAGE, null);
        var first = at(level, helper.absolutePos(SECOND));
        boolean[] filled = new boolean[1];
        helper.onEachTick(() -> {
            var out = trips(level, port);
            if (!filled[0] && !out.isEmpty() && out.getFirst().phase() == HaulTrip.Phase.TO_TARGET) {
                helper.assertTrue(out.getFirst().target().equals(first), "The chest set aside for cobblestone was not chosen first");
                // The player fills the chest while the wright is on its way there.
                for (int slot = 0; slot < best.getContainerSize(); slot++) {
                    best.setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
                }
                filled[0] = true;
            }
        });
        helper.succeedWhen(() -> helper.assertTrue(filled[0] && other.countItem(Items.COBBLESTONE) == 4 && dump.isEmpty()
                && trips(level, port).isEmpty(), "The four cobblestone did not end in the other chest: " + other.countItem(Items.COBBLESTONE)));
    }

    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void aRequestChestIsFilledToItsCountAndNotPastIt(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Asker");
        var port = crewedPort(helper, owner, 2);
        var store = tagged(helper, owner, FIRST, ChestRole.STORAGE, null, new ItemStack(Items.COBBLESTONE, 20), new ItemStack(Items.DIRT, 20));
        var request = tagged(helper, owner, SECOND, ChestRole.REQUEST, ChestFilter.request(Map.of(COBBLE, 6)));
        long[] since = { -1L };
        helper.succeedWhen(() -> {
            helper.assertTrue(request.countItem(Items.COBBLESTONE) <= 6, "The request chest got " + request.countItem(Items.COBBLESTONE));
            boolean done = request.countItem(Items.COBBLESTONE) == 6 && trips(level, port).isEmpty();
            if (!done) {
                since[0] = -1L;
            } else if (since[0] < 0L) {
                since[0] = level.getGameTime();
            }
            // Stays at six for three seconds: nothing more is sent once it is full.
            helper.assertTrue(done && level.getGameTime() - since[0] >= 60L, "Not filled and settled yet: " + request.countItem(Items.COBBLESTONE) + " trips " + trips(level, port).size()
                    + " energy " + port.energyStored() + " index " + com.wrights.logistics.StorageIndex.of(at(level, helper.absolutePos(FIRST)))
                    + " / " + com.wrights.logistics.StorageIndex.of(at(level, helper.absolutePos(SECOND))));
            helper.assertTrue(store.countItem(Items.COBBLESTONE) == 14 && store.countItem(Items.DIRT) == 20 && request.countItem(Items.DIRT) == 0,
                    "Something else than six cobblestone moved");
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 300)
    public static void nothingLeavesAnUntaggedChestOrAStorageChest(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Keeper");
        var port = crewedPort(helper, owner, 2);
        var plain = WrightsGameTestsStorage.barrel(helper, FIRST, new ItemStack(Items.COBBLESTONE, 10));
        var store = tagged(helper, owner, SECOND, ChestRole.STORAGE, null, new ItemStack(Items.COBBLESTONE, 5));
        var empty = tagged(helper, owner, THIRD, ChestRole.STORAGE, ChestFilter.pick(List.of(COBBLE), List.of()));
        helper.onEachTick(() -> helper.assertTrue(trips(level, port).isEmpty(), "A wright was sent out with nothing to sort"));
        helper.runAfterDelay(120, () -> {
            helper.assertTrue(plain.countItem(Items.COBBLESTONE) == 10 && store.countItem(Items.COBBLESTONE) == 5 && empty.isEmpty(),
                    "Items moved out of a chest that is not a dump chest");
            helper.assertTrue(port.energyStored() == 1000, "Energy was spent on nothing");
            helper.succeed();
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void nothingIsLostWhenTheTargetIsBrokenInFlight(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Breaker");
        var port = crewedPort(helper, owner, 1);
        var dump = tagged(helper, owner, FIRST, ChestRole.DUMP, null, new ItemStack(Items.COBBLESTONE, 4));
        tagged(helper, owner, SECOND, ChestRole.STORAGE, null);
        var target = helper.absolutePos(SECOND);
        boolean[] broken = new boolean[1];
        helper.onEachTick(() -> {
            var out = trips(level, port);
            if (!broken[0] && !out.isEmpty() && out.getFirst().phase() == HaulTrip.Phase.TO_TARGET) {
                helper.assertTrue(dump.isEmpty() && out.getFirst().carried() == 4, "The wright did not take the four cobblestone");
                level.setBlockAndUpdate(target, Blocks.AIR.defaultBlockState());
                broken[0] = true;
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(broken[0] && trips(level, port).isEmpty(), "The haul is not over");
            helper.assertTrue(dump.countItem(Items.COBBLESTONE) == 4, "The cobblestone did not come back: " + dump.countItem(Items.COBBLESTONE));
            helper.assertTrue(StorageNets.tagAt(level, target) == null, "The broken chest kept its tag");
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 300)
    public static void noWrightFliesToAChestInAChunkThatIsNotLoaded(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Far");
        var port = crewedPort(helper, owner, 1);
        var dump = tagged(helper, owner, FIRST, ChestRole.DUMP, null, new ItemStack(Items.COBBLESTONE, 4));
        var ledger = StorageLedger.get(level.getServer());
        var far = at(level, port.getBlockPos().offset(4096, 0, 4096));
        ledger.put(new ChestTag(far, null, owner.getUUID(), at(level, port.getBlockPos()), ChestRole.STORAGE, ChestFilter.any(), 0, "", false));
        var land = Chunks.at(far.pos());
        helper.onEachTick(() -> {
            helper.assertTrue(trips(level, port).isEmpty(), "A wright was sent toward a chunk that is not loaded");
            // Only that chunk: other tests load land of their own at the same time.
            helper.assertTrue(!level.getChunkSource().hasChunk(Chunks.x(land), Chunks.z(land)), "Planning loaded the chunk");
        });
        helper.runAfterDelay(120, () -> {
            helper.assertTrue(dump.countItem(Items.COBBLESTONE) == 4, "Items left the dump chest");
            ledger.remove(far);
            helper.succeed();
        });
    }

    /** A job waits until it has set down its load. The player may still take it by hand. */
    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void noJobTakesAWrightThatCarries(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Patient");
        var port = crewedPort(helper, owner, 1);
        var library = SchematicLibrary.get(level.getServer());
        var unit = port.swarm().units().getFirst().id();
        helper.assertTrue(!CrewRoster.claimedByOther(owner, library, null, unit) && CrewRoster.freeWrightCount(owner) == 1, "It is not free at home");
        var dump = tagged(helper, owner, FIRST, ChestRole.DUMP, null, new ItemStack(Items.COBBLESTONE, 4));
        var store = tagged(helper, owner, SECOND, ChestRole.STORAGE, null);
        boolean[] out = new boolean[1];
        helper.onEachTick(() -> {
            if (!trips(level, port).isEmpty()) {
                out[0] = true;
                helper.assertTrue(CrewRoster.claimedByOther(owner, library, null, unit) && CrewRoster.freeWrightCount(owner) == 0, "A job may take a wright that carries");
            }
        });
        helper.succeedWhen(() -> helper.assertTrue(out[0] && dump.isEmpty() && store.countItem(Items.COBBLESTONE) == 4 && !CrewRoster.claimedByOther(owner, library, null, unit),
                "It is not home and free again: went " + out[0] + ", dump " + dump.countItem(Items.COBBLESTONE) + ", store " + store.countItem(Items.COBBLESTONE)
                        + ", trips " + trips(level, port).size() + ", returning " + WrightFlights.isReturning(unit) + ", energy " + port.energyStored()));
    }

    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void aJobThatTakesTheWrightEndsItsHaulCleanly(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Builder");
        var port = crewedPort(helper, owner, 1);
        var dump = tagged(helper, owner, FIRST, ChestRole.DUMP, null, new ItemStack(Items.COBBLESTONE, 4));
        var store = tagged(helper, owner, SECOND, ChestRole.STORAGE, null);
        var library = SchematicLibrary.get(level.getServer());
        var site = helper.absolutePos(new BlockPos(1, 1, 1));
        var job = BuildJob.shape(owner.getUUID(), UUID.randomUUID(), level.dimension(), site, site);
        long[] claimed = { -1L };
        UUID[] flyer = new UUID[1];
        helper.onEachTick(() -> {
            var out = trips(level, port);
            if (claimed[0] < 0L && !out.isEmpty() && out.getFirst().phase() == HaulTrip.Phase.TO_TARGET) {
                flyer[0] = out.getFirst().entityId();
                // A build of the owner takes the only wright while it carries the cobblestone.
                job.setCrewUnits(List.of(out.getFirst().unit()));
                library.addJob(job);
                claimed[0] = level.getGameTime();
            } else if (claimed[0] >= 0L && level.getGameTime() > claimed[0] + 1L) {
                helper.assertTrue(out.isEmpty(), "A haul goes on with a wright that a job has taken");
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(claimed[0] >= 0L && level.getGameTime() >= claimed[0] + 40L, "The job has not had the wright for two seconds");
            helper.assertTrue(dump.countItem(Items.COBBLESTONE) + store.countItem(Items.COBBLESTONE) == 4,
                    "The cobblestone is not in a chest: " + dump.countItem(Items.COBBLESTONE) + " and " + store.countItem(Items.COBBLESTONE));
            helper.assertTrue(!(level.getEntity(flyer[0]) instanceof DroneEntity drone) || !drone.isAlive(), "The hauling wright is still in the air");
            library.removeJob(job);
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 600)
    public static void aJobLeftWaitingForWrightsDoesNotStopTheSorting(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Idler");
        var port = crewedPort(helper, owner, 1);
        var dump = tagged(helper, owner, FIRST, ChestRole.DUMP, null, new ItemStack(Items.COBBLESTONE, 4));
        var store = tagged(helper, owner, SECOND, ChestRole.STORAGE, null);
        var library = SchematicLibrary.get(level.getServer());
        var site = helper.absolutePos(new BlockPos(1, 1, 1));
        // A job that never gets its wrights, such as an old one left in the world. It must not hold the port's wrights back for ever.
        var job = BuildJob.shape(owner.getUUID(), UUID.randomUUID(), level.dimension(), site, site);
        job.clearAssigned();
        library.addJob(job);
        helper.assertTrue(!job.finished() && job.awaitingDrones(), "The job is not waiting for wrights");
        helper.succeedWhen(() -> {
            helper.assertTrue(store.countItem(Items.COBBLESTONE) == 4 && dump.isEmpty() && trips(level, port).isEmpty(),
                    "Nothing was sorted while a job waited: " + store.countItem(Items.COBBLESTONE));
            library.removeJob(job);
        });
    }

    @GameTest(template = "test_empty")
    public static void aHaulWithItsCargoIsSavedWithTheWorld(GameTestHelper helper) {
        var level = helper.getLevel();
        var ledger = StorageLedger.get(level.getServer());
        // A port in a chunk that is not loaded: the haul waits there untouched.
        var home = at(level, helper.absolutePos(BlockPos.ZERO).offset(4096, 0, 4096));
        var trip = new HaulTrip(UUID.randomUUID(), home, UUID.randomUUID(), at(level, home.pos().east()), at(level, home.pos().west()),
                Items.COBBLESTONE, 12, level.getGameTime());
        var named = new ItemStack(Items.COBBLESTONE, 5);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Keepsake"));
        trip.load(new ItemStack(Items.COBBLESTONE, 7));
        trip.load(named);
        trip.phase(HaulTrip.Phase.TO_TARGET);
        trip.tried().add(at(level, home.pos().north()));
        ledger.addTrip(trip);
        var loaded = StorageLedger.load(ledger.save(new CompoundTag(), level.registryAccess()), level.registryAccess()).trip(trip.id());
        ledger.removeTrip(trip.id());
        helper.assertTrue(loaded != null && loaded.port().equals(home) && loaded.unit().equals(trip.unit()) && loaded.source().equals(trip.source())
                && loaded.target().equals(trip.target()) && loaded.item() == Items.COBBLESTONE && loaded.count() == 12
                && loaded.phase() == HaulTrip.Phase.TO_TARGET && loaded.started() == trip.started() && loaded.tried().equals(trip.tried()),
                "The haul changed in saving");
        helper.assertTrue(loaded.carried() == 12 && loaded.cargo().stream().anyMatch(stack -> stack.getCount() == 5
                && "Keepsake".equals(stack.getHoverName().getString())), "The cargo changed in saving: " + loaded.cargo());
        helper.succeed();
    }
}
