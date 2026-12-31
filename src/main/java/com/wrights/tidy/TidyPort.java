package com.wrights.tidy;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.WrightsMod;
import com.wrights.drone.WrightportPlaces;
import com.wrights.logistics.OwnStorage;
import com.wrights.menu.PersonalHangarMenu;
import com.wrights.network.TidyPayloads;
import com.wrights.platform.Players;
import com.wrights.platform.Stacks;
import com.wrights.tidy.InventoryTidy.Result;
import com.wrights.tidy.InventoryTidy.Plan;
import com.wrights.tidy.InventoryTidy.Trouble;
import com.wrights.tidy.InventoryTidy.Wish;
import com.wrights.tidy.TidyRules.Place;

/**
 * The Tidy page of the Personal Wrightport on the server: what the player asks for there, and tidying by itself now and then.
 * The wrights do it: see {@link TidyFleet}. It takes no energy.
 */
@EventBusSubscriber(modid = WrightsMod.MOD_ID)
public final class TidyPort {
    /**
     * Something that is on its way.
     *
     * @param slot the place it leaves, or the one it is for
     * @param out  to the storage, else to the player
     */
    public record Way(int slot, ItemStack item, boolean out) {
    }

    /** How often it is tidied and filled by itself, in ticks. */
    static final int EVERY = 40;
    /** How often a wright is looked for while the player waits for one, in ticks. */
    static final int AGAIN = 10;
    /** So long it waits when something was in the way and the inventory is as it was. Short, as nothing tells when the storage gets more. */
    static final int REST = 100;
    /** The same when a wright has flown there in vain. */
    static final int VAIN = 600;
    /** The most things on their way that are told of. */
    private static final int MOST_WAYS = 72;
    /** The least time between two clicks on the button, in ticks. */
    static final int CLICK = 5;

    private static final class Seen {
        /** Their inventory is open on their screen. The server is not told of that by the game. */
        private boolean looking;
        private int rested;
        private int until = Integer.MIN_VALUE;
        private int clicked = Integer.MIN_VALUE;
        /** What they asked for that no wright has taken on yet. */
        private Wish wish = Wish.NOTHING;
        /** What has come of what they asked for, or null before they ask. */
        @Nullable
        private TidyReport report;
        /** The same for what is done by itself. */
        private TidyReport own = new TidyReport();
        /** Why what should be done waits. */
        private TidyWait wait = TidyWait.NONE;
    }

    private static final Map<UUID, Seen> SEEN = new HashMap<>();

    private TidyPort() {
    }

    private static Seen seen(ServerPlayer player) {
        return SEEN.computeIfAbsent(player.getUUID(), id -> new Seen());
    }

    // ------------------------------------------------------------------ what the page asks

    /** Only from the open screen of a port they carry. */
    private static boolean may(ServerPlayer player) {
        return player.isAlive() && !player.isSpectator() && player.containerMenu instanceof PersonalHangarMenu menu && menu.stillValid(player);
    }

    /** @param rules send how the places are kept too, and make that when there is none yet */
    public static void ask(ServerPlayer player, boolean rules) {
        if (may(player)) {
            Seen seen = seen(player);
            if (rules && seen.wish.isEmpty() && TidyTrips.get(player.level().getServer()).of(player.getUUID()).stream().noneMatch(trip -> trip.asked)) {
                // The page was opened anew, and what came of the last time is old.
                seen.report = null;
            }
            tell(player, rules, false, InventoryTidy.look(player));
        }
    }

    /** Sets what one place is for. When it is to keep another item than before, the place is cleared and filled at once. */
    public static void place(ServerPlayer player, int slot, Place place) {
        if (!may(player)) {
            return;
        }
        if (slot < 0 || slot >= TidyRules.PLACES || place.keeps() && large(player, place.item())) {
            ask(player, true);
            return;
        }
        TidyBook book = TidyBook.get(player.level().getServer());
        TidyRules before = book.open(player);
        TidyRules rules = before.with(slot, place);
        book.put(player.getUUID(), rules);
        seen(player).until = Integer.MIN_VALUE;
        ItemStack there = Players.items(player.getInventory()).get(slot);
        if (place.keeps() && !before.place(slot).keeps(place.item()) && (!place.keeps(there) || there.getCount() < place.count())) {
            wish(player, seen(player).wish.pick(slot));
        }
    }

    /** Sends wrights for it, or lets it wait for one. */
    private static void wish(ServerPlayer player, Wish wish) {
        Seen seen = seen(player);
        if (seen.report == null || seen.wish.isEmpty() && TidyTrips.get(player.level().getServer()).of(player.getUUID()).stream().noneMatch(trip -> trip.asked)) {
            seen.report = new TidyReport();
        }
        wish.picks().stream().filter(slot -> !seen.wish.picks().contains(slot)).forEach(seen.report::again);
        seen.wish = wish;
        send(player, seen);
        tell(player, false, true, seen.report.result());
    }

    private static void send(ServerPlayer player, Seen seen) {
        TidyFleet.Sent sent = TidyFleet.send(player, seen.wish, true, seen.report);
        seen.wait = sent.why();
        if (!sent.more() || sent.why() == TidyWait.NO_WRIGHT) {
            // It waits for a wright that is out, but not for one that does not exist.
            seen.wish = Wish.NOTHING;
        }
    }

    private static boolean large(ServerPlayer player, ItemStack item) {
        return !item.isComponentsPatchEmpty() && Stacks.save(item, player.registryAccess()).sizeInBytes() > TidyRules.LARGEST;
    }

    public static void turn(ServerPlayer player, TidyRules.Switch which, boolean on) {
        if (may(player)) {
            TidyBook book = TidyBook.get(player.level().getServer());
            book.put(player.getUUID(), book.open(player).with(which, on));
            seen(player).until = Integer.MIN_VALUE;
        }
    }

    /** The button. */
    public static void now(ServerPlayer player) {
        Seen seen = seen(player);
        int tick = player.level().getServer().getTickCount();
        if (may(player) && (seen.clicked == Integer.MIN_VALUE || tick - seen.clicked >= CLICK)) {
            seen.clicked = tick;
            seen.until = Integer.MIN_VALUE;
            // A click tries again what did not work out before.
            seen.report = null;
            wish(player, seen.wish.all());
        }
    }

    private static void tell(ServerPlayer player, boolean rules, boolean done, Result result) {
        TidyWait wait = TidyCrew.of(player, false).why();
        TidyWait last = seen(player).wait;
        PacketDistributor.sendToPlayer(player, new TidyPayloads.State(rules ? Optional.of(TidyBook.get(player.level().getServer()).open(player)) : Optional.empty(), done, result, OwnStorage.of(player).uses(),
                ways(player), wait == TidyWait.NO_WRIGHT ? wait : last == TidyWait.NONE || wait == TidyWait.NONE ? TidyWait.NONE : wait,
                TidyTrips.get(player.level().getServer()).pile(player.getUUID()).stream().mapToInt(ItemStack::getCount).sum()));
    }

    /** What the wrights are out with, or on their way to get. */
    static List<Way> ways(ServerPlayer player) {
        List<Way> ways = new ArrayList<>();
        for (TidyTrip trip : TidyTrips.get(player.level().getServer()).of(player.getUUID())) {
            for (var loads : List.of(trip.takes, trip.away)) {
                loads.forEach(load -> ways.add(new Way(load.slot(), load.stack().copy(), true)));
            }
            for (var loads : List.of(trip.brings, trip.got, trip.back)) {
                loads.forEach(load -> ways.add(new Way(load.slot(), load.stack().copy(), false)));
            }
        }
        return ways.size() <= MOST_WAYS ? ways : ways.subList(0, MOST_WAYS);
    }

    // ------------------------------------------------------------------ what the wrights ask

    static TidyReport report(ServerPlayer player, boolean asked) {
        Seen seen = seen(player);
        if (asked && seen.report == null) {
            seen.report = new TidyReport();
        }
        return asked ? seen.report : seen.own;
    }

    /** Something has come further. The page shows it when it is open. */
    static void changed(ServerPlayer player) {
        if (!player.hasDisconnected() && may(player)) {
            TidyReport report = seen(player).report;
            tell(player, false, report != null, report == null ? InventoryTidy.look(player) : report.result());
        }
    }

    /** The player has something open, or has something on their pointer. Nothing is taken from them by itself then. */
    static boolean occupied(ServerPlayer player) {
        return seen(player).looking || player.containerMenu != player.inventoryMenu || !player.inventoryMenu.getCarried().isEmpty() || player.isUsingItem();
    }

    /** The next load for a wright that is done with one, or null when it can go home. */
    @Nullable
    static Plan next(ServerPlayer player, TidyTrip trip, int carry) {
        Seen seen = seen(player);
        TidyRules rules = TidyBook.get(player.level().getServer()).open(player);
        Wish wish = trip.asked ? seen.wish : rules.autoTidy() || rules.autoFill() ? new Wish(rules.autoTidy(), rules.autoFill(), java.util.Set.of()) : Wish.NOTHING;
        TidyReport report = report(player, trip.asked);
        OwnStorage storage = wish.isEmpty() || !trip.asked && occupied(player) ? null : OwnStorage.of(player);
        if (storage == null || InventoryTidy.whole(storage) != Trouble.NONE) {
            return null;
        }
        InventoryTidy.gather(player, rules, wish);
        Plan plan = InventoryTidy.plan(player, rules, wish, carry, storage, TidyTrips.get(player.level().getServer()).of(player.getUUID()), report);
        if (trip.asked && !plan.more()) {
            seen.wish = Wish.NOTHING;
            seen.wait = TidyWait.NONE;
        }
        return plan;
    }

    /** One has done its work. */
    static void over(ServerPlayer player, TidyTrip trip) {
        Seen seen = seen(player);
        if (!trip.asked) {
            seen.until = seen.own.gaveUp() ? player.level().getServer().getTickCount() + VAIN : Integer.MIN_VALUE;
            seen.rested = looks(player);
        }
    }

    /** Looks again for a wright for what waits. */
    private static void again(ServerPlayer player) {
        Seen seen = SEEN.get(player.getUUID());
        if (seen == null || seen.wish.isEmpty()) {
            return;
        }
        if (!player.isAlive() || player.isSpectator()) {
            seen.wish = Wish.NOTHING;
            return;
        }
        TidyWait why = TidyCrew.of(player, false).why();
        if (why == TidyWait.NONE || why == TidyWait.NO_WRIGHT) {
            seen.wait = why;
            if (why == TidyWait.NONE) {
                send(player, seen);
            } else {
                seen.wish = Wish.NOTHING;
            }
            changed(player);
        } else if (why != seen.wait) {
            seen.wait = why;
            changed(player);
        }
    }

    /** Their game says whether their inventory is open on their screen. */
    public static void looking(ServerPlayer player, boolean now) {
        seen(player).looking = now;
    }

    // ------------------------------------------------------------------ by itself

    @SubscribeEvent
    public static void onTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        int tick = player.tickCount + player.getId();
        if (tick % AGAIN == 0) {
            again(player);
        }
        if (tick % EVERY == 0) {
            TidyFleet.unload(player);
            auto(player);
        }
    }

    /** The player may have put something in a chest, so it is worth another try. */
    @SubscribeEvent
    public static void onClose(PlayerContainerEvent.Close event) {
        Seen seen = SEEN.get(event.getEntity().getUUID());
        if (seen != null && event.getEntity() instanceof ServerPlayer) {
            seen.until = Integer.MIN_VALUE;
        }
    }

    /** Sends one wright, when the player wants that and nothing they do now can be disturbed. True when one went. */
    public static boolean auto(ServerPlayer player) {
        TidyRules rules = TidyBook.get(player.level().getServer()).of(player.getUUID());
        if (rules == null || !rules.autoTidy() && !rules.autoFill() || !player.isAlive() || player.isSpectator()) {
            return false;
        }
        Seen seen = seen(player);
        // One at a time: it goes on until there is nothing more to do.
        if (occupied(player) || !InventoryTidy.wants(player.getInventory(), rules, rules.autoTidy(), rules.autoFill()) || !TidyTrips.get(player.level().getServer()).of(player.getUUID()).isEmpty()) {
            return false;
        }
        int tick = player.level().getServer().getTickCount();
        int looks = looks(player);
        if (seen.until != Integer.MIN_VALUE && tick < seen.until && looks == seen.rested || WrightportPlaces.list(player).isEmpty()) {
            return false;
        }
        seen.own = new TidyReport();
        TidyFleet.Sent sent = TidyFleet.send(player, new Wish(rules.autoTidy(), rules.autoFill(), java.util.Set.of()), false, seen.own);
        if (seen.wish.isEmpty()) {
            seen.wait = sent.why();
        }
        if (sent.launched() == 0) {
            // The same again would come of it until the storage, the wrights or the inventory have changed.
            seen.until = tick + REST;
            seen.rested = looks(player);
        }
        return sent.launched() > 0;
    }

    /** Tells two states of an inventory and the ports around it apart, well enough to not try the same thing again. */
    private static int looks(ServerPlayer player) {
        int hash = Players.slot(player.getInventory()) + 31 * OwnStorage.around(player);
        for (ItemStack stack : Players.items(player.getInventory())) {
            hash = hash * 31 + (stack.isEmpty() ? 0 : System.identityHashCode(stack.getItem()) * 67 + stack.getCount());
        }
        return hash;
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        SEEN.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent event) {
        SEEN.clear();
    }
}
