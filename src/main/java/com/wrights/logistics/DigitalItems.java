package com.wrights.logistics;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.WrightsConfig;
import com.wrights.network.StoragePayloads;
import com.wrights.storage.DigitalLink;
import com.wrights.storage.DigitalNetworks;

/**
 * What a player's own digital storage network holds, for the Storage page. A big network has thousands of kinds, so it
 * is read once when the page asks for its first page, and the other pages come out of that reading.
 */
public final class DigitalItems {
    public enum State {
        /** No network is linked. */
        NONE,
        /** It was read. */
        READ,
        /** The block it is linked at is not loaded. */
        FAR,
        /** It is there and gives no answer: no power, or the block is gone. */
        OFFLINE
    }

    /** The network is not read for the same player more often than this. */
    static final int FRESH_TICKS = 20;
    /** The kinds that are sent at most: 100,000. */
    static final int MAX_PAGES = 500;

    /** @param inside the player's chests that are a part of the network, so what is in them is in {@code totals} already */
    private record Reading(int stamp, long at, State state, List<StorageBoard.Total> totals, Set<GlobalPos> inside) {
    }

    private static final Map<UUID, Reading> READINGS = new HashMap<>();
    private static int stamps;

    private DigitalItems() {
    }

    static void reset() {
        READINGS.clear();
    }

    static void forget(ServerPlayer player) {
        READINGS.remove(player.getUUID());
    }

    /** What the network holds, and which of the player's chests are a part of it. */
    record Held(List<StorageBoard.Total> totals, Set<GlobalPos> inside) {
    }

    /** Read for the lists to pick from, and not kept: the pages of the Storage page stay those of its own reading. */
    static Held held(ServerPlayer player) {
        Reading reading = read(player, player.level().getServer().overworld().getGameTime());
        return new Held(reading.totals(), reading.inside());
    }

    /** Whether the player's network gives an answer and sees what lies at this block, so it is counted with the network. */
    static boolean reaches(ServerPlayer player, GlobalPos at) {
        DigitalLink link = DigitalStore.link(player.level().getServer(), player.getUUID());
        if (!link.bound() || state(player, link) != State.READ || !link.pos().dimension().equals(at.dimension())) {
            return false;
        }
        ServerLevel level = player.level().getServer().getLevel(at.dimension());
        return level.isLoaded(at.pos()) && DigitalNetworks.reaches(level, link, at.pos());
    }

    /** Sends one page. A page past the end, or one asked for before the first, is not answered. */
    public static StoragePayloads.DigitalView ask(ServerPlayer player, StoragePayloads.DigitalAsk ask) {
        StoragePayloads.DigitalView view = view(player, ask.page());
        if (view != null) {
            PacketDistributor.sendToPlayer(player, view);
        }
        return view;
    }

    /** @return null when there is no such page */
    @javax.annotation.Nullable
    private static StoragePayloads.DigitalView view(ServerPlayer player, int page) {
        Reading reading = READINGS.get(player.getUUID());
        if (page == 0) {
            long now = player.level().getServer().overworld().getGameTime();
            if (reading == null || now < reading.at() || now - reading.at() >= FRESH_TICKS) {
                reading = read(player, now);
                READINGS.put(player.getUUID(), reading);
            }
        }
        if (reading == null) {
            return null;
        }
        int pages = Math.clamp((reading.totals().size() + StorageBoard.TOTALS_PER_PAGE - 1) / StorageBoard.TOTALS_PER_PAGE, 1, MAX_PAGES);
        if (page >= pages) {
            return null;
        }
        int from = page * StorageBoard.TOTALS_PER_PAGE;
        return new StoragePayloads.DigitalView(reading.stamp(), reading.state(), page, pages,
                reading.totals().subList(from, Math.min(from + StorageBoard.TOTALS_PER_PAGE, reading.totals().size())));
    }

    private static Reading read(ServerPlayer player, long now) {
        DigitalLink link = !WrightsConfig.chestSorting() || !StorageEdits.unlocked(player) ? DigitalLink.NONE : DigitalStore.link(player.level().getServer(), player.getUUID());
        State state = state(player, link);
        if (state != State.READ) {
            return new Reading(++stamps, now, state, List.of(), Set.of());
        }
        ServerLevel level = player.level().getServer().getLevel(link.pos().dimension());
        Map<ResourceLocation, Long> counts = new LinkedHashMap<>();
        DigitalNetworks.all(level, link).forEach((item, count) -> counts.merge(BuiltInRegistries.ITEM.getKey(item), count, Long::sum));
        Set<GlobalPos> inside = new HashSet<>();
        for (ChestTag chest : StorageLedger.get(player.level().getServer()).ownedBy(player.getUUID())) {
            if (chest.pos().dimension().equals(level.dimension()) && (level.isLoaded(chest.pos().pos()) && DigitalNetworks.reaches(level, link, chest.pos().pos())
                    || chest.other() != null && level.isLoaded(chest.other()) && DigitalNetworks.reaches(level, link, chest.other()))) {
                inside.add(chest.pos());
            }
        }
        return new Reading(++stamps, now, state, StorageBoard.totals(counts), inside);
    }

    private static State state(ServerPlayer player, DigitalLink link) {
        if (!link.bound()) {
            return State.NONE;
        }
        ServerLevel level = player.level().getServer().getLevel(link.pos().dimension());
        return level == null || !level.isLoaded(link.pos().pos()) ? State.FAR : DigitalNetworks.online(level, link) ? State.READ : State.OFFLINE;
    }

    /** Whether what lies in this chest was counted with the player's network when it was last read, so the page does not count it twice. */
    static boolean counted(ServerPlayer player, GlobalPos chest) {
        Reading reading = READINGS.get(player.getUUID());
        return reading != null && reading.inside().contains(chest);
    }
}
