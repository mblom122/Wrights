package com.wrights.job;

import java.util.List;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.drone.Loadout;
import com.wrights.drone.Swarm;
import com.wrights.logistics.ChestFilter;
import com.wrights.logistics.ChestPlates;
import com.wrights.logistics.ChestRole;
import com.wrights.logistics.DigitalSeen;
import com.wrights.logistics.HaulPlanner;
import com.wrights.logistics.ItemAccess;
import com.wrights.logistics.NetKey;
import com.wrights.logistics.StorageBoards;
import com.wrights.logistics.StorageLedger;
import com.wrights.schematic.SchematicLibrary;
import com.wrights.storage.DigitalLink;
import com.wrights.storage.DigitalNetworks;

/**
 * A tagged chest that the owner's digital storage network sees through the network's own block: an Applied
 * Energistics 2 storage bus, or a Refined Storage external storage where that mod is loaded. Carrying between such
 * a chest and the network would move nothing, for ever. Here every haul ends, the port stops paying, and every
 * count is exact. Passes at once without either mod. Uses live Minecraft registries.
 */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsDigitalSeen {
    /**
     * The kinds of item this class's tests use. A check for items on the ground counts these and the mod's own
     * items only: other tests run close by, and a torch that fell from one of them is none of this test's business.
     */
    private static final java.util.Set<net.minecraft.world.item.Item> OWN_KINDS = java.util.Set.of(net.minecraft.world.item.Items.APPLE, net.minecraft.world.item.Items.BEEF, net.minecraft.world.item.Items.BLAZE_POWDER, net.minecraft.world.item.Items.BONE, net.minecraft.world.item.Items.BOOK, net.minecraft.world.item.Items.BREAD, net.minecraft.world.item.Items.BRICK, net.minecraft.world.item.Items.CHARCOAL, net.minecraft.world.item.Items.CLAY_BALL, net.minecraft.world.item.Items.COAL, net.minecraft.world.item.Items.COBBLESTONE, net.minecraft.world.item.Items.COOKED_BEEF, net.minecraft.world.item.Items.COPPER_INGOT, net.minecraft.world.item.Items.DIAMOND, net.minecraft.world.item.Items.DIRT, net.minecraft.world.item.Items.EGG, net.minecraft.world.item.Items.EMERALD, net.minecraft.world.item.Items.FEATHER, net.minecraft.world.item.Items.FLINT, net.minecraft.world.item.Items.GLASS, net.minecraft.world.item.Items.GOLD_INGOT, net.minecraft.world.item.Items.GUNPOWDER, net.minecraft.world.item.Items.IRON_INGOT, net.minecraft.world.item.Items.LAPIS_LAZULI, net.minecraft.world.item.Items.LEATHER, net.minecraft.world.item.Items.PAPER, net.minecraft.world.item.Items.POTION, net.minecraft.world.item.Items.QUARTZ, net.minecraft.world.item.Items.RAW_IRON, net.minecraft.world.item.Items.REDSTONE, net.minecraft.world.item.Items.SAND, net.minecraft.world.item.Items.STICK, net.minecraft.world.item.Items.STRING, net.minecraft.world.item.Items.SUGAR, net.minecraft.world.item.Items.WHEAT);

    private static boolean own(net.minecraft.world.entity.item.ItemEntity lying) {
        return OWN_KINDS.contains(lying.getItem().getItem())
                || net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(lying.getItem().getItem()).getNamespace().equals("wrights");
    }

    private static final ResourceLocation COBBLE = ResourceLocation.parse("minecraft:cobblestone");

    // The port stands at 0, 1, 0. The network runs along the far side and comes round to the block that reads the chest.
    private static final BlockPos SEEN = new BlockPos(2, 1, 0);
    private static final BlockPos READER = new BlockPos(2, 1, 1);
    private static final BlockPos OTHER = new BlockPos(1, 1, 0);
    private static final BlockPos NETWORK = new BlockPos(0, 1, 2);
    /** Long enough for many hauls, had there been any to do. */
    private static final int WATCH_TICKS = 500;
    private static final int ENERGY = 1000;
    private static final int SETTLE_TICKS = 40;

    private WrightsGameTestsDigitalSeen() {
    }

    /** A powered network with room of its own for a thousand items, and a reader that looks north at {@link #SEEN}. The player is bound to it. */
    static DigitalLink network(GameTestHelper helper, ServerPlayer owner) {
        return network(helper, owner, READER);
    }

    /**
     * The same with a reader at each of the places given, each looking north at the block in front of it: an
     * AE2 storage bus on a cable, or a Refined Storage external storage. None for a network that sees no chest.
     */
    private static DigitalLink network(GameTestHelper helper, ServerPlayer owner, BlockPos... readers) {
        ServerLevel level = helper.getLevel();
        BlockPos at = helper.absolutePos(NETWORK);
        DigitalLink.Kind kind;
        if (!DigitalNetworks.rsLoaded()) {
            kind = DigitalLink.Kind.AE2;
            WrightsGameTestsAssembler.place(level, at, "ae2:controller");
            WrightsGameTestsAssembler.place(level, at.east(), "ae2:drive");
            var drive = level.getCapability(Capabilities.ItemHandler.BLOCK, at.east(), Direction.UP);
            helper.assertTrue(drive != null && drive.insertItem(0, new ItemStack(WrightsGameTestsAssembler.item("ae2:item_storage_cell_1k")), false).isEmpty(),
                    "Could not install an AE2 storage cell");
            WrightsGameTestsAssembler.place(level, at.east(2), "ae2:creative_energy_cell");
            for (BlockPos relative : readers) {
                // A cable with a storage bus on its north side, as the game saves it.
                BlockPos reader = helper.absolutePos(relative);
                WrightsGameTestsAssembler.place(level, reader, "ae2:cable_bus");
                CompoundTag bus = new CompoundTag();
                bus.put("cable", WrightsGameTestsBigChestNetworks.part("ae2:fluix_glass_cable"));
                bus.put("north", WrightsGameTestsBigChestNetworks.part("ae2:storage_bus"));
                WrightsGameTestsBigChestNetworks.reload(level, reader, bus);
            }
        } else {
            kind = DigitalLink.Kind.RS;
            WrightsGameTestsAssembler.place(level, at, "refinedstorage:creative_controller");
            WrightsGameTestsAssembler.place(level, at.east(), "refinedstorage:1k_storage_block");
            WrightsGameTestsAssembler.place(level, at.east(2), "refinedstorage:cable");
            for (BlockPos relative : readers) {
                BlockPos reader = helper.absolutePos(relative);
                WrightsGameTestsAssembler.place(level, reader, "refinedstorage:external_storage");
                BlockState state = level.getBlockState(reader);
                boolean turned = false;
                for (Property<?> property : state.getProperties()) {
                    if (property.getName().equals("direction")) {
                        state = WrightsGameTestsBigChestNetworks.turned(state, property, Direction.NORTH);
                        turned = true;
                    }
                }
                helper.assertTrue(turned, "The external storage has no direction: " + state);
                level.setBlockAndUpdate(reader, state);
            }
        }
        DigitalLink link = new DigitalLink(kind, GlobalPos.of(level.dimension(), at));
        SchematicLibrary.get(level.getServer()).setDigital(owner.getUUID(), link);
        return link;
    }

    private static GlobalPos at(GameTestHelper helper, BlockPos relative) {
        return GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(relative));
    }

    @GameTest(template = "test_empty", timeoutTicks = 900)
    public static void aDumpChestTheNetworkSeesIsNeverCarriedIntoThatNetwork(GameTestHelper helper) {
        if (WrightsGameTestsDigital.none()) {
            helper.succeed();
            return;
        }
        var owner = WrightsGameTestsStorage.player(helper, "SeenDump");
        var link = network(helper, owner);
        var scene = WrightsGameTestsDigital.scene(helper, owner, link, port -> {
            var dump = WrightsGameTestsDigital.tagged(helper, owner, SEEN, ChestRole.DUMP, null, new ItemStack(Items.COBBLESTONE, 60));
            // The reader needs a moment to find the chest that was just set down, as it does in a world.
            helper.runAfterDelay(SETTLE_TICKS, () -> WrightsGameTestsDigital.switchOn(helper, owner, port));
            return new Container[] {dump};
        });
        helper.onEachTick(() -> helper.assertTrue(scene[0] == null || WrightsGameTestsDigital.trips(helper, scene[0].port()).isEmpty(),
                "A wright was sent to carry a chest into the network that already holds it"));
        helper.succeedWhen(() -> {
            var seen = WrightsGameTestsDigital.after(helper, scene, WATCH_TICKS);
            long held = DigitalNetworks.count(helper.getLevel(), link, Items.COBBLESTONE);
            helper.assertTrue(seen.first().countItem(Items.COBBLESTONE) == 60 && held == 60,
                    "The chest holds " + seen.first().countItem(Items.COBBLESTONE) + " and the network counts " + held + ", not 60 and 60");
            helper.assertTrue(seen.port().energyStored() == ENERGY, "The port paid " + (ENERGY - seen.port().energyStored()) + " FE for nothing");
            // Nothing waits for room either: it is stored. And the Storage page says where.
            var net = StorageLedger.get(helper.getLevel().getServer()).net(NetKey.placed(WrightsGameTestsDigital.home(helper, seen.port())));
            helper.assertTrue(HaulPlanner.stuck(StorageLedger.get(helper.getLevel().getServer()), helper.getLevel(), net).isEmpty(), "The chest's items are shown as having nowhere to go");
            var page = StorageBoards.view(owner, java.util.Optional.of(WrightsGameTestsDigital.home(helper, seen.port())), false, 0);
            helper.assertTrue(page.rows().size() == 1 && page.rows().getFirst().digital(), "The Storage page does not say the chest is part of the digital storage");
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 900)
    public static void aRequestChestTheNetworkSeesIsNotFilledWithWhatLiesInIt(GameTestHelper helper) {
        if (WrightsGameTestsDigital.none()) {
            helper.succeed();
            return;
        }
        var owner = WrightsGameTestsStorage.player(helper, "SeenRequest");
        var link = network(helper, owner);
        var scene = WrightsGameTestsDigital.scene(helper, owner, link, port -> {
            var request = WrightsGameTestsDigital.tagged(helper, owner, SEEN, ChestRole.REQUEST, ChestFilter.request(Map.of(COBBLE, 100)), new ItemStack(Items.COBBLESTONE, 60));
            helper.runAfterDelay(SETTLE_TICKS, () -> WrightsGameTestsDigital.switchOn(helper, owner, port));
            return new Container[] {request};
        });
        helper.onEachTick(() -> helper.assertTrue(scene[0] == null || WrightsGameTestsDigital.trips(helper, scene[0].port()).isEmpty(),
                "A wright was sent to fill a chest with what lies in it"));
        helper.succeedWhen(() -> {
            var seen = WrightsGameTestsDigital.after(helper, scene, WATCH_TICKS);
            long held = DigitalNetworks.count(helper.getLevel(), link, Items.COBBLESTONE);
            helper.assertTrue(seen.first().countItem(Items.COBBLESTONE) == 60 && held == 60,
                    "The chest holds " + seen.first().countItem(Items.COBBLESTONE) + " and the network counts " + held + ", not 60 and 60");
            helper.assertTrue(seen.port().energyStored() == ENERGY, "The port paid " + (ENERGY - seen.port().energyStored()) + " FE for nothing");
        });
    }

    /**
     * The network has 200 of its own beside the 60 in the request chest it sees. Either the 40 that are missing
     * come out of the network's own stock, or the network gives what lies in the chest and the two are left alone.
     * Both ways the hauling ends, nothing is lost or doubled, and the chest never holds more than was asked for.
     */
    @GameTest(template = "test_empty", timeoutTicks = 1600)
    public static void aRequestChestTheNetworkSeesGetsOnlyTheNetworksOwnStockAndTheHaulingEnds(GameTestHelper helper) {
        if (WrightsGameTestsDigital.none()) {
            helper.succeed();
            return;
        }
        ServerLevel level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "SeenOwn");
        var link = network(helper, owner);
        var scene = WrightsGameTestsDigital.scene(helper, owner, link, port -> {
            // Before the chest stands there, so that all 200 lie in the network's own storage.
            helper.assertTrue(DigitalNetworks.insert(owner, level, link, new ItemStack(Items.COBBLESTONE, 64)) == 64
                    && DigitalNetworks.insert(owner, level, link, new ItemStack(Items.COBBLESTONE, 64)) == 64
                    && DigitalNetworks.insert(owner, level, link, new ItemStack(Items.COBBLESTONE, 64)) == 64
                    && DigitalNetworks.insert(owner, level, link, new ItemStack(Items.COBBLESTONE, 8)) == 8, "The network did not take 200 cobblestone");
            var request = WrightsGameTestsDigital.tagged(helper, owner, SEEN, ChestRole.REQUEST, ChestFilter.request(Map.of(COBBLE, 100)), new ItemStack(Items.COBBLESTONE, 60));
            WrightsGameTestsDigital.switchOn(helper, owner, port);
            return new Container[] {request};
        });
        long[] last = {-1L, 0L};
        helper.onEachTick(() -> {
            if (scene[0] != null && scene[0].port().energyStored() != last[0]) {
                last[0] = scene[0].port().energyStored();
                last[1] = helper.getTick();
            }
        });
        helper.succeedWhen(() -> {
            var seen = WrightsGameTestsDigital.after(helper, scene, WATCH_TICKS);
            helper.assertTrue(WrightsGameTestsDigital.trips(helper, seen.port()).isEmpty() && helper.getTick() - last[1] >= 300, "Hauling has not come to rest yet");
            int chest = seen.first().countItem(Items.COBBLESTONE);
            long all = DigitalNetworks.count(level, link, Items.COBBLESTONE);
            helper.assertTrue(all == 260, "The network counts " + all + " cobblestone with the chest it sees, not 260");
            helper.assertTrue(chest == 100 || chest == 60, "The request chest holds " + chest + ", neither the 100 asked for nor the 60 it had");
            WrightsMod.LOGGER.info("Seen request chest through {}: it ended with {} in the chest and paid {} FE", link.kind(), chest, ENERGY - seen.port().energyStored());
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 900)
    public static void aSupplyChestTheNetworkSeesStillFillsARequestAndIsNeverCarriedAnywhereElse(GameTestHelper helper) {
        if (WrightsGameTestsDigital.none()) {
            helper.succeed();
            return;
        }
        var owner = WrightsGameTestsStorage.player(helper, "SeenSupply");
        var link = network(helper, owner);
        var scene = WrightsGameTestsDigital.scene(helper, owner, link, port -> {
            var supply = WrightsGameTestsDigital.tagged(helper, owner, SEEN, ChestRole.SUPPLY, null, new ItemStack(Items.COBBLESTONE, 60));
            var request = WrightsGameTestsDigital.tagged(helper, owner, OTHER, ChestRole.REQUEST, ChestFilter.request(Map.of(COBBLE, 21)));
            WrightsGameTestsDigital.switchOn(helper, owner, port);
            return new Container[] {supply, request};
        });
        long[] last = {-1L, 0L};
        helper.onEachTick(() -> {
            if (scene[0] != null && scene[0].port().energyStored() != last[0]) {
                last[0] = scene[0].port().energyStored();
                last[1] = helper.getTick();
            }
        });
        helper.succeedWhen(() -> {
            var seen = WrightsGameTestsDigital.after(helper, scene, 100);
            helper.assertTrue(WrightsGameTestsDigital.trips(helper, seen.port()).isEmpty() && helper.getTick() - last[1] >= 200, "Hauling has not come to rest yet");
            long held = DigitalNetworks.count(helper.getLevel(), link, Items.COBBLESTONE);
            helper.assertTrue(seen.first().countItem(Items.COBBLESTONE) == 39 && seen.second().countItem(Items.COBBLESTONE) == 21 && held == 39,
                    "Supply " + seen.first().countItem(Items.COBBLESTONE) + ", request " + seen.second().countItem(Items.COBBLESTONE) + ", network " + held + ", not 39, 21 and 39");
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 900)
    public static void aStorageChestTheNetworkSeesIsFilledFromADumpOnceAndTheHaulingEnds(GameTestHelper helper) {
        if (WrightsGameTestsDigital.none()) {
            helper.succeed();
            return;
        }
        var owner = WrightsGameTestsStorage.player(helper, "SeenStorage");
        var link = network(helper, owner);
        var scene = WrightsGameTestsDigital.scene(helper, owner, link, port -> {
            var storage = WrightsGameTestsDigital.tagged(helper, owner, SEEN, ChestRole.STORAGE, ChestFilter.pick(List.of(COBBLE), List.of()), new ItemStack(Items.COBBLESTONE, 5));
            var dump = WrightsGameTestsDigital.tagged(helper, owner, OTHER, ChestRole.DUMP, null, new ItemStack(Items.COBBLESTONE, 30), new ItemStack(Items.DIRT, 7));
            WrightsGameTestsDigital.switchOn(helper, owner, port);
            return new Container[] {storage, dump};
        });
        long[] last = {-1L, 0L};
        helper.onEachTick(() -> {
            if (scene[0] != null && scene[0].port().energyStored() != last[0]) {
                last[0] = scene[0].port().energyStored();
                last[1] = helper.getTick();
            }
        });
        helper.succeedWhen(() -> {
            var seen = WrightsGameTestsDigital.after(helper, scene, 100);
            helper.assertTrue(WrightsGameTestsDigital.trips(helper, seen.port()).isEmpty() && helper.getTick() - last[1] >= 200, "Hauling has not come to rest yet");
            long cobble = DigitalNetworks.count(helper.getLevel(), link, Items.COBBLESTONE);
            long dirt = DigitalNetworks.count(helper.getLevel(), link, Items.DIRT);
            // The cobblestone goes to the chest set aside for it, which the network counts. The dirt goes into the network.
            helper.assertTrue(seen.second().isEmpty() && seen.first().countItem(Items.COBBLESTONE) == 35 && cobble == 35 && dirt == 7,
                    "Dump empty " + seen.second().isEmpty() + ", storage " + seen.first().countItem(Items.COBBLESTONE) + ", network " + cobble + " cobblestone and " + dirt + " dirt, not 35, 35 and 7");
        });
    }

    /**
     * Nothing is read beside the chest, as with a device of a kind that is not known. The first load shows that
     * what was put in came back into the chest in the same step, and the two are left alone at once.
     */
    @GameTest(template = "test_empty", timeoutTicks = 1600, batch = "digital_seen_unasked")
    public static void aLoadThatComesStraightBackIntoItsDumpChestEndsTheHaulingBetweenTheTwo(GameTestHelper helper) {
        if (WrightsGameTestsDigital.none()) {
            helper.succeed();
            return;
        }
        var owner = WrightsGameTestsStorage.player(helper, "SeenRing");
        var link = network(helper, owner);
        DigitalSeen.asking(false);
        var scene = WrightsGameTestsDigital.scene(helper, owner, link, port -> {
            var dump = WrightsGameTestsDigital.tagged(helper, owner, SEEN, ChestRole.DUMP, null, new ItemStack(Items.COBBLESTONE, 60));
            helper.runAfterDelay(SETTLE_TICKS, () -> WrightsGameTestsDigital.switchOn(helper, owner, port));
            return new Container[] {dump};
        });
        long[] last = {-1L, 0L};
        helper.onEachTick(() -> {
            if (scene[0] != null && scene[0].port().energyStored() != last[0]) {
                last[0] = scene[0].port().energyStored();
                last[1] = helper.getTick();
            }
        });
        helper.succeedWhen(() -> {
            var seen = WrightsGameTestsDigital.after(helper, scene, WATCH_TICKS);
            helper.assertTrue(WrightsGameTestsDigital.trips(helper, seen.port()).isEmpty() && helper.getTick() - last[1] >= 400, "Hauling has not come to rest yet");
            long held = DigitalNetworks.count(helper.getLevel(), link, Items.COBBLESTONE);
            int paid = ENERGY - seen.port().energyStored();
            boolean resting = DigitalSeen.resting(at(helper, SEEN), link.pos(), helper.getLevel().getGameTime());
            var told = com.wrights.logistics.StorageWaits.of(at(helper, SEEN));
            DigitalSeen.asking(true);
            helper.assertTrue(told != null && told.reason() == com.wrights.logistics.WaitReason.COMES_BACK && told.minutes() == 1, "The chest does not say that its items come back: " + told);
            helper.assertTrue(seen.first().countItem(Items.COBBLESTONE) == 60 && held == 60,
                    "The chest holds " + seen.first().countItem(Items.COBBLESTONE) + " and the network counts " + held + ", not 60 and 60");
            // One load of eight, and no more.
            helper.assertTrue(paid == com.wrights.WrightsConfig.haulEnergy(8), "The port paid " + paid + " FE, not for one load");
            helper.assertTrue(resting, "The chest and the network do not rest from each other");
            WrightsMod.LOGGER.info("Ring through {}: the hauling ended after {} FE", link.kind(), paid);
        });
    }

    /**
     * Twenty request chests' worth of lines the network has none of: 27 kinds asked for, in a network that holds
     * hundreds or thousands of kinds. Planning reads the network once and answers every line from that, where it
     * walked the whole network once for each line before. The time of both ways is written to the log.
     *
     * <p>In a batch of its own: the walks are counted for every network in the game together, so another test's
     * network would be counted as this one's.
     */
    @GameTest(batch = "digital_walks", template = "test_empty", timeoutTicks = 900)
    public static void planningReadsABigNetworkOnceHoweverManyLinesAskIt(GameTestHelper helper) {
        if (WrightsGameTestsDigital.none()) {
            helper.succeed();
            return;
        }
        ServerLevel level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "SeenBig");
        var link = network(helper, owner);
        boolean rs = link.kind() == DigitalLink.Kind.RS;
        BlockPos core = helper.absolutePos(NETWORK);
        if (rs) {
            WrightsGameTestsAssembler.place(level, core.east(), "refinedstorage:64k_storage_block");
        } else {
            var drive = level.getCapability(Capabilities.ItemHandler.BLOCK, core.east(), Direction.UP);
            for (int slot = 1; slot < drive.getSlots(); slot++) {
                drive.insertItem(slot, new ItemStack(WrightsGameTestsAssembler.item("ae2:item_storage_cell_1k")), false);
            }
        }
        // An AE2 cell holds 63 kinds, so ten of them 630. Refined Storage has no such limit.
        int kinds = rs ? 6000 : 600;
        List<net.minecraft.world.item.Item> asked = List.of(Items.COAL, Items.CHARCOAL, Items.DIAMOND, Items.EMERALD, Items.IRON_INGOT, Items.GOLD_INGOT, Items.COPPER_INGOT,
                Items.REDSTONE, Items.LAPIS_LAZULI, Items.QUARTZ, Items.FLINT, Items.CLAY_BALL, Items.BRICK, Items.PAPER, Items.BOOK, Items.LEATHER, Items.FEATHER,
                Items.STRING, Items.BONE, Items.GUNPOWDER, Items.WHEAT, Items.SUGAR, Items.EGG, Items.APPLE, Items.BREAD, Items.GLASS, Items.SAND);
        Map<ResourceLocation, Integer> lines = new java.util.LinkedHashMap<>();
        asked.forEach(item -> lines.put(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item), 5));
        var scene = WrightsGameTestsDigital.scene(helper, owner, link, port -> {
            int stored = 0;
            for (int kind = 0; kind < kinds; kind++) {
                ItemStack named = new ItemStack(Items.STICK);
                named.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("kind " + kind));
                stored += (int) DigitalNetworks.insert(owner, level, link, named);
            }
            helper.assertTrue(stored == kinds, "The network took " + stored + " of " + kinds + " kinds");
            var request = WrightsGameTestsDigital.tagged(helper, owner, OTHER, ChestRole.REQUEST, ChestFilter.request(lines));
            WrightsGameTestsDigital.switchOn(helper, owner, port);
            return new Container[] {request};
        });
        long[] walks = {-1L, 0L};
        helper.onEachTick(() -> {
            if (scene[0] != null && walks[0] < 0) {
                walks[0] = DigitalNetworks.walks(link);
                walks[1] = helper.getTick();
            }
        });
        helper.succeedWhen(() -> {
            var seen = WrightsGameTestsDigital.after(helper, scene, 200);
            // Live: the planner ran every tick it was allowed to, and read the network at most once in ten ticks.
            long live = DigitalNetworks.walks(link) - walks[0];
            long ticks = helper.getTick() - walks[1];
            helper.assertTrue(live <= ticks / 10 + 2, "The network was walked " + live + " times in " + ticks + " ticks");
            helper.assertTrue(seen.first().isEmpty() && WrightsGameTestsDigital.trips(helper, seen.port()).isEmpty(), "A wright was sent for what the network does not have");
            var server = level.getServer();
            var ledger = StorageLedger.get(server);
            var net = ledger.net(NetKey.placed(WrightsGameTestsDigital.home(helper, seen.port())));
            int rounds = 20;
            // Before: one walk of the whole network for each line of each chest.
            long before = DigitalNetworks.walks(link);
            long start = System.nanoTime();
            long none = 0;
            for (int round = 0; round < rounds; round++) {
                for (net.minecraft.world.item.Item item : asked) {
                    none += DigitalNetworks.count(level, link, item);
                }
            }
            long old = System.nanoTime() - start;
            long oldWalks = DigitalNetworks.walks(link) - before;
            // Now: the same twenty rounds of planning, in one tick.
            com.wrights.logistics.DigitalStore.reset();
            before = DigitalNetworks.walks(link);
            start = System.nanoTime();
            for (int round = 0; round < rounds; round++) {
                helper.assertTrue(HaulPlanner.next(server, ledger, level, net, 8) == null, "There is nothing to carry here");
            }
            long now = System.nanoTime() - start;
            long nowWalks = DigitalNetworks.walks(link) - before;
            // The Storage page, asked for once a second while a menu shows it: it never walks the network.
            var home = java.util.Optional.of(WrightsGameTestsDigital.home(helper, seen.port()));
            before = DigitalNetworks.walks(link);
            start = System.nanoTime();
            for (int round = 0; round < rounds; round++) {
                helper.assertTrue(StorageBoards.view(owner, home, false, 0).digital().isPresent(), "The page does not show the network");
            }
            long page = System.nanoTime() - start;
            long pageWalks = DigitalNetworks.walks(link) - before;
            helper.assertTrue(pageWalks == 0, "Asking for the Storage page walked the network " + pageWalks + " times");
            WrightsMod.LOGGER.info("Digital page through {} with {} kinds: {} asks in {} microseconds, {} walks", link.kind(), kinds, rounds, page / 1000, pageWalks);
            helper.assertTrue(none == 0 && oldWalks == (long) rounds * asked.size(), "The old way walked " + oldWalks + " times");
            helper.assertTrue(nowWalks <= 1, "Planning walked the network " + nowWalks + " times in one tick, not once");
            WrightsMod.LOGGER.info("Digital timing through {} with {} kinds and {} lines: before {} walks in {} microseconds, now {} walk in {} microseconds; live {} walks in {} ticks",
                    link.kind(), kinds, rounds * asked.size(), oldWalks, old / 1000, nowWalks, now / 1000, live, ticks);
        });
    }

    // ------------------------------------------------------------------ nothing is ever moved to find out

    private static final BlockPos SECOND_READER = new BlockPos(1, 1, 1);
    private static final BlockPos THIRD = new BlockPos(2, 2, 1);
    private static final BlockPos THIRD_READER = new BlockPos(2, 2, 2);
    private static final BlockPos PLAIN = new BlockPos(0, 1, 1);
    /** Many times longer than an answer about a chest is kept. */
    private static final int LONG_TICKS = 2400;

    private static int lying(GameTestHelper helper) {
        return helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                new net.minecraft.world.phys.AABB(helper.absolutePos(new BlockPos(1, 2, 1))).inflate(6.0D), WrightsGameTestsDigitalSeen::own).stream().mapToInt(item -> item.getItem().getCount()).sum();
    }

    /**
     * A furnace kind tagged as a Dump, with ore, fuel and finished items in it from the start, and the network
     * reading it. Its output slot takes nothing in, so an item lifted out of it could not go back. Nothing may
     * ever lie on the ground, and every piece of iron, raw or smelted, is somewhere it belongs.
     */
    private static void furnace(GameTestHelper helper, net.minecraft.world.level.block.Block block, String name) {
        if (WrightsGameTestsDigital.none()) {
            helper.succeed();
            return;
        }
        ServerLevel level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, name);
        var link = network(helper, owner);
        var scene = WrightsGameTestsDigital.scene(helper, owner, link, port -> {
            port.energyStorage().loadAmount(100_000);
            BlockPos pos = helper.absolutePos(SEEN);
            level.setBlockAndUpdate(pos, block.defaultBlockState());
            Container furnace = (Container) level.getBlockEntity(pos);
            furnace.setItem(0, new ItemStack(Items.RAW_IRON, 16));
            furnace.setItem(1, new ItemStack(Items.COAL, 8));
            furnace.setItem(2, new ItemStack(Items.IRON_INGOT, 20));
            var outcome = com.wrights.logistics.StorageNets.tag(owner, level, pos, ChestRole.DUMP, null);
            helper.assertTrue(outcome.ok(), "Could not tag the " + name + ": " + outcome);
            WrightsGameTestsDigital.switchOn(helper, owner, port);
            return new Container[] {furnace};
        });
        helper.onEachTick(() -> helper.assertTrue(lying(helper) == 0, name + ": " + lying(helper) + " items lie on the ground"));
        helper.succeedWhen(() -> {
            var seen = WrightsGameTestsDigital.after(helper, scene, LONG_TICKS);
            helper.assertTrue(WrightsGameTestsDigital.trips(helper, seen.port()).isEmpty(), "A wright is still out");
            Container furnace = seen.first();
            // The network counts what it reads in the furnace too, so its own stock is what it holds beyond that.
            int raw = furnace.countItem(Items.RAW_IRON);
            int done = furnace.countItem(Items.IRON_INGOT);
            long netRaw = DigitalNetworks.count(level, link, Items.RAW_IRON);
            long netDone = DigitalNetworks.count(level, link, Items.IRON_INGOT);
            helper.assertTrue(raw + done == 36 && furnace.getItem(2).is(Items.IRON_INGOT) && !furnace.getItem(0).is(Items.IRON_INGOT),
                    name + ": it holds " + raw + " raw iron and " + done + " ingots, not 36 in all, or an ingot lies in the slot for ore; the network counts " + netRaw + " and " + netDone);
            WrightsMod.LOGGER.info("No move through {} on a {}: {} raw and {} ingots in it after {} ticks, {} FE paid", link.kind(), name, raw, done, LONG_TICKS,
                    100_000 - seen.port().energyStored());
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 3200)
    public static void aFurnaceWithOreAndIngotsInItThatTheNetworkReadsLosesNothing(GameTestHelper helper) {
        furnace(helper, net.minecraft.world.level.block.Blocks.FURNACE, "furnace");
    }

    @GameTest(template = "test_empty", timeoutTicks = 3200)
    public static void aBlastFurnaceWithOreAndIngotsInItThatTheNetworkReadsLosesNothing(GameTestHelper helper) {
        furnace(helper, net.minecraft.world.level.block.Blocks.BLAST_FURNACE, "blast furnace");
    }

    @GameTest(template = "test_empty", timeoutTicks = 3200)
    public static void aSmokerWithFoodInItThatTheNetworkReadsLosesNothing(GameTestHelper helper) {
        if (WrightsGameTestsDigital.none()) {
            helper.succeed();
            return;
        }
        ServerLevel level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "smoker");
        var link = network(helper, owner);
        var scene = WrightsGameTestsDigital.scene(helper, owner, link, port -> {
            port.energyStorage().loadAmount(100_000);
            BlockPos pos = helper.absolutePos(SEEN);
            level.setBlockAndUpdate(pos, net.minecraft.world.level.block.Blocks.SMOKER.defaultBlockState());
            Container smoker = (Container) level.getBlockEntity(pos);
            smoker.setItem(0, new ItemStack(Items.BEEF, 16));
            smoker.setItem(1, new ItemStack(Items.COAL, 8));
            smoker.setItem(2, new ItemStack(Items.COOKED_BEEF, 20));
            helper.assertTrue(com.wrights.logistics.StorageNets.tag(owner, level, pos, ChestRole.DUMP, null).ok(), "Could not tag the smoker");
            WrightsGameTestsDigital.switchOn(helper, owner, port);
            return new Container[] {smoker};
        });
        helper.onEachTick(() -> helper.assertTrue(lying(helper) == 0, "smoker: " + lying(helper) + " items lie on the ground"));
        helper.succeedWhen(() -> {
            var seen = WrightsGameTestsDigital.after(helper, scene, LONG_TICKS);
            helper.assertTrue(WrightsGameTestsDigital.trips(helper, seen.port()).isEmpty(), "A wright is still out");
            int raw = seen.first().countItem(Items.BEEF);
            int done = seen.first().countItem(Items.COOKED_BEEF);
            helper.assertTrue(raw + done == 36 && !seen.first().getItem(0).is(Items.COOKED_BEEF), "smoker: it holds " + raw + " beef and " + done + " cooked, not 36 in all");
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 3200)
    public static void aBrewingStandThatTheNetworkReadsKeepsItsBottlesAndThrowsNothingOut(GameTestHelper helper) {
        if (WrightsGameTestsDigital.none()) {
            helper.succeed();
            return;
        }
        ServerLevel level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "stand");
        var link = network(helper, owner);
        var scene = WrightsGameTestsDigital.scene(helper, owner, link, port -> {
            port.energyStorage().loadAmount(100_000);
            BlockPos pos = helper.absolutePos(SEEN);
            level.setBlockAndUpdate(pos, net.minecraft.world.level.block.Blocks.BREWING_STAND.defaultBlockState());
            Container stand = (Container) level.getBlockEntity(pos);
            for (int bottle = 0; bottle < 3; bottle++) {
                stand.setItem(bottle, net.minecraft.world.item.alchemy.PotionContents.createItemStack(Items.POTION, net.minecraft.world.item.alchemy.Potions.AWKWARD));
            }
            stand.setItem(4, new ItemStack(Items.BLAZE_POWDER, 5));
            helper.assertTrue(com.wrights.logistics.StorageNets.tag(owner, level, pos, ChestRole.DUMP, null).ok(), "Could not tag the brewing stand");
            WrightsGameTestsDigital.switchOn(helper, owner, port);
            return new Container[] {stand};
        });
        helper.onEachTick(() -> helper.assertTrue(lying(helper) == 0, "brewing stand: " + lying(helper) + " items lie on the ground"));
        helper.succeedWhen(() -> {
            var seen = WrightsGameTestsDigital.after(helper, scene, LONG_TICKS);
            helper.assertTrue(WrightsGameTestsDigital.trips(helper, seen.port()).isEmpty(), "A wright is still out");
            Container stand = seen.first();
            long bottles = stand.countItem(Items.POTION);
            long powder = stand.countItem(Items.BLAZE_POWDER);
            // The stand burns one blaze powder for itself the moment it stands.
            helper.assertTrue(bottles == 3 && powder == 4 && stand.getItem(3).isEmpty() && stand.getItem(4).is(Items.BLAZE_POWDER),
                    "brewing stand: " + bottles + " bottles and " + powder + " blaze powder in it, not 3 and 4 each in its own slot");
        });
    }

    /** A slot that holds more than it allows: 100 in a barrel slot. It must stay one stack in its slot. */
    @GameTest(template = "test_empty", timeoutTicks = 3200)
    public static void aSlotThatHoldsMoreThanItAllowsIsNeverTouchedToFindOut(GameTestHelper helper) {
        if (WrightsGameTestsDigital.none()) {
            helper.succeed();
            return;
        }
        var owner = WrightsGameTestsStorage.player(helper, "SeenOver");
        var link = network(helper, owner);
        var scene = WrightsGameTestsDigital.scene(helper, owner, link, port -> {
            var dump = WrightsGameTestsDigital.tagged(helper, owner, SEEN, ChestRole.DUMP, null);
            // Set in place: a barrel cuts a stack that is set into it to 64.
            dump.setItem(0, new ItemStack(Items.COBBLESTONE, 64));
            dump.getItem(0).setCount(100);
            helper.runAfterDelay(SETTLE_TICKS, () -> WrightsGameTestsDigital.switchOn(helper, owner, port));
            return new Container[] {dump};
        });
        helper.onEachTick(() -> {
            if (scene[0] != null) {
                Container dump = scene[0].first();
                helper.assertTrue(dump.getItem(0).getCount() == 100 && dump.getItem(1).isEmpty() && lying(helper) == 0,
                        "The slot holds " + dump.getItem(0).getCount() + ", the next " + dump.getItem(1) + ", and " + lying(helper) + " lie on the ground");
            }
        });
        helper.succeedWhen(() -> {
            var seen = WrightsGameTestsDigital.after(helper, scene, LONG_TICKS);
            helper.assertTrue(seen.port().energyStored() == ENERGY, "The port paid " + (ENERGY - seen.port().energyStored()) + " FE for nothing");
        });
    }

    /** What lies in every chest the network reads is no stock to fill another such chest with. */
    private static void requests(GameTestHelper helper, String name, int[] held, boolean plain) {
        if (WrightsGameTestsDigital.none()) {
            helper.succeed();
            return;
        }
        BlockPos[] chests = {SEEN, OTHER, THIRD};
        BlockPos[] readers = {READER, SECOND_READER, THIRD_READER};
        var owner = WrightsGameTestsStorage.player(helper, name);
        var link = network(helper, owner, java.util.Arrays.copyOf(readers, held.length));
        var scene = WrightsGameTestsDigital.scene(helper, owner, link, port -> {
            List<Container> all = new java.util.ArrayList<>();
            for (int i = 0; i < held.length; i++) {
                all.add(WrightsGameTestsDigital.tagged(helper, owner, chests[i], ChestRole.REQUEST, ChestFilter.request(Map.of(COBBLE, 100)),
                        new ItemStack(Items.COBBLESTONE, Math.min(64, held[i])), new ItemStack(Items.COBBLESTONE, Math.max(0, held[i] - 64))));
            }
            if (plain) {
                // An ordinary request chest the network does not read, with nothing in it.
                all.add(WrightsGameTestsDigital.tagged(helper, owner, PLAIN, ChestRole.REQUEST, ChestFilter.request(Map.of(COBBLE, 50))));
            }
            helper.runAfterDelay(SETTLE_TICKS, () -> WrightsGameTestsDigital.switchOn(helper, owner, port));
            // The scene keeps two; the others are read from the world.
            return new Container[] {all.getFirst(), all.getLast()};
        });
        helper.onEachTick(() -> helper.assertTrue(scene[0] == null || WrightsGameTestsDigital.trips(helper, scene[0].port()).isEmpty(),
                name + ": a wright was sent to fill one chest the network reads from another"));
        helper.succeedWhen(() -> {
            var seen = WrightsGameTestsDigital.after(helper, scene, WATCH_TICKS);
            StringBuilder now = new StringBuilder();
            boolean same = true;
            for (int i = 0; i < held.length; i++) {
                int count = ((Container) helper.getLevel().getBlockEntity(helper.absolutePos(chests[i]))).countItem(Items.COBBLESTONE);
                same &= count == held[i];
                now.append(count).append(' ');
            }
            if (plain) {
                same &= ((Container) helper.getLevel().getBlockEntity(helper.absolutePos(PLAIN))).isEmpty();
            }
            helper.assertTrue(same, name + ": the chests hold " + now + "and the plain one is " + (plain ? "empty or not" : "not there"));
            helper.assertTrue(seen.port().energyStored() == ENERGY, name + ": the port paid " + (ENERGY - seen.port().energyStored()) + " FE for nothing");
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 900)
    public static void twoRequestChestsTheNetworkReadsAreNotFilledFromEachOther(GameTestHelper helper) {
        requests(helper, "SeenTwo", new int[] {60, 60}, false);
    }

    @GameTest(template = "test_empty", timeoutTicks = 900)
    public static void threeRequestChestsTheNetworkReadsAreNotFilledFromEachOther(GameTestHelper helper) {
        requests(helper, "SeenThree", new int[] {90, 60, 30}, false);
    }

    @GameTest(template = "test_empty", timeoutTicks = 900)
    public static void anOrdinaryRequestChestIsNotFilledByEmptyingOneTheNetworkReads(GameTestHelper helper) {
        requests(helper, "SeenPlain", new int[] {60}, true);
    }

    /**
     * A slow ring: nothing reads the dump chest, but something keeps pumping what the network holds back into it,
     * as an export bus or a pipe would. Every load is real, and none lasts. After a few loads the two rest, for
     * longer each time, and the port's energy is not spent without end.
     */
    @GameTest(template = "test_empty", timeoutTicks = 4200)
    public static void itemsPumpedBackIntoTheirDumpChestStopBeingCarriedAndCostABoundedAmount(GameTestHelper helper) {
        if (WrightsGameTestsDigital.none()) {
            helper.succeed();
            return;
        }
        ServerLevel level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "SeenPump");
        var link = network(helper, owner, new BlockPos[0]);
        int budget = 100_000;
        var scene = WrightsGameTestsDigital.scene(helper, owner, link, port -> {
            port.energyStorage().loadAmount(budget);
            var dump = WrightsGameTestsDigital.tagged(helper, owner, OTHER, ChestRole.DUMP, null, new ItemStack(Items.COBBLESTONE, 64));
            WrightsGameTestsDigital.switchOn(helper, owner, port);
            return new Container[] {dump};
        });
        helper.onEachTick(() -> {
            if (scene[0] == null || helper.getTick() % 10 != 0) {
                return;
            }
            // The pump: everything the network holds goes back into the chest.
            long back = DigitalNetworks.extract(owner, level, link, Items.COBBLESTONE, 64);
            if (back > 0) {
                ItemStack left = ItemAccess.of(scene[0].first()).insert(new ItemStack(Items.COBBLESTONE, (int) back));
                helper.assertTrue(left.isEmpty(), "The pump could not put " + left + " back");
            }
        });
        helper.succeedWhen(() -> {
            var seen = WrightsGameTestsDigital.after(helper, scene, 3600);
            int paid = budget - seen.port().energyStored();
            int load = com.wrights.WrightsConfig.haulEnergy(8);
            long all = seen.first().countItem(Items.COBBLESTONE) + DigitalNetworks.count(level, link, Items.COBBLESTONE)
                    + WrightsGameTestsDigital.carried(helper, seen.port());
            helper.assertTrue(all == 64, "There are " + all + " cobblestone in all, not 64");
            // Three minutes: without the rest a wright would have carried some sixty loads.
            helper.assertTrue(paid > 0 && paid <= 12 * load, "The port paid " + paid + " FE in three minutes, more than twelve loads of " + load);
            helper.assertTrue(DigitalSeen.resting(at(helper, OTHER), link.pos(), level.getGameTime()), "The chest and the network do not rest from each other");
            WrightsMod.LOGGER.info("Pump through {}: {} FE paid in three minutes, {} loads", link.kind(), paid, paid / load);
        });
    }

    /**
     * A player tries the Dump chest twice: 64 are carried into the network, they take all it has out at a terminal, and
     * put 64 in the chest again. That is no ring. The second 64 are carried to the last item too, without the rest of a
     * minute that once left eight of them behind and said nothing. The crew is one Scout, one Ranger and one Vector.
     */
    @GameTest(template = "test_empty", timeoutTicks = 1000)
    public static void aDumpChestAPlayerFillsAgainAfterEmptyingTheNetworkIsCarriedToTheLastItem(GameTestHelper helper) {
        if (WrightsGameTestsDigital.none()) {
            helper.succeed();
            return;
        }
        ServerLevel level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "SeenTwice");
        var link = network(helper, owner, new BlockPos[0]);
        var scene = WrightsGameTestsDigital.scene(helper, owner, link, port -> {
            port.energyStorage().loadAmount(100_000);
            port.setSwarm(Swarm.EMPTY.addUnit(Loadout.SCOUT, "Scout").addUnit(new Loadout(2, 2, 2, 2), "Ranger").addUnit(new Loadout(3, 3, 3, 3), "Vector"));
            for (int stack = 0; stack < 4; stack++) {
                helper.assertTrue(DigitalNetworks.insert(owner, level, link, new ItemStack(Items.BRICK, 64)) == 64, "The network took no bricks");
            }
            var dump = WrightsGameTestsDigital.tagged(helper, owner, OTHER, ChestRole.DUMP, null, new ItemStack(Items.BRICK, 64));
            WrightsGameTestsDigital.switchOn(helper, owner, port);
            return new Container[] {dump};
        });
        long[] again = {-1L};
        helper.onEachTick(() -> {
            if (scene[0] == null || again[0] >= 0 || !scene[0].first().isEmpty() || !WrightsGameTestsDigital.trips(helper, scene[0].port()).isEmpty()) {
                return;
            }
            long out = DigitalNetworks.extract(owner, level, link, Items.BRICK, 320);
            helper.assertTrue(out == 320, "The network gave " + out + " bricks, not the 256 it had and the 64 carried to it");
            BlockPos chest = helper.absolutePos(OTHER);
            ChestPlates.clicked(owner, chest);
            ChestPlates.opened(owner, owner.inventoryMenu);
            scene[0].first().setItem(0, new ItemStack(Items.BRICK, 64));
            ChestPlates.closed(owner);
            again[0] = helper.getTick();
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(again[0] >= 0, "The first 64 are not carried yet");
            int left = scene[0].first().countItem(Items.BRICK);
            long held = DigitalNetworks.count(level, link, Items.BRICK);
            helper.assertTrue(left == 0 && held == 64 && WrightsGameTestsDigital.trips(helper, scene[0].port()).isEmpty(),
                    left + " of the second 64 are still in the Dump chest and " + held + " in the network, " + (helper.getTick() - again[0]) + " ticks after they were put in");
        });
    }

    /**
     * An ordinary build: hoppers empty the Request chest as fast as it is filled, and a farm fills the network as
     * fast as it is emptied. Neither the chest nor the network is ever any different, and still every load is
     * wanted. The chest is served for as long as it lasts, with no rest.
     */
    @GameTest(template = "test_empty", timeoutTicks = 3000)
    public static void aRequestChestThatIsEmptiedAsFastAsItIsFilledIsServedWithoutRest(GameTestHelper helper) {
        if (WrightsGameTestsDigital.none()) {
            helper.succeed();
            return;
        }
        ServerLevel level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "SeenHopper");
        var link = network(helper, owner, new BlockPos[0]);
        int budget = 100_000;
        int load = com.wrights.WrightsConfig.haulEnergy(8);
        var scene = WrightsGameTestsDigital.scene(helper, owner, link, port -> {
            port.energyStorage().loadAmount(budget);
            helper.assertTrue(DigitalNetworks.insert(owner, level, link, new ItemStack(Items.COAL, 64)) == 64, "The network took no coal");
            var request = WrightsGameTestsDigital.tagged(helper, owner, OTHER, ChestRole.REQUEST, ChestFilter.request(Map.of(ResourceLocation.parse("minecraft:coal"), 32)));
            WrightsGameTestsDigital.switchOn(helper, owner, port);
            return new Container[] {request};
        });
        long[] used = {0L};
        int[] paidAt = {0, 0};
        helper.onEachTick(() -> {
            if (scene[0] == null) {
                return;
            }
            helper.assertTrue(!DigitalSeen.resting(at(helper, OTHER), link.pos(), level.getGameTime()), "The request chest was made to rest though every load was wanted");
            // The hoppers: whatever is in the chest is used up. The farm: the network is back at 64.
            used[0] += scene[0].first().countItem(Items.COAL);
            scene[0].first().clearContent();
            long held = DigitalNetworks.count(level, link, Items.COAL);
            if (held < 64 && helper.getTick() % 5 == 0) {
                DigitalNetworks.insert(owner, level, link, new ItemStack(Items.COAL, (int) (64 - held)));
            }
            if (helper.getTick() == scene[0].since() + 1800) {
                paidAt[0] = budget - scene[0].port().energyStored();
            }
        });
        helper.succeedWhen(() -> {
            var seen = WrightsGameTestsDigital.after(helper, scene, 2400);
            int paid = budget - seen.port().energyStored();
            // Two minutes: far more than the four loads after which a ring would have been called, and still going in the last half minute.
            helper.assertTrue(paid >= 20 * load && paid > paidAt[0] && used[0] >= 160, "Only " + paid / load + " loads were carried and " + used[0] + " coal used; "
                    + (paid - paidAt[0]) / load + " loads in the last half minute");
            WrightsMod.LOGGER.info("Hopper build through {}: {} loads in two minutes, {} coal used, no rest", link.kind(), paid / load, used[0]);
        });
    }

    /** A real Applied Energistics 2 export bus that sends cobblestone into the Dump chest it stands against. */
    private static void exportBus(GameTestHelper helper, BlockPos relative) {
        ServerLevel level = helper.getLevel();
        BlockPos at = helper.absolutePos(relative);
        WrightsGameTestsAssembler.place(level, at, "ae2:cable_bus");
        CompoundTag stone = new CompoundTag();
        stone.putString("#t", "ae2:i");
        stone.putString("id", "minecraft:cobblestone");
        stone.putLong("#", 1L);
        net.minecraft.nbt.ListTag config = new net.minecraft.nbt.ListTag();
        config.add(stone);
        CompoundTag export = WrightsGameTestsBigChestNetworks.part("ae2:export_bus");
        export.put("config", config);
        CompoundTag bus = new CompoundTag();
        bus.put("cable", WrightsGameTestsBigChestNetworks.part("ae2:fluix_glass_cable"));
        bus.put("north", export);
        WrightsGameTestsBigChestNetworks.reload(level, at, bus);
    }

    private static void exportLoop(GameTestHelper helper, String name, boolean read) {
        if (WrightsGameTestsDigital.none() || DigitalNetworks.rsLoaded()) {
            helper.succeed();
            return;
        }
        ServerLevel level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, name);
        var link = network(helper, owner, new BlockPos[0]);
        exportBus(helper, READER);
        DigitalSeen.asking(read);
        int budget = 100_000;
        int load = com.wrights.WrightsConfig.haulEnergy(8);
        long[] exported = {0L, -1L};
        var scene = WrightsGameTestsDigital.scene(helper, owner, link, port -> {
            port.energyStorage().loadAmount(budget);
            var dump = WrightsGameTestsDigital.tagged(helper, owner, SEEN, ChestRole.DUMP, null);
            // The bus is shown to work first: eight in the network end up in the chest by themselves.
            helper.assertTrue(DigitalNetworks.insert(owner, level, link, new ItemStack(Items.COBBLESTONE, 8)) == 8, "The network took no cobblestone");
            helper.runAfterDelay(SETTLE_TICKS + 160, () -> {
                exported[0] = dump.countItem(Items.COBBLESTONE);
                ItemAccess.of(dump).insert(new ItemStack(Items.COBBLESTONE, 56));
                exported[1] = helper.getTick();
                WrightsGameTestsDigital.switchOn(helper, owner, port);
            });
            return new Container[] {dump};
        });
        boolean[] rested = {false};
        helper.onEachTick(() -> rested[0] |= DigitalSeen.resting(at(helper, SEEN), link.pos(), level.getGameTime()));
        helper.succeedWhen(() -> {
            var seen = WrightsGameTestsDigital.after(helper, scene, SETTLE_TICKS + 160 + 3600);
            DigitalSeen.asking(true);
            helper.assertTrue(exported[0] == 8, "The export bus sent " + exported[0] + " of 8 into the chest before the hauling began");
            int paid = budget - seen.port().energyStored();
            long all = seen.first().countItem(Items.COBBLESTONE) + DigitalNetworks.count(level, link, Items.COBBLESTONE)
                    + WrightsGameTestsDigital.carried(helper, seen.port());
            helper.assertTrue(all == 64, "There are " + all + " cobblestone in all, not 64");
            if (read) {
                helper.assertTrue(paid == 0, "The port paid " + paid + " FE though the export bus was read beside the chest");
            } else {
                // Three minutes, with a rest of one minute in them and so two rounds: the 64 carried in, then a few loads
                // of the one or two the bus has sent back. Without the rest it is a load every second or two.
                helper.assertTrue(paid > 0 && paid <= 40 * load, "The port paid " + paid + " FE in three minutes, more than forty loads of " + load);
                helper.assertTrue(rested[0], "The chest and the network never rested from each other");
            }
            WrightsMod.LOGGER.info("Real export bus, {}: {} FE paid in three minutes, {} loads, {} in the chest", read ? "read beside the chest" : "not read", paid, paid / load,
                    seen.first().countItem(Items.COBBLESTONE));
        });
    }

    /** The export bus is read beside the chest, so nothing is carried into the network that would send it back. */
    @GameTest(template = "test_empty", timeoutTicks = 4600)
    public static void aDumpChestWithARealExportBusOnItIsNotCarriedIntoTheNetwork(GameTestHelper helper) {
        exportLoop(helper, "SeenExport", true);
    }

    /** As if the bus could not be read: the counting of loads alone ends the ring, and the energy spent is bounded. */
    @GameTest(template = "test_empty", timeoutTicks = 4600, batch = "digital_seen_unasked_export")
    public static void aRealExportBusLoopThatIsNotReadIsEndedByCountingTheLoads(GameTestHelper helper) {
        exportLoop(helper, "SeenExportBlind", false);
    }
}
