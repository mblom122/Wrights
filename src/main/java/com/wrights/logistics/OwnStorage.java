package com.wrights.logistics;

import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import com.wrights.WrightsConfig;
import com.wrights.drone.PortWake;
import com.wrights.logistics.PortStorage.Problem;
import com.wrights.storage.DigitalLink;
import com.wrights.storage.DigitalNetworks;
import com.wrights.storage.ItemSource;

/**
 * The storage the wrights of a Personal Wrightport use: the player's bound chest, the chests of their own net by their rules, and
 * their linked digital storage, in that order. Here it is the player's own items that go in and out, at once and without a flight.
 *
 * <p>Nothing here loads a chunk, and nothing walks through a whole network. Ask for a new one each time it is used.
 */
public final class OwnStorage {
    private final ServerPlayer player;
    private final StorageNet net;
    /** Where the bound chest is, or null. */
    @Nullable
    private final GlobalPos bound;
    /** The bound chest, when it can be opened now. */
    @Nullable
    private final ItemAccess chest;
    /** It is filled as it is, after the net, as its tag does not say what goes in. */
    private final boolean plain;
    private final DigitalLink link;
    /** The digital storage answers. */
    private final boolean digital;

    private OwnStorage(ServerPlayer player) {
        this.player = player;
        bound = ItemSource.chestOf(player);
        ServerLevel level = bound == null ? null : player.server.getLevel(bound.dimension());
        boolean here = level != null && ChestSpots.loaded(level, bound.pos());
        chest = here ? ItemSource.access(player, bound) : null;
        ChestTag tag = chest == null || !WrightsConfig.chestSorting() ? null : StorageNets.tagAt(level, bound.pos());
        // The player bound this chest, so it is filled also when its tag would only have things taken out of it.
        plain = chest != null && (tag == null || tag.role() == ChestRole.DUMP || tag.role() == ChestRole.SUPPLY);
        net = StorageNets.storesOfPlayer(player.server, player.getUUID(), tag);
        DigitalLink linked = ItemSource.linkOf(player);
        link = linked == null ? DigitalLink.NONE : linked;
        digital = !linkAway() && DigitalNetworks.online(player.serverLevel(), link);
    }

    public static OwnStorage of(ServerPlayer player) {
        return new OwnStorage(player);
    }

    /** What the digital storage is linked at is in a place that is not loaded, or is not linked at all. */
    private boolean linkAway() {
        ServerLevel level = link.bound() ? player.server.getLevel(link.pos().dimension()) : null;
        return level == null || !PortWake.here(level, link.pos().pos());
    }

    /** Why nothing at all can be fetched or stored, or {@link Problem#OK}. One place that can be used is enough. */
    public Problem problem() {
        if (digital || chest != null) {
            return Problem.OK;
        }
        Problem chests = Problem.NO_CHEST;
        for (ChestTag each : WrightsConfig.chestSorting() ? net.chests() : List.<ChestTag>of()) {
            if (NetStock.open(player.server, each.pos()) != null) {
                return Problem.OK;
            }
            chests = Problem.AWAY;
        }
        if (bound != null) {
            ServerLevel level = player.server.getLevel(bound.dimension());
            if (level == null) {
                return Problem.CHEST_GONE;
            }
            if (!ChestSpots.loaded(level, bound.pos())) {
                return Problem.AWAY;
            }
            return !level.mayInteract(player, bound.pos()) || ChestSpots.blocked(level, bound.pos()) ? Problem.CHEST_SHUT : Problem.CHEST_GONE;
        }
        return link.bound() ? Problem.NET_OFF : chests;
    }

    /**
     * Puts the stack where a wright would bring it: into the chests by their rules, then the bound chest, then digital storage.
     *
     * @return what found no room; use that, not {@code stack}
     */
    public ItemStack put(ItemStack stack) {
        ItemStack left = NetStock.sortIn(player.server, net, stack);
        if (plain && !left.isEmpty()) {
            left = chest.insert(left);
            chest.changed();
        }
        if (digital && !left.isEmpty()) {
            int room = (int) Math.min(left.getCount(), DigitalNetworks.insertable(player, player.serverLevel(), link, left));
            if (room > 0) {
                long stored = DigitalNetworks.insert(player, player.serverLevel(), link, left.copyWithCount(room));
                left.shrink((int) Math.clamp(stored, 0L, room));
            }
        }
        return left;
    }

    /** Why this finds no room. Asked when it did not fit. */
    public Problem refusal(ItemStack left) {
        Problem problem = problem();
        if (problem != Problem.OK) {
            return problem;
        }
        if (digital) {
            return Problem.NET_FULL;
        }
        if (plain || WrightsConfig.chestSorting() && net.withRole(ChestRole.STORAGE).stream().anyMatch(each -> each.filter().matches(left))) {
            return Problem.FULL;
        }
        return Problem.CHEST_REFUSES;
    }

    /**
     * Takes up to that many of exactly this item, with the same name and other components, from where builds take theirs: the
     * bound chest, the supply and storage chests of the net, then digital storage.
     *
     * @return how many were taken out
     */
    public int take(ItemStack like, int count) {
        int got = 0;
        // Chests that held none of it when they were last looked at are not opened.
        ItemAccess chests = NetStock.forBuild(player.server, net, chest, bound, List.of(like.getItem()));
        for (int slot = 0; chests != null && slot < chests.slots() && got < count; slot++) {
            while (got < count && ItemStack.isSameItemSameComponents(chests.stack(slot), like)) {
                int taken = chests.extract(slot, count - got).getCount();
                if (taken <= 0) {
                    break;
                }
                got += taken;
                chests.changed();
            }
        }
        if (digital && got < count) {
            got += Math.max(0, DigitalNetworks.extractExact(player, player.serverLevel(), link, like, count - got));
        }
        return got;
    }
}
