package com.wrights.logistics;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.annotation.Nullable;

import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;

import com.wrights.WrightsConfig;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.crew.CrewBook;
import com.wrights.crew.CrewChoice;
import com.wrights.crew.JobType;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightHomes;

/**
 * Chests that have work waiting and nobody doing it, and why. Worked out when the index looks at a chest, which it
 * does in turn and when a player closes one, so no tick goes over all chests for it. Nothing is saved: after a
 * restart it is found again within a round of the index.
 */
public final class StorageWaits {
    /** @param item the item the sentence names, for {@link WaitReason#namesItem}, else null */
    public record Wait(WaitReason reason, @Nullable Item item) {
    }

    /** The most a player is sent at a time. */
    public static final int MAX_SENT = 64;
    /** How many kinds in a chest are asked about, so a chest full of odd things costs no more than a tidy one. */
    private static final int MAX_KINDS = 8;
    private static final Map<GlobalPos, Long> SINCE = new HashMap<>();
    private static final Map<GlobalPos, Wait> WAITS = new HashMap<>();

    private StorageWaits() {
    }

    public static void reset() {
        SINCE.clear();
        WAITS.clear();
    }

    /** Why the chest waits, or null when it does not, or not for long enough to say. */
    @Nullable
    public static Wait of(GlobalPos chest) {
        return WAITS.get(chest);
    }

    /** The player's own waiting chests in their dimension. */
    public static Map<GlobalPos, Wait> of(ServerPlayer player) {
        Map<GlobalPos, Wait> own = new java.util.LinkedHashMap<>();
        if (WAITS.isEmpty()) {
            return own;
        }
        StorageLedger ledger = StorageLedger.get(player.server);
        for (GlobalPos pos : List.copyOf(WAITS.keySet())) {
            ChestTag tag = ledger.tag(pos);
            if (tag == null) {
                forget(pos);
            } else if (own.size() < MAX_SENT && tag.ownedBy(player.getUUID()) && pos.dimension().equals(player.level().dimension())) {
                own.put(pos, WAITS.get(pos));
            }
        }
        return own;
    }

    /** Forgets every chest that has no tag any more. */
    static void retain(Set<GlobalPos> tagged) {
        SINCE.keySet().retainAll(tagged);
        WAITS.keySet().retainAll(tagged);
    }

    static void forget(GlobalPos chest) {
        SINCE.remove(chest);
        WAITS.remove(chest);
    }

    /** The index has looked at this chest. */
    static void note(MinecraftServer server, StorageLedger ledger, ServerLevel level, ChestTag chest, StorageIndex.Entry entry) {
        GlobalPos pos = chest.pos();
        if (!WrightsConfig.chestSorting() || !work(ledger, chest, entry) || moving(ledger, pos)) {
            forget(pos);
            return;
        }
        long now = level.getGameTime();
        long waited = now - SINCE.computeIfAbsent(pos, at -> now);
        Wait wait = waited < WaitReason.SHORT_WAIT ? null : why(server, ledger, level, chest, entry, waited);
        if (wait == null) {
            WAITS.remove(pos);
        } else {
            WAITS.put(pos, wait);
        }
    }

    /** A Dump chest that holds something, or a Request chest that is short of something. */
    private static boolean work(StorageLedger ledger, ChestTag chest, StorageIndex.Entry entry) {
        return switch (chest.role()) {
            case DUMP -> !entry.counts().isEmpty();
            case REQUEST -> !shortOf(ledger, chest, entry).isEmpty();
            default -> false;
        };
    }

    /** The most of one kind that waits to be carried from or to this chest. */
    private static int waiting(StorageLedger ledger, ChestTag chest, StorageIndex.Entry entry) {
        int most = 1;
        if (chest.role() == ChestRole.REQUEST) {
            for (Item item : shortOf(ledger, chest, entry)) {
                most = Math.max(most, chest.filter().wanted(BuiltInRegistries.ITEM.getKey(item)) - entry.count(item));
            }
            return most;
        }
        for (int count : entry.counts().values()) {
            most = Math.max(most, count);
        }
        return most;
    }

    private static List<Item> shortOf(StorageLedger ledger, ChestTag chest, StorageIndex.Entry entry) {
        List<Item> lacking = new ArrayList<>();
        for (Map.Entry<ResourceLocation, Integer> line : chest.filter().wanted().entrySet()) {
            Item item = BuiltInRegistries.ITEM.get(line.getKey());
            if (line.getValue() - entry.count(item) - Reservation.incoming(ledger.trips(), chest.pos(), item) > 0) {
                lacking.add(item);
            }
        }
        return lacking;
    }

    private static boolean moving(StorageLedger ledger, GlobalPos chest) {
        for (HaulTrip trip : ledger.trips()) {
            if (trip.source().equals(chest) || trip.target().equals(chest)) {
                return true;
            }
        }
        return false;
    }

    @Nullable
    private static Wait why(MinecraftServer server, StorageLedger ledger, ServerLevel level, ChestTag chest, StorageIndex.Entry entry, long waited) {
        GlobalPos home = chest.port();
        if (home == null) {
            boolean covered = WrightHomes.closestPort(level, chest.pos().pos(), chest.owner(), true) != null;
            return new Wait(covered ? WaitReason.NOT_JOINED : WaitReason.NO_PORT, null);
        }
        ServerLevel there = server.getLevel(home.dimension());
        if (there == null || !there.isLoaded(home.pos())) {
            // The port is in a chunk that is not loaded: nothing can be said of it.
            return null;
        }
        if (!(there.getBlockEntity(home.pos()) instanceof WrightportBlockEntity port)) {
            return new Wait(WaitReason.NO_PORT, null);
        }
        CrewChoice choice = port.owner() == null ? CrewChoice.EVERYONE : CrewBook.get(server).choice(port.owner(), JobType.HAUL);
        int wrights = 0;
        int carry = 0;
        for (Swarm.Unit unit : port.swarm().units()) {
            if (unit.parts().complete()) {
                wrights++;
                carry = choice.allows(unit.id()) ? Math.max(carry, WrightsConfig.haulCarry(unit.fabricator())) : carry;
            }
        }
        boolean allowed = carry > 0;
        // Power for the load that waits, not for one item: a port that can nearly pay sends nobody either.
        boolean power = port.energyStorage().canPay(WrightsConfig.haulEnergy(Math.min(carry, waiting(ledger, chest, entry))));
        // Asked only when the simpler causes are ruled out: it reads the net.
        boolean simple = allowed && power && entry.reachable();
        Item lacking = simple ? noPlace(ledger, there, chest, entry) : null;
        boolean askable = simple && lacking == null;
        boolean idle = !askable || !HaulDispatch.get().carriers(server, ledger, there, port).isEmpty();
        WaitReason reason = WaitReason.pick(true, true, wrights, allowed, power, entry.reachable(), lacking == null, chest.role() == ChestRole.REQUEST, idle, waited);
        return reason == null ? null : new Wait(reason, reason.namesItem() ? lacking : null);
    }

    /** The first item nothing can be done with, when nothing can be done with any: no chest takes it, or none holds it. Else null. */
    @Nullable
    private static Item noPlace(StorageLedger ledger, ServerLevel level, ChestTag chest, StorageIndex.Entry entry) {
        StorageNet net = HaulDispatch.netOf(ledger, chest.port());
        Item first = null;
        int asked = 0;
        if (chest.role() == ChestRole.REQUEST) {
            for (Item item : shortOf(ledger, chest, entry)) {
                if (asked++ >= MAX_KINDS || HaulPlanner.source(level, net, ledger.trips(), chest, item) != null) {
                    return null;
                }
                first = first == null ? item : first;
            }
            return first;
        }
        for (Item item : entry.counts().keySet()) {
            if (asked++ >= MAX_KINDS || HaulPlanner.target(ledger, level, net, item, Set.of(chest.pos()), chest.pos()) != null
                    || HaulPlanner.stored(ledger, level, net, chest.pos(), item) || MachineFeed.wanted(ledger, level, net, item)) {
                return null;
            }
            first = first == null ? item : first;
        }
        return first;
    }
}
