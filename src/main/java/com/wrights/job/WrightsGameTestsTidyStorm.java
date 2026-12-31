package com.wrights.job;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.blueprint.BlueprintSessions;
import com.wrights.drone.Loadout;
import com.wrights.drone.PersonalHangars;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightportPlaces;
import com.wrights.drone.Wrightports;
import com.wrights.entity.DroneEntity;
import com.wrights.entity.ModEntities;
import com.wrights.item.ModItems;
import com.wrights.logistics.HaulPlanner;
import com.wrights.logistics.SafeGive;
import com.wrights.logistics.StorageIndex;
import com.wrights.logistics.StorageLedger;
import com.wrights.logistics.StorageNets;
import com.wrights.network.BlueprintPayloads;
import com.wrights.network.TidyPayloads;
import com.wrights.platform.Players;
import com.wrights.schematic.SchematicLibrary;
import com.wrights.tidy.TidyBook;
import com.wrights.tidy.TidyRules;
import com.wrights.tidy.TidyRules.Place;
import com.wrights.tidy.TidyRules.Switch;
import com.wrights.tidy.WrightsGameTestsTidyRush;

/**
 * Everything that can happen to a player, a port, a chest, a wright and the server while a wright tidies, at each stage of its flight.
 * In each tick everything is counted, everywhere it can be, with its name, wear, enchantments and what is in it.
 */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsTidyStorm {
    /** A test here may read the whole book of flights anew, so they do not run beside the others. */
    private static final String ALONE = "wrightstidystorm";
    private static final BlockPos CHEST = new BlockPos(2, 2, 0);
    private static final int KEPT = 12;
    private static final int LONG = 20000;
    /** So long one flight with something in its way may take at the most, in ticks. */
    private static final int MOST = 3400;

    private WrightsGameTestsTidyStorm() {
    }

    /** @param stage what the wright is about to do when it happens */
    private record Moment(boolean placed, String stage) {
    }

    private static final List<Moment> ALL = List.of(new Moment(true, "TAKE"), new Moment(true, "STORE"), new Moment(true, "FETCH"), new Moment(true, "HAND"),
            new Moment(false, "STORE"), new Moment(false, "FETCH"), new Moment(false, "HAND"));

    private interface Strike {
        void on(Storm storm);
    }

    /** One player, one chest, one wright, and things nobody else has. */
    private static final class Storm {
        final GameTestHelper helper;
        final ServerLevel level;
        final Moment moment;
        final BlockPos chestAt;
        WrightsGameTestsSpectator.Guest guest;
        ServerPlayer player;
        UUID unit;
        /** Others whose bags are counted too. */
        final List<WrightsGameTestsSpectator.Guest> others = new ArrayList<>();
        /** Other places where things may lie. */
        final List<Container> places = new ArrayList<>();
        final Map<String, ItemStack> kinds = new LinkedHashMap<>();
        final Map<String, Integer> all = new LinkedHashMap<>();
        final TreeMap<Integer, List<Runnable>> plans = new TreeMap<>();
        final List<Runnable> after = new ArrayList<>();
        int age;
        int seen;
        boolean struck;
        int rested;

        Storm(GameTestHelper helper, Moment moment) {
            this.helper = helper;
            this.moment = moment;
            level = helper.getLevel();
            chestAt = helper.absolutePos(CHEST);
            guest = join(helper);
            player = guest.player();
            String id = player.getUUID().toString();
            kinds.put("gravel", named(new ItemStack(Items.GRAVEL), id));
            kinds.put("torch", named(new ItemStack(Items.TORCH), id));
            ItemStack sword = named(new ItemStack(Items.DIAMOND_SWORD), id);
            sword.setDamageValue(77);
            sword.enchant(level.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.SHARPNESS), 4);
            kinds.put("sword", sword);
            ItemStack box = named(new ItemStack(Items.SHULKER_BOX), id);
            box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(new ItemStack(Items.DIAMOND, 33), sword.copy())));
            kinds.put("box", box);
            ItemStack bundle = named(new ItemStack(Items.BUNDLE), id);
            bundle.set(DataComponents.BUNDLE_CONTENTS, new BundleContents(List.of(new ItemStack(Items.EMERALD, 9))));
            kinds.put("bundle", bundle);

            clear();
            chest(kinds.get("torch").copyWithCount(16));
            bag(KEPT, "gravel", 8);
            bag(20, "sword", 1);
            bag(21, "box", 1);
            bag(22, "bundle", 1);
            if (moment.placed()) {
                player.getInventory().setItem(35, new ItemStack(ModItems.PERSONAL_WRIGHTPORT.get()));
                WrightportBlockEntity port = WrightsGameTestsStorage.port(helper, player);
                port.setSwarm(port.swarm().addUnit(new Loadout(5, 5, 5, 5), ""));
                unit = port.swarm().units().getFirst().id();
            } else {
                WrightsGameTestsTidyRush.wear(player, 5, 1);
                unit = Wrightports.swarm(player).units().getFirst().id();
            }
            TidyRules rules = TidyRules.first(java.util.Collections.nCopies(TidyRules.PLACES, ItemStack.EMPTY)).with(Switch.TOOLS, false);
            for (int slot = 0; slot < TidyRules.PLACES; slot++) {
                rules = rules.with(slot, slot >= 20 && slot < 25 ? Place.FREE : slot == KEPT ? Place.keep(kinds.get("torch"), 16) : Place.LOCKED);
            }
            TidyBook.get(player.level().getServer()).put(player.getUUID(), rules);
            kinds.keySet().forEach(kind -> all.put(kind, count(kind)));
        }

        static WrightsGameTestsSpectator.Guest join(GameTestHelper helper) {
            var guest = WrightsGameTestsSpectator.Guest.join(helper, GameType.SURVIVAL);
            guest.player().setInvulnerable(true);
            guest.player().getInventory().clearContent();
            Players.select(guest.player().getInventory(), 0);
            WrightsGameTestsStorage.researched(helper, guest.player());
            return guest;
        }

        static ItemStack named(ItemStack stack, String name) {
            stack.set(DataComponents.CUSTOM_NAME, Component.literal(name));
            return stack;
        }

        void bag(int slot, String kind, int count) {
            player.getInventory().setItem(slot, kinds.get(kind).copyWithCount(count));
        }

        /** Puts a barrel there and binds the player's storage to it. */
        void chest(ItemStack... stacks) {
            WrightsGameTestsStorage.barrel(helper, CHEST, stacks);
            bind(player);
            // A new chest where one stood that was looked at a moment ago.
            StorageIndex.look(player.level().getServer(), StorageLedger.get(player.level().getServer()), GlobalPos.of(level.dimension(), chestAt));
        }

        void bind(ServerPlayer who) {
            GlobalPos at = GlobalPos.of(level.dimension(), chestAt);
            BlueprintSessions.get(who).setSupply(at.pos(), at.dimension());
            SchematicLibrary.get(who.level().getServer()).setSupply(who.getUUID(), at);
            StorageNets.playerChestBound(who, at);
        }

        Container chest() {
            return level.getBlockEntity(chestAt) instanceof Container chest ? chest : null;
        }

        /** Everything of that kind, wherever it is. */
        int count(String kind) {
            ItemStack like = kinds.get(kind);
            int count = 0;
            List<ServerPlayer> people = new ArrayList<>(others.stream().map(WrightsGameTestsSpectator.Guest::player).toList());
            people.add(player);
            for (ServerPlayer one : people) {
                for (int slot = 0; slot < one.getInventory().getContainerSize(); slot++) {
                    count += of(one.getInventory().getItem(slot), like);
                }
                count += of(one.containerMenu.getCarried(), like);
                count += WrightsGameTestsTidyRush.with(one, like);
            }
            List<Container> boxes = new ArrayList<>(places);
            if (chest() != null) {
                boxes.add(chest());
            }
            for (Container box : boxes) {
                for (int slot = 0; slot < box.getContainerSize(); slot++) {
                    count += of(box.getItem(slot), like);
                }
            }
            for (ItemEntity lying : lying()) {
                count += of(lying.getItem(), like);
            }
            return count;
        }

        /** What lies on the ground anywhere. A list of its own, as some of it may be taken away meanwhile. */
        List<ItemEntity> lying() {
            List<ItemEntity> lying = new ArrayList<>();
            level.getEntities().getAll().forEach(entity -> {
                if (entity instanceof ItemEntity item && item.isAlive()) {
                    lying.add(item);
                }
            });
            return lying;
        }

        static int of(ItemStack stack, ItemStack like) {
            return ItemStack.isSameItemSameComponents(stack, like) ? stack.getCount() : 0;
        }

        void check(boolean right, String message) {
            if (!right) {
                throw WrightsGameTestsHelp.wrong(moment + ", age " + age + ": " + message);
            }
        }

        void whole(String when) {
            for (String kind : kinds.keySet()) {
                int now = count(kind);
                check(now == all.get(kind), when + " there are " + now + " " + kind + ", not " + all.get(kind) + "; step " + WrightsGameTestsTidyRush.step(player) + ", bag " + Players.items(player.getInventory())
                        + ", with wrights and pile " + WrightsGameTestsTidyRush.with(player, kinds.get(kind)));
            }
        }

        void open(WrightsGameTestsSpectator.Guest who) {
            var spots = WrightportPlaces.list(who.player());
            if (!spots.isEmpty()) {
                PersonalHangars.open(who.player(), spots.getFirst());
            }
        }

        void now(WrightsGameTestsSpectator.Guest who) {
            open(who);
            who.send(new TidyPayloads.Now());
            who.player().closeContainer();
        }

        void later(int ticks, Runnable what) {
            plans.computeIfAbsent(age + ticks, at -> new ArrayList<>()).add(what);
        }

        void finallyCheck(Runnable what) {
            after.add(what);
        }

        boolean idle() {
            return WrightsGameTestsTidyRush.trips(player) == 0 && others.stream().allMatch(one -> WrightsGameTestsTidyRush.trips(one.player()) == 0);
        }

        /** Their game ends, and they come back as they were saved. */
        void rejoin() {
            var profile = player.getGameProfile();
            guest.leave();
            guest = WrightsGameTestsSpectator.Guest.join(helper, profile);
            player = guest.player();
            player.setInvulnerable(true);
        }

        void respawn() {
            player = player.level().getServer().getPlayerList().respawn(player, false, Entity.RemovalReason.KILLED);
            guest = new WrightsGameTestsSpectator.Guest(player, guest.sent());
            player.setInvulnerable(true);
            home(player);
        }

        void home(ServerPlayer who) {
            Vec3 at = helper.absoluteVec(new Vec3(1.5, 3, 1.5));
            Players.teleport(who, level, at.x, at.y, at.z, 0, 0);
        }

        /** The wright where it is seen. One in a place that sleeps goes away when that wakes. */
        List<DroneEntity> drones() {
            return level.getEntitiesOfClass(DroneEntity.class, new net.minecraft.world.phys.AABB(chestAt).inflate(200), drone -> unit.equals(drone.unitId()) && level.isPositionEntityTicking(drone.blockPosition()));
        }

        /** The game itself takes away what has lain for five minutes, and what somebody in Creative picks up with a full bag. */
        void keepLying() {
            for (ItemEntity lying : lying()) {
                if (kinds.values().stream().anyMatch(like -> of(lying.getItem(), like) > 0)) {
                    lying.setUnlimitedLifetime();
                    if (player.isCreative()) {
                        lying.setPickUpDelay(10);
                    }
                }
            }
        }

        void tickPeople() {
            player.doTick();
            others.forEach(other -> other.player().doTick());
        }

        /** True when it is over and all is well. */
        boolean tick(Strike strike) {
            age++;
            if (age == 2) {
                now(guest);
                check(WrightsGameTestsTidyRush.trips(player) == 1, "One wright should go, not " + WrightsGameTestsTidyRush.trips(player));
            }
            tickPeople();
            if (!struck && WrightsGameTestsTidyRush.step(player).equals(moment.stage()) && ++seen >= 3) {
                struck = true;
                strike.on(this);
            }
            while (!plans.isEmpty() && plans.firstKey() <= age) {
                plans.pollFirstEntry().getValue().forEach(Runnable::run);
            }
            whole("Now");
            if (!idle() || !struck || !plans.isEmpty()) {
                check(age < 2 || struck || !idle(), "It was never at that stage");
                check(age < MOST, "It hangs at " + WrightsGameTestsTidyRush.step(player));
                rested = 0;
                return false;
            }
            // The wright is at home again, and nothing starts anew.
            if (++rested < 60 || !drones().isEmpty() || WrightFlights.isReturning(unit)) {
                check(rested < 1500, "A wright is still out: " + drones() + ", returning " + WrightFlights.isReturning(unit));
                return false;
            }
            after.forEach(Runnable::run);
            return true;
        }

        void clear() {
            for (BlockPos at : BlockPos.betweenClosed(helper.absolutePos(new BlockPos(0, 1, 0)), helper.absolutePos(new BlockPos(2, 2, 2)))) {
                if (level.getBlockEntity(at) instanceof Container box) {
                    box.clearContent();
                }
                level.removeBlock(at, false);
            }
        }

        void close() {
            others.forEach(WrightsGameTestsSpectator.Guest::leave);
            guest.leave();
            clear();
            for (ItemEntity lying : lying()) {
                if (kinds.values().stream().anyMatch(like -> of(lying.getItem(), like) > 0)) {
                    lying.discard();
                }
            }
        }
    }

    private static void each(GameTestHelper helper, List<Moment> moments, Strike strike) {
        Storm[] now = new Storm[1];
        int[] next = new int[1];
        boolean[] over = new boolean[1];
        helper.onEachTick(() -> {
            if (over[0]) {
                return;
            }
            boolean fine = false;
            try {
                if (now[0] == null) {
                    now[0] = new Storm(helper, moments.get(next[0]));
                    fine = true;
                    return;
                }
                boolean done = now[0].tick(strike);
                fine = true;
                if (done) {
                    now[0].close();
                    now[0] = null;
                    if (++next[0] == moments.size()) {
                        over[0] = true;
                        helper.succeed();
                    }
                }
            } finally {
                if (!fine) {
                    over[0] = true;
                    if (now[0] != null) {
                        now[0].close();
                    }
                }
            }
        });
    }

    private static void each(GameTestHelper helper, Strike strike) {
        each(helper, ALL, strike);
    }

    // ------------------------------------------------------------------ the player

    @GameTest(template = "test_empty", batch = ALONE, timeoutTicks = LONG)
    public static void nothingHappens(GameTestHelper helper) {
        each(helper, storm -> storm.finallyCheck(() -> storm.check(Storm.of(storm.player.getInventory().getItem(KEPT), storm.kinds.get("torch")) == 16 && storm.player.getInventory().getItem(21).isEmpty(),
                "Not tidy: " + Players.items(storm.player.getInventory()))));
    }

    @GameTest(template = "test_empty", batch = ALONE, timeoutTicks = LONG)
    public static void thePlayerLeavesAndComesBack(GameTestHelper helper) {
        each(helper, storm -> {
            storm.rejoin();
            storm.check(storm.idle(), "A wright is still out for somebody who left");
        });
    }

    /** They really die: what they carry drops, and they come back somewhere else. */
    @GameTest(template = "test_empty", batch = ALONE, timeoutTicks = LONG)
    public static void thePlayerDies(GameTestHelper helper) {
        each(helper, storm -> {
            storm.player.kill();
            storm.check(!storm.player.isAlive(), "Not dead");
            storm.later(8, storm::respawn);
        });
    }

    @GameTest(template = "test_empty", batch = ALONE, timeoutTicks = LONG)
    public static void thePlayerDiesAndLeaves(GameTestHelper helper) {
        each(helper, storm -> {
            storm.player.kill();
            storm.rejoin();
            storm.later(2, () -> {
                if (!storm.player.isAlive()) {
                    storm.respawn();
                }
            });
        });
    }

    private static void mode(GameTestHelper helper, GameType mode) {
        each(helper, storm -> {
            storm.player.setGameMode(mode);
            storm.later(40, () -> storm.player.setGameMode(GameType.SURVIVAL));
        });
    }

    @GameTest(template = "test_empty", batch = ALONE, timeoutTicks = LONG)
    public static void thePlayerBecomesASpectator(GameTestHelper helper) {
        mode(helper, GameType.SPECTATOR);
    }

    @GameTest(template = "test_empty", batch = ALONE, timeoutTicks = LONG)
    public static void thePlayerGoesToCreative(GameTestHelper helper) {
        mode(helper, GameType.CREATIVE);
    }

    private static void toNether(Storm storm) {
        storm.player.changeDimension(new DimensionTransition(storm.player.level().getServer().getLevel(Level.NETHER), new Vec3(8, 70, 8), Vec3.ZERO, 0, 0, DimensionTransition.DO_NOTHING));
    }

    @GameTest(template = "test_empty", batch = ALONE, timeoutTicks = LONG)
    public static void thePlayerGoesThroughAPortalAndBack(GameTestHelper helper) {
        each(helper, storm -> {
            toNether(storm);
            storm.later(3, () -> storm.home(storm.player));
        });
    }

    @GameTest(template = "test_empty", batch = ALONE, timeoutTicks = LONG)
    public static void thePlayerStaysInAnotherWorld(GameTestHelper helper) {
        each(helper, storm -> {
            toNether(storm);
            storm.later(60, () -> storm.home(storm.player));
        });
    }

    private static void far(Storm storm) {
        Players.teleport(storm.player, storm.level, storm.chestAt.getX() + 3000, storm.chestAt.getY() + 5, storm.chestAt.getZ(), 0, 0);
    }

    @GameTest(template = "test_empty", batch = ALONE, timeoutTicks = LONG)
    public static void thePlayerIsSuddenlyFarAway(GameTestHelper helper) {
        each(helper, WrightsGameTestsTidyStorm::far);
    }

    @GameTest(template = "test_empty", batch = ALONE, timeoutTicks = LONG)
    public static void thePlayerIsFarAwayForAMoment(GameTestHelper helper) {
        each(helper, storm -> {
            far(storm);
            storm.later(12, () -> storm.home(storm.player));
        });
    }

    /** Every place is taken when the things come. */
    @GameTest(template = "test_empty", batch = ALONE, timeoutTicks = LONG)
    public static void theInventoryIsFullWhenTheyCome(GameTestHelper helper) {
        each(helper, storm -> fill(storm.player));
    }

    private static void fill(ServerPlayer player) {
        for (int slot = 0; slot < TidyRules.PLACES; slot++) {
            if (player.getInventory().getItem(slot).isEmpty()) {
                player.getInventory().setItem(slot, new ItemStack(Items.DIRT, 64));
            }
        }
    }

    private static void fill(Container chest) {
        for (int slot = 0; chest != null && slot < chest.getContainerSize(); slot++) {
            if (chest.getItem(slot).isEmpty()) {
                chest.setItem(slot, new ItemStack(Items.DIRT, 64));
            }
        }
    }

    /** No room anywhere: what the wright holds waits, also while the player is away, and comes when they have room. */
    @GameTest(template = "test_empty", batch = ALONE, timeoutTicks = LONG)
    public static void thereIsNoRoomAnywhereForAWhile(GameTestHelper helper) {
        each(helper, storm -> {
            fill(storm.player);
            fill(storm.chest());
            storm.later(100, storm::rejoin);
            storm.later(120, () -> WrightsGameTestsTidyRush.reload(storm.player));
            storm.later(200, () -> {
                for (int slot = 0; slot < TidyRules.PLACES; slot++) {
                    if (storm.player.getInventory().getItem(slot).is(Items.DIRT)) {
                        storm.player.getInventory().setItem(slot, ItemStack.EMPTY);
                    }
                }
            });
            storm.finallyCheck(() -> storm.kinds.forEach((kind, like) -> storm.check(WrightsGameTestsTidyRush.with(storm.player, like) == 0, kind + " still waits though there is room")));
        });
    }

    // ------------------------------------------------------------------ the rules

    @GameTest(template = "test_empty", batch = ALONE, timeoutTicks = LONG)
    public static void thePlayerPicksAnotherItemOnTheWay(GameTestHelper helper) {
        each(helper, storm -> {
            storm.open(storm.guest);
            storm.guest.send(new TidyPayloads.Set(KEPT, Place.keep(storm.kinds.get("gravel"), 5)));
            storm.later(6, () -> storm.guest.send(new TidyPayloads.Set(KEPT, Place.keep(new ItemStack(Items.COAL), 64))));
        });
    }

    @GameTest(template = "test_empty", batch = ALONE, timeoutTicks = LONG)
    public static void thePlayerLocksEverythingOnTheWay(GameTestHelper helper) {
        each(helper, storm -> {
            storm.open(storm.guest);
            for (int slot = 0; slot < TidyRules.PLACES; slot++) {
                storm.guest.send(new TidyPayloads.Set(slot, Place.LOCKED));
            }
        });
    }

    /** Each tick a click, a new pick or a switch, for a while. */
    @GameTest(template = "test_empty", batch = ALONE, timeoutTicks = LONG)
    public static void thePlayerClicksAllTheTime(GameTestHelper helper) {
        each(helper, storm -> {
            storm.open(storm.guest);
            for (int i = 0; i < 120; i++) {
                int turn = i;
                storm.later(i, () -> {
                    storm.guest.send(new TidyPayloads.Now());
                    storm.guest.send(new TidyPayloads.Set(turn % 2 == 0 ? KEPT : 13, turn % 3 == 0 ? Place.keep(storm.kinds.get("gravel"), 8) : Place.keep(storm.kinds.get("torch"), 16)));
                    storm.guest.send(new TidyPayloads.Turn(turn % 4 < 2 ? Switch.AUTO_FILL : Switch.AUTO_TIDY, turn % 8 < 4));
                });
            }
        });
    }

    /** The player moves things about in their bag, and into a slot that is about to be filled. */
    @GameTest(template = "test_empty", batch = ALONE, timeoutTicks = LONG)
    public static void thePlayerMovesThingsAbout(GameTestHelper helper) {
        each(helper, storm -> {
            for (int i = 0; i < 40; i++) {
                int turn = i;
                storm.later(i, () -> swap(storm.player, 10 + turn % 14, 23 - turn % 11));
            }
        });
    }

    private static void swap(ServerPlayer player, int one, int two) {
        ItemStack there = player.getInventory().getItem(one);
        player.getInventory().setItem(one, player.getInventory().getItem(two));
        player.getInventory().setItem(two, there);
    }

    // ------------------------------------------------------------------ the port and the wright

    private static ItemStack takeOff(Storm storm) {
        if (storm.moment.placed()) {
            BlockPos at = storm.helper.absolutePos(new BlockPos(0, 1, 0));
            ItemStack port = new ItemStack(ModItems.PERSONAL_WRIGHTPORT.get());
            Swarm.write(port, ((WrightportBlockEntity) storm.level.getBlockEntity(at)).swarm());
            storm.level.removeBlock(at, false);
            return port;
        }
        ItemStack port = Wrightports.worn(storm.player);
        WrightsGameTestsCarryFollow.wear(storm.player, ItemStack.EMPTY);
        storm.check(!port.isEmpty(), "No port to take off");
        return port;
    }

    @GameTest(template = "test_empty", batch = ALONE, timeoutTicks = LONG)
    public static void thePortIsTakenAway(GameTestHelper helper) {
        each(helper, WrightsGameTestsTidyStorm::takeOff);
    }

    /** Another player wears it at once, with a mess of their own and the same chest, and clicks. */
    @GameTest(template = "test_empty", batch = ALONE, timeoutTicks = LONG)
    public static void anotherPlayerPutsThePortOn(GameTestHelper helper) {
        each(helper, storm -> {
            ItemStack port = takeOff(storm);
            var other = Storm.join(helper);
            storm.others.add(other);
            storm.bind(other.player());
            other.player().getInventory().setItem(20, storm.kinds.get("gravel").copyWithCount(5));
            storm.all.merge("gravel", 5, Integer::sum);
            TidyBook.get(other.player().level().getServer()).put(other.player().getUUID(), TidyBook.get(storm.player.level().getServer()).of(storm.player.getUUID()));
            WrightsGameTestsCarryFollow.wear(other.player(), port);
            storm.now(other);
            storm.finallyCheck(() -> storm.check(other.player().getInventory().getItem(20).isEmpty(), "The other player's things were never fetched"));
            storm.later(300, () -> { });
        });
    }

    @GameTest(template = "test_empty", batch = ALONE, timeoutTicks = LONG)
    public static void theWrightIsTakenOutOfItsPort(GameTestHelper helper) {
        each(helper, storm -> {
            if (storm.moment.placed()) {
                WrightportBlockEntity port = (WrightportBlockEntity) storm.level.getBlockEntity(helper.absolutePos(new BlockPos(0, 1, 0)));
                port.setSwarm(port.swarm().without(java.util.Set.of(storm.unit)));
            } else {
                Wrightports.replaceWorn(storm.player, Swarm.EMPTY);
            }
        });
    }

    /** The player puts it on a job by hand. */
    @GameTest(template = "test_empty", batch = ALONE, timeoutTicks = LONG)
    public static void aJobTakesTheWright(GameTestHelper helper) {
        each(helper, storm -> {
            storm.player.getInventory().setItem(30, new ItemStack(ModItems.CONTROLLER.get()));
            SchematicLibrary library = SchematicLibrary.get(storm.player.level().getServer());
            BuildJob job = BuildJob.paste(storm.player.getUUID(), storm.player.getUUID(), storm.level.dimension(), storm.chestAt, UUID.randomUUID(), 1);
            job.setCrewQuota(1);
            library.addJob(job);
            storm.guest.send(new BlueprintPayloads.SetJobDrones(job.id(), storm.unit, true));
            storm.check(job.crewUnits().contains(storm.unit), "The job did not get it");
            int[] both = new int[1];
            for (int i = 1; i <= 20; i++) {
                storm.later(i, () -> {
                    // The job may give it back, as there is nothing to build.
                    both[0] = !storm.idle() && HaulPlanner.onJob(storm.player.level().getServer(), storm.player.getUUID(), storm.unit) ? both[0] + 1 : 0;
                    storm.check(both[0] <= 6, "It does both");
                });
            }
            storm.later(21, () -> library.removeJob(job));
        });
    }

    /** The flyer is gone from the world: hit by a command, or its chunk went to sleep. */
    @GameTest(template = "test_empty", batch = ALONE, timeoutTicks = LONG)
    public static void theFlyerVanishesAgainAndAgain(GameTestHelper helper) {
        each(helper, storm -> {
            for (int i = 0; i < 5; i++) {
                storm.later(i * 7, () -> storm.drones().forEach(Entity::discard));
            }
        });
    }

    // ------------------------------------------------------------------ the server

    /** The server is stopped as it should be, and comes up again. */
    @GameTest(template = "test_empty", batch = ALONE, timeoutTicks = LONG)
    public static void theServerStopsAndStarts(GameTestHelper helper) {
        each(helper, storm -> {
            WrightsGameTestsTidyRush.stop(storm.player);
            storm.whole("After the stop");
            storm.check(storm.idle(), "It still flies");
            storm.rejoin();
            WrightsGameTestsTidyRush.reload(storm.player);
        });
    }

    /** Reads the flyer as its chunk was saved: in the world again, and not known to anybody. */
    private static void readAgain(Storm storm, CompoundTag saved) {
        DroneEntity old = new DroneEntity(ModEntities.DRONE.get(), storm.level);
        old.load(saved);
        storm.check(storm.level.addFreshEntity(old), "The old flyer does not come back");
    }

    /** It goes down in mid-flight, and both the flyer and the book of flights were saved. */
    @GameTest(template = "test_empty", batch = ALONE, timeoutTicks = LONG)
    public static void theServerFallsWithTheFlyerAndTheBookSaved(GameTestHelper helper) {
        each(helper, storm -> {
            for (DroneEntity drone : storm.drones()) {
                CompoundTag saved = new CompoundTag();
                drone.saveWithoutId(saved);
                drone.discard();
                storm.later(1, () -> readAgain(storm, saved));
            }
            WrightsGameTestsTidyRush.reload(storm.player);
            storm.later(30, () -> storm.check(storm.drones().size() <= 1, "There are two of the wright: " + storm.drones()));
        });
    }

    /** Only the book was saved. */
    @GameTest(template = "test_empty", batch = ALONE, timeoutTicks = LONG)
    public static void theServerFallsWithOnlyTheBookSaved(GameTestHelper helper) {
        each(helper, storm -> {
            storm.drones().forEach(Entity::discard);
            WrightsGameTestsTidyRush.reload(storm.player);
        });
    }

    /** Only the flyer was saved, or it was saved long after the flight was over: it leads to nothing and goes away. */
    @GameTest(template = "test_empty", batch = ALONE, timeoutTicks = LONG)
    public static void theServerFallsWithOnlyTheFlyerSaved(GameTestHelper helper) {
        each(helper, storm -> {
            List<CompoundTag> saved = new ArrayList<>();
            storm.drones().forEach(drone -> {
                CompoundTag tag = new CompoundTag();
                drone.saveWithoutId(tag);
                saved.add(tag);
                drone.discard();
            });
            storm.check(!saved.isEmpty(), "No flyer to save");
            WrightsGameTestsTidyRush.stop(storm.player);
            storm.later(3, () -> saved.forEach(tag -> readAgain(storm, tag)));
            storm.later(10, () -> storm.check(storm.drones().isEmpty(), "It is still there: " + storm.drones()));
        });
    }

    // ------------------------------------------------------------------ the chest

    /** Broken by a player: what lies in it drops. */
    @GameTest(template = "test_empty", batch = ALONE, timeoutTicks = LONG)
    public static void theChestIsBroken(GameTestHelper helper) {
        each(helper, storm -> storm.level.destroyBlock(storm.chestAt, true));
    }

    @GameTest(template = "test_empty", batch = ALONE, timeoutTicks = LONG)
    public static void theChestIsFilled(GameTestHelper helper) {
        each(helper, storm -> fill(storm.chest()));
    }

    @GameTest(template = "test_empty", batch = ALONE, timeoutTicks = LONG)
    public static void anotherPlayerEmptiesTheChest(GameTestHelper helper) {
        each(helper, storm -> {
            var other = Storm.join(helper);
            storm.others.add(other);
            empty(storm, other.player());
        });
    }

    private static void empty(Storm storm, ServerPlayer other) {
        Container chest = storm.chest();
        for (int slot = 0; slot < chest.getContainerSize(); slot++) {
            chest.setItem(slot, SafeGive.give(other, chest.removeItemNoUpdate(slot)));
        }
    }

    @GameTest(template = "test_empty", batch = ALONE, timeoutTicks = LONG)
    public static void aHopperEmptiesTheChest(GameTestHelper helper) {
        each(helper, storm -> {
            BlockPos under = storm.chestAt.below();
            storm.level.setBlockAndUpdate(under, Blocks.HOPPER.defaultBlockState());
            storm.places.add((Container) storm.level.getBlockEntity(under));
        });
    }

    /** Both want the same torches, and lay the same gravel in the same chest. */
    @GameTest(template = "test_empty", batch = ALONE, timeoutTicks = LONG)
    public static void twoPlayersUseTheSameChest(GameTestHelper helper) {
        each(helper, storm -> {
            var other = Storm.join(helper);
            storm.others.add(other);
            storm.bind(other.player());
            other.player().getInventory().setItem(KEPT, storm.kinds.get("gravel").copyWithCount(7));
            storm.all.merge("gravel", 7, Integer::sum);
            TidyBook.get(other.player().level().getServer()).put(other.player().getUUID(), TidyBook.get(storm.player.level().getServer()).of(storm.player.getUUID()));
            WrightsGameTestsTidyRush.wear(other.player(), 5, 2);
            storm.now(other);
            storm.now(storm.guest);
        });
    }

    // ------------------------------------------------------------------ all of it, one after another

    /** Anything at any time, again and again, with everything done by itself too. */
    private static void anything(GameTestHelper helper, long seed) {
        Random random = new Random(seed);
        List<String> done = new ArrayList<>();
        Storm[] now = new Storm[1];
        boolean[] over = new boolean[1];
        int[] age = new int[1];
        ItemStack[] off = {ItemStack.EMPTY};
        helper.onEachTick(() -> {
            if (over[0]) {
                return;
            }
            boolean fine = false;
            try {
                if (now[0] == null) {
                    now[0] = new Storm(helper, new Moment(random.nextBoolean(), "seed " + seed));
                    var book = TidyBook.get(now[0].player.level().getServer());
                    book.put(now[0].player.getUUID(), book.of(now[0].player.getUUID()).with(Switch.AUTO_TIDY, true).with(Switch.AUTO_FILL, true));
                }
                Storm storm = now[0];
                storm.age = ++age[0];
                storm.keepLying();
                storm.tickPeople();
                if (age[0] < 4000 && random.nextInt(9) == 0) {
                    done.add(age[0] + " " + something(storm, random, off));
                }
                while (!storm.plans.isEmpty() && storm.plans.firstKey() <= age[0]) {
                    storm.plans.pollFirstEntry().getValue().forEach(Runnable::run);
                }
                storm.whole("After " + done.subList(Math.max(0, done.size() - 12), done.size()));
                if (age[0] == 4000) {
                    // All is as it should be again, and it ends by itself.
                    if (!storm.player.isAlive()) {
                        storm.respawn();
                    }
                    storm.player.setGameMode(GameType.SURVIVAL);
                    storm.player.closeContainer();
                    storm.home(storm.player);
                    var book = TidyBook.get(storm.player.level().getServer());
                    book.put(storm.player.getUUID(), book.of(storm.player.getUUID()).with(Switch.AUTO_TIDY, false).with(Switch.AUTO_FILL, false));
                    for (int slot = 0; slot < TidyRules.PLACES; slot++) {
                        if (storm.player.getInventory().getItem(slot).is(Items.DIRT)) {
                            storm.player.getInventory().setItem(slot, ItemStack.EMPTY);
                        }
                    }
                }
                if (age[0] > 4000 + MOST) {
                    storm.check(storm.idle(), "It never ends: " + WrightsGameTestsTidyRush.step(storm.player));
                    storm.kinds.forEach((kind, like) -> storm.check(WrightsGameTestsTidyRush.with(storm.player, like) == 0, kind + " waits for ever"));
                    storm.close();
                    over[0] = true;
                    helper.succeed();
                }
                fine = true;
            } finally {
                if (!fine) {
                    over[0] = true;
                    if (now[0] != null) {
                        now[0].close();
                    }
                }
            }
        });
    }

    private static String something(Storm storm, Random random, ItemStack[] off) {
        ServerPlayer player = storm.player;
        boolean near = player.isAlive() && player.level() == storm.level && player.distanceToSqr(Vec3.atCenterOf(storm.chestAt)) < 400;
        int what = random.nextInt(22);
        if (!player.isAlive()) {
            if (what < 11) {
                storm.respawn();
                return "respawns";
            }
            storm.rejoin();
            return "leaves dead";
        }
        switch (what) {
            case 0 -> {
                storm.rejoin();
                return "leaves";
            }
            case 1 -> {
                if (near && !player.isSpectator()) {
                    player.kill();
                    return "dies";
                }
            }
            case 2 -> {
                player.setGameMode(GameType.byId(random.nextInt(4)));
                return "mode " + player.gameMode.getGameModeForPlayer();
            }
            case 3 -> {
                if (near) {
                    toNether(storm);
                    return "nether";
                }
            }
            case 4 -> {
                if (near) {
                    far(storm);
                    return "far";
                }
            }
            case 5, 6, 7 -> {
                if (!near) {
                    storm.home(player);
                    return "home";
                }
            }
            case 8 -> {
                if (!storm.moment.placed()) {
                    ItemStack worn = Wrightports.worn(player);
                    WrightsGameTestsCarryFollow.wear(player, off[0]);
                    off[0] = worn;
                    return worn.isEmpty() ? "port on" : "port off";
                }
                if (storm.level.getBlockEntity(storm.helper.absolutePos(new BlockPos(0, 1, 0))) instanceof WrightportBlockEntity port) {
                    port.setSwarm(port.swarm().units().isEmpty() ? port.swarm().addUnit(new Loadout(3, 3, 3, 3), "") : Swarm.EMPTY);
                    return "wrights " + port.swarm().units().size();
                }
            }
            case 9 -> {
                if (storm.chest() == null) {
                    WrightsGameTestsStorage.barrel(storm.helper, CHEST);
                    return "chest back";
                }
                storm.level.destroyBlock(storm.chestAt, true);
                return "chest broken";
            }
            case 10 -> {
                fill(storm.chest());
                return "chest full";
            }
            case 11, 12 -> {
                Container chest = storm.chest();
                for (int slot = 0; chest != null && slot < chest.getContainerSize(); slot++) {
                    if (chest.getItem(slot).is(Items.DIRT)) {
                        chest.setItem(slot, ItemStack.EMPTY);
                    }
                }
                return "chest has room";
            }
            case 13 -> {
                fill(player);
                return "bag full";
            }
            case 14, 15 -> {
                for (int i = 0; i < 6; i++) {
                    swap(player, random.nextInt(TidyRules.PLACES), random.nextInt(TidyRules.PLACES));
                }
                for (int slot = 0; slot < TidyRules.PLACES; slot++) {
                    if (player.getInventory().getItem(slot).is(Items.DIRT) && random.nextBoolean()) {
                        player.getInventory().setItem(slot, ItemStack.EMPTY);
                    }
                }
                return "bag stirred";
            }
            case 16, 17 -> {
                storm.open(storm.guest);
                List<ItemStack> kinds = List.copyOf(storm.kinds.values());
                Place place = random.nextInt(4) == 0 ? Place.FREE : Place.keep(kinds.get(random.nextInt(kinds.size())), 1 + random.nextInt(20));
                storm.guest.send(new TidyPayloads.Set(random.nextInt(TidyRules.PLACES), place));
                player.closeContainer();
                return "picks " + place.mode();
            }
            case 18, 19 -> {
                storm.now(storm.guest);
                return "clicks";
            }
            case 20 -> {
                WrightsGameTestsTidyRush.reload(player);
                return "server falls";
            }
            default -> {
                storm.drones().forEach(Entity::discard);
                return "flyer gone";
            }
        }
        return "nothing";
    }

    @GameTest(template = "test_empty", batch = ALONE, timeoutTicks = LONG)
    public static void anythingAtAnyTime1(GameTestHelper helper) {
        anything(helper, 1);
    }

    @GameTest(template = "test_empty", batch = ALONE, timeoutTicks = LONG)
    public static void anythingAtAnyTime2(GameTestHelper helper) {
        anything(helper, 2);
    }

    @GameTest(template = "test_empty", batch = ALONE, timeoutTicks = LONG)
    public static void anythingAtAnyTime3(GameTestHelper helper) {
        anything(helper, 3);
    }

    @GameTest(template = "test_empty", batch = ALONE, timeoutTicks = LONG)
    public static void anythingAtAnyTime4(GameTestHelper helper) {
        anything(helper, 4);
    }

    @GameTest(template = "test_empty", batch = ALONE, timeoutTicks = LONG)
    public static void anythingAtAnyTime5(GameTestHelper helper) {
        anything(helper, 5);
    }

    @GameTest(template = "test_empty", batch = ALONE, timeoutTicks = LONG)
    public static void anythingAtAnyTime6(GameTestHelper helper) {
        anything(helper, 6);
    }

    @GameTest(template = "test_empty", batch = ALONE, timeoutTicks = LONG)
    public static void anythingAtAnyTime7(GameTestHelper helper) {
        anything(helper, 7);
    }

    @GameTest(template = "test_empty", batch = ALONE, timeoutTicks = LONG)
    public static void anythingAtAnyTime8(GameTestHelper helper) {
        anything(helper, 8);
    }

    @GameTest(template = "test_empty", batch = ALONE, timeoutTicks = LONG)
    public static void anythingAtAnyTime9(GameTestHelper helper) {
        anything(helper, 9);
    }

    @GameTest(template = "test_empty", batch = ALONE, timeoutTicks = LONG)
    public static void anythingAtAnyTime10(GameTestHelper helper) {
        anything(helper, 10);
    }

    @GameTest(template = "test_empty", batch = ALONE, timeoutTicks = LONG)
    public static void anythingAtAnyTime11(GameTestHelper helper) {
        anything(helper, 11);
    }

    @GameTest(template = "test_empty", batch = ALONE, timeoutTicks = LONG)
    public static void anythingAtAnyTime12(GameTestHelper helper) {
        anything(helper, 12);
    }
}
