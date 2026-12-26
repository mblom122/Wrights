package com.wrights.logistics;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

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
    /** What the player picks for a port. The ids are saved. */
    public enum Choice {
        /** The chests of its net and of the ports it works with by their rules, then digital storage, then the player's inventory. */
        ALL,
        /** The bound chest and nothing else. */
        CHEST,
        /** Digital storage and nothing else. */
        DIGITAL,
        /** Nothing is fetched and nothing is stored. */
        NONE;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        /** Null for an id that is not one, as for a port whose player has picked nothing. */
        @Nullable
        public static Choice byId(String id) {
            for (Choice choice : values()) {
                if (choice.id().equals(id)) {
                    return choice;
                }
            }
            return null;
        }

        /** What counts: what the player picked, else only the chest when one is bound, else everything. */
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
        /** The player picked None. */
        NOTHING,
        /** Everything there is, is full. */
        FULL,
        /** The port or its chest is in a place that is not loaded. */
        AWAY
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
     * @param problems for each choice in turn what would be missing with it
     */
    public record Look(Choice choice, List<Problem> problems) {
        /** Before the server has told. */
        public static final Look UNKNOWN = new Look(Choice.ALL, List.of(Problem.OK, Problem.OK, Problem.OK, Problem.OK));

        public Problem problem(Choice choice) {
            return problems.get(choice.ordinal());
        }
    }

    /** What that player sees on a placed port. The digital storage is the owner's, as long as they play. */
    public static Look look(ServerPlayer player, BlockPos port) {
        PortStorage storage = of(player.serverLevel(), port);
        ServerPlayer owner = player.serverLevel().getBlockEntity(port) instanceof WrightportBlockEntity entity && entity.owner() != null
                ? player.server.getPlayerList().getPlayer(entity.owner()) : null;
        return new Look(storage.choice, java.util.Arrays.stream(Choice.values()).map(choice -> {
            PortStorage as = new PortStorage(storage.level, port, storage.here, choice, storage.chest);
            return as.missing(as.link(owner == null ? player : owner));
        }).toList());
    }

    private final ServerLevel level;
    private final BlockPos port;
    /** The port stands there and is loaded. */
    private final boolean here;
    private final Choice choice;
    @Nullable
    private final BlockPos chest;

    private PortStorage(ServerLevel level, BlockPos port, boolean here, Choice choice, @Nullable BlockPos chest) {
        this.level = level;
        this.port = port;
        this.here = here;
        this.choice = choice;
        this.chest = chest;
    }

    public static PortStorage of(ServerLevel level, BlockPos port) {
        if (level.isLoaded(port)) {
            return level.getBlockEntity(port) instanceof WrightportBlockEntity entity
                    ? new PortStorage(level, port, true, entity.storage(), entity.supplyChest()) : new PortStorage(level, port, false, Choice.ALL, null);
        }
        StorageLedger ledger = StorageLedger.get(level.getServer());
        GlobalPos at = GlobalPos.of(level.dimension(), port);
        GlobalPos bound = ledger.binding(at);
        return new PortStorage(level, port, false, ledger.storage(at), bound == null ? null : bound.pos());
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
        return choice == Choice.ALL;
    }

    public boolean digital() {
        return choice == Choice.ALL || choice == Choice.DIGITAL;
    }

    private boolean chests() {
        return choice == Choice.ALL || choice == Choice.CHEST;
    }

    /** The player's digital storage when this port may use it, else {@link DigitalLink#NONE}. */
    public DigitalLink link(ServerPlayer player) {
        DigitalLink link = digital() ? ItemSource.linkOf(player) : null;
        return link == null ? DigitalLink.NONE : link;
    }

    /** The bound chest, when the port may use it and it can be opened now. */
    @Nullable
    public ItemAccess chest() {
        return !here || !chests() || chest == null || !level.isLoaded(chest) || !covers() ? null : ItemAccess.at(level, chest);
    }

    private boolean covers() {
        return WrightHomes.portCovers(level.dimension(), port, level.dimension(), chest);
    }

    /** The chests it may use by their tags. */
    public StorageNet net() {
        GlobalPos at = GlobalPos.of(level.dimension(), port.immutable());
        StorageLedger ledger = StorageLedger.get(level.getServer());
        StorageNet net = choice == Choice.ALL ? SharedNets.of(level.getServer(), ledger, at) : new StorageNet(NetKey.placed(at), List.of());
        ChestTag bound = chests() && chest != null ? StorageNets.tagAt(level, chest) : null;
        // The ledger knows it as the port's own as soon as the port has been looked at.
        if (bound == null || choice == Choice.ALL && SharedNets.has(level.getServer(), ledger, at, bound)) {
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
            GlobalPos at = storage.chest == null ? null : GlobalPos.of(level.dimension(), storage.chest);
            if (bound != null) {
                ChestTag tag = StorageNets.tagAt(level, storage.chest);
                if (seen.add(tag != null ? tag.pos() : ChestSpots.normal(level, storage.chest))) {
                    parts.add(bound);
                }
            }
            if (storage.here && storage.choice == Choice.ALL) {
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
        if (!here || !chests()) {
            return null;
        }
        return choice == Choice.CHEST ? chest()
                : NetStock.forBuild(level.getServer(), net(), chest(), chest == null ? null : GlobalPos.of(level.dimension(), chest), only);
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
        return switch (choice) {
            case NONE -> Problem.NOTHING;
            case CHEST -> chestProblem();
            case DIGITAL -> !link.bound() ? Problem.NO_NETWORK : DigitalNetworks.online(level, link) ? Problem.OK : Problem.NET_OFF;
            case ALL -> {
                Problem net = Problem.OK;
                if (!(link.bound() && DigitalNetworks.online(level, link)) && chest() == null) {
                    net = !here ? Problem.NO_CHEST : NetStock.found(level.getServer(), net(), chest == null ? null : GlobalPos.of(level.dimension(), chest));
                }
                if (net == Problem.OK) {
                    yield Problem.OK;
                }
                Problem bound = chestProblem();
                yield bound != Problem.NO_CHEST ? bound : link.bound() ? Problem.NET_OFF : net;
            }
        };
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
        if (choice == Choice.CHEST) {
            ChestTag tag = WrightsConfig.chestSorting() ? StorageNets.tagAt(level, chest) : null;
            return tag == null || left.stream().allMatch(stack -> takes(tag, stack)) ? Problem.CHEST_FULL : Problem.CHEST_REFUSES;
        }
        if (choice == Choice.ALL && chest != null && chestProblem() == Problem.CHEST_GONE) {
            return Problem.CHEST_GONE;
        }
        if (choice == Choice.ALL && left.stream().anyMatch(stack -> NetStock.awayWithRoom(level.getServer(), net(), stack))) {
            return Problem.AWAY;
        }
        return !link.bound() ? Problem.FULL : DigitalNetworks.online(level, link) ? Problem.NET_FULL : Problem.NET_OFF;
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
     * The chests the wrights of a port carry between: all of its net and of the ports it works with, only its bound chest,
     * or none. Every chest one of them fetches from or brings to is one of these, on the way as well.
     */
    public static StorageNet hauls(MinecraftServer server, StorageLedger ledger, GlobalPos port) {
        if (ledger.storage(port) == Choice.ALL) {
            return SharedNets.of(server, ledger, port);
        }
        StorageNet own = ledger.net(NetKey.placed(port));
        return new StorageNet(own.key(), own.chests().stream().filter(chest -> mayUse(server, ledger, port, chest)).toList());
    }

    /** Whether a wright of that port may still fetch from this tagged chest or bring to it. The player may have changed the choice on its way. */
    static boolean mayUse(MinecraftServer server, StorageLedger ledger, GlobalPos port, ChestTag chest) {
        GlobalPos bound = ledger.binding(port);
        return switch (ledger.storage(port)) {
            // A port that has just been taken away has no chests left, but what its wrights carry still gets where it was going.
            case ALL -> SharedNets.has(server, ledger, port, chest) || !WrightLedger.get(server).knows(port.dimension(), port.pos());
            case CHEST -> bound != null && chest.standsAt(bound);
            case DIGITAL, NONE -> false;
        };
    }
}
