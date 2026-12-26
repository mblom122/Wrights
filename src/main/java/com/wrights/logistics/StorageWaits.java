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
import com.wrights.crew.CrewChoice;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightHomes;

/**
 * Chests that have work waiting and nobody doing it, and why. Worked out when the index looks at a chest, which it
 * does in turn and when a player closes one, so no tick goes over all chests for it. Nothing is saved: after a
 * restart it is found again within a round of the index.
 */
public final class StorageWaits {
    /**
     * @param item    the item the sentence names, for {@link WaitReason#namesItem}, else null
     * @param minutes in how many minutes wrights try again, begun ones counted, for {@link WaitReason#namesTime}, else 0
     */
    public record Wait(WaitReason reason, @Nullable Item item, int minutes) {
        Wait(WaitReason reason, @Nullable Item item) {
            this(reason, item, 0);
        }

        static Wait until(WaitReason reason, long ticks) {
            return new Wait(reason, null, (int) Math.max(1L, (ticks + MINUTE - 1L) / MINUTE));
        }
    }

    private static final long MINUTE = 1200L;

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
        if (there == null) {
            return null;
        }
        if (there.isLoaded(home.pos()) && !(there.getBlockEntity(home.pos()) instanceof WrightportBlockEntity)) {
            return new Wait(WaitReason.NO_PORT, null);
        }
        // Any port that shares the chest may send a wright.
        List<List<GlobalPos>> teams = SharedNets.serving(server, ledger, chest);
        if (teams.isEmpty()) {
            return new Wait(WaitReason.NOT_USED, null);
        }
        boolean loaded = false;
        int wrights = 0;
        boolean allowed = false;
        boolean leaves = false;
        boolean power = false;
        List<WrightportBlockEntity> ports = new ArrayList<>();
        List<WrightportBlockEntity> able = new ArrayList<>();
        List<List<GlobalPos>> awake = new ArrayList<>();
        int most = waiting(ledger, chest, entry);
        for (List<GlobalPos> team : teams) {
            boolean sends = false;
            for (GlobalPos at : team) {
                if (!there.isLoaded(at.pos()) || !(there.getBlockEntity(at.pos()) instanceof WrightportBlockEntity port)) {
                    continue;
                }
                loaded = true;
                ports.add(port);
                CrewChoice choice = HaulPlanner.going(server, port);
                int carry = 0;
                for (Swarm.Unit unit : port.swarm().units()) {
                    if (unit.parts().complete()) {
                        wrights++;
                        carry = choice.allows(unit.id()) ? Math.max(carry, WrightsConfig.haulCarry(unit.fabricator())) : carry;
                    }
                }
                if (carry <= 0) {
                    continue;
                }
                allowed = true;
                if (!WrightHomes.canLaunch(there, at.pos())) {
                    continue;
                }
                leaves = true;
                // Power for the load that waits, not for one item: a port that can nearly pay sends nobody either.
                if (port.energyStorage().canPay(WrightsConfig.haulEnergy(Math.min(carry, most)))) {
                    power = true;
                    sends = true;
                    able.add(port);
                }
            }
            if (sends) {
                awake.add(team);
            }
        }
        if (!loaded) {
            // The ports are in chunks that are not loaded: nothing can be said of it.
            return null;
        }
        if (allowed && !leaves) {
            return new Wait(WaitReason.PORT_BLOCKED, null);
        }
        // Asked only when the simpler causes are ruled out: it reads the net.
        Wait stuck = null;
        if (power && entry.reachable()) {
            for (List<GlobalPos> team : awake) {
                stuck = stuck(ledger, there, chest, entry, PortStorage.hauls(server, ledger, team.getFirst()));
                if (stuck == null) {
                    break;
                }
            }
        }
        if (stuck != null && stuck.reason().namesTime()) {
            return stuck;
        }
        boolean askable = power && entry.reachable() && stuck == null;
        boolean idle = !askable || able.stream().anyMatch(port -> !HaulPlanner.idleWrights(server, ledger, there, port).isEmpty());
        WaitReason reason = WaitReason.pick(true, true, wrights, allowed, power, entry.reachable(), stuck == null, chest.role() == ChestRole.REQUEST, idle, waited);
        if ((reason == WaitReason.NOT_ALLOWED || reason == WaitReason.BUSY) && ports.stream().anyMatch(port -> HaulPlanner.freeAreSetToOther(server, ledger, there, port))) {
            reason = WaitReason.OTHER_WORK;
        }
        if (reason != null && reason.namesItem()) {
            return new Wait(stuck.reason(), stuck.item());
        }
        return reason == null ? null : new Wait(reason, null);
    }

    /**
     * Why nothing can be done with any of the items that wait, or null when something can be done with one. A chest
     * that took nothing a moment ago comes first, then a rest between the chest and the digital storage: both pass
     * by themselves. Else the first item that no chest takes, or that none holds, is named.
     */
    @Nullable
    private static Wait stuck(StorageLedger ledger, ServerLevel level, ChestTag chest, StorageIndex.Entry entry, StorageNet net) {
        boolean request = chest.role() == ChestRole.REQUEST;
        HaulRound round = new HaulRound(ledger, level, net);
        DigitalStore.Spot digital = round.digital();
        long rest = digital == null ? 0L : DigitalSeen.restLeft(chest.pos(), digital.pos(), level.getGameTime());
        long refused = request ? HaulPlanner.refusedLeft(level, chest.pos()) : 0L;
        if (refused > 0L) {
            return Wait.until(WaitReason.REFUSED, refused);
        }
        boolean rests = false;
        Item first = null;
        Item away = null;
        int asked = 0;
        for (Item item : request ? shortOf(ledger, chest, entry) : entry.counts().keySet()) {
            if (asked++ >= MAX_KINDS) {
                return null;
            }
            if (request) {
                if (round.source(chest, item) != null) {
                    return null;
                }
                long there = digital == null ? 0L : digital.count(item) - round.book.taken(digital.pos(), item);
                if (there > 0L && rest > 0L) {
                    rests = true;
                } else if (there > 0L && HaulPlanner.refusing(level, digital.pos())) {
                    refused = Math.max(refused, HaulPlanner.refusedLeft(level, digital.pos()));
                } else if (there > 0L && there > round.read(item)) {
                    return null;
                }
            } else {
                Set<GlobalPos> own = Set.of(chest.pos());
                if (round.target(item, own, chest.pos(), chest.pos(), false) != null || MachineFeed.wanted(round, item)) {
                    return null;
                }
                HaulPlanner.Target later = round.target(item, own, chest.pos(), chest.pos(), true);
                if (later != null) {
                    refused = Math.max(refused, HaulPlanner.refusedLeft(level, later.chest().pos()));
                } else if (round.stored(chest.pos(), item)) {
                    if (rest <= 0L) {
                        // The network reads the chest: the items are stored where they lie.
                        return null;
                    }
                    rests = true;
                }
            }
            first = first == null ? item : first;
            away = away == null && away(level, net, chest, item) ? item : away;
        }
        if (refused > 0L) {
            return Wait.until(WaitReason.REFUSED, refused);
        }
        if (rests) {
            return Wait.until(WaitReason.COMES_BACK, rest);
        }
        if (away != null) {
            return new Wait(WaitReason.NOT_LOADED, away);
        }
        return first == null ? null : new Wait(request ? WaitReason.NO_STOCK : WaitReason.NO_ROOM, first);
    }

    /** Whether a chest in a chunk that is not loaded held the item, or had room for it, when it was last looked at. One never looked at may. */
    private static boolean away(ServerLevel level, StorageNet net, ChestTag chest, Item item) {
        boolean request = chest.role() == ChestRole.REQUEST;
        for (ChestTag other : net.chests()) {
            if (other.pos().equals(chest.pos()) || ChestSpots.loaded(level, other.pos().pos())) {
                continue;
            }
            StorageIndex.Entry seen = StorageIndex.of(other.pos());
            boolean unseen = seen.slots() == 0;
            if (request ? HaulRules.sourceRank(other.role(), true) != HaulRules.NOT_USED && (unseen || seen.count(item) > 0)
                    : other.role() == ChestRole.STORAGE && other.filter().matches(new net.minecraft.world.item.ItemStack(item)) && (unseen || seen.room(item) > 0L)) {
                return true;
            }
        }
        return false;
    }
}
