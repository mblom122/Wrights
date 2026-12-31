package com.wrights.logistics;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import javax.annotation.Nullable;

import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import com.wrights.WrightsConfig;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.drone.PortMoves;
import com.wrights.drone.PortWake;
import com.wrights.drone.WrightLedger;
import com.wrights.logistics.PortStorage.Problem;
import com.wrights.platform.Players;
import com.wrights.storage.DigitalLink;
import com.wrights.storage.DigitalNetworks;
import com.wrights.storage.ItemSource;

/**
 * The storage the wrights of a Personal Wrightport use: the player's bound chest, the chests of their own net, those that the
 * placed ports around them may use, and their linked digital storage. The chests are one net here, filled by their rules. It is the
 * player's own items that go in and out. Who carries them asks first where they would go or lie, and then uses that place only.
 *
 * <p>Each placed port gives only what {@link PortStorage} lets it use, and of that only what is the player's own.
 *
 * <p>Nothing here loads a chunk, and nothing walks through a whole network. Ask for a new one each time it is used.
 */
public final class OwnStorage {
    /** The most places that are told of. */
    private static final int MOST_USES = 32;

    /**
     * A chest that is bound to a port, as it is without its tag.
     *
     * @param gives things are taken out of it here, and not as one of the net
     */
    private record Bound(GlobalPos pos, ItemAccess access, boolean gives) {
    }

    /** What a place in the storage is. Sent to the client by its place in the list. */
    public enum Kind {
        /** The chest bound to the Personal Wrightport. */
        BOUND,
        /** Other chests the player tagged that belong to no placed port. */
        CHESTS,
        /** A placed port, with the chests linked to it. */
        PORT,
        DIGITAL
    }

    /**
     * A place that is used.
     *
     * @param name    of the port, else empty
     * @param at      what can be shown in the world, if there is one block to show
     * @param chests  how many chests it is
     * @param problem why it is not used now, or {@link Problem#OK}
     */
    public record Use(Kind kind, Component name, Optional<GlobalPos> at, int chests, Problem problem) {
    }

    /** One chest, or the digital storage where it is linked. */
    public record Stop(GlobalPos at, boolean digital) {
    }

    /**
     * What went into a chest and came out of it.
     *
     * @param item the item, or empty when there were several kinds
     */
    public record Moved(int stored, int fetched, ItemStack item) {
    }

    private final ServerPlayer player;
    private final List<WrightportBlockEntity> ports;
    /** Every chest with a tag that is used, once each. */
    private final StorageNet net;
    /** Where the player's bound chest is, or null. */
    @Nullable
    private final GlobalPos bound;
    /** That chest, when it can be opened now. */
    @Nullable
    private final ItemAccess chest;
    /** It is filled as it is, after the net, as its tag does not say what goes in. */
    private final boolean plain;
    /** Things are taken out of it for the player. */
    private final boolean gives;
    /** The chests of the placed ports that are filled as they are, last of all: a wright would carry on what comes into a dump chest. */
    private final List<Bound> others = new ArrayList<>();
    private final DigitalLink link;
    /** The digital storage answers. */
    private final boolean digital;
    private final Reservation.Book book;
    /** What came of it by chest, with null for the digital storage. */
    private final Map<GlobalPos, Moved> moved = new LinkedHashMap<>();
    /** The player's chests at ports that are too far away, once somebody asks. */
    @Nullable
    private List<ChestTag> far;

    private OwnStorage(ServerPlayer player) {
        this.player = player;
        bound = ItemSource.chestOf(player);
        ServerLevel level = bound == null ? null : player.level().getServer().getLevel(bound.dimension());
        boolean here = level != null && ChestSpots.loaded(level, bound.pos());
        chest = here ? ItemSource.access(player, bound) : null;
        ChestTag tag = chest == null || !WrightsConfig.chestSorting() ? null : StorageNets.tagAt(level, bound.pos());
        // The player bound this chest, so it is filled also when its tag would only have things taken out of it.
        plain = chest != null && (tag == null || tag.role() == ChestRole.DUMP || tag.role() == ChestRole.SUPPLY);
        gives = chest != null && (tag == null || tag.role() != ChestRole.REQUEST && tag.role() != ChestRole.MACHINE);
        StorageNet own = StorageNets.storesOfPlayer(player.level().getServer(), player.getUUID(), tag);
        Map<GlobalPos, ChestTag> chests = new LinkedHashMap<>();
        own.chests().stream().filter(this::reaches).forEach(each -> chests.put(each.pos(), each));
        ports = PortMoves.around(player);
        for (WrightportBlockEntity port : ports) {
            PortStorage storage = PortStorage.of(Players.level(player), port.getBlockPos());
            storage.net().chests().stream().filter(this::mine).forEach(each -> chests.putIfAbsent(each.pos(), each));
            bound(port, storage);
        }
        net = new StorageNet(own.key(), List.copyOf(chests.values()));
        DigitalLink linked = ItemSource.linkOf(player);
        link = linked == null ? DigitalLink.NONE : linked;
        digital = !linkAway() && DigitalNetworks.online(Players.level(player), link);
        book = new Reservation.Book(StorageLedger.get(player.level().getServer()).trips());
    }

    public static OwnStorage of(ServerPlayer player) {
        return new OwnStorage(player);
    }

    /** The chest a placed port has bound, when its tag does not make it one of the net. A Supply chest is not for putting things away. */
    private void bound(WrightportBlockEntity port, PortStorage storage) {
        ServerLevel level = Players.level(player);
        ItemAccess access = storage.chest();
        if (access == null || !ChestSpots.loaded(level, port.supplyChest()) || !level.mayInteract(player, port.supplyChest())) {
            return;
        }
        ChestTag tag = StorageNets.tagAt(level, port.supplyChest());
        GlobalPos at = tag != null ? tag.pos() : ChestSpots.normal(level, port.supplyChest());
        boolean bare = tag == null || !WrightsConfig.chestSorting();
        if (tag != null && !mine(tag) || !bare && tag.role() != ChestRole.DUMP || isBound(at) || others.stream().anyMatch(each -> each.pos().equals(at))) {
            return;
        }
        others.add(new Bound(at, access, bare));
    }

    private boolean isBound(GlobalPos at) {
        ServerLevel level = bound == null ? null : player.level().getServer().getLevel(bound.dimension());
        return level != null && (bound.equals(at) || ChestSpots.loaded(level, bound.pos()) && ChestSpots.normal(level, bound.pos()).equals(at));
    }

    /** Not another player's, also when a port of the player's is bound to it, and nothing keeps the player from its place. A chest from before ports had owners is nobody's. */
    private boolean mine(ChestTag chest) {
        return (chest.ownedBy(player.getUUID()) || chest.owner().equals(ChestTag.NOBODY)) && reaches(chest);
    }

    /** Whether the player may use blocks there. */
    private boolean reaches(ChestTag chest) {
        ServerLevel level = player.level().getServer().getLevel(chest.pos().dimension());
        return level != null && level.mayInteract(player, chest.pos().pos());
    }

    /** Tells whether the player has come to other ports since the last time. */
    public static int around(ServerPlayer player) {
        int hash = 1;
        for (WrightportBlockEntity port : PortMoves.around(player)) {
            hash = hash * 31 + port.getBlockPos().hashCode();
        }
        return hash;
    }

    /** What the digital storage is linked at is in a place that is not loaded, or is not linked at all. */
    private boolean linkAway() {
        ServerLevel level = link.bound() ? player.level().getServer().getLevel(link.pos().dimension()) : null;
        return level == null || !PortWake.here(level, link.pos().pos());
    }

    /** No chest is nearer than another in another dimension. */
    private double away(ChestTag chest) {
        return chest.pos().dimension().equals(player.level().dimension()) ? chest.pos().pos().distSqr(player.blockPosition()) : Double.MAX_VALUE;
    }

    /** Why nothing at all can be fetched or stored, or {@link Problem#OK}. One place that can be used is enough. */
    public Problem problem() {
        if (digital || chest != null || !others.isEmpty()) {
            return Problem.OK;
        }
        Problem chests = open(WrightsConfig.chestSorting() ? net.chests() : List.of());
        if (chests == Problem.OK) {
            return Problem.OK;
        }
        if (bound != null) {
            return boundProblem();
        }
        return link.bound() ? linkAway() ? Problem.AWAY : Problem.NET_OFF : chests;
    }

    /** Why the player's bound chest cannot be used. */
    private Problem boundProblem() {
        ServerLevel level = player.level().getServer().getLevel(bound.dimension());
        if (chest != null) {
            return Problem.OK;
        }
        if (level == null) {
            return Problem.CHEST_GONE;
        }
        if (!ChestSpots.loaded(level, bound.pos())) {
            return Problem.AWAY;
        }
        return !level.mayInteract(player, bound.pos()) || ChestSpots.blocked(level, bound.pos()) ? Problem.CHEST_SHUT : Problem.CHEST_GONE;
    }

    /** The player has placed ports, and is near none of them. */
    public boolean farFromPorts() {
        return ports.isEmpty() && !WrightLedger.get(player.level().getServer()).listed(player.getUUID()).isEmpty();
    }

    /** How many placed ports are around the player. */
    public int ports() {
        return ports.size();
    }

    /** The places that are used, and those of them that cannot be used now. */
    public List<Use> uses() {
        List<Use> uses = new ArrayList<>();
        if (bound != null) {
            uses.add(new Use(Kind.BOUND, Component.empty(), Optional.of(bound), 1, boundProblem()));
        }
        List<ChestTag> loose = WrightsConfig.chestSorting() ? net.chests().stream().filter(each -> each.port() == null && !isBound(each.pos())).toList() : List.of();
        if (!loose.isEmpty()) {
            uses.add(new Use(Kind.CHESTS, Component.empty(), loose.size() == 1 ? Optional.of(loose.getFirst().pos()) : Optional.empty(), loose.size(), open(loose)));
        }
        for (WrightportBlockEntity port : ports.subList(0, Math.min(MOST_USES, ports.size()))) {
            GlobalPos at = GlobalPos.of(player.level().dimension(), port.getBlockPos());
            List<ChestTag> its = WrightsConfig.chestSorting() ? net.chests().stream().filter(each -> at.equals(each.port())).toList() : List.of();
            boolean plain = others.stream().anyMatch(each -> each.pos().pos().equals(port.supplyChest()) && its.stream().noneMatch(one -> one.pos().equals(each.pos())));
            int count = its.size() + (plain ? 1 : 0);
            uses.add(new Use(Kind.PORT, port.title(), Optional.of(at), count, count == 0 ? Problem.NO_CHEST : plain ? Problem.OK : open(its)));
        }
        if (link.bound()) {
            uses.add(new Use(Kind.DIGITAL, Component.empty(), Optional.empty(), 0, digital ? Problem.OK : linkAway() ? Problem.AWAY : Problem.NET_OFF));
        }
        return uses;
    }

    /** Whether one of these can be opened now, and if not what is in the way. */
    private Problem open(List<ChestTag> chests) {
        Problem found = Problem.NO_CHEST;
        for (ChestTag each : chests) {
            if (opens(each)) {
                return Problem.OK;
            }
            ServerLevel level = player.level().getServer().getLevel(each.pos().dimension());
            found = level != null && !ChestSpots.loaded(level, each.pos().pos()) ? Problem.AWAY
                    : found == Problem.NO_CHEST && level != null && ChestSpots.blocked(level, each.pos().pos()) ? Problem.CHEST_SHUT : found;
        }
        return found;
    }

    private boolean opens(ChestTag chest) {
        return NetStock.open(player.level().getServer(), chest.pos()) != null;
    }

    private void note(@Nullable GlobalPos at, ItemStack item, int stored, int fetched) {
        // Null is a place of its own here, so this looks before it puts.
        Moved before = moved.get(at);
        moved.put(at, before == null ? new Moved(stored, fetched, item)
                : new Moved(before.stored() + stored, before.fetched() + fetched, ItemStack.isSameItemSameComponents(before.item(), item) ? item : ItemStack.EMPTY));
    }

    /** How many went into each chest and how many came out of it, with null for the digital storage. In the order they were used. */
    public Map<GlobalPos, Moved> moved() {
        return moved;
    }

    /** What the player calls that chest, else the name of its block. */
    public Component name(GlobalPos at) {
        ServerLevel level = player.level().getServer().getLevel(at.dimension());
        ChestTag tag = StorageNets.tagAt(level, at.pos());
        return tag != null && !tag.name().isBlank() ? Component.literal(tag.name()) : level.getBlockState(at.pos()).getBlock().getName();
    }

    /**
     * Puts the stack where a wright would bring it: into the chests by their rules, the nearest to the player first where those say
     * nothing, then the bound chest, then digital storage, and last the bound chest of a placed port that takes everything.
     *
     * @return what found no room; use that, not {@code stack}
     */
    public ItemStack put(ItemStack stack) {
        return put(stack, null, null);
    }

    /** The same, into that place only. */
    public ItemStack put(ItemStack stack, Stop only) {
        return put(stack, only, null);
    }

    /** Where {@link #put} would lay the stack, and how many in each place. In the order they are used. Nothing is moved. */
    public Map<Stop, Integer> room(ItemStack stack) {
        Map<Stop, Integer> room = new LinkedHashMap<>();
        if (!stack.isEmpty()) {
            put(stack.copy(), null, room);
        }
        return room;
    }

    /** @param dry when given, nothing is moved: it is told what would be */
    private ItemStack put(ItemStack stack, @Nullable Stop only, @Nullable Map<Stop, Integer> dry) {
        ItemStack one = stack.copyWithCount(1);
        ItemStack left = only != null && only.digital() ? stack
                : NetStock.sortIn(player.level().getServer(), net, stack, this::away, book, (each, count) -> note(each.pos(), one, count, 0, dry), only == null ? null : only.at(), dry != null);
        if (plain && uses(only, bound)) {
            left = into(bound, chest, left, dry);
        }
        if (digital && !left.isEmpty() && (only == null || only.digital())) {
            int room = (int) Math.min(left.getCount(), DigitalNetworks.insertable(player, Players.level(player), link, left));
            if (room > 0 && dry != null) {
                dry.merge(new Stop(link.pos(), true), room, Integer::sum);
                left.shrink(room);
            } else if (room > 0) {
                long stored = DigitalNetworks.insert(player, Players.level(player), link, left.copyWithCount(room));
                int taken = (int) Math.clamp(stored, 0L, room);
                left.shrink(taken);
                if (taken > 0) {
                    note(null, one, taken, 0);
                }
            }
        }
        for (Bound each : others) {
            left = uses(only, each.pos()) ? into(each.pos(), each.access(), left, dry) : left;
        }
        return left;
    }

    private static boolean uses(@Nullable Stop only, GlobalPos at) {
        return only == null || !only.digital() && only.at().equals(at);
    }

    private void note(GlobalPos at, ItemStack item, int stored, int fetched, @Nullable Map<Stop, Integer> dry) {
        if (dry == null) {
            note(at, item, stored, fetched);
        } else {
            dry.merge(new Stop(at, false), stored + fetched, Integer::sum);
        }
    }

    private ItemStack into(GlobalPos at, ItemAccess access, ItemStack stack, @Nullable Map<Stop, Integer> dry) {
        if (stack.isEmpty()) {
            return stack;
        }
        int before = stack.getCount();
        ItemStack one = stack.copyWithCount(1);
        ItemStack left = dry == null ? access.insert(stack) : NetStock.without(access, stack);
        if (left.getCount() < before) {
            if (dry == null) {
                access.changed();
            }
            note(at, one, before - left.getCount(), 0, dry);
        }
        return left;
    }

    /** Why this finds no room. Asked when it did not fit. {@link Problem#AWAY} when a chest that takes it is too far away. */
    public Problem refusal(ItemStack left) {
        Problem problem = problem();
        if (problem != Problem.OK) {
            return problem;
        }
        if (WrightsConfig.chestSorting() && (NetStock.awayWithRoom(player.level().getServer(), net, left)
                || far().stream().anyMatch(each -> each.role() == ChestRole.STORAGE && each.filter().matches(left) && NetStock.mayHold(each, left)))) {
            return Problem.AWAY;
        }
        if (link.bound() && !digital) {
            return linkAway() ? Problem.AWAY : Problem.NET_OFF;
        }
        if (digital) {
            return Problem.NET_FULL;
        }
        if (plain || !others.isEmpty() || WrightsConfig.chestSorting() && net.withRole(ChestRole.STORAGE).stream().anyMatch(each -> each.filter().matches(left) && opens(each))) {
            return Problem.FULL;
        }
        return Problem.CHEST_REFUSES;
    }

    /** Why there is too little of this: {@link Problem#AWAY} when a chest too far away had some, NET_OFF, or OK when there is no more. */
    public Problem shortage(ItemStack like) {
        List<ChestTag> away = new ArrayList<>(NetStock.feeding(new StorageNet(net.key(), far()), null));
        NetStock.feeding(net, null).stream().filter(each -> !opens(each)).forEach(away::add);
        if (away.stream().anyMatch(each -> StorageIndex.of(each.pos()).count(like.getItem()) > 0)) {
            return Problem.AWAY;
        }
        return !link.bound() || digital ? Problem.OK : linkAway() ? Problem.AWAY : Problem.NET_OFF;
    }

    private List<ChestTag> far() {
        if (far == null) {
            Set<GlobalPos> near = new HashSet<>();
            ports.forEach(port -> near.add(GlobalPos.of(player.level().dimension(), port.getBlockPos())));
            // One at a port around the player that is not used is left out by that port's own choice.
            far = StorageLedger.get(player.level().getServer()).ownedBy(player.getUUID()).stream().filter(each -> each.port() != null && !near.contains(each.port())
                    && net.chests().stream().noneMatch(used -> used.pos().equals(each.pos()))).toList();
        }
        return far;
    }

    /**
     * Takes up to that many of exactly this item, with the same name and other components: from the bound chest, then as for a
     * Request chest from the storage chests and after them the supply chests, then from digital storage. Dump, Request and Machine
     * chests keep what they have, and so does a chest what a wright is on its way to fetch.
     *
     * @return how many were taken out
     */
    public int take(ItemStack like, int count) {
        return take(like, count, null, null);
    }

    /** The same, out of that place only. */
    public int take(ItemStack like, int count, Stop only) {
        return take(like, count, only, null);
    }

    /** Where {@link #take} would find that many, and how many in each place. In the order they are used. Nothing is moved. */
    public Map<Stop, Integer> lies(ItemStack like, int count) {
        Map<Stop, Integer> lies = new LinkedHashMap<>();
        take(like, count, null, lies);
        return lies;
    }

    private int take(ItemStack like, int count, @Nullable Stop only, @Nullable Map<Stop, Integer> dry) {
        GlobalPos own = gives ? ChestSpots.normal(player.level().getServer().getLevel(bound.dimension()), bound.pos()) : null;
        int got = gives && uses(only, own) ? outOf(own, chest, like, count, dry) : 0;
        List<ChestTag> chests = NetStock.feeding(net, bound);
        // Chests that held none of it when they were last looked at are not opened.
        StorageLedger ledger = StorageLedger.get(player.level().getServer());
        chests.removeIf(each -> !uses(only, each.pos()) || StorageIndex.none(player.level().getServer(), ledger, each.pos(), like.getItem()));
        chests.sort(Comparator.<ChestTag>comparingInt(each -> each.role() == ChestRole.STORAGE ? 0 : 1)
                .thenComparing(Comparator.comparingInt(ChestTag::priority).reversed()).thenComparingDouble(this::away));
        for (ChestTag each : chests) {
            ItemAccess access = got < count ? NetStock.open(player.level().getServer(), each.pos()) : null;
            if (access != null) {
                got += outOf(each.pos(), access, like, count - got, dry);
            }
        }
        for (Bound each : others) {
            got += each.gives() && got < count && uses(only, each.pos()) ? outOf(each.pos(), each.access(), like, count - got, dry) : 0;
        }
        if (dry != null && digital && got < count) {
            int there = DigitalNetworks.extractableExact(player, Players.level(player), link, like, count - got);
            if (there > 0) {
                dry.merge(new Stop(link.pos(), true), there, Integer::sum);
            }
            got += there;
        } else if (digital && got < count && (only == null || only.digital())) {
            int out = Math.max(0, DigitalNetworks.extractExact(player, Players.level(player), link, like, count - got));
            if (out > 0) {
                note(null, like.copyWithCount(1), 0, out);
            }
            got += out;
        }
        return got;
    }

    private int outOf(GlobalPos at, ItemAccess access, ItemStack like, int count, @Nullable Map<Stop, Integer> dry) {
        int promised = book.taken(at, like.getItem());
        int most = promised == 0 ? count : (int) Math.clamp(access.count(like.getItem()) - promised, 0L, count);
        int got = 0;
        if (dry != null) {
            for (int slot = 0; slot < access.slots() && got < most; slot++) {
                got += ItemStack.isSameItemSameComponents(access.stack(slot), like) ? Math.min(most - got, access.stack(slot).getCount()) : 0;
            }
            if (got > 0) {
                dry.merge(new Stop(at, false), got, Integer::sum);
            }
            return got;
        }
        for (int slot = 0; slot < access.slots() && got < most; slot++) {
            while (got < most && ItemStack.isSameItemSameComponents(access.stack(slot), like)) {
                int taken = access.extract(slot, most - got).getCount();
                if (taken <= 0) {
                    break;
                }
                got += taken;
            }
        }
        if (got > 0) {
            access.changed();
            note(at, like.copyWithCount(1), 0, got);
            // The wrights that carry plan by what was last seen in it.
            StorageIndex.look(player.level().getServer(), StorageLedger.get(player.level().getServer()), at);
        }
        return got;
    }
}
