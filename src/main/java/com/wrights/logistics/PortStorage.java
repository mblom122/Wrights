package com.wrights.logistics;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import com.wrights.WrightsConfig;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.drone.WrightHomes;
import com.wrights.drone.WrightLedger;
import com.wrights.platform.Players;
import com.wrights.storage.DigitalLink;
import com.wrights.storage.DigitalNetworks;
import com.wrights.storage.ItemSource;

/**
 * Which storage a placed port may use, to fetch from and to store in. Digging, building, ore orders, modules and
 * hauling all ask here and nowhere else, so what a port may use is decided in one place.
 *
 * <p>A port never goes over to another storage by itself: what cannot be used is a {@link Problem}, and the work waits.
 */
public final class PortStorage {
    /** A place a port may use. The player ticks each of them on or off, in this order on the screen. */
    public enum Place {
        /** The bound chest. */
        CHEST,
        /** The chests of its net and of the ports it works with, by their rules. */
        NETWORK,
        /** The owner's one linked digital storage, the same for all their ports. */
        DIGITAL;

        private int bit() {
            return 1 << ordinal();
        }

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * Which places are ticked for a port. The ids are saved: all, chest, digital and none are from when one of four
     * was picked, and mean the same now. The place in the list is the ticks as bits, see {@link #with}.
     */
    public enum Choice {
        /** Nothing is fetched and nothing is stored. */
        NONE,
        CHEST,
        NETWORK,
        CHEST_NETWORK,
        DIGITAL,
        CHEST_DIGITAL,
        NETWORK_DIGITAL,
        ALL;

        private static final Choice[] BY_BITS = values();

        public boolean has(Place place) {
            return (ordinal() & place.bit()) != 0;
        }

        public Choice with(Place place, boolean on) {
            return BY_BITS[on ? ordinal() | place.bit() : ordinal() & ~place.bit()];
        }

        public boolean chest() {
            return has(Place.CHEST);
        }

        public boolean network() {
            return has(Place.NETWORK);
        }

        public boolean digital() {
            return has(Place.DIGITAL);
        }

        /** What finds no room goes to the player's inventory only from a port that uses both kinds of shared storage. */
        public boolean bag() {
            return network() && digital();
        }

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        /** Null for an id that is not one, as for a port whose player has picked nothing. */
        @Nullable
        public static Choice byId(String id) {
            for (Choice choice : BY_BITS) {
                if (choice.id().equals(id)) {
                    return choice;
                }
            }
            return null;
        }

        /** What counts: what the player ticked, else only the chest when one is bound, else everything. */
        public static Choice of(@Nullable Choice picked, boolean bound) {
            return picked != null ? picked : bound ? CHEST : ALL;
        }
    }

    /** What is missing. Sent to the client by its place in the list. */
    public enum Problem {
        OK,
        /** No chest is bound to the port. */
        NO_CHEST,
        /** No chest stands there any more. */
        CHEST_GONE,
        /** Out of the port's reach, or something is in the way of its lid. */
        CHEST_SHUT,
        CHEST_FULL,
        /** Its rules do not let these items in. */
        CHEST_REFUSES,
        /** No digital storage is linked. */
        NO_NETWORK,
        NET_OFF,
        NET_FULL,
        /** Nothing is ticked. */
        NOTHING,
        /** Everything there is, is full. */
        FULL,
        /** The port or its chest is in a place that is not loaded. */
        AWAY,
        /** No chest to build from or store in is linked to the port or to those it works with. */
        NO_NET_CHEST
    }

    /**
     * Where things are put.
     *
     * @param net   chests that are filled by their rules
     * @param plain the bound chest when it is filled as it is, after the net, or null
     */
    public record Stores(StorageNet net, @Nullable ItemAccess plain) {
    }

    /**
     * What the player sees on the port.
     *
     * @param places what is wrong with each {@link Place} in turn, ticked or not
     * @param now    why nothing at all can be fetched or stored, or OK
     */
    public record Look(Choice choice, List<Problem> places, Problem now) {
        /** Before the server has told. */
        public static final Look UNKNOWN = new Look(Choice.ALL, List.of(Problem.OK, Problem.OK, Problem.OK), Problem.OK);

        public Problem problem(Place place) {
            return places.get(place.ordinal());
        }
    }

    /** What that player sees on a placed port. The digital storage is the owner's, also when somebody else looks. */
    public static Look look(ServerPlayer player, BlockPos port) {
        PortStorage storage = of(Players.level(player), port);
        DigitalLink link = DigitalStore.link(player.level().getServer(), storage.owner == null ? player.getUUID() : storage.owner);
        PortStorage network = new PortStorage(storage.level, port, storage.here, storage.owner, Choice.NETWORK, storage.chest);
        return new Look(storage.choice, List.of(storage.chestProblem(), network.missing(DigitalLink.NONE), storage.digitalProblem(link)),
                storage.missing(storage.digital() ? link : DigitalLink.NONE));
    }

    private final ServerLevel level;
    private final BlockPos port;
    /** The port stands there and is loaded. */
    private final boolean here;
    /** Whose port it is, as far as that is known. */
    @Nullable
    private final UUID owner;
    private final Choice choice;
    @Nullable
    private final BlockPos chest;

    private PortStorage(ServerLevel level, BlockPos port, boolean here, @Nullable UUID owner, Choice choice, @Nullable BlockPos chest) {
        this.level = level;
        this.port = port;
        this.here = here;
        this.owner = owner;
        this.choice = choice;
        this.chest = chest;
    }

    public static PortStorage of(ServerLevel level, BlockPos port) {
        if (level.isLoaded(port)) {
            return level.getBlockEntity(port) instanceof WrightportBlockEntity entity
                    ? new PortStorage(level, port, true, entity.owner(), entity.storage(), entity.supplyChest())
                    : new PortStorage(level, port, false, null, Choice.ALL, null);
        }
        StorageLedger ledger = StorageLedger.get(level.getServer());
        GlobalPos at = GlobalPos.of(level.dimension(), port);
        GlobalPos bound = ledger.binding(at);
        return new PortStorage(level, port, false, WrightLedger.get(level.getServer()).owner(level.dimension(), port), ledger.storage(at), bound == null ? null : bound.pos());
    }

    public Choice choice() {
        return choice;
    }

    /** No port stands there any more. */
    public boolean gone() {
        return !here && level.isLoaded(port);
    }

    /** Whether things may go to the player's inventory when there is no room elsewhere. */
    public boolean bag() {
        return choice.bag();
    }

    public boolean digital() {
        return choice.digital();
    }

    /**
     * The player's digital storage when this port may use it, else {@link DigitalLink#NONE}. All of a player's ports have
     * the one link of that player, and nobody reaches theirs through another player's port.
     */
    public DigitalLink link(ServerPlayer player) {
        DigitalLink link = digital() && (owner == null || owner.equals(player.getUUID())) ? ItemSource.linkOf(player) : null;
        return link == null ? DigitalLink.NONE : link;
    }

    /** The bound chest, when the port may use it and it can be opened now. */
    @Nullable
    public ItemAccess chest() {
        return !here || !choice.chest() || chest == null || !level.isLoaded(chest) || !covers() ? null : ItemAccess.at(level, chest);
    }

    /** The chest it may use is in a chunk that is not loaded. */
    public boolean chestAway() {
        return choice.chest() && chest != null && !level.isLoaded(chest);
    }

    /** Where the bound chest is, when the port may use it. */
    @Nullable
    private GlobalPos chosen() {
        return choice.chest() && chest != null ? GlobalPos.of(level.dimension(), chest) : null;
    }

    private boolean covers() {
        return WrightHomes.portCovers(level.dimension(), port, level.dimension(), chest);
    }

    /** The chests it may use by their tags. */
    public StorageNet net() {
        GlobalPos at = GlobalPos.of(level.dimension(), port.immutable());
        StorageLedger ledger = StorageLedger.get(level.getServer());
        StorageNet net = choice.network() ? SharedNets.of(level.getServer(), ledger, at, choice.chest()) : new StorageNet(NetKey.placed(at), List.of());
        ChestTag bound = choice.chest() && chest != null ? StorageNets.tagAt(level, chest) : null;
        // The ledger knows it as the port's own as soon as the port has been looked at.
        if (bound == null || choice.network() && SharedNets.has(level.getServer(), ledger, at, bound)) {
            return net;
        }
        List<ChestTag> chests = new ArrayList<>(net.chests());
        chests.add(bound);
        return new StorageNet(net.key(), chests);
    }

    /** What the wrights of all these ports together build from, without digital storage: a chest they share is there once. */
    @Nullable
    public static ItemAccess stock(ServerLevel level, java.util.Collection<BlockPos> ports) {
        java.util.Set<GlobalPos> seen = new java.util.HashSet<>();
        List<ItemAccess> parts = new ArrayList<>();
        for (BlockPos port : ports) {
            PortStorage storage = of(level, port);
            ItemAccess bound = storage.chest();
            GlobalPos at = storage.chosen();
            if (bound != null) {
                ChestTag tag = StorageNets.tagAt(level, storage.chest);
                if (seen.add(tag != null ? tag.pos() : ChestSpots.normal(level, storage.chest))) {
                    parts.add(bound);
                }
            }
            if (storage.here && storage.choice.network()) {
                for (ChestTag chest : NetStock.feeding(storage.net(), at)) {
                    ItemAccess access = seen.add(chest.pos()) ? NetStock.open(level.getServer(), chest.pos()) : null;
                    if (access != null) {
                        parts.add(access);
                    }
                }
            }
        }
        return parts.isEmpty() ? null : ItemAccess.join(parts, false);
    }

    /** What its wrights build from, without digital storage. Null when there is nothing. */
    @Nullable
    public ItemAccess stock() {
        return stock((java.util.Collection<net.minecraft.world.item.Item>) null);
    }

    /**
     * The chests of {@link #stock()} that held any of these when they were last looked at. A port can share hundreds of
     * chests, and this opens the few that matter. When it is not enough, ask {@link #stock()}: a chest may have got some since.
     */
    @Nullable
    public ItemAccess stock(@Nullable java.util.Collection<net.minecraft.world.item.Item> only) {
        if (!here) {
            return null;
        }
        return choice.network() ? NetStock.forBuild(level.getServer(), net(), chest(), chosen(), only) : chest();
    }

    /** Where what its wrights bring is put, before digital storage. */
    public Stores stores() {
        ItemAccess bound = chest();
        ChestTag tag = bound == null || !WrightsConfig.chestSorting() ? null : StorageNets.tagAt(level, chest);
        // The player bound this chest, so it is filled also when its tag would only have things taken out of it.
        boolean plain = bound != null && (tag == null || tag.role() == ChestRole.DUMP || tag.role() == ChestRole.SUPPLY);
        return new Stores(net(), plain ? bound : null);
    }

    /** Why nothing at all can be fetched or stored, or {@link Problem#OK}. */
    public Problem missing(DigitalLink link) {
        if (choice == Choice.NONE) {
            return Problem.NOTHING;
        }
        // One place that can be used is enough. The chests of the net are asked last: that is a look over them.
        Problem digital = choice.digital() ? digitalProblem(link) : Problem.NO_NETWORK;
        if (digital == Problem.OK) {
            return Problem.OK;
        }
        Problem bound = choice.chest() ? chestProblem() : Problem.NO_CHEST;
        if (bound == Problem.OK) {
            return Problem.OK;
        }
        Problem net = choice.network() && here ? NetStock.found(level.getServer(), net(), chosen()) : Problem.NO_CHEST;
        if (net == Problem.OK) {
            return Problem.OK;
        }
        // None can. What the player can mend is told before what was never there.
        if (bound != Problem.NO_CHEST) {
            return bound;
        }
        if (digital == Problem.NET_OFF || choice == Choice.DIGITAL) {
            return digital;
        }
        return net != Problem.NO_CHEST || choice.chest() ? net : here ? Problem.NO_NET_CHEST : Problem.AWAY;
    }

    private Problem digitalProblem(DigitalLink link) {
        return !link.bound() ? Problem.NO_NETWORK : DigitalNetworks.online(level, link) ? Problem.OK : Problem.NET_OFF;
    }

    private Problem chestProblem() {
        if (chest == null) {
            return Problem.NO_CHEST;
        }
        if (!here || !level.isLoaded(chest)) {
            return Problem.AWAY;
        }
        if (!covers()) {
            return Problem.CHEST_SHUT;
        }
        return ItemAccess.at(level, chest) != null ? Problem.OK : ChestSpots.blocked(level, chest) ? Problem.CHEST_SHUT : Problem.CHEST_GONE;
    }

    /** Why these find no room. Asked when they do not fit. */
    public Problem refusal(DigitalLink link, List<ItemStack> left) {
        Problem missing = missing(link);
        if (missing != Problem.OK) {
            return missing;
        }
        if (choice.chest() && chestProblem() == Problem.CHEST_GONE) {
            return Problem.CHEST_GONE;
        }
        StorageNet net = net();
        if (left.stream().anyMatch(stack -> NetStock.awayWithRoom(level.getServer(), net, stack))) {
            return Problem.AWAY;
        }
        if (link.bound()) {
            return DigitalNetworks.online(level, link) ? Problem.NET_FULL : Problem.NET_OFF;
        }
        if (choice.network()) {
            return Problem.FULL;
        }
        ChestTag tag = WrightsConfig.chestSorting() ? StorageNets.tagAt(level, chest) : null;
        return tag == null || left.stream().allMatch(stack -> takes(tag, stack)) ? Problem.CHEST_FULL : Problem.CHEST_REFUSES;
    }

    private static boolean takes(ChestTag tag, ItemStack stack) {
        return switch (tag.role()) {
            case STORAGE -> tag.filter().matches(stack);
            case REQUEST -> tag.filter().wanted(BuiltInRegistries.ITEM.getKey(stack.getItem())) > 0;
            case DUMP, SUPPLY -> true;
            case MACHINE -> false;
        };
    }

    // Hauling reads the ledger, which knows the choice of each port, also of one that is not loaded.

    /**
     * The chests the wrights of a port carry between, of those it may use: its bound chest, and those of its net and of
     * the ports it works with. Every chest one of them fetches from or brings to is one of these, on the way as well.
     */
    public static StorageNet hauls(MinecraftServer server, StorageLedger ledger, GlobalPos port) {
        Choice choice = ledger.storage(port);
        if (choice.network()) {
            return SharedNets.of(server, ledger, port, choice.chest());
        }
        StorageNet own = ledger.net(NetKey.placed(port));
        return new StorageNet(own.key(), own.chests().stream().filter(chest -> mayUse(server, ledger, port, chest)).toList());
    }

    /** Whether a wright of that port may still fetch from this tagged chest or bring to it. The player may have changed the choice on its way. */
    static boolean mayUse(MinecraftServer server, StorageLedger ledger, GlobalPos port, ChestTag chest) {
        GlobalPos bound = ledger.binding(port);
        Choice choice = ledger.storage(port);
        if (choice.chest() && bound != null && chest.standsAt(bound)) {
            return true;
        }
        // A port that has just been taken away has no chests left, but what its wrights carry still gets where it was going.
        return choice.network() && (SharedNets.has(server, ledger, port, chest) && (choice.chest() || !SharedNets.onlyBound(chest, bound))
                || !WrightLedger.get(server).knows(port.dimension(), port.pos()));
    }
}
