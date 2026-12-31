package com.wrights.job;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import javax.annotation.Nullable;

import io.netty.buffer.Unpooled;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.connection.ConnectionType;

import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.drone.PersonalHangars;
import com.wrights.drone.WrightportPlaces;
import com.wrights.item.ModItems;
import com.wrights.logistics.ChestFilter;
import com.wrights.logistics.ChestRole;
import com.wrights.logistics.ChestTag;
import com.wrights.logistics.HaulTrip;
import com.wrights.logistics.OwnStorage;
import com.wrights.logistics.PortStorage;
import com.wrights.logistics.StorageIndex;
import com.wrights.logistics.StorageLedger;
import com.wrights.logistics.StorageNets;
import com.wrights.network.TidyPayloads;
import com.wrights.platform.Players;
import com.wrights.schematic.SchematicLibrary;
import com.wrights.storage.DigitalLink;
import com.wrights.tidy.InventoryTidy;
import com.wrights.tidy.InventoryTidy.Result;
import com.wrights.tidy.InventoryTidy.Stay;
import com.wrights.tidy.InventoryTidy.Trouble;
import com.wrights.tidy.InventoryTidy.Went;
import com.wrights.tidy.TidyBook;
import com.wrights.tidy.TidyPort;
import com.wrights.tidy.TidyRules;
import com.wrights.tidy.TidyRules.Place;
import com.wrights.tidy.TidyWait;
import com.wrights.tidy.WrightsGameTestsTidyRush;

/** Tidying with the chests of the player's placed Wrightports: which are used, in what order, and that nothing is lost. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsTidyPorts {
    // The port stands at 0, 1, 0, and the digital storage, where there is one, along the far side.
    private static final BlockPos A = new BlockPos(2, 1, 0);
    private static final BlockPos B = new BlockPos(2, 1, 1);
    private static final BlockPos C = new BlockPos(1, 1, 0);
    private static final BlockPos D = new BlockPos(0, 1, 1);
    private static final BlockPos E = new BlockPos(2, 1, 2);
    private static final int CARRIED = 35;
    private static final int JOIN_TICKS = 60;
    private static final ResourceLocation COBBLE = ResourceLocation.parse("minecraft:cobblestone");
    private static final ResourceLocation COAL = ResourceLocation.parse("minecraft:coal");

    private WrightsGameTestsTidyPorts() {
    }

    /** Somebody with a Personal Wrightport in the bag and a placed one in the corner. */
    private static final class Home {
        final GameTestHelper helper;
        final ServerLevel level;
        final WrightsGameTestsSpectator.Guest guest;
        final ServerPlayer player;
        final WrightportBlockEntity port;

        Home(GameTestHelper helper) {
            this.helper = helper;
            level = helper.getLevel();
            guest = WrightsGameTestsSpectator.Guest.join(helper, GameType.SURVIVAL);
            player = guest.player();
            WrightsGameTestsStorage.researched(helper, player);
            player.getInventory().clearContent();
            Players.select(player.getInventory(), 0);
            player.getInventory().setItem(CARRIED, new ItemStack(ModItems.PERSONAL_WRIGHTPORT.get()));
            port = WrightsGameTestsStorage.port(helper, player);
        }

        Container chest(BlockPos at, ChestRole role, @Nullable ChestFilter filter, ItemStack... stacks) {
            return WrightsGameTestsDigital.tagged(helper, player, at, role, filter, stacks);
        }

        void bind(BlockPos at) {
            JobManager.bindPortChest(player, port.getBlockPos(), helper.absolutePos(at), false);
            check(helper.absolutePos(at).equals(port.supplyChest()), "The chest was not bound to the port");
        }

        void pick(PortStorage.Choice choice) {
            check(StorageNets.pickStorage(player, port.getBlockPos(), choice), "Not picked");
        }

        void bag(int slot, Item item, int count) {
            player.getInventory().setItem(slot, new ItemStack(item, count));
        }

        int has(Item item) {
            return player.getInventory().countItem(item);
        }

        Result tidy(TidyRules rules) {
            return WrightsGameTestsTidyRush.run(player, rules);
        }

        GlobalPos at(BlockPos relative) {
            return GlobalPos.of(level.dimension(), helper.absolutePos(relative));
        }

        StorageLedger ledger() {
            return StorageLedger.get(player.level().getServer());
        }

        void check(boolean right, String message) {
            helper.assertTrue(right, message);
        }

        void same(String what, long is, long should) {
            check(is == should, what + ": " + is + ", not " + should);
        }

        /** Stands so many chunks east of the port. */
        void stand(int chunks) {
            BlockPos at = port.getBlockPos();
            player.setPos(at.getX() + chunks * 16 + 0.5D, at.getY() + 1, at.getZ() + 0.5D);
        }
    }

    private interface Check {
        void run(Home home);
    }

    private static void with(GameTestHelper helper, Check check) {
        Home home = new Home(helper);
        try {
            check.run(home);
        } finally {
            home.guest.leave();
        }
        helper.succeed();
    }

    private static TidyRules free() {
        TidyRules rules = TidyRules.first(new ArrayList<>(Collections.nCopies(TidyRules.PLACES, ItemStack.EMPTY)));
        for (int slot = 0; slot < TidyRules.PLACES; slot++) {
            rules = rules.with(slot, Place.FREE);
        }
        return rules;
    }

    private static TidyRules keep(int slot, Item item, int count) {
        return free().with(slot, Place.keep(new ItemStack(item), count));
    }

    private static Optional<Went> went(Result result, @Nullable GlobalPos at) {
        return result.went().stream().filter(one -> one.at().equals(Optional.ofNullable(at))).findFirst();
    }

    private static Trouble why(Result result, int slot) {
        return result.stays().stream().filter(stay -> stay.slot() == slot).map(Stay::why).findFirst().orElse(Trouble.NONE);
    }

    // ------------------------------------------------------------------ which chests are used

    /** Things go to the chests of the placed port, kept ones come from there, and the page is told of both. */
    @GameTest(template = "test_empty")
    public static void theChestsOfAPlacedPortTakeAndGive(GameTestHelper helper) {
        with(helper, home -> {
            Container chest = home.chest(A, ChestRole.STORAGE, null, new ItemStack(Items.COAL, 40));
            home.check(StorageNets.setName(home.player, home.level, helper.absolutePos(A), "Main", false).ok(), "No name");
            home.bag(9, Items.COBBLESTONE, 30);
            home.bag(10, Items.GRAVEL, 5);
            Result result = home.tidy(keep(11, Items.COAL, 16));
            home.check(chest.countItem(Items.COBBLESTONE) == 30 && chest.countItem(Items.GRAVEL) == 5 && chest.countItem(Items.COAL) == 24, "Not in the chest of the port: " + result);
            home.check(home.has(Items.COAL) == 16 && home.has(Items.COBBLESTONE) + home.has(Items.GRAVEL) == 0, "The bag is not tidy");
            home.check(result.stored() == 35 && result.fetched() == 16 && result.trouble() == Trouble.NONE && result.stays().isEmpty(), "Told: " + result);
            Went went = went(result, home.at(A)).orElseThrow();
            home.check(result.went().size() == 1 && went.stored() == 35 && went.fetched() == 16 && went.what().getString().isEmpty() && went.name().getString().equals("Main"), "Told of the chest: " + result.went());
            var uses = OwnStorage.of(home.player).uses();
            home.check(uses.size() == 1 && uses.getFirst().kind() == OwnStorage.Kind.PORT && uses.getFirst().chests() == 1 && uses.getFirst().problem() == PortStorage.Problem.OK
                    && uses.getFirst().at().orElseThrow().pos().equals(home.port.getBlockPos()), "The places: " + uses);
        });
    }

    /** By the rule of the ports: in the area of one, or of one it works with, and only while they work together. */
    @GameTest(template = "test_empty")
    public static void aPortCountsWhereItOrOneItWorksWithReaches(GameTestHelper helper) {
        with(helper, home -> {
            Container chest = home.chest(A, ChestRole.STORAGE, null);
            home.bag(9, Items.COBBLESTONE, 3);
            home.stand(4);
            Result result = home.tidy(free());
            home.check(result.trouble() == Trouble.FAR_PORTS && home.has(Items.COBBLESTONE) == 3 && chest.isEmpty(), "Outside the area of the port: " + result);
            home.stand(3);
            home.tidy(free());
            home.same("cobblestone at the edge of the area", chest.countItem(Items.COBBLESTONE), 3);
            // Another port one chunk further reaches the player, and the two work together.
            home.stand(4);
            BlockPos second = home.port.getBlockPos().offset(16, 240, 0);
            home.level.setBlockAndUpdate(second, ModBlocks.WRIGHTPORT.get().defaultBlockState());
            try {
                var other = (WrightportBlockEntity) home.level.getBlockEntity(second);
                other.assignOwner(home.player.getUUID(), "Guest");
                home.bag(9, Items.COBBLESTONE, 4);
                home.tidy(free());
                home.same("cobblestone by way of the other port", chest.countItem(Items.COBBLESTONE), 7);
                other.setJoins(false);
                home.bag(9, Items.COBBLESTONE, 5);
                Result alone = home.tidy(free());
                home.check(alone.trouble() == Trouble.NO_STORAGE && chest.countItem(Items.COBBLESTONE) == 7 && home.has(Items.COBBLESTONE) == 5, "The ports do not work together: " + alone);
            } finally {
                home.level.removeBlock(second, false);
            }
        });
    }

    /** What the player picked as the storage of the port holds here too. */
    @GameTest(template = "test_empty")
    public static void aPortGivesOnlyTheStorageItMayUse(GameTestHelper helper) {
        with(helper, home -> {
            Container shared = home.chest(A, ChestRole.STORAGE, null, new ItemStack(Items.COAL, 9));
            Container bound = WrightsGameTestsStorage.barrel(helper, B, new ItemStack(Items.COAL, 2));
            home.bind(B);
            home.same("what the port uses", home.port.storage().ordinal(), PortStorage.Choice.CHEST.ordinal());
            home.bag(9, Items.COBBLESTONE, 6);
            Result result = home.tidy(keep(10, Items.COAL, 8));
            home.check(bound.countItem(Items.COBBLESTONE) == 6 && shared.countItem(Items.COBBLESTONE) == 0, "Not only the bound chest was filled");
            home.check(shared.countItem(Items.COAL) == 9 && home.has(Items.COAL) == 2 && why(result, 10) == Trouble.SHORT, "Coal came from a chest the port does not use: " + result);
            home.pick(PortStorage.Choice.NETWORK);
            home.bag(9, Items.COBBLESTONE, 7);
            home.tidy(keep(10, Items.COAL, 8));
            home.check(bound.countItem(Items.COBBLESTONE) == 6 && shared.countItem(Items.COBBLESTONE) == 7 && shared.countItem(Items.COAL) == 3, "Not only the storage network was used");
            for (PortStorage.Choice none : List.of(PortStorage.Choice.NONE, PortStorage.Choice.DIGITAL)) {
                home.pick(none);
                home.bag(9, Items.COBBLESTONE, 5);
                Result nothing = home.tidy(free().with(10, Place.LOCKED));
                home.check(nothing.trouble() == Trouble.NO_STORAGE && home.has(Items.COBBLESTONE) == 5, "With " + none + ": " + nothing);
            }
        });
    }

    /** Only what a chest is for goes in, and only storage and then supply chests give. */
    @GameTest(template = "test_empty")
    public static void theRolesOfTheChestsHold(GameTestHelper helper) {
        with(helper, home -> {
            Container store = home.chest(A, ChestRole.STORAGE, ChestFilter.pick(List.of(COAL), List.of()), new ItemStack(Items.COAL, 2));
            Container supply = home.chest(B, ChestRole.SUPPLY, null, new ItemStack(Items.COAL, 9));
            Container request = home.chest(C, ChestRole.REQUEST, ChestFilter.request(Map.of(COBBLE, 4)), new ItemStack(Items.COAL, 9));
            Container dump = home.chest(D, ChestRole.DUMP, null, new ItemStack(Items.COAL, 9));
            home.level.setBlockAndUpdate(helper.absolutePos(E), Blocks.FURNACE.defaultBlockState());
            var furnace = (Container) home.level.getBlockEntity(helper.absolutePos(E));
            furnace.setItem(1, new ItemStack(Items.COAL, 9));
            home.check(StorageNets.tag(home.player, home.level, helper.absolutePos(E), ChestRole.MACHINE, ChestFilter.rules(List.of(ChestFilter.Rule.take(COBBLE)))).ok(), "No machine");
            home.bag(9, Items.COBBLESTONE, 30);
            Result result = home.tidy(keep(10, Items.COAL, 5));
            home.check(request.countItem(Items.COBBLESTONE) == 4 && home.has(Items.COBBLESTONE) == 26 && why(result, 9) == Trouble.REFUSED, "The request was not filled to its number: " + result);
            home.check(home.has(Items.COAL) == 5 && store.countItem(Items.COAL) == 0 && supply.countItem(Items.COAL) == 6, "The storage chest does not give before the supply chest");
            home.tidy(keep(10, Items.COAL, 64));
            home.check(home.has(Items.COAL) == 11 && request.countItem(Items.COAL) == 9 && dump.countItem(Items.COAL) == 9 && furnace.countItem(Items.COAL) == 9,
                    "Coal was taken out of a request chest, a dump chest or a machine");
            home.check(supply.isEmpty() && dump.countItem(Items.COBBLESTONE) == 0 && furnace.countItem(Items.COBBLESTONE) == 0, "Things were put where they do not belong");
            // The port's own bound dump chest takes what nothing else does, and gives nothing back.
            home.bind(D);
            home.pick(PortStorage.Choice.ALL);
            home.tidy(keep(10, Items.COAL, 64));
            home.check(dump.countItem(Items.COBBLESTONE) == 26 && dump.countItem(Items.COAL) == 9, "The bound dump chest: " + dump.countItem(Items.COBBLESTONE));
        });
    }

    /** Not by a port of theirs, not by a chest of theirs that the player's own port is bound to, and not where the player may not use blocks. */
    @GameTest(template = "test_empty")
    public static void chestsOfOthersAreNeverUsed(GameTestHelper helper) {
        with(helper, home -> {
            ServerPlayer other = WrightsGameTestsStorage.player(helper, "Neighbour");
            home.port.assignOwner(other.getUUID(), "Neighbour");
            Container theirs = WrightsGameTestsDigital.tagged(helper, other, A, ChestRole.STORAGE, null, new ItemStack(Items.COAL, 9));
            home.bag(9, Items.COBBLESTONE, 6);
            Result result = home.tidy(keep(10, Items.COAL, 5));
            home.check(result.trouble() == Trouble.NO_STORAGE && OwnStorage.of(home.player).uses().isEmpty(), "Through the port of another player: " + result);
            // The port is the player's now, and the chest still the neighbour's.
            home.port.assignOwner(home.player.getUUID(), "Guest");
            home.level.getBlockEntity(home.port.getBlockPos()).setChanged();
            home.bind(A);
            home.tidy(keep(10, Items.COAL, 5));
            home.check(theirs.countItem(Items.COAL) == 9 && theirs.countItem(Items.COBBLESTONE) == 0 && home.has(Items.COBBLESTONE) == 6, "The chest of another player was used");
            home.pick(PortStorage.Choice.ALL);
            home.tidy(keep(10, Items.COAL, 5));
            home.check(theirs.countItem(Items.COAL) == 9 && theirs.countItem(Items.COBBLESTONE) == 0, "The chest of another player was used with all storage picked");

            Container own = home.chest(B, ChestRole.STORAGE, null, new ItemStack(Items.COAL, 9));
            var border = home.level.getWorldBorder();
            var old = border.createSettings();
            try {
                border.setCenter(home.port.getBlockPos().getX() + 5000.0D, home.port.getBlockPos().getZ());
                border.setSize(16.0D);
                Result shut = home.tidy(keep(10, Items.COAL, 5));
                home.check(shut.stored() + shut.fetched() == 0 && own.countItem(Items.COAL) == 9 && home.has(Items.COBBLESTONE) == 6, "Used where the player may not: " + shut);
            } finally {
                border.applySettings(old);
            }
            home.tidy(keep(10, Items.COAL, 5));
            home.check(own.countItem(Items.COAL) == 4 && own.countItem(Items.COBBLESTONE) == 6, "The player's own chest is not used");
        });
    }

    // ------------------------------------------------------------------ in what order

    /** Of alike chests the nearest to the player, but first one that has the item, and before that one that is for it. */
    @GameTest(template = "test_empty")
    public static void theBestFittingChestComesFirstAndThenTheNearest(GameTestHelper helper) {
        with(helper, home -> {
            Container west = home.chest(D, ChestRole.STORAGE, null);
            Container east = home.chest(E, ChestRole.STORAGE, null);
            BlockPos beside = helper.absolutePos(E).above();
            home.player.setPos(beside.getX() + 0.5D, beside.getY(), beside.getZ() + 0.5D);
            home.bag(9, Items.COBBLESTONE, 5);
            home.tidy(free());
            home.check(east.countItem(Items.COBBLESTONE) == 5 && west.isEmpty(), "Not the nearest");
            beside = helper.absolutePos(D).above();
            home.player.setPos(beside.getX() + 0.5D, beside.getY(), beside.getZ() + 0.5D);
            home.bag(9, Items.COBBLESTONE, 6);
            home.bag(10, Items.GRAVEL, 7);
            home.tidy(free());
            home.check(east.countItem(Items.COBBLESTONE) == 11 && west.countItem(Items.GRAVEL) == 7, "Not where the cobblestone lies, or the gravel not in the nearest");
            Container named = home.chest(A, ChestRole.STORAGE, ChestFilter.pick(List.of(COBBLE), List.of()));
            home.bag(9, Items.COBBLESTONE, 8);
            home.tidy(free());
            home.same("cobblestone in the chest for it", named.countItem(Items.COBBLESTONE), 8);
            // Of two that have it, the nearest gives.
            west.setItem(5, new ItemStack(Items.TORCH, 9));
            east.setItem(5, new ItemStack(Items.TORCH, 9));
            StorageIndex.look(home.player.level().getServer(), home.ledger(), home.at(D));
            StorageIndex.look(home.player.level().getServer(), home.ledger(), home.at(E));
            home.tidy(keep(11, Items.TORCH, 12));
            home.check(west.countItem(Items.TORCH) == 0 && east.countItem(Items.TORCH) == 6 && home.has(Items.TORCH) == 12, "The torches did not come from the nearest first");
        });
    }

    /** What a wright is on its way to fetch stays for it, and so does the room for what one brings. */
    @GameTest(template = "test_empty")
    public static void whatWrightsAreOnTheirWayForIsLeftToThem(GameTestHelper helper) {
        with(helper, home -> {
            Container store = home.chest(A, ChestRole.STORAGE, ChestFilter.pick(List.of(COAL), List.of()), new ItemStack(Items.COAL, 20));
            Container request = home.chest(B, ChestRole.REQUEST, ChestFilter.request(Map.of(COAL, 16)));
            home.bag(9, Items.COAL, 3);
            var trip = new HaulTrip(UUID.randomUUID(), home.at(new BlockPos(0, 1, 0)), UUID.randomUUID(), home.at(A), home.at(B), Items.COAL, 14, home.level.getGameTime());
            home.ledger().addTrip(trip);
            try {
                home.tidy(keep(10, Items.COAL, 64).with(9, Place.LOCKED));
                home.check(home.has(Items.COAL) == 9 && store.countItem(Items.COAL) == 14, "Coal that a wright comes for was taken: " + store.countItem(Items.COAL));
                home.tidy(free().with(10, Place.LOCKED));
                home.check(request.countItem(Items.COAL) == 2 && store.countItem(Items.COAL) == 15, "The request gets more than it asks for: " + request.countItem(Items.COAL));
            } finally {
                home.ledger().removeTrip(trip.id());
            }
        });
    }

    /** With a wright at the port that carries: what was put away lies still, and no wright leaves for it. */
    @GameTest(template = "test_empty", timeoutTicks = 400)
    public static void whatIsPutAwayIsNotCarriedOn(GameTestHelper helper) {
        Home home = new Home(helper);
        home.port.setSwarm(home.port.swarm().addUnit());
        home.port.energyStorage().loadAmount(10_000);
        Container one = home.chest(A, ChestRole.STORAGE, null);
        Container two = home.chest(E, ChestRole.STORAGE, null);
        Container named = home.chest(B, ChestRole.STORAGE, ChestFilter.pick(List.of(COBBLE), List.of()));
        TidyRules rules = keep(12, Items.COBBLESTONE, 4);
        home.bag(9, Items.COBBLESTONE, 40);
        home.bag(10, Items.GRAVEL, 20);
        home.bag(11, Items.DIRT, 10);
        home.tidy(rules);
        home.same("cobblestone in its chest", named.countItem(Items.COBBLESTONE), 36);
        List<Integer> before = List.of(one.countItem(Items.GRAVEL), two.countItem(Items.GRAVEL), one.countItem(Items.DIRT), two.countItem(Items.DIRT));
        home.guest.leave();
        helper.onEachTick(() -> {
            home.check(WrightsGameTestsDigital.trips(helper, home.port).isEmpty(), "A wright carries what was just put away");
            home.check(named.countItem(Items.COBBLESTONE) == 36 && before.equals(List.of(one.countItem(Items.GRAVEL), two.countItem(Items.GRAVEL), one.countItem(Items.DIRT), two.countItem(Items.DIRT))),
                    "It was moved on");
        });
        helper.runAfterDelay(250, helper::succeed);
    }

    /** The chests by their rules first, then digital storage, and a bound dump chest only when there is nothing else. */
    @GameTest(template = "test_empty", timeoutTicks = 200)
    public static void digitalStorageTakesWhatTheChestsOfThePortDoNot(GameTestHelper helper) {
        if (WrightsGameTestsDigital.none()) {
            helper.succeed();
            return;
        }
        Home home = new Home(helper);
        DigitalLink link = WrightsGameTestsDigital.network(helper, home.player, true);
        helper.runAfterDelay(JOIN_TICKS, () -> {
            boolean fine = false;
            try {
                Container named = home.chest(A, ChestRole.STORAGE, ChestFilter.pick(List.of(COBBLE), List.of()));
                Container dump = home.chest(B, ChestRole.DUMP, null);
                home.bind(B);
                home.pick(PortStorage.Choice.ALL);
                home.bag(9, Items.COBBLESTONE, 8);
                home.bag(10, Items.DIRT, 9);
                Result result = home.tidy(free());
                home.check(named.countItem(Items.COBBLESTONE) == 8 && dump.isEmpty() && home.has(Items.DIRT) == 0, "Not in the chest and the digital storage: " + result);
                home.same("dirt told of", went(result, null).map(Went::stored).orElse(0), 9);
                home.check(went(result, null).orElseThrow().what().equals(new ItemStack(Items.DIRT).getHoverName()), "Not told what went there");
                fine = true;
            } finally {
                if (!fine) {
                    home.guest.leave();
                }
            }
        });
        // The network counts once a tick.
        helper.runAfterDelay(JOIN_TICKS + 5, () -> {
            home.guest.leave();
            home.same("dirt in the digital storage", WrightsGameTestsDigital.held(helper, link, Items.DIRT), 9);
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ why something stays

    /** A chest of that port in a place that is not loaded. Nothing loads it. */
    private static GlobalPos farChest(Home home, ChestRole role, ChestFilter filter) {
        GlobalPos far = GlobalPos.of(home.level.dimension(), home.port.getBlockPos().offset(100_000, 0, 0));
        home.ledger().put(new ChestTag(far, null, home.player.getUUID(), GlobalPos.of(home.level.dimension(), home.port.getBlockPos()), role, filter, 9, "", false));
        return far;
    }

    @GameTest(template = "test_empty")
    public static void eachThingThatStaysHasAReason(GameTestHelper helper) {
        with(helper, home -> {
            Container small = home.chest(A, ChestRole.STORAGE, ChestFilter.pick(List.of(COBBLE), List.of()));
            for (int slot = 0; slot < small.getContainerSize(); slot++) {
                small.setItem(slot, new ItemStack(Items.COBBLESTONE, slot == 0 ? 60 : 64));
            }
            StorageIndex.look(home.player.level().getServer(), home.ledger(), home.at(A));
            home.bag(9, Items.COBBLESTONE, 10);
            home.bag(10, Items.GRAVEL, 5);
            home.bag(11, Items.DIRT, 5);
            GlobalPos far = farChest(home, ChestRole.STORAGE, ChestFilter.pick(List.of(ResourceLocation.parse("minecraft:dirt")), List.of()));
            try {
                Result result = home.tidy(keep(12, Items.COAL, 5));
                home.check(result.stored() == 4 && home.has(Items.COBBLESTONE) == 6 && why(result, 9) == Trouble.FULL, "A full chest: " + result);
                home.check(why(result, 10) == Trouble.REFUSED && why(result, 11) == Trouble.FAR && why(result, 12) == Trouble.SHORT, "The reasons: " + result.stays());
                home.check(home.has(Items.DIRT) == 5 && home.level.getChunkSource().getChunkNow(far.pos().getX() >> 4, far.pos().getZ() >> 4) == null, "The chunk was loaded");
                // Digital storage that does not answer would have taken the gravel.
                SchematicLibrary.get(home.player.level().getServer()).setDigital(home.player.getUUID(), new DigitalLink(DigitalLink.Kind.AE2, home.at(C)));
                Result off = home.tidy(keep(12, Items.COAL, 5));
                home.check(why(off, 10) == Trouble.OFF && why(off, 11) == Trouble.FAR && why(off, 12) == Trouble.OFF, "Without power: " + off.stays());
            } finally {
                home.ledger().remove(far);
            }
        });
    }

    /** What is too far away is told also when it stands at a port the player is not near. */
    @GameTest(template = "test_empty")
    public static void aChestAtAPortFarAwayIsTold(GameTestHelper helper) {
        with(helper, home -> {
            home.chest(A, ChestRole.STORAGE, null);
            StorageIndex.look(home.player.level().getServer(), home.ledger(), home.at(A));
            // A small chest goes along with the player: their own, bound to the Personal Wrightport.
            Container own = home.chest(B, ChestRole.STORAGE, ChestFilter.pick(List.of(COAL), List.of()));
            ChestTag tag = StorageNets.tagAt(home.level, helper.absolutePos(B));
            home.ledger().put(tag.withPort(null));
            home.stand(5);
            home.bag(9, Items.COBBLESTONE, 10);
            home.bag(10, Items.COAL, 10);
            Result result = home.tidy(free());
            home.check(own.countItem(Items.COAL) == 10 && why(result, 9) == Trouble.FAR && home.has(Items.COBBLESTONE) == 10, "Told: " + result);
        });
    }

    // ------------------------------------------------------------------ nothing is lost

    /** Whatever happens there are always as many as before. */
    @GameTest(template = "test_empty")
    public static void nothingIsLostWhenChestsPortsOrThePlayerGo(GameTestHelper helper) {
        with(helper, home -> {
            Container chest = home.chest(A, ChestRole.STORAGE, null);
            home.bag(9, Items.COBBLESTONE, 10);
            // The chest is broken after the page has looked at it.
            home.check(InventoryTidy.look(home.player).trouble() == Trouble.NONE, "It is not ready");
            home.level.removeBlock(helper.absolutePos(A), false);
            Result gone = home.tidy(free());
            home.check(gone.stored() == 0 && home.has(Items.COBBLESTONE) == 10 && gone.trouble() != Trouble.NONE && chest.isEmpty(), "Into a broken chest: " + gone);
            // One of two is broken: the other takes it.
            home.chest(A, ChestRole.STORAGE, null);
            Container other = home.chest(B, ChestRole.STORAGE, null);
            home.level.removeBlock(helper.absolutePos(A), false);
            home.tidy(free());
            home.check(other.countItem(Items.COBBLESTONE) == 10 && home.has(Items.COBBLESTONE) == 0, "Not in the chest that is left");
            // Nothing for the dead.
            home.bag(9, Items.COBBLESTONE, 10);
            TidyBook.get(home.player.level().getServer()).put(home.player.getUUID(), free().with(TidyRules.Switch.AUTO_TIDY, true));
            PersonalHangars.open(home.player, new WrightportPlaces.Spot(WrightportPlaces.BAG, CARRIED));
            home.port.setSwarm(home.port.swarm().addUnit(com.wrights.drone.Loadout.SCOUT, ""));
            home.player.setHealth(0F);
            home.guest.send(new TidyPayloads.Now());
            home.check(!TidyPort.auto(home.player) && WrightsGameTestsTidyRush.trips(home.player) == 0 && home.has(Items.COBBLESTONE) == 10 && other.countItem(Items.COBBLESTONE) == 10, "Tidied for the dead");
            home.player.setHealth(20F);
            // The port is taken away: its chest is not used before it is the player's own again, and then as before.
            home.level.removeBlock(home.port.getBlockPos(), false);
            home.tidy(free());
            home.same("cobblestone in all", home.has(Items.COBBLESTONE) + other.countItem(Items.COBBLESTONE), 20);
            StorageIndex.look(home.player.level().getServer(), home.ledger(), home.at(B));
            home.tidy(free());
            home.same("cobblestone without the port", other.countItem(Items.COBBLESTONE), 20);
        });
    }

    @GameTest(template = "test_empty")
    public static void leavingRightAfterTidyingLosesNothing(GameTestHelper helper) {
        Home home = new Home(helper);
        Container chest = home.chest(A, ChestRole.STORAGE, null);
        home.bag(9, Items.COBBLESTONE, 10);
        var profile = home.player.getGameProfile();
        try {
            home.tidy(keep(20, Items.COBBLESTONE, 3));
        } finally {
            home.guest.leave();
        }
        var back = WrightsGameTestsSpectator.Guest.join(helper, profile);
        try {
            home.check(chest.countItem(Items.COBBLESTONE) == 7 && back.player().getInventory().countItem(Items.COBBLESTONE) == 3,
                    "There are " + chest.countItem(Items.COBBLESTONE) + " and " + back.player().getInventory().countItem(Items.COBBLESTONE));
        } finally {
            back.leave();
        }
        helper.succeed();
    }

    // ------------------------------------------------------------------ by itself, and what is sent

    /** Without storage it rests, but not after the player has come home. */
    @GameTest(template = "test_empty")
    public static void itStartsAgainWhenThePlayerComesToAPort(GameTestHelper helper) {
        with(helper, home -> {
            Container chest = home.chest(A, ChestRole.STORAGE, null);
            TidyBook.get(home.player.level().getServer()).put(home.player.getUUID(), free().with(TidyRules.Switch.AUTO_TIDY, true));
            home.bag(9, Items.COBBLESTONE, 10);
            WrightsGameTestsTidyRush.wear(home.player, 5, 1);
            home.stand(6);
            home.check(!TidyPort.auto(home.player), "Tidied far from the port");
            home.stand(0);
            home.check(TidyPort.auto(home.player), "It still rests at home");
            WrightsGameTestsTidyRush.land(home.player);
            home.same("cobblestone in the chest", chest.countItem(Items.COBBLESTONE), 10);
        });
    }

    @GameTest(template = "test_empty")
    public static void theListsOfThePageAreSent(GameTestHelper helper) {
        with(helper, home -> {
            var result = new Result(9, 2, Trouble.FAR, new ItemStack(Items.DIRT), List.of(new Went(Optional.of(home.at(A)), Component.literal("Main"), 9, 0, Component.literal("Dirt")), new Went(Optional.empty(), Component.empty(), 0, 2, Component.empty())),
                    List.of(new Stay(12, Trouble.FAR), new Stay(3, Trouble.FULL)));
            var uses = List.of(new OwnStorage.Use(OwnStorage.Kind.PORT, home.port.title(), Optional.of(home.at(B)), 4, PortStorage.Problem.OK),
                    new OwnStorage.Use(OwnStorage.Kind.DIGITAL, Component.empty(), Optional.empty(), 0, PortStorage.Problem.NET_OFF));
            var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), home.player.registryAccess(), ConnectionType.NEOFORGE);
            TidyPayloads.State.STREAM_CODEC.encode(buf, new TidyPayloads.State(Optional.empty(), true, result, uses, List.of(), TidyWait.NONE, 0));
            var read = TidyPayloads.State.STREAM_CODEC.decode(buf);
            home.check(buf.readableBytes() == 0 && read.result().went().equals(result.went()) && read.result().stays().equals(result.stays()) && read.uses().equals(uses), "Sent as " + read);
        });
    }
}
