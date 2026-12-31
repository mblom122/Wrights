package com.wrights.job;

import java.util.function.BooleanSupplier;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.blueprint.BlueprintSessions;
import com.wrights.drone.Loadout;
import com.wrights.drone.PersonalHangars;
import com.wrights.drone.WrightportPlaces;
import com.wrights.drone.Wrightports;
import com.wrights.entity.DroneEntity;
import com.wrights.logistics.StorageNets;
import com.wrights.network.TidyPayloads;
import com.wrights.platform.Entities;
import com.wrights.platform.Players;
import com.wrights.schematic.SchematicLibrary;
import com.wrights.tidy.InventoryTidy.Trouble;
import com.wrights.tidy.TidyBook;
import com.wrights.tidy.TidyFleet;
import com.wrights.tidy.TidyPort;
import com.wrights.tidy.TidyRules;
import com.wrights.tidy.TidyRules.Place;
import com.wrights.tidy.TidyWait;
import com.wrights.tidy.WrightsGameTestsTidyRush;

/** Wrights fly when a player's inventory is tidied and filled. In each tick of each flight every item is counted, whatever happens to the player, the chest or the port. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsTidyFly {
    private static final BlockPos CHEST = new BlockPos(2, 1, 0);
    private static final int LONG = 1600;

    private WrightsGameTestsTidyFly() {
    }

    /** Somebody with a chest that is theirs, and one kind of item that is counted all the time. */
    private static final class Trip {
        final GameTestHelper helper;
        final Container chest;
        WrightsGameTestsSpectator.Guest guest;
        ServerPlayer player;
        /** What is counted, or null when it is not counted for a while. */
        Item item;
        int all;
        boolean over;

        Trip(GameTestHelper helper, Item item, ItemStack... stacks) {
            this.helper = helper;
            this.item = item;
            guest = WrightsGameTestsSpectator.Guest.join(helper, GameType.SURVIVAL);
            player = guest.player();
            WrightsGameTestsStorage.researched(helper, player);
            player.getInventory().clearContent();
            Players.select(player.getInventory(), 0);
            chest = WrightsGameTestsStorage.barrel(helper, CHEST, stacks);
            GlobalPos at = GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(CHEST));
            BlueprintSessions.get(player).setSupply(at.pos(), at.dimension());
            SchematicLibrary.get(player.level().getServer()).setSupply(player.getUUID(), at);
            StorageNets.playerChestBound(player, at);
        }

        int count() {
            return player.getInventory().countItem(item) + chest.countItem(item) + WrightsGameTestsTidyRush.held(player, item) + WrightsGameTestsTidyRush.piled(player, item);
        }

        void rules(TidyRules rules) {
            TidyBook.get(player.level().getServer()).put(player.getUUID(), rules);
        }

        /** Opens the worn port, whose page has the button. */
        void open() {
            var spot = WrightportPlaces.list(player).getFirst();
            PersonalHangars.open(player, spot);
        }

        void now() {
            open();
            guest.send(new TidyPayloads.Now());
        }

        /** Counts in each tick from now on. */
        void watch() {
            all = count();
            helper.onEachTick(() -> {
                if (!over) {
                    player.doTick();
                    helper.assertTrue(count() == all, "There are " + count() + " in all, not " + all + ": bag " + player.getInventory().countItem(item) + ", chest " + chest.countItem(item)
                            + ", wright " + WrightsGameTestsTidyRush.held(player, item) + ", pile " + WrightsGameTestsTidyRush.piled(player, item));
                }
            });
        }

        /** Does something once, in the first tick this is so. */
        void once(BooleanSupplier when, Runnable what) {
            boolean[] done = new boolean[1];
            helper.onEachTick(() -> {
                if (!done[0] && !over && when.getAsBoolean()) {
                    done[0] = true;
                    what.run();
                }
            });
        }

        void end() {
            over = true;
            guest.leave();
            helper.succeed();
        }

        void check(boolean right, String message) {
            helper.assertTrue(right, message);
        }

        boolean holds() {
            return WrightsGameTestsTidyRush.held(player, item) > 0;
        }

        boolean idle() {
            return WrightsGameTestsTidyRush.trips(player) == 0;
        }
    }

    private static TidyRules free() {
        TidyRules rules = TidyRules.first(java.util.Collections.nCopies(TidyRules.PLACES, ItemStack.EMPTY));
        for (int slot = 0; slot < TidyRules.PLACES; slot++) {
            rules = rules.with(slot, Place.FREE);
        }
        return rules;
    }

    private static Place torches(int count) {
        return Place.keep(new ItemStack(Items.TORCH), count);
    }

    /** Gravel in place 20 that a worn wright is about to carry away. */
    private static Trip gravel(GameTestHelper helper) {
        Trip trip = new Trip(helper, Items.GRAVEL);
        trip.player.getInventory().setItem(20, new ItemStack(Items.GRAVEL, 8));
        trip.rules(free());
        WrightsGameTestsTidyRush.wear(trip.player, 3, 1);
        trip.watch();
        trip.now();
        return trip;
    }

    /** Torches in the chest that a worn wright is about to fetch for place 12. */
    private static Trip fetch(GameTestHelper helper) {
        Trip trip = new Trip(helper, Items.TORCH, new ItemStack(Items.TORCH, 16));
        trip.rules(free().with(12, torches(16)));
        WrightsGameTestsTidyRush.wear(trip.player, 3, 1);
        trip.watch();
        trip.now();
        return trip;
    }

    // ------------------------------------------------------------------ they are seen to fly

    /** It leaves the worn port with the things, and only when it is at the chest do they lie there. Then it goes home. */
    @GameTest(template = "test_empty", timeoutTicks = LONG)
    public static void aWornWrightCarriesThingsAway(GameTestHelper helper) {
        Trip trip = gravel(helper);
        var unit = Wrightports.swarm(trip.player).units().getFirst().id();
        trip.check(WrightsGameTestsTidyRush.held(trip.player, Items.GRAVEL) == 8 && trip.chest.isEmpty(), "It is not with the wright");
        trip.check(TidyFleet.flyers(trip.player.level().getServer(), trip.player.getUUID()).size() == 1 && TidyFleet.out(trip.player.level().getServer(), unit), "No wright is seen");
        trip.check(CrewRoster.isOutOnJob(trip.player, unit) && !CrewRoster.idle(trip.player, unit), "A job could take it, or its parts be changed");
        trip.once(() -> trip.chest.countItem(Items.GRAVEL) == 8, () -> {
            DroneEntity drone = TidyFleet.flyers(trip.player.level().getServer(), trip.player.getUUID()).getFirst();
            trip.check(drone.distanceToSqr(Vec3.atCenterOf(helper.absolutePos(CHEST))) < 9, "The wright is " + drone.position() + " and not at the chest");
        });
        helper.succeedWhen(() -> {
            trip.check(trip.idle() && trip.chest.countItem(Items.GRAVEL) == 8, "Not done");
            trip.check(WrightsGameTestsTidyRush.told(trip.player).stored() == 8, "Told: " + WrightsGameTestsTidyRush.told(trip.player));
            trip.over = true;
            trip.guest.leave();
        });
    }

    /** Without a worn port one comes out of the placed port near the player, takes what should go, and brings what is missing. */
    @GameTest(template = "test_empty", timeoutTicks = LONG)
    public static void aWrightOfAPlacedPortComesToThePlayer(GameTestHelper helper) {
        Trip trip = new Trip(helper, Items.TORCH, new ItemStack(Items.TORCH, 16));
        trip.player.getInventory().setItem(12, new ItemStack(Items.GRAVEL, 8));
        trip.player.getInventory().setItem(35, new ItemStack(com.wrights.item.ModItems.PERSONAL_WRIGHTPORT.get()));
        WrightportBlockEntity port = WrightsGameTestsStorage.port(helper, trip.player);
        port.setSwarm(port.swarm().addUnit(new Loadout(3, 3, 3, 3), ""));
        trip.rules(free().with(12, torches(16)).with(TidyRules.Switch.AUTO_TIDY, true).with(TidyRules.Switch.AUTO_FILL, true));
        trip.watch();
        trip.once(() -> !trip.idle(), () -> {
            trip.check(port.getBlockPos().equals(WrightsGameTestsTidyRush.home(trip.player)), "It came from " + WrightsGameTestsTidyRush.home(trip.player));
            trip.check(trip.player.getInventory().getItem(12).is(Items.GRAVEL), "The gravel left before the wright was there");
        });
        helper.succeedWhen(() -> {
            trip.check(trip.idle() && trip.player.getInventory().getItem(12).is(Items.TORCH) && trip.player.getInventory().getItem(12).getCount() == 16 && trip.chest.countItem(Items.GRAVEL) == 8, "Not done");
            trip.over = true;
            trip.guest.leave();
        });
    }

    /** The chest is behind the player. The wright comes round to where they look before it hands over what it brings. */
    @GameTest(template = "test_empty", timeoutTicks = LONG)
    public static void whatItBringsIsHandedOverInFrontOfThePlayer(GameTestHelper helper) {
        Trip trip = fetch(helper);
        Vec3 chest = Vec3.atBottomCenterOf(helper.absolutePos(CHEST));
        Vec3 away = chest.add(0, 0, 5);
        // Something to stand on, or the player falls while it comes.
        helper.getLevel().setBlockAndUpdate(helper.absolutePos(CHEST).offset(0, -1, 5), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
        trip.player.closeContainer();
        Entities.put(trip.player, away.x, away.y, away.z, 0F, 0F);
        trip.once(() -> trip.player.getInventory().countItem(Items.TORCH) == 16, () -> {
            DroneEntity drone = TidyFleet.flyers(trip.player.level().getServer(), trip.player.getUUID()).getFirst();
            Vec3 from = drone.position().subtract(trip.player.getEyePosition());
            trip.check(from.z > 0.3 && Math.abs(from.x) <= from.z * 1.3 && Math.abs(from.y) < 1.7 && from.length() < 4, "It is at " + from + " from the eyes of a player who looks south");
            trip.end();
        });
    }

    /** With a wall between the player and the chest it comes through to their side before it hands anything over. */
    @GameTest(template = "test_empty", timeoutTicks = LONG)
    public static void nothingIsHandedOverThroughAWall(GameTestHelper helper) {
        for (BlockPos at : BlockPos.betweenClosed(CHEST.offset(-3, 0, 3), CHEST.offset(3, 3, 3))) {
            helper.setBlock(at, net.minecraft.world.level.block.Blocks.OAK_PLANKS);
        }
        Trip trip = fetch(helper);
        Vec3 away = Vec3.atBottomCenterOf(helper.absolutePos(CHEST)).add(0, 0, 5);
        trip.player.closeContainer();
        Entities.put(trip.player, away.x, away.y, away.z, 180F, 0F);
        trip.once(() -> trip.player.getInventory().countItem(Items.TORCH) == 16, () -> {
            DroneEntity drone = TidyFleet.flyers(trip.player.level().getServer(), trip.player.getUUID()).getFirst();
            trip.check(trip.player.hasLineOfSight(drone), "It is behind the wall, at " + drone.position().subtract(trip.player.getEyePosition()) + " from the eyes");
            trip.end();
        });
    }

    /** Five small stacks are one load for one wright, and clicking again orders nothing twice. */
    @GameTest(template = "test_empty")
    public static void smallThingsGoTogetherAndNothingIsOrderedTwice(GameTestHelper helper) {
        Trip trip = new Trip(helper, Items.TORCH, new ItemStack(Items.TORCH, 64));
        Item[] small = {Items.DIRT, Items.GRAVEL, Items.SAND, Items.CLAY, Items.FLINT};
        for (int i = 0; i < small.length; i++) {
            trip.player.getInventory().setItem(20 + i, new ItemStack(small[i], 2));
        }
        trip.rules(free().with(12, torches(40)));
        WrightsGameTestsTidyRush.wear(trip.player, 5, 4);
        trip.now();
        trip.check(WrightsGameTestsTidyRush.trips(trip.player) == 1, "Wrights: " + WrightsGameTestsTidyRush.trips(trip.player));
        for (int i = 0; i < 3; i++) {
            guestClicks(trip);
        }
        int torches = WrightsGameTestsTidyRush.ways(trip.player).stream().filter(way -> way.item().is(Items.TORCH)).mapToInt(way -> way.item().getCount()).sum();
        trip.check(torches == 40 && WrightsGameTestsTidyRush.trips(trip.player) == 1, "Ordered: " + torches + " with " + WrightsGameTestsTidyRush.trips(trip.player) + " wrights");
        WrightsGameTestsTidyRush.land(trip.player);
        trip.check(trip.player.getInventory().countItem(Items.TORCH) == 40 && trip.chest.countItem(Items.TORCH) == 24, "Came: " + trip.player.getInventory().countItem(Items.TORCH));
        for (Item item : small) {
            trip.check(trip.chest.countItem(item) == 2, "Not put away: " + item);
        }
        trip.end();
    }

    /** Picking the item once more is the click that is not held back. */
    private static void guestClicks(Trip trip) {
        trip.guest.send(new TidyPayloads.Set(12, Place.LOCKED));
        trip.guest.send(new TidyPayloads.Set(12, torches(40)));
    }

    /** More than the wrights can take at once: as many go as there are, and the rest is told to wait and comes with the next loads. */
    @GameTest(template = "test_empty")
    public static void whatNobodyCanTakeWaitsForAFreeWright(GameTestHelper helper) {
        Trip trip = new Trip(helper, Items.GRAVEL);
        int each = WrightsConfig.haulCarry(1);
        for (int slot = 20; slot < 24; slot++) {
            trip.player.getInventory().setItem(slot, new ItemStack(Items.GRAVEL, each));
        }
        trip.rules(free());
        WrightsGameTestsTidyRush.wear(trip.player, 1, 2);
        trip.now();
        trip.check(WrightsGameTestsTidyRush.trips(trip.player) == 2 && WrightsGameTestsTidyRush.held(trip.player, Items.GRAVEL) == 2 * each, "They carry " + WrightsGameTestsTidyRush.held(trip.player, Items.GRAVEL));
        trip.check(WrightsGameTestsTidyRush.waits(trip.player) == TidyWait.BUSY, "It waits for " + WrightsGameTestsTidyRush.waits(trip.player));
        WrightsGameTestsTidyRush.land(trip.player);
        trip.check(trip.chest.countItem(Items.GRAVEL) == 4 * each && trip.idle(), "Put away: " + trip.chest.countItem(Items.GRAVEL));
        trip.end();
    }

    /** Nothing moves by itself or on a click without a wright, and the page says so. */
    @GameTest(template = "test_empty")
    public static void withoutAWrightNothingMoves(GameTestHelper helper) {
        Trip trip = new Trip(helper, Items.GRAVEL);
        trip.player.getInventory().setItem(20, new ItemStack(Items.GRAVEL, 8));
        trip.player.getInventory().setItem(35, new ItemStack(com.wrights.item.ModItems.PERSONAL_WRIGHTPORT.get()));
        trip.rules(free().with(TidyRules.Switch.AUTO_TIDY, true));
        trip.check(!TidyPort.auto(trip.player), "Something went by itself");
        trip.now();
        trip.check(trip.idle() && trip.player.getInventory().getItem(20).getCount() == 8 && trip.chest.isEmpty(), "Something moved");
        trip.check(WrightsGameTestsTidyRush.waits(trip.player) == TidyWait.NO_WRIGHT, "It says " + WrightsGameTestsTidyRush.waits(trip.player));
        trip.end();
    }

    // ------------------------------------------------------------------ what can go wrong on the way

    @GameTest(template = "test_empty", timeoutTicks = LONG)
    public static void leavingOnTheWayLosesNothing(GameTestHelper helper) {
        Trip trip = gravel(helper);
        helper.runAfterDelay(10, () -> {
            trip.check(trip.holds(), "It is not on its way");
            var profile = trip.player.getGameProfile();
            trip.guest.leave();
            trip.guest = WrightsGameTestsSpectator.Guest.join(helper, profile);
            trip.player = trip.guest.player();
            trip.check(trip.idle() && trip.count() == 8, "After coming back: " + trip.count());
            trip.end();
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = LONG)
    public static void leavingWhileThingsAreFetchedLosesNothing(GameTestHelper helper) {
        Trip trip = fetch(helper);
        trip.once(trip::holds, () -> {
            var profile = trip.player.getGameProfile();
            trip.guest.leave();
            trip.guest = WrightsGameTestsSpectator.Guest.join(helper, profile);
            trip.player = trip.guest.player();
            trip.check(trip.idle() && trip.player.getInventory().getItem(12).getCount() == 16, "They came back to " + trip.player.getInventory().getItem(12));
            trip.end();
        });
    }

    /** Nothing is given to the dead: it goes to the storage. */
    @GameTest(template = "test_empty", timeoutTicks = LONG)
    public static void dyingOnTheWayLosesNothing(GameTestHelper helper) {
        Trip trip = fetch(helper);
        trip.once(trip::holds, () -> trip.player.setHealth(0F));
        trip.once(() -> !trip.player.isAlive() && trip.idle(), () -> {
            trip.check(trip.chest.countItem(Items.TORCH) == 16 && trip.player.getInventory().countItem(Items.TORCH) == 0, "In the chest: " + trip.chest.countItem(Items.TORCH));
            trip.player.setHealth(20F);
            trip.end();
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = LONG)
    public static void goingToAnotherWorldLosesNothing(GameTestHelper helper) {
        Trip trip = gravel(helper);
        helper.runAfterDelay(10, () -> {
            trip.check(trip.holds(), "It is not on its way");
            var nether = trip.player.level().getServer().getLevel(Level.NETHER);
            WrightsGameTestsHelp.send(trip.player, nether, new Vec3(8, 70, 8));
        });
        trip.once(() -> trip.player.level().dimension() == Level.NETHER && trip.idle(), () -> {
            trip.check(trip.count() == 8, "There are " + trip.count());
            trip.end();
        });
    }

    /** The place was filled with something else meanwhile: that stays, and what was fetched goes back. */
    @GameTest(template = "test_empty", timeoutTicks = LONG)
    public static void aPlaceThatIsFilledMeanwhileIsLeftAlone(GameTestHelper helper) {
        Trip trip = fetch(helper);
        trip.once(trip::holds, () -> trip.player.getInventory().setItem(12, new ItemStack(Items.DIRT, 5)));
        trip.once(() -> trip.player.getInventory().getItem(12).is(Items.DIRT) && trip.idle(), () -> {
            trip.check(trip.chest.countItem(Items.TORCH) == 16 && trip.player.getInventory().getItem(12).getCount() == 5, "In the chest: " + trip.chest.countItem(Items.TORCH));
            trip.end();
        });
    }

    /** Taken out of the place by the player before the wright of the placed port is there. */
    @GameTest(template = "test_empty", timeoutTicks = LONG)
    public static void whatThePlayerTakesFirstIsNotCarriedAway(GameTestHelper helper) {
        Trip trip = new Trip(helper, Items.GRAVEL);
        trip.player.getInventory().setItem(20, new ItemStack(Items.GRAVEL, 8));
        trip.player.getInventory().setItem(35, new ItemStack(com.wrights.item.ModItems.PERSONAL_WRIGHTPORT.get()));
        WrightportBlockEntity port = WrightsGameTestsStorage.port(helper, trip.player);
        port.setSwarm(port.swarm().addUnit(new Loadout(3, 3, 3, 3), ""));
        trip.rules(free().with(1, Place.LOCKED));
        trip.watch();
        trip.now();
        trip.check(WrightsGameTestsTidyRush.trips(trip.player) == 1 && !trip.holds(), "It was taken before the wright was there");
        trip.player.getInventory().setItem(1, trip.player.getInventory().removeItemNoUpdate(20));
        trip.once(trip::idle, () -> {
            trip.check(trip.player.getInventory().getItem(1).getCount() == 8 && trip.chest.isEmpty(), "It was carried away");
            trip.end();
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = LONG)
    public static void aChestThatIsFullWhenItComesGivesThingsBack(GameTestHelper helper) {
        Trip trip = gravel(helper);
        for (int i = 0; i < trip.chest.getContainerSize(); i++) {
            trip.chest.setItem(i, new ItemStack(Items.DIRT, 64));
        }
        trip.once(trip::idle, () -> {
            trip.check(trip.player.getInventory().getItem(20).getCount() == 8, "In its place: " + trip.player.getInventory().getItem(20));
            trip.check(WrightsGameTestsTidyRush.told(trip.player).trouble() == Trouble.FULL, "Told: " + WrightsGameTestsTidyRush.told(trip.player));
            trip.end();
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = LONG)
    public static void aChestThatIsBrokenOnTheWayLosesNothing(GameTestHelper helper) {
        Trip trip = gravel(helper);
        helper.getLevel().removeBlock(helper.absolutePos(CHEST), false);
        trip.once(trip::idle, () -> {
            trip.check(trip.player.getInventory().getItem(20).getCount() == 8, "In its place: " + trip.player.getInventory().getItem(20));
            trip.end();
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = LONG)
    public static void takingThePortOffOnTheWayLosesNothing(GameTestHelper helper) {
        Trip trip = gravel(helper);
        helper.runAfterDelay(10, () -> WrightsGameTestsTidyRush.wear(trip.player, 3, 0));
        helper.runAfterDelay(20, () -> {
            trip.check(trip.idle() && trip.chest.countItem(Items.GRAVEL) == 8, "In the chest: " + trip.chest.countItem(Items.GRAVEL));
            trip.end();
        });
    }

    /** As after a stop: the things are kept with the world, and a new flight leaves the port with them. */
    @GameTest(template = "test_empty", timeoutTicks = LONG)
    public static void aFlightGoesOnAfterItsWrightIsGoneFromTheWorld(GameTestHelper helper) {
        Trip trip = gravel(helper);
        trip.check(WrightsGameTestsTidyRush.savedWhole(trip.player), "It is not saved as it is");
        helper.runAfterDelay(10, () -> TidyFleet.flyers(trip.player.level().getServer(), trip.player.getUUID()).forEach(DroneEntity::discard));
        helper.runAfterDelay(15, () -> trip.check(trip.holds() && TidyFleet.flyers(trip.player.level().getServer(), trip.player.getUUID()).size() == 1, "No new wright went"));
        trip.once(trip::idle, () -> {
            trip.check(trip.chest.countItem(Items.GRAVEL) == 8, "In the chest: " + trip.chest.countItem(Items.GRAVEL));
            trip.end();
        });
    }

    /** What found no room anywhere is kept, also more than one stack of it, and comes as soon as there is room. */
    @GameTest(template = "test_empty", timeoutTicks = 200)
    public static void whatFindsNoRoomIsKeptForThePlayer(GameTestHelper helper) {
        Trip trip = new Trip(helper, Items.GRAVEL);
        for (int slot = 0; slot < TidyRules.PLACES; slot++) {
            trip.player.getInventory().setItem(slot, new ItemStack(Items.DIRT, 64));
        }
        WrightsGameTestsTidyRush.pile(trip.player, new ItemStack(Items.GRAVEL, 64));
        WrightsGameTestsTidyRush.pile(trip.player, new ItemStack(Items.GRAVEL, 64));
        trip.watch();
        helper.runAfterDelay(60, () -> {
            trip.check(WrightsGameTestsTidyRush.piled(trip.player, Items.GRAVEL) == 128, "It did not wait");
            trip.player.getInventory().setItem(5, ItemStack.EMPTY);
        });
        helper.runAfterDelay(120, () -> {
            trip.check(trip.player.getInventory().getItem(5).is(Items.GRAVEL) && WrightsGameTestsTidyRush.piled(trip.player, Items.GRAVEL) == 64, "It got " + trip.player.getInventory().getItem(5));
            WrightsGameTestsTidyRush.wear(trip.player, 1, 0);
            trip.player.getInventory().setItem(6, ItemStack.EMPTY);
        });
        helper.runAfterDelay(180, () -> {
            trip.check(WrightsGameTestsTidyRush.piled(trip.player, Items.GRAVEL) == 0, "Some still wait");
            trip.end();
        });
    }
}
