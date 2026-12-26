package com.wrights.job;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.logistics.ChestFilter;
import com.wrights.logistics.ChestRole;
import com.wrights.logistics.DigitalMember;
import com.wrights.logistics.HaulTrip;
import com.wrights.logistics.StorageBoards;
import com.wrights.logistics.StorageLedger;
import com.wrights.logistics.StorageNets;
import com.wrights.logistics.StorageNets.Outcome;
import com.wrights.network.StoragePayloads;
import com.wrights.schematic.SchematicLibrary;
import com.wrights.storage.DigitalLink;
import com.wrights.storage.DigitalNetworks;

/**
 * A placed port's digital storage network as a member of its storage net. The hauling tests need AE2 or Refined
 * Storage and pass at once without them; the rest runs everywhere. Uses live Minecraft registries.
 */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsDigital {
    /**
     * The kinds of item this class's tests use. A check for items on the ground counts these and the mod's own
     * items only: other tests run close by, and a torch that fell from one of them is none of this test's business.
     */
    private static final java.util.Set<net.minecraft.world.item.Item> OWN_KINDS = java.util.Set.of(net.minecraft.world.item.Items.COAL, net.minecraft.world.item.Items.COBBLESTONE, net.minecraft.world.item.Items.DIRT);

    private static boolean own(net.minecraft.world.entity.item.ItemEntity lying) {
        return OWN_KINDS.contains(lying.getItem().getItem())
                || net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(lying.getItem().getItem()).getNamespace().equals("wrights");
    }

    private static final ResourceLocation COBBLE = ResourceLocation.parse("minecraft:cobblestone");
    private static final ResourceLocation DIRT = ResourceLocation.parse("minecraft:dirt");
    private static final ResourceLocation COAL = ResourceLocation.parse("minecraft:coal");

    // The port stands at 0, 1, 0 and the network along the far side, with the block it is bound at in the corner.
    private static final BlockPos FIRST = new BlockPos(2, 1, 0);
    private static final BlockPos SECOND = new BlockPos(2, 1, 1);
    private static final BlockPos NETWORK = new BlockPos(0, 1, 2);
    /** How long a network gets to join up before it is used. */
    private static final int JOIN_TICKS = 60;
    /** Long enough for an idle wright to have been sent, had there been anything for it to do. */
    private static final int IDLE_TICKS = 200;

    static boolean none() {
        return !DigitalNetworks.ae2Loaded() && !DigitalNetworks.rsLoaded();
    }

    /**
     * Builds a small powered network and binds the player to it.
     *
     * @param storage false for a network with nowhere to keep items
     */
    private static DigitalLink network(GameTestHelper helper, ServerPlayer owner, boolean storage) {
        ServerLevel level = helper.getLevel();
        BlockPos at = helper.absolutePos(NETWORK);
        DigitalLink.Kind kind;
        // Refined Storage where it is loaded, so that both kinds are tried: the setup with it has AE2 too.
        if (!DigitalNetworks.rsLoaded()) {
            kind = DigitalLink.Kind.AE2;
            WrightsGameTestsAssembler.place(level, at, "ae2:controller");
            if (storage) {
                // The drive faces north by default. Its front panel cannot join an AE2 grid, its sides can.
                WrightsGameTestsAssembler.place(level, at.east(), "ae2:drive");
                var drive = level.getCapability(Capabilities.ItemHandler.BLOCK, at.east(), Direction.UP);
                helper.assertTrue(drive != null && drive.insertItem(0, new ItemStack(WrightsGameTestsAssembler.item("ae2:item_storage_cell_1k")), false).isEmpty(),
                        "Could not install an AE2 storage cell");
            }
            WrightsGameTestsAssembler.place(level, storage ? at.east(2) : at.east(), "ae2:creative_energy_cell");
        } else {
            kind = DigitalLink.Kind.RS;
            WrightsGameTestsAssembler.place(level, at, "refinedstorage:creative_controller");
            if (storage) {
                WrightsGameTestsAssembler.place(level, at.east(), "refinedstorage:1k_storage_block");
            }
        }
        DigitalLink link = new DigitalLink(kind, GlobalPos.of(level.dimension(), at));
        SchematicLibrary.get(level.getServer()).setDigital(owner.getUUID(), link);
        return link;
    }

    static WrightportBlockEntity crewedPort(GameTestHelper helper, ServerPlayer owner) {
        var port = WrightsGameTestsStorage.port(helper, owner);
        port.setSwarm(port.swarm().addUnit());
        port.energyStorage().loadAmount(1000);
        return port;
    }

    static Container tagged(GameTestHelper helper, ServerPlayer owner, BlockPos relative, ChestRole role, ChestFilter filter, ItemStack... stacks) {
        var barrel = WrightsGameTestsStorage.barrel(helper, relative, stacks);
        var outcome = StorageNets.tag(owner, helper.getLevel(), helper.absolutePos(relative), role, filter);
        helper.assertTrue(outcome.ok(), "Could not tag " + relative + " as " + role + ": " + outcome);
        return barrel;
    }

    static GlobalPos home(GameTestHelper helper, WrightportBlockEntity port) {
        return GlobalPos.of(helper.getLevel().dimension(), port.getBlockPos());
    }

    static List<HaulTrip> trips(GameTestHelper helper, WrightportBlockEntity port) {
        var home = home(helper, port);
        return StorageLedger.get(helper.getLevel().getServer()).trips().stream().filter(trip -> trip.port().equals(home)).toList();
    }

    static void switchOn(GameTestHelper helper, ServerPlayer owner, WrightportBlockEntity port) {
        var outcome = StorageBoards.digital(owner, new StoragePayloads.PageDigital(home(helper, port), StoragePayloads.PageDigital.SWITCH, 1));
        helper.assertTrue(outcome == Outcome.OK, "The digital storage could not be switched on: " + outcome);
    }

    /** What a test set up once its network had joined. */
    record Scene(WrightportBlockEntity port, Container first, Container second, long since) {
    }

    /**
     * Builds the network, lets it join, then lets {@code setup} place the port and the chests. Nothing else is asked of
     * the test helper from inside that wait: the checks are set by the test itself and hold off until the scene is there.
     */
    static Scene[] scene(GameTestHelper helper, ServerPlayer owner, DigitalLink link, java.util.function.Function<WrightportBlockEntity, Container[]> setup) {
        Scene[] scene = new Scene[1];
        helper.runAfterDelay(JOIN_TICKS, () -> {
            var port = crewedPort(helper, owner);
            Container[] chests = setup.apply(port);
            scene[0] = new Scene(port, chests[0], chests.length > 1 ? chests[1] : null, helper.getTick());
        });
        return scene;
    }

    /** The scene, or a failed check while it is not there or has not been watched for {@code ticks} yet. */
    static Scene after(GameTestHelper helper, Scene[] scene, int ticks) {
        helper.assertTrue(scene[0] != null && helper.getTick() >= scene[0].since() + ticks, "Still waiting");
        return scene[0];
    }

    static long held(GameTestHelper helper, DigitalLink link, Item item) {
        return DigitalNetworks.count(helper.getLevel(), link, item);
    }

    static int carried(GameTestHelper helper, WrightportBlockEntity port) {
        return trips(helper, port).stream().mapToInt(HaulTrip::carried).sum();
    }

    /** A whole stack and a little more, many loads for one wright: every one of them is carried, the last too. */
    private static void emptied(GameTestHelper helper, String name, int count, boolean toNetwork) {
        if (toNetwork && none()) {
            helper.succeed();
            return;
        }
        var owner = WrightsGameTestsStorage.player(helper, name);
        var link = toNetwork ? network(helper, owner, true) : null;
        var scene = scene(helper, owner, link, port -> {
            port.energyStorage().loadAmount(100000);
            var dump = tagged(helper, owner, FIRST, ChestRole.DUMP, null, new ItemStack(Items.STONE_BRICKS, Math.min(count, 64)),
                    count > 64 ? new ItemStack(Items.STONE_BRICKS, count - 64) : ItemStack.EMPTY);
            if (toNetwork) {
                switchOn(helper, owner, port);
                return new Container[] {dump};
            }
            return new Container[] {dump, tagged(helper, owner, SECOND, ChestRole.STORAGE, null)};
        });
        helper.succeedWhen(() -> {
            var port = after(helper, scene, 0).port();
            var dump = scene[0].first();
            long there = toNetwork ? held(helper, link, Items.STONE_BRICKS) : scene[0].second().countItem(Items.STONE_BRICKS);
            helper.assertTrue(dump.isEmpty() && trips(helper, port).isEmpty() && there == count, "Of " + count + ", " + dump.countItem(Items.STONE_BRICKS)
                    + " are still in the Dump chest and " + there + " arrived, with " + trips(helper, port).size() + " wrights out");
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 3000)
    public static void aWholeStackInADumpChestGoesToTheDigitalNetworkToTheLastItem(GameTestHelper helper) {
        emptied(helper, "Stack", 64, true);
    }

    @GameTest(template = "test_empty", timeoutTicks = 3000)
    public static void aStackAndOneInADumpChestGoesToTheDigitalNetworkToTheLastItem(GameTestHelper helper) {
        emptied(helper, "StackOne", 65, true);
    }

    @GameTest(template = "test_empty", timeoutTicks = 3000)
    public static void nineLoadsInADumpChestGoToTheDigitalNetworkToTheLastItem(GameTestHelper helper) {
        emptied(helper, "Nine", 72, true);
    }

    @GameTest(template = "test_empty", timeoutTicks = 3000)
    public static void aWholeStackInADumpChestGoesToAStorageChestToTheLastItem(GameTestHelper helper) {
        emptied(helper, "Plain", 64, false);
    }

    @GameTest(template = "test_empty", timeoutTicks = 3000)
    public static void nineLoadsInADumpChestGoToAStorageChestToTheLastItem(GameTestHelper helper) {
        emptied(helper, "PlainNine", 72, false);
    }

    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void aDumpChestIsEmptiedIntoTheDigitalNetworkWhenNoChestTakesTheItem(GameTestHelper helper) {
        if (none()) {
            helper.succeed();
            return;
        }
        var owner = WrightsGameTestsStorage.player(helper, "Digital");
        var link = network(helper, owner, true);
        var scene = scene(helper, owner, link, port -> {
            var dump = tagged(helper, owner, FIRST, ChestRole.DUMP, null, new ItemStack(Items.COBBLESTONE, 6), new ItemStack(Items.DIRT, 3));
            var earth = tagged(helper, owner, SECOND, ChestRole.STORAGE, ChestFilter.pick(List.of(DIRT), List.of()));
            switchOn(helper, owner, port);
            return new Container[] {dump, earth};
        });
        helper.succeedWhen(() -> {
            var port = after(helper, scene, 0).port();
            var dump = scene[0].first();
            var earth = scene[0].second();
            helper.assertTrue(dump.isEmpty() && trips(helper, port).isEmpty(), "The dump chest still holds items or a wright is still out");
            helper.assertTrue(earth.countItem(Items.DIRT) == 3 && held(helper, link, Items.DIRT) == 0, "The dirt did not go to the chest that is set aside for it: "
                    + earth.countItem(Items.DIRT) + " in the chest, " + held(helper, link, Items.DIRT) + " in the network");
            helper.assertTrue(held(helper, link, Items.COBBLESTONE) == 6 && earth.countItem(Items.COBBLESTONE) == 0,
                    "The network holds " + held(helper, link, Items.COBBLESTONE) + " cobblestone, not 6");
            helper.assertTrue(port.energyStored() < 1000, "Hauling to the network was free");
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 400)
    public static void nothingGoesToOrComesFromTheDigitalNetworkWhileItIsSwitchedOff(GameTestHelper helper) {
        if (none()) {
            helper.succeed();
            return;
        }
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Off");
        var link = network(helper, owner, true);
        var scene = scene(helper, owner, link, port -> {
            helper.assertTrue(DigitalNetworks.insert(owner, level, link, new ItemStack(Items.COAL, 20)) == 20, "The network took no coal");
            var dump = tagged(helper, owner, FIRST, ChestRole.DUMP, null, new ItemStack(Items.COBBLESTONE, 6));
            var request = tagged(helper, owner, SECOND, ChestRole.REQUEST, ChestFilter.request(Map.of(COAL, 10)));
            return new Container[] {dump, request};
        });
        helper.onEachTick(() -> helper.assertTrue(scene[0] == null || trips(helper, scene[0].port()).isEmpty(), "A wright was sent though the digital storage is off"));
        helper.succeedWhen(() -> {
            var seen = after(helper, scene, IDLE_TICKS);
            helper.assertTrue(seen.first().countItem(Items.COBBLESTONE) == 6 && seen.second().isEmpty(), "Items moved though the digital storage is off");
            helper.assertTrue(held(helper, link, Items.COAL) == 20 && held(helper, link, Items.COBBLESTONE) == 0, "The network changed though it is off");
        });
    }

    /** A route of the player's from any Storage uses the digital storage too, after the chests, and to the exact number. */
    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void aRouteFromAnyStorageUsesTheDigitalNetworkLast(GameTestHelper helper) {
        if (none()) {
            helper.succeed();
            return;
        }
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Router");
        owner.getInventory().add(new ItemStack(com.wrights.item.ModItems.CONTROLLER.get()));
        var link = network(helper, owner, true);
        var scene = scene(helper, owner, link, port -> {
            helper.assertTrue(DigitalNetworks.insert(owner, level, link, new ItemStack(Items.COAL, 20)) == 20, "The network took no coal");
            var store = tagged(helper, owner, FIRST, ChestRole.STORAGE, null, new ItemStack(Items.COAL, 4));
            var supply = tagged(helper, owner, SECOND, ChestRole.SUPPLY, null);
            switchOn(helper, owner, port);
            var saved = com.wrights.logistics.LogisticsBoard.save(owner, new com.wrights.logistics.HaulRoute(new java.util.UUID(0L, 0L), owner.getUUID(), "Coal", null,
                    GlobalPos.of(level.dimension(), helper.absolutePos(SECOND)), List.of(ChestFilter.Rule.take(COAL)), com.wrights.logistics.HaulRoute.Much.KEEP, 10,
                    com.wrights.crew.CrewChoice.EVERYONE, 0, false, home(helper, port)));
            helper.assertTrue(saved == com.wrights.logistics.LogisticsBoard.Saved.OK, "The route was not saved: " + saved);
            return new Container[] {store, supply};
        });
        helper.onEachTick(() -> helper.assertTrue(scene[0] == null || scene[0].second().countItem(Items.COAL) <= 10, "More than 10 were brought"));
        helper.succeedWhen(() -> {
            var seen = after(helper, scene, 0);
            helper.assertTrue(seen.second().countItem(Items.COAL) == 10 && trips(helper, seen.port()).isEmpty(),
                    "The chest holds " + seen.second().countItem(Items.COAL) + " coal, not 10, or a wright is still out");
            helper.assertTrue(seen.first().isEmpty() && held(helper, link, Items.COAL) == 14, "Left: " + seen.first().countItem(Items.COAL) + " in the chest and " + held(helper, link, Items.COAL) + " in the network");
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void aRequestChestIsFilledFromTheDigitalNetworkAfterTheChests(GameTestHelper helper) {
        if (none()) {
            helper.succeed();
            return;
        }
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Asker");
        var link = network(helper, owner, true);
        var scene = scene(helper, owner, link, port -> {
            helper.assertTrue(DigitalNetworks.insert(owner, level, link, new ItemStack(Items.COAL, 20)) == 20, "The network took no coal");
            var supply = tagged(helper, owner, FIRST, ChestRole.SUPPLY, null, new ItemStack(Items.COAL, 4));
            var request = tagged(helper, owner, SECOND, ChestRole.REQUEST, ChestFilter.request(Map.of(COAL, 10)));
            switchOn(helper, owner, port);
            return new Container[] {supply, request};
        });
        helper.onEachTick(() -> helper.assertTrue(scene[0] == null || scene[0].second().countItem(Items.COAL) <= 10, "The request chest was filled past what it asks for"));
        helper.succeedWhen(() -> {
            var seen = after(helper, scene, 0);
            helper.assertTrue(seen.second().countItem(Items.COAL) == 10 && trips(helper, seen.port()).isEmpty(),
                    "The request chest holds " + seen.second().countItem(Items.COAL) + " coal, not 10, or a wright is still out");
            helper.assertTrue(seen.first().isEmpty(), "The supply chest was not used first: it still holds " + seen.first().countItem(Items.COAL));
            helper.assertTrue(held(helper, link, Items.COAL) == 14, "The network holds " + held(helper, link, Items.COAL) + " coal, not 14");
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 400)
    public static void whatTheDigitalNetworkDoesNotTakeStaysInTheDumpChest(GameTestHelper helper) {
        if (none()) {
            helper.succeed();
            return;
        }
        var owner = WrightsGameTestsStorage.player(helper, "Full");
        // A network with nowhere to keep items refuses everything.
        var link = network(helper, owner, false);
        var scene = scene(helper, owner, link, port -> {
            helper.assertTrue(DigitalNetworks.online(helper.getLevel(), link), "The network without storage is not running");
            var dump = tagged(helper, owner, FIRST, ChestRole.DUMP, null, new ItemStack(Items.COBBLESTONE, 6));
            switchOn(helper, owner, port);
            return new Container[] {dump};
        });
        helper.onEachTick(() -> helper.assertTrue(scene[0] == null || trips(helper, scene[0].port()).isEmpty(), "A wright was sent to a network that takes nothing"));
        helper.succeedWhen(() -> {
            var seen = after(helper, scene, IDLE_TICKS);
            helper.assertTrue(seen.first().countItem(Items.COBBLESTONE) == 6, "The dump chest lost items to a network that takes nothing");
            var view = StorageBoards.view(owner, Optional.of(home(helper, seen.port())), false, 0);
            helper.assertTrue(view.noRoom().size() == 1 && view.noRoom().getFirst().item().equals(COBBLE) && view.noRoom().getFirst().count() == 6,
                    "The page does not say the cobblestone has nowhere to go: " + view.noRoom());
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 600)
    public static void theDigitalNetworkTakesOnlyWhatItsFilterLetsIn(GameTestHelper helper) {
        if (none()) {
            helper.succeed();
            return;
        }
        var owner = WrightsGameTestsStorage.player(helper, "Picky");
        var link = network(helper, owner, true);
        var scene = scene(helper, owner, link, port -> {
            var dump = tagged(helper, owner, FIRST, ChestRole.DUMP, null, new ItemStack(Items.COBBLESTONE, 3), new ItemStack(Items.DIRT, 3));
            var ledger = StorageLedger.get(helper.getLevel().getServer());
            ledger.setDigital(home(helper, port), ledger.digital(home(helper, port)).withFilter(owner.getUUID(), ChestFilter.pick(List.of(COBBLE), List.of())));
            switchOn(helper, owner, port);
            return new Container[] {dump};
        });
        helper.succeedWhen(() -> {
            var seen = after(helper, scene, IDLE_TICKS);
            helper.assertTrue(held(helper, link, Items.COBBLESTONE) == 3 && seen.first().countItem(Items.COBBLESTONE) == 0, "The cobblestone did not go to the network");
            helper.assertTrue(held(helper, link, Items.DIRT) == 0 && seen.first().countItem(Items.DIRT) == 3 && trips(helper, seen.port()).isEmpty(),
                    "The dirt left the dump chest though the network's filter does not take it");
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void cargoComesBackWhenTheDigitalNetworkGoesDarkOnTheWay(GameTestHelper helper) {
        if (none()) {
            helper.succeed();
            return;
        }
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Dark");
        var link = network(helper, owner, true);
        // One load for one wright, so that all of it is in the air when the network goes.
        var scene = scene(helper, owner, link, port -> {
            var dump = tagged(helper, owner, FIRST, ChestRole.DUMP, null, new ItemStack(Items.COBBLESTONE, 3));
            switchOn(helper, owner, port);
            return new Container[] {dump};
        });
        boolean[] dark = new boolean[1];
        helper.onEachTick(() -> {
            if (scene[0] == null) {
                return;
            }
            var port = scene[0].port();
            if (!dark[0] && trips(helper, port).stream().anyMatch(trip -> trip.phase() == HaulTrip.Phase.TO_TARGET && trip.carried() == 3)) {
                level.setBlockAndUpdate(helper.absolutePos(NETWORK), Blocks.AIR.defaultBlockState());
                dark[0] = true;
            }
            int chest = scene[0].first().countItem(Items.COBBLESTONE);
            helper.assertTrue(!dark[0] || chest + carried(helper, port) == 3, "Items were lost when the network went dark: " + chest + " in the chest, "
                    + carried(helper, port) + " carried");
        });
        helper.succeedWhen(() -> {
            var seen = after(helper, scene, 0);
            helper.assertTrue(dark[0] && trips(helper, seen.port()).isEmpty() && seen.first().countItem(Items.COBBLESTONE) == 3,
                    "The cobblestone is not back in the dump chest: " + seen.first().countItem(Items.COBBLESTONE) + " of 3, network broken " + dark[0]);
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void aWrightSentToADarkNetworkForARequestComesHomeEmpty(GameTestHelper helper) {
        if (none()) {
            helper.succeed();
            return;
        }
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Fetch");
        var link = network(helper, owner, true);
        var scene = scene(helper, owner, link, port -> {
            helper.assertTrue(DigitalNetworks.insert(owner, level, link, new ItemStack(Items.COAL, 20)) == 20, "The network took no coal");
            var request = tagged(helper, owner, FIRST, ChestRole.REQUEST, ChestFilter.request(Map.of(COAL, 4)));
            switchOn(helper, owner, port);
            return new Container[] {request};
        });
        boolean[] dark = new boolean[1];
        helper.onEachTick(() -> {
            if (scene[0] != null && !dark[0] && !trips(helper, scene[0].port()).isEmpty()) {
                level.setBlockAndUpdate(helper.absolutePos(NETWORK), Blocks.AIR.defaultBlockState());
                dark[0] = true;
            }
        });
        helper.succeedWhen(() -> {
            var seen = after(helper, scene, 0);
            helper.assertTrue(dark[0] && trips(helper, seen.port()).isEmpty() && seen.first().isEmpty()
                    && level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, helper.getBounds(), WrightsGameTestsDigital::own).isEmpty(),
                    "The haul did not end cleanly after the network went dark");
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 200)
    public static void onlyTheOwnerOfAPortWithANetworkBoundSwitchesItsDigitalStorage(GameTestHelper helper) {
        var level = helper.getLevel();
        var server = level.getServer();
        var owner = WrightsGameTestsStorage.player(helper, "Owner");
        var visitor = WrightsGameTestsStorage.player(helper, "Visitor");
        var port = crewedPort(helper, owner);
        var home = home(helper, port);
        var ledger = StorageLedger.get(server);
        tagged(helper, owner, FIRST, ChestRole.DUMP, null);
        var on = new StoragePayloads.PageDigital(home, StoragePayloads.PageDigital.SWITCH, 1);

        helper.assertTrue(StorageBoards.view(owner, Optional.of(home), false, 0).digital().isEmpty(), "A digital row shows though no network is bound");
        helper.assertTrue(StorageBoards.digital(owner, on) == Outcome.NO_NETWORK && !ledger.digital(home).on(), "Digital storage was switched on with no network bound");
        if (none()) {
            helper.succeed();
            return;
        }
        var link = network(helper, owner, true);
        SchematicLibrary.get(server).setDigital(visitor.getUUID(), link);
        helper.runAfterDelay(JOIN_TICKS, () -> {
            helper.assertTrue(DigitalNetworks.insert(owner, level, link, new ItemStack(Items.COAL, 20)) == 20, "The network took no coal");
            var row = StorageBoards.view(owner, Optional.of(home), false, 0).digital();
            helper.assertTrue(row.isPresent() && !row.get().on() && row.get().priority() == DigitalMember.LOWEST && row.get().reachable()
                    && row.get().pos().equals(link.pos()), "The digital row is not there, off and lowest to begin with: " + row);
            helper.assertTrue(StorageBoards.digital(visitor, on) == Outcome.NOT_YOURS && !ledger.digital(home).on(), "A visitor switched it on");
            var novice = net.neoforged.neoforge.common.util.FakePlayerFactory.get(level, new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "Novice"));
            novice.gameMode.changeGameModeForPlayer(net.minecraft.world.level.GameType.SURVIVAL);
            helper.assertTrue(StorageBoards.digital(novice, on) == Outcome.NEEDS_RESEARCH, "It was switched on without Chest Tags");
            owner.gameMode.changeGameModeForPlayer(net.minecraft.world.level.GameType.SPECTATOR);
            helper.assertTrue(StorageBoards.digital(owner, on) == Outcome.LOOK_ONLY && !ledger.digital(home).on(), "A spectator switched it on");
            owner.gameMode.changeGameModeForPlayer(net.minecraft.world.level.GameType.SURVIVAL);

            helper.assertTrue(StorageBoards.digital(owner, on) == Outcome.OK && ledger.digital(home).onFor(owner.getUUID()), "The owner could not switch it on");
            helper.assertTrue(StorageBoards.digital(owner, new StoragePayloads.PageDigital(home, StoragePayloads.PageDigital.PRIORITY, 500)) == Outcome.OK
                    && ledger.digital(home).priority() == DigitalMember.HIGHEST, "The priority was not set and kept in bounds: " + ledger.digital(home).priority());
            var view = StorageBoards.view(owner, Optional.of(home), false, 0);
            helper.assertTrue(view.digital().isPresent() && view.digital().get().on() && view.digital().get().priority() == DigitalMember.HIGHEST,
                    "The page does not show it on: " + view.digital());
            helper.assertTrue(view.totals().stream().noneMatch(total -> total.item().equals(COAL)), "The page counts what the network holds");

            // It is kept with the world.
            var again = StorageLedger.load(ledger.save(new net.minecraft.nbt.CompoundTag(), level.registryAccess()), level.registryAccess());
            helper.assertTrue(again.digital(home).equals(ledger.digital(home)), "The setting was not saved: " + again.digital(home));
            // A port that changes hands starts off again.
            port.assignOwner(visitor.getUUID(), "Visitor");
            helper.assertTrue(!ledger.digital(home).onFor(visitor.getUUID()) && !StorageBoards.view(visitor, Optional.of(home), false, 0).digital().map(d -> d.on()).orElse(false),
                    "A new owner got the old owner's setting");
            helper.assertTrue(StorageBoards.digital(owner, new StoragePayloads.PageDigital(home, StoragePayloads.PageDigital.SWITCH, 0)) == Outcome.NOT_YOURS,
                    "The old owner still changes it");
            helper.succeed();
        });
    }
}
