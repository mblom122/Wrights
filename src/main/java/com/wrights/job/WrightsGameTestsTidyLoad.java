package com.wrights.job;

import java.util.ArrayList;
import java.util.List;

import io.netty.buffer.Unpooled;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.connection.ConnectionType;

import com.wrights.WrightsMod;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.blueprint.BlueprintSessions;
import com.wrights.drone.Loadout;
import com.wrights.drone.PersonalHangars;
import com.wrights.drone.WrightportPlaces;
import com.wrights.item.ModItems;
import com.wrights.logistics.ChestFilter;
import com.wrights.logistics.ChestRole;
import com.wrights.logistics.ChestTag;
import com.wrights.logistics.StorageIndex;
import com.wrights.logistics.StorageLedger;
import com.wrights.logistics.StorageNets;
import com.wrights.network.TidyPayloads;
import com.wrights.platform.Chunks;
import com.wrights.platform.Nbt;
import com.wrights.platform.Players;
import com.wrights.schematic.SchematicLibrary;
import com.wrights.storage.DigitalNetworks;
import com.wrights.tidy.TidyBook;
import com.wrights.tidy.TidyPort;
import com.wrights.tidy.TidyRules;
import com.wrights.tidy.TidyRules.Place;
import com.wrights.tidy.TidyRules.Switch;
import com.wrights.tidy.TidyWait;
import com.wrights.tidy.WrightsGameTestsTidyRush;

/** Tidying against a game that sends nonsense, storage that goes away as a whole, and what it costs the server to tidy by itself. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsTidyLoad {
    private static final String ALONE = "wrightstidyload";
    private static final BlockPos CHEST = new BlockPos(2, 1, 0);
    private static final int KEPT = 12;

    private WrightsGameTestsTidyLoad() {
    }

    private static TidyRules rules(int torches) {
        TidyRules rules = TidyRules.first(java.util.Collections.nCopies(TidyRules.PLACES, ItemStack.EMPTY));
        for (int slot = 0; slot < TidyRules.PLACES; slot++) {
            rules = rules.with(slot, slot == KEPT ? Place.keep(new ItemStack(Items.TORCH), torches) : Place.FREE);
        }
        return rules;
    }

    private static WrightsGameTestsSpectator.Guest guest(GameTestHelper helper, int torches) {
        var guest = WrightsGameTestsSpectator.Guest.join(helper, GameType.SURVIVAL);
        ServerPlayer player = guest.player();
        WrightsGameTestsStorage.researched(helper, player);
        player.setInvulnerable(true);
        player.getInventory().clearContent();
        Players.select(player.getInventory(), 0);
        TidyBook.get(player.level().getServer()).put(player.getUUID(), rules(torches));
        return guest;
    }

    private static void bind(ServerPlayer player, GlobalPos at) {
        BlueprintSessions.get(player).setSupply(at.pos(), at.dimension());
        SchematicLibrary.get(player.level().getServer()).setSupply(player.getUUID(), at);
        StorageNets.playerChestBound(player, at);
    }

    private static void open(ServerPlayer player) {
        PersonalHangars.open(player, WrightportPlaces.list(player).getFirst());
    }

    // ------------------------------------------------------------------ nonsense from a game

    private static Place sent(ServerPlayer player, Place place) {
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), player.registryAccess(), ConnectionType.NEOFORGE);
        TidyRules.writePlace(buf, place);
        return TidyRules.readPlace(buf);
    }

    @GameTest(template = "test_empty", batch = ALONE, timeoutTicks = 200)
    public static void nonsenseFromAGameChangesNothing(GameTestHelper helper) {
        var guest = guest(helper, 16);
        ServerPlayer player = guest.player();
        try {
            Container chest = WrightsGameTestsStorage.barrel(helper, CHEST, new ItemStack(Items.TORCH, 64), new ItemStack(Items.TORCH, 64));
            bind(player, GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(CHEST)));
            WrightsGameTestsTidyRush.wear(player, 5, 3);
            player.getInventory().setItem(20, new ItemStack(Items.GRAVEL, 8));
            // Nothing without the page of an own port.
            guest.send(new TidyPayloads.Now());
            guest.send(new TidyPayloads.Set(KEPT, Place.keep(new ItemStack(Items.TORCH), 64)));
            guest.send(new TidyPayloads.Turn(Switch.AUTO_TIDY, true));
            helper.assertTrue(WrightsGameTestsTidyRush.trips(player) == 0 && !TidyBook.get(player.level().getServer()).of(player.getUUID()).autoTidy(), "Without the page something was done");
            open(player);
            for (int slot : new int[] {-1, 36, 40, Integer.MIN_VALUE, Integer.MAX_VALUE}) {
                guest.send(new TidyPayloads.Set(slot, Place.keep(new ItemStack(Items.TORCH), 64)));
            }
            for (int count : new int[] {-5, 0, 65, 9999, Integer.MAX_VALUE}) {
                Place place = sent(player, new Place(TidyRules.Mode.KEEP, new ItemStack(Items.TORCH), count));
                helper.assertTrue(place.count() >= 1 && place.count() <= 64, count + " is read as " + place.count());
            }
            // Torches that claim to stack to 99 are other torches.
            ItemStack forged = new ItemStack(Items.TORCH);
            forged.set(DataComponents.MAX_STACK_SIZE, 99);
            guest.send(new TidyPayloads.Set(13, sent(player, new Place(TidyRules.Mode.KEEP, forged, 99))));
            WrightsGameTestsTidyRush.land(player);
            helper.assertTrue(player.getInventory().getItem(13).isEmpty(), "It got " + player.getInventory().getItem(13));
            helper.assertTrue(player.getInventory().countItem(Items.TORCH) + chest.countItem(Items.TORCH) == 128 && player.getInventory().countItem(Items.GRAVEL) + chest.countItem(Items.GRAVEL) == 8, "Something was lost or made");
        } finally {
            guest.leave();
        }
        helper.succeed();
    }

    /** Somebody else's placed port and chest do nothing for this player, however near. */
    @GameTest(template = "test_empty", batch = ALONE, timeoutTicks = 200)
    public static void anotherPlayersPortSendsNobody(GameTestHelper helper) {
        var owner = guest(helper, 16);
        var other = guest(helper, 16);
        try {
            WrightportBlockEntity port = WrightsGameTestsStorage.port(helper, owner.player());
            port.setSwarm(port.swarm().addUnit(new Loadout(5, 5, 5, 5), ""));
            Container chest = WrightsGameTestsDigital.tagged(helper, owner.player(), CHEST, ChestRole.STORAGE, null, new ItemStack(Items.TORCH, 64));
            ServerPlayer player = other.player();
            player.getInventory().setItem(35, new ItemStack(ModItems.PERSONAL_WRIGHTPORT.get()));
            player.getInventory().setItem(20, new ItemStack(Items.GRAVEL, 8));
            open(player);
            other.send(new TidyPayloads.Now());
            helper.assertTrue(WrightsGameTestsTidyRush.trips(player) == 0 && WrightsGameTestsTidyRush.waits(player) == TidyWait.NO_WRIGHT, "A wright of another player went");
            helper.assertTrue(chest.countItem(Items.TORCH) == 64 && player.getInventory().countItem(Items.GRAVEL) == 8, "Something moved");
        } finally {
            owner.leave();
            other.leave();
        }
        helper.succeed();
    }

    // ------------------------------------------------------------------ what it costs

    /** A player with chests of their own over the test, all full of dirt, so that nothing they want can be done. */
    private static void chests(GameTestHelper helper, ServerPlayer player, int number, int layer, List<BlockPos> built) {
        ServerLevel level = helper.getLevel();
        StorageLedger ledger = StorageLedger.get(level.getServer());
        BlockPos base = helper.absolutePos(new BlockPos(0, 40 + layer, 0));
        for (int i = 0; i < number; i++) {
            BlockPos at = base.offset(i % 5, 0, i / 5 % 5).above(i / 25);
            level.setBlock(at, Blocks.BARREL.defaultBlockState(), 2);
            Container barrel = (Container) level.getBlockEntity(at);
            for (int slot = 0; slot < barrel.getContainerSize(); slot++) {
                barrel.setItem(slot, new ItemStack(Items.DIRT, 64));
            }
            GlobalPos pos = GlobalPos.of(level.dimension(), at.immutable());
            ledger.put(new ChestTag(pos, null, player.getUUID(), null, ChestRole.STORAGE, ChestFilter.any(), 0, "", false));
            StorageIndex.look(level.getServer(), ledger, pos);
            built.add(at.immutable());
        }
    }

    private static void gone(ServerLevel level, List<BlockPos> built) {
        for (BlockPos at : built) {
            StorageLedger.get(level.getServer()).remove(GlobalPos.of(level.dimension(), at));
            if (level.getBlockEntity(at) instanceof Container barrel) {
                barrel.clearContent();
            }
            level.setBlock(at, Blocks.AIR.defaultBlockState(), 2);
        }
    }

    /** Lets so many players stand still with it on, and tells what a tick of the server costs for it. */
    private static void cost(GameTestHelper helper, String name, int players, int chests, boolean on, boolean wants) {
        List<WrightsGameTestsSpectator.Guest> guests = new ArrayList<>();
        List<BlockPos> built = new ArrayList<>();
        for (int i = 0; i < players; i++) {
            var guest = guest(helper, 16);
            guests.add(guest);
            WrightsGameTestsTidyRush.wear(guest.player(), 5, 4);
            chests(helper, guest.player(), chests, i * ((chests + 24) / 25), built);
            guest.player().getInventory().setItem(KEPT, new ItemStack(Items.TORCH, wants ? 3 : 16));
            if (wants) {
                for (int slot = 14; slot < 30; slot++) {
                    guest.player().getInventory().setItem(slot, new ItemStack(slot % 2 == 0 ? Items.GRAVEL : Items.SAND, 8));
                }
            }
            var book = TidyBook.get(guest.player().level().getServer());
            book.put(guest.player().getUUID(), book.of(guest.player().getUUID()).with(Switch.AUTO_TIDY, on).with(Switch.AUTO_FILL, on));
        }
        int warm = 1200;
        int ticks = 2400;
        long[] sum = new long[1];
        long[] most = new long[1];
        int[] tick = new int[1];
        helper.onEachTick(() -> {
            if (tick[0] > warm + ticks) {
                return;
            }
            long start = System.nanoTime();
            for (var guest : guests) {
                guest.player().tickCount++;
                TidyPort.onTick(new PlayerTickEvent.Post(guest.player()));
            }
            long took = System.nanoTime() - start;
            if (++tick[0] > warm) {
                sum[0] += took;
                most[0] = Math.max(most[0], took);
            }
            if (tick[0] > warm + ticks) {
                boolean still = guests.stream().allMatch(guest -> WrightsGameTestsTidyRush.trips(guest.player()) == 0);
                guests.forEach(WrightsGameTestsSpectator.Guest::leave);
                gone(helper.getLevel(), built);
                double each = sum[0] / 1e3 / ticks;
                WrightsMod.LOGGER.info("TIDYCOST {}: {} us a tick, the worst {} us", name, String.format(java.util.Locale.ROOT, "%.2f", each), most[0] / 1000);
                helper.assertTrue(still, "Wrights fly though there is nothing to do");
                // A tick is 50 000 us.
                helper.assertTrue(each < 500, "It costs " + each + " us a tick");
                helper.succeed();
            }
        });
    }

    @GameTest(template = "test_empty", batch = "wrightstidycost1", timeoutTicks = 4000)
    public static void twentyPlayersWithItOff(GameTestHelper helper) {
        cost(helper, "20 players, off, 50 chests each", 20, 50, false, true);
    }

    @GameTest(template = "test_empty", batch = "wrightstidycost2", timeoutTicks = 4000)
    public static void twentyPlayersWithNothingToDo(GameTestHelper helper) {
        cost(helper, "20 players, on, nothing to do, 50 chests each", 20, 50, true, false);
    }

    @GameTest(template = "test_empty", batch = "wrightstidycost3", timeoutTicks = 4000)
    public static void twentyPlayersWhoseWishCannotBeMet(GameTestHelper helper) {
        cost(helper, "20 players, on, storage full and short, 50 chests each", 20, 50, true, true);
    }

    @GameTest(template = "test_empty", batch = "wrightstidycost4", timeoutTicks = 4000)
    public static void onePlayerWithManyChestsWhoseWishCannotBeMet(GameTestHelper helper) {
        cost(helper, "1 player, on, storage full and short, 500 chests", 1, 500, true, true);
    }

    /** A game that sends a pick as often as it can does not hold the server up. */
    @GameTest(template = "test_empty", batch = "wrightstidycost5", timeoutTicks = 400)
    public static void aFloodOfPicksDoesNotHoldTheServerUp(GameTestHelper helper) {
        var guest = guest(helper, 16);
        List<BlockPos> built = new ArrayList<>();
        try {
            ServerPlayer player = guest.player();
            WrightsGameTestsTidyRush.wear(player, 5, 4);
            chests(helper, player, 200, 0, built);
            for (int slot = 14; slot < 30; slot++) {
                player.getInventory().setItem(slot, new ItemStack(slot % 2 == 0 ? Items.GRAVEL : Items.SAND, 8));
            }
            open(player);
            long[] took = new long[2];
            for (int round = 0; round < 2; round++) {
                long start = System.nanoTime();
                for (int i = 0; i < 500; i++) {
                    guest.send(new TidyPayloads.Set(14 + i % 16, Place.keep(new ItemStack(i % 3 == 0 ? Items.TORCH : Items.COAL), 1 + i % 60)));
                }
                took[round] = System.nanoTime() - start;
            }
            long start = System.nanoTime();
            for (int i = 0; i < 500; i++) {
                guest.send(new TidyPayloads.Ask(true));
            }
            WrightsMod.LOGGER.info("TIDYCOST 500 picks in one tick with 200 chests: {} ms, 500 looks: {} ms", took[1] / 1000000, (System.nanoTime() - start) / 1000000);
            helper.assertTrue(took[1] < 250_000_000L, "500 picks take " + took[1] / 1000000 + " ms");
        } finally {
            guest.leave();
            gone(helper.getLevel(), built);
        }
        helper.succeed();
    }

    // ------------------------------------------------------------------ storage that goes away

    /** The chest is in another world, and its place is put to sleep while the wright is on its way. */
    @GameTest(template = "test_empty", batch = ALONE, timeoutTicks = 3000)
    public static void theChunkOfTheChestIsUnloadedOnTheWay(GameTestHelper helper) {
        var guest = guest(helper, 16);
        ServerPlayer player = guest.player();
        ServerLevel nether = player.level().getServer().getLevel(Level.NETHER);
        BlockPos at = new BlockPos(4008, 100, 4008);
        nether.setChunkForced(at.getX() >> 4, at.getZ() >> 4, true);
        nether.getChunk(at);
        nether.setBlockAndUpdate(at.above(), Blocks.AIR.defaultBlockState());
        nether.setBlockAndUpdate(at, Blocks.BARREL.defaultBlockState());
        Container chest = (Container) nether.getBlockEntity(at);
        chest.clearContent();
        chest.setItem(0, new ItemStack(Items.TORCH, 16));
        bind(player, GlobalPos.of(nether.dimension(), at));
        WrightsGameTestsTidyRush.wear(player, 1, 1);
        player.getInventory().setItem(20, new ItemStack(Items.GRAVEL, 4));
        boolean[] over = new boolean[1];
        boolean[] slept = new boolean[1];
        helper.runAfterDelay(3, () -> {
            open(player);
            guest.send(new TidyPayloads.Now());
            player.closeContainer();
            helper.assertTrue(WrightsGameTestsTidyRush.held(player, Items.GRAVEL) == 4, "It is not on its way");
            nether.setChunkForced(at.getX() >> 4, at.getZ() >> 4, false);
        });
        helper.onEachTick(() -> {
            if (over[0] || helper.getTick() < 4) {
                return;
            }
            player.doTick();
            slept[0] |= nether.getChunkSource().getChunkNow(at.getX() >> 4, at.getZ() >> 4) == null;
            if (WrightsGameTestsTidyRush.trips(player) > 0) {
                return;
            }
            over[0] = true;
            Container now = (Container) nether.getBlockEntity(at);
            int gravel = player.getInventory().countItem(Items.GRAVEL) + now.countItem(Items.GRAVEL) + WrightsGameTestsTidyRush.piled(player, Items.GRAVEL);
            int torches = player.getInventory().countItem(Items.TORCH) + now.countItem(Items.TORCH) + WrightsGameTestsTidyRush.piled(player, Items.TORCH);
            now.clearContent();
            guest.leave();
            helper.assertTrue(slept[0], "The place never slept");
            helper.assertTrue(gravel == 4 && torches == 16, "There are " + gravel + " gravel and " + torches + " torches");
            helper.succeed();
        });
    }

    /**
     * The game leaves a chunk it saved a moment ago out of the next save. When a wright has filled its chest since, the player is saved
     * without the things, so the chest has to be saved with them: else they are gone after a crash.
     */
    @GameTest(template = "test_empty", batch = "wrightstidysave", timeoutTicks = 200)
    public static void aSaveHasWhatAWrightHasJustPutInAChest(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var server = level.getServer();
        var guest = guest(helper, 16);
        ServerPlayer player = guest.player();
        long slice = JobSaves.slice;
        try {
            BlockPos at = helper.absolutePos(CHEST);
            Container chest = WrightsGameTestsStorage.barrel(helper, CHEST, new ItemStack(Items.TORCH, 16));
            bind(player, GlobalPos.of(level.dimension(), at));
            WrightsGameTestsTidyRush.wear(player, 5, 1);
            player.getInventory().setItem(20, new ItemStack(Items.GRAVEL, 8));
            // However slow the computer is: this looks at the disk in the same tick.
            JobSaves.slice = Long.MAX_VALUE / 4;
            server.saveAllChunks(true, true, false);
            chest.setChanged();
            server.saveAllChunks(true, false, false);
            open(player);
            guest.send(new TidyPayloads.Now());
            WrightsGameTestsTidyRush.land(player);
            helper.assertTrue(chest.countItem(Items.GRAVEL) == 8 && player.getInventory().countItem(Items.TORCH) == 16, "Not tidied");
            // Nothing else has to be saved now.
            StorageLedger.get(server).setDirty(false);
            SchematicLibrary.get(server).setDirty(false);
            server.saveAllChunks(true, false, false);
            net.neoforged.neoforge.common.IOUtilities.waitUntilIOWorkerComplete();
            var saved = level.getChunkSource().chunkMap.read(Chunks.at(at)).join().orElseThrow();
            String there = Nbt.getList(saved, "block_entities", 10).stream().map(net.minecraft.nbt.CompoundTag.class::cast)
                    .filter(tag -> Nbt.getInt(tag, "x") == at.getX() && Nbt.getInt(tag, "y") == at.getY() && Nbt.getInt(tag, "z") == at.getZ()).map(tag -> Nbt.getList(tag, "Items", 10).toString()).findFirst().orElse("no chest");
            helper.assertTrue(there.contains("gravel") && !there.contains("torch"), "On the disk the chest has " + there);
        } finally {
            JobSaves.slice = slice;
            guest.leave();
        }
        helper.succeed();
    }

    /** The player is suddenly far away, and the wright follows into land that sleeps. When the flight is over it does not hang there, seen from afar. */
    private static void sleeps(GameTestHelper helper, String stage, int back) {
        var guest = guest(helper, 16);
        ServerPlayer player = guest.player();
        ServerLevel level = helper.getLevel();
        BlockPos at = helper.absolutePos(CHEST);
        Container chest = WrightsGameTestsStorage.barrel(helper, CHEST, new ItemStack(Items.TORCH, 16));
        bind(player, GlobalPos.of(level.dimension(), at));
        player.getInventory().setItem(20, new ItemStack(Items.GRAVEL, 8));
        player.getInventory().setItem(35, new ItemStack(ModItems.PERSONAL_WRIGHTPORT.get()));
        WrightportBlockEntity port = WrightsGameTestsStorage.port(helper, player);
        port.setSwarm(port.swarm().addUnit(new Loadout(5, 5, 5, 5), ""));
        var unit = port.swarm().units().getFirst().id();
        TidyBook.get(player.level().getServer()).put(player.getUUID(), rules(16).with(35, Place.LOCKED));
        open(player);
        guest.send(new TidyPayloads.Now());
        player.closeContainer();
        boolean[] over = new boolean[1];
        int[] far = new int[1];
        int[] rested = new int[1];
        helper.onEachTick(() -> {
            if (over[0]) {
                return;
            }
            player.doTick();
            var drones = level.getEntitiesOfClass(com.wrights.entity.DroneEntity.class, new net.minecraft.world.phys.AABB(at).inflate(400), drone -> unit.equals(drone.unitId()));
            if (far[0] == 0 && WrightsGameTestsTidyRush.step(player).equals(stage)) {
                far[0] = 1;
                Players.teleport(player, level, at.getX() + 3000, at.getY() + 5, at.getZ(), 0, 0);
            } else if (far[0] > 0 && ++far[0] == back) {
                var home = helper.absoluteVec(new net.minecraft.world.phys.Vec3(1.5, 3, 1.5));
                Players.teleport(player, level, home.x, home.y, home.z, 0, 0);
            }
            if (far[0] == 0 || WrightsGameTestsTidyRush.trips(player) > 0 || ++rested[0] < 300) {
                return;
            }
            over[0] = true;
            int torches = player.getInventory().countItem(Items.TORCH) + chest.countItem(Items.TORCH) + WrightsGameTestsTidyRush.piled(player, Items.TORCH);
            guest.leave();
            helper.assertTrue(torches == 16, "There are " + torches + " torches");
            helper.assertTrue(drones.isEmpty(), "Left there: " + drones);
            helper.succeed();
        });
    }

    @GameTest(template = "test_empty", batch = ALONE, timeoutTicks = 4000)
    public static void noWrightIsLeftInLandThatSleepsStore0(GameTestHelper helper) {
        sleeps(helper, "STORE", 0);
    }

    @GameTest(template = "test_empty", batch = ALONE, timeoutTicks = 4000)
    public static void noWrightIsLeftInLandThatSleepsStore13(GameTestHelper helper) {
        sleeps(helper, "STORE", 13);
    }

    @GameTest(template = "test_empty", batch = ALONE, timeoutTicks = 4000)
    public static void noWrightIsLeftInLandThatSleepsHand0(GameTestHelper helper) {
        sleeps(helper, "HAND", 0);
    }

    @GameTest(template = "test_empty", batch = ALONE, timeoutTicks = 4000)
    public static void noWrightIsLeftInLandThatSleepsHand13(GameTestHelper helper) {
        sleeps(helper, "HAND", 13);
    }

    /** The digital storage loses its power, or its block, at that stage of the flight. */
    private static void dark(GameTestHelper helper, String stage, int gravel, int torches) {
        if (WrightsGameTestsDigital.none()) {
            helper.succeed();
            return;
        }
        var guest = guest(helper, 16);
        ServerPlayer player = guest.player();
        var link = WrightsGameTestsDigital.network(helper, player, true);
        boolean[] dark = new boolean[1];
        boolean[] over = new boolean[1];
        helper.runAfterDelay(60, () -> {
            helper.assertTrue(DigitalNetworks.insert(player, helper.getLevel(), link, new ItemStack(Items.TORCH, 16)) == 16, "It took no torches");
            WrightsGameTestsTidyRush.wear(player, 5, 1);
            player.getInventory().setItem(20, new ItemStack(Items.GRAVEL, 8));
        });
        helper.runAfterDelay(65, () -> {
            open(player);
            guest.send(new TidyPayloads.Now());
            player.closeContainer();
            helper.assertTrue(WrightsGameTestsTidyRush.held(player, Items.GRAVEL) == 8, "It is not on its way");
        });
        helper.onEachTick(() -> {
            if (over[0] || helper.getTick() < 66) {
                return;
            }
            player.doTick();
            if (!dark[0] && WrightsGameTestsTidyRush.step(player).equals(stage)) {
                dark[0] = true;
                helper.getLevel().setBlockAndUpdate(link.pos().pos(), Blocks.AIR.defaultBlockState());
            }
            if (WrightsGameTestsTidyRush.trips(player) > 0) {
                return;
            }
            over[0] = true;
            int stones = player.getInventory().countItem(Items.GRAVEL) + WrightsGameTestsTidyRush.piled(player, Items.GRAVEL);
            int lights = player.getInventory().countItem(Items.TORCH) + WrightsGameTestsTidyRush.piled(player, Items.TORCH);
            guest.leave();
            helper.assertTrue(dark[0] && stones == gravel && lights == torches, "Dark: " + dark[0] + ", the player has " + stones + " gravel and " + lights + " torches");
            helper.succeed();
        });
    }

    @GameTest(template = "test_empty", batch = ALONE, timeoutTicks = 3000)
    public static void theDigitalStorageGoesOffBeforeThingsAreThere(GameTestHelper helper) {
        dark(helper, "STORE", 8, 0);
    }

    @GameTest(template = "test_empty", batch = ALONE, timeoutTicks = 3000)
    public static void theDigitalStorageGoesOffBeforeThingsAreFetched(GameTestHelper helper) {
        dark(helper, "FETCH", 0, 0);
    }

    @GameTest(template = "test_empty", batch = ALONE, timeoutTicks = 3000)
    public static void theDigitalStorageGoesOffBehindTheWright(GameTestHelper helper) {
        dark(helper, "HAND", 0, 16);
    }

    /** A filled shulker box does not go into another one, as in the game. */
    @GameTest(template = "test_empty", batch = ALONE, timeoutTicks = 200)
    public static void aShulkerBoxDoesNotGoIntoAShulkerBox(GameTestHelper helper) {
        var guest = guest(helper, 16);
        ServerPlayer player = guest.player();
        try {
            BlockPos at = helper.absolutePos(CHEST);
            helper.getLevel().setBlockAndUpdate(at, Blocks.SHULKER_BOX.defaultBlockState());
            Container placed = (Container) helper.getLevel().getBlockEntity(at);
            bind(player, GlobalPos.of(helper.getLevel().dimension(), at));
            ItemStack box = new ItemStack(Items.SHULKER_BOX);
            box.set(DataComponents.CONTAINER, net.minecraft.world.item.component.ItemContainerContents.fromItems(List.of(new ItemStack(Items.DIAMOND, 33))));
            player.getInventory().setItem(20, box.copy());
            player.getInventory().setItem(21, new ItemStack(Items.GRAVEL, 8));
            WrightsGameTestsTidyRush.run(player, rules(16).with(Switch.TOOLS, false));
            helper.assertTrue(placed.countItem(Items.GRAVEL) == 8, "The gravel is not in the box");
            helper.assertTrue(placed.countItem(Items.SHULKER_BOX) == 0 && ItemStack.matches(player.getInventory().getItem(20), box), "The box went into a box: " + player.getInventory().getItem(20));
        } finally {
            guest.leave();
        }
        helper.succeed();
    }
}
