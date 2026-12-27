package com.wrights.tidy;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.WrightsMod;
import com.wrights.drone.WrightportPlaces;
import com.wrights.logistics.OwnStorage;
import com.wrights.menu.PersonalHangarMenu;
import com.wrights.network.TidyPayloads;
import com.wrights.tidy.InventoryTidy.Result;
import com.wrights.tidy.InventoryTidy.Trouble;
import com.wrights.tidy.TidyRules.Place;

/**
 * The Tidy page of the Personal Wrightport on the server: what the player asks for there, and tidying by itself now and then.
 * Like everything else that goes between a port's wrights and the storage, it takes no energy.
 */
@EventBusSubscriber(modid = WrightsMod.MOD_ID)
public final class TidyPort {
    /** How often it is tidied by itself, in ticks. */
    static final int EVERY = 100;
    /** How many times something goes to or from the storage each of those times. */
    static final int STEPS = 9;
    /** So long it waits when something was in the way and the inventory is as it was. */
    static final int REST = 600;
    /** The least time between two clicks on the button, in ticks. */
    static final int CLICK = 5;

    private static final class Seen {
        /** Their inventory is open on their screen. The server is not told of that by the game. */
        private boolean looking;
        private int rested;
        private int until = Integer.MIN_VALUE;
        private int clicked = Integer.MIN_VALUE;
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
            tell(player, rules, false, InventoryTidy.look(player));
        }
    }

    /** Sets what one place is for. */
    public static void place(ServerPlayer player, int slot, Place place) {
        if (!may(player)) {
            return;
        }
        if (slot < 0 || slot >= TidyRules.PLACES || place.keeps() && large(player, place.item())) {
            ask(player, true);
            return;
        }
        TidyBook book = TidyBook.get(player.server);
        book.put(player.getUUID(), book.open(player).with(slot, place));
        seen(player).until = Integer.MIN_VALUE;
    }

    private static boolean large(ServerPlayer player, ItemStack item) {
        return !item.isComponentsPatchEmpty() && item.save(player.registryAccess()).sizeInBytes() > TidyRules.LARGEST;
    }

    public static void turn(ServerPlayer player, TidyRules.Switch which, boolean on) {
        if (may(player)) {
            TidyBook book = TidyBook.get(player.server);
            book.put(player.getUUID(), book.open(player).with(which, on));
            seen(player).until = Integer.MIN_VALUE;
        }
    }

    /** The button. */
    public static void now(ServerPlayer player) {
        Seen seen = seen(player);
        int tick = player.server.getTickCount();
        if (may(player) && (seen.clicked == Integer.MIN_VALUE || tick - seen.clicked >= CLICK)) {
            seen.clicked = tick;
            tell(player, false, true, InventoryTidy.run(player, TidyBook.get(player.server).open(player), Integer.MAX_VALUE));
        }
    }

    private static void tell(ServerPlayer player, boolean rules, boolean done, Result result) {
        PacketDistributor.sendToPlayer(player, new TidyPayloads.State(rules ? Optional.of(TidyBook.get(player.server).open(player)) : Optional.empty(), done, result, OwnStorage.of(player).uses()));
    }

    /** Their game says whether their inventory is open on their screen. */
    public static void looking(ServerPlayer player, boolean now) {
        seen(player).looking = now;
    }

    // ------------------------------------------------------------------ by itself

    @SubscribeEvent
    public static void onTick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && (player.tickCount + player.getId()) % EVERY == 0) {
            auto(player);
        }
    }

    /** Tidies a little, when the player wants that and nothing they do now can be disturbed. True when something moved. */
    public static boolean auto(ServerPlayer player) {
        TidyRules rules = TidyBook.get(player.server).of(player.getUUID());
        if (rules == null || !rules.auto() || !player.isAlive() || player.isSpectator() || player.isUsingItem()) {
            return false;
        }
        Seen seen = seen(player);
        if (seen.looking || player.containerMenu != player.inventoryMenu || !player.inventoryMenu.getCarried().isEmpty()
                || !InventoryTidy.wants(player.getInventory(), rules)) {
            return false;
        }
        int tick = player.server.getTickCount();
        int looks = looks(player);
        if (seen.until != Integer.MIN_VALUE && tick < seen.until && looks == seen.rested || WrightportPlaces.list(player).isEmpty()) {
            return false;
        }
        Result result = InventoryTidy.run(player, rules, STEPS);
        boolean moved = result.stored() + result.fetched() > 0;
        // The same again would come of it until the storage or the inventory has changed.
        seen.until = result.trouble() == Trouble.NONE || moved ? Integer.MIN_VALUE : tick + REST;
        seen.rested = looks;
        return moved;
    }

    /** Tells two states of an inventory and the ports around it apart, well enough to not try the same thing again. */
    private static int looks(ServerPlayer player) {
        int hash = player.getInventory().selected + 31 * OwnStorage.around(player);
        for (ItemStack stack : player.getInventory().items) {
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
