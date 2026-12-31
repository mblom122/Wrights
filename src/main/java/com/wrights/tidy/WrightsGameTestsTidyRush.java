package com.wrights.tidy;

import java.util.List;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import top.theillusivec4.curios.api.CuriosApi;

import com.wrights.WrightsConfig;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.drone.Loadout;
import com.wrights.drone.PortMoves;
import com.wrights.drone.Swarm;
import com.wrights.drone.Wrightports;
import com.wrights.item.ModItems;
import com.wrights.logistics.OwnStorage;
import com.wrights.platform.Nbt;
import com.wrights.platform.Players;
import com.wrights.tidy.InventoryTidy.Plan;
import com.wrights.tidy.InventoryTidy.Result;
import com.wrights.tidy.InventoryTidy.Stay;
import com.wrights.tidy.InventoryTidy.Trouble;
import com.wrights.tidy.InventoryTidy.Wish;

/** For tests: what the wrights do when they tidy, without the time it takes to fly, and a look at what they hold. Not a test itself, and not in the released mod. */
public final class WrightsGameTestsTidyRush {
    private WrightsGameTestsTidyRush() {
    }

    // ------------------------------------------------------------------ the rules alone

    /** Does all of it as one wright that can carry anything would. */
    public static Result run(ServerPlayer player, TidyRules rules) {
        return run(player, rules, Wish.ALL);
    }

    public static Result pick(ServerPlayer player, TidyRules rules, int slot) {
        Result result = run(player, rules, Wish.NOTHING.pick(slot));
        return result.trouble() == Trouble.NONE || !result.stays().isEmpty() ? result
                : new Result(result.stored(), result.fetched(), result.trouble(), result.about(), result.went(), List.of(new Stay(slot, result.trouble())));
    }

    private static Result run(ServerPlayer player, TidyRules rules, Wish wish) {
        TidyReport report = new TidyReport();
        OwnStorage storage = OwnStorage.of(player);
        Trouble whole = InventoryTidy.whole(storage);
        report.whole(whole);
        if (whole == Trouble.NONE) {
            InventoryTidy.gather(player, rules, wish);
            Plan plan = InventoryTidy.plan(player, rules, wish, Integer.MAX_VALUE, storage, List.of(), report);
            TidyTrip trip = new TidyTrip(player.getUUID(), UUID.randomUUID(), null, player.level().dimension(), true).load(plan);
            finish(player, rules, trip, report);
        }
        return report.result();
    }

    private static void finish(ServerPlayer player, TidyRules rules, TidyTrip trip, TidyReport report) {
        TidyWork work = new TidyWork(player, rules, trip, report, stack -> TidyTrips.get(player.level().getServer()).keep(player.getUUID(), stack));
        for (int i = 0; trip.step() != TidyTrip.Step.DONE; i++) {
            if (i > 1000) {
                throw new IllegalStateException("It never ends: " + trip.step());
            }
            switch (trip.step()) {
                case TAKE -> work.take();
                case HAND -> work.hand();
                default -> {
                    work.stop();
                    work.arrive();
                }
            }
        }
    }

    // ------------------------------------------------------------------ the real flights

    /** Ends the flights that are on their way as if they had come there, with every load they would go on to. */
    public static void land(ServerPlayer player) {
        TidyTrips book = TidyTrips.get(player.level().getServer());
        for (TidyTrip trip : book.of(player.getUUID())) {
            Plan next;
            do {
                finish(player, TidyBook.get(player.level().getServer()).open(player), trip, TidyPort.report(player, trip.asked));
                next = TidyPort.next(player, trip, carry(player, trip));
                if (next != null) {
                    trip.load(next);
                }
            } while (next != null && !next.isEmpty());
            book.remove(trip);
            TidyPort.over(player, trip);
        }
    }

    private static int carry(ServerPlayer player, TidyTrip trip) {
        WrightportBlockEntity port = trip.home == null ? null : PortMoves.port(Players.level(player), trip.owner, trip.home);
        Swarm swarm = port == null ? Wrightports.swarm(player) : port.swarm();
        return swarm.units().stream().filter(unit -> unit.id().equals(trip.unit)).mapToInt(unit -> WrightsConfig.haulCarry(unit.fabricator())).findFirst().orElse(1);
    }

    /** Puts a Personal Wrightport with so many wrights of that tier on the player's back. With none the port is taken off. */
    public static void wear(ServerPlayer player, int tier, int wrights) {
        ItemStack port = wrights == 0 ? ItemStack.EMPTY : new ItemStack(ModItems.PERSONAL_WRIGHTPORT.get());
        Swarm swarm = Swarm.EMPTY;
        for (int i = 0; i < wrights; i++) {
            swarm = swarm.addUnit(new Loadout(tier, tier, tier, tier), "");
        }
        if (wrights > 0) {
            Swarm.write(port, swarm);
        }
        CuriosApi.getCuriosInventory(player).orElseThrow().setEquippedCurio(Wrightports.SLOT, 0, port);
    }

    public static int trips(ServerPlayer player) {
        return TidyTrips.get(player.level().getServer()).of(player.getUUID()).size();
    }

    /** The placed port the first of the wrights came from, or null for the worn one. */
    public static BlockPos home(ServerPlayer player) {
        return TidyTrips.get(player.level().getServer()).of(player.getUUID()).getFirst().home;
    }

    /** How many of that item the wrights hold now. */
    public static int held(ServerPlayer player, Item item) {
        return TidyTrips.get(player.level().getServer()).of(player.getUUID()).stream().flatMap(trip -> java.util.stream.Stream.of(trip.away, trip.got, trip.back)).flatMap(List::stream)
                .filter(load -> load.stack().is(item)).mapToInt(load -> load.stack().getCount()).sum();
    }

    /** The same for what waits until the player has room. */
    public static int piled(ServerPlayer player, Item item) {
        return TidyTrips.get(player.level().getServer()).pile(player.getUUID()).stream().filter(stack -> stack.is(item)).mapToInt(ItemStack::getCount).sum();
    }

    /** Lays this on the player's pile. */
    public static void pile(ServerPlayer player, ItemStack stack) {
        TidyTrips.get(player.level().getServer()).keep(player.getUUID(), stack);
    }

    public static List<TidyPort.Way> ways(ServerPlayer player) {
        return TidyPort.ways(player);
    }

    public static TidyWait waits(ServerPlayer player) {
        return TidyCrew.of(player, false).why();
    }

    /** What came of what the player asked for last. */
    public static Result told(ServerPlayer player) {
        return TidyPort.report(player, true).result();
    }

    /** Writes the flights and piles of the world down and reads them again. True when what comes back is the same. */
    public static boolean savedWhole(ServerPlayer player) {
        var registries = player.registryAccess();
        CompoundTag saved = TidyTrips.get(player.level().getServer()).save(new CompoundTag(), registries);
        return !Nbt.getList(saved, "trips", 10).isEmpty() && saved.equals(TidyTrips.load(saved.copy(), registries).save(new CompoundTag(), registries));
    }

    /** What the first of the player's wrights does next, or an empty text when none is out. */
    public static String step(ServerPlayer player) {
        List<TidyTrip> trips = TidyTrips.get(player.level().getServer()).of(player.getUUID());
        return trips.isEmpty() ? "" : trips.getFirst().step().name();
    }

    /** How many of exactly this the wrights hold or the player's pile has. */
    public static int with(ServerPlayer player, ItemStack like) {
        TidyTrips book = TidyTrips.get(player.level().getServer());
        return java.util.stream.Stream.concat(book.of(player.getUUID()).stream().flatMap(trip -> java.util.stream.Stream.of(trip.away, trip.got, trip.back)).flatMap(List::stream).map(TidyTrip.Load::stack),
                book.pile(player.getUUID()).stream()).filter(stack -> ItemStack.isSameItemSameComponents(stack, like)).mapToInt(ItemStack::getCount).sum();
    }

    /** The world's book of flights as it is after the server went down now and came up again. */
    public static void reload(ServerPlayer player) {
        var registries = player.registryAccess();
        TidyTrips back = TidyTrips.load(TidyTrips.get(player.level().getServer()).save(new CompoundTag(), registries), registries);
        back.setDirty();
        player.level().getServer().overworld().getDataStorage().set(TidyTrips.DATA_ID, back);
    }

    /** What happens to this player's flights when the server is stopped. */
    public static void stop(ServerPlayer player) {
        TidyFleet.settleAll(player);
    }
}
