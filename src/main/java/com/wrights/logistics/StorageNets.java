package com.wrights.logistics;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import com.wrights.WrightsConfig;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.drone.WrightHomes;
import com.wrights.schematic.SchematicLibrary;

/**
 * Tagging chests and finding the net a chest or a port belongs to. This is the server's side of it:
 * the command uses it now and the menus will later.
 */
public final class StorageNets {
    public enum Outcome {
        OK,
        /** Chest sorting is switched off on this server. */
        DISABLED,
        /** The block holds no items, or it is a chest that cannot be opened. */
        NOT_STORAGE,
        /** The player may not use that block, or it is not loaded. */
        NO_ACCESS,
        /** Outside the port's area, or too far from the player for a personal chest. */
        TOO_FAR,
        /** The chest, or the port, belongs to another player. */
        NOT_YOURS,
        /** There is no tag to change. */
        NO_TAG;

        public String messageKey() {
            return "commands.wrights.storage." + name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    public record Result(Outcome outcome, @Nullable ChestTag tag) {
        public boolean ok() {
            return outcome == Outcome.OK;
        }

        static Result of(Outcome outcome) {
            return new Result(outcome, null);
        }
    }

    /**
     * Ports that have loaded and may still have an old bound chest to turn into a tag. Emptied every tick.
     * It is not cleared when a server starts: the ports near spawn load before that.
     */
    private static final Set<GlobalPos> LOADED_PORTS = new HashSet<>();

    private StorageNets() {
    }

    /**
     * Tags a chest for the player. It joins the net of the player's nearest placed port that covers it,
     * and the player's personal net when there is none.
     */
    public static Result tag(ServerPlayer player, ServerLevel level, BlockPos pos, ChestRole role, ChestFilter filter) {
        return tag(player, level, pos, role, filter, null);
    }

    /**
     * @param port the placed port whose net the chest joins, or null to pick as {@link #tag(ServerPlayer, ServerLevel, BlockPos, ChestRole, ChestFilter)} does
     */
    public static Result tag(ServerPlayer player, ServerLevel level, BlockPos pos, ChestRole role, ChestFilter filter, @Nullable BlockPos port) {
        if (!WrightsConfig.chestSorting()) {
            return Result.of(Outcome.DISABLED);
        }
        // The same checks as binding a supply chest: a block the player may use, that holds items.
        if (!level.isLoaded(pos) || !level.mayInteract(player, pos)) {
            return Result.of(Outcome.NO_ACCESS);
        }
        if (ItemAccess.at(level, pos) == null) {
            return Result.of(Outcome.NOT_STORAGE);
        }
        StorageLedger ledger = StorageLedger.get(level.getServer());
        GlobalPos spot = ChestSpots.normal(level, pos);
        ChestTag old = ledger.tag(spot);
        if (old != null && !old.ownedBy(player.getUUID())) {
            return Result.of(Outcome.NOT_YOURS);
        }
        BlockPos home = port;
        if (home != null) {
            if (!level.isLoaded(home) || !(level.getBlockEntity(home) instanceof WrightportBlockEntity entity)) {
                return Result.of(Outcome.NO_ACCESS);
            }
            if (entity.owner() != null && !entity.owner().equals(player.getUUID())) {
                return Result.of(Outcome.NOT_YOURS);
            }
            if (!WrightHomes.portCovers(level.dimension(), home, level.dimension(), pos)) {
                return Result.of(Outcome.TOO_FAR);
            }
        } else {
            home = WrightHomes.closestPort(level, pos, player.getUUID(), true);
        }
        if (home == null) {
            double range = WrightsConfig.MAX_RANGE.getAsInt();
            if (player.level() != level || player.distanceToSqr(Vec3.atCenterOf(pos)) > range * range) {
                return Result.of(Outcome.TOO_FAR);
            }
        }
        ChestFilter kept = switch (role) {
            case DUMP -> ChestFilter.any();
            case REQUEST -> filter == null ? ChestFilter.request(java.util.Map.of()) : ChestFilter.request(filter.wanted());
            case STORAGE, SUPPLY -> filter == null || !filter.wanted().isEmpty() ? ChestFilter.any() : filter;
        };
        ChestTag tag = new ChestTag(spot, ChestSpots.partnerOf(level, pos, spot.pos()), player.getUUID(),
                home == null ? null : GlobalPos.of(level.dimension(), home.immutable()), role, kept,
                old == null ? 0 : old.priority(), old == null ? "" : old.name(), false);
        ledger.put(tag);
        // A remembering chest learns what is in it right away.
        ChestTag seen = StorageIndex.look(level.getServer(), ledger, spot);
        return new Result(Outcome.OK, seen == null ? tag : seen);
    }

    /** Removes a chest's tag. {@code force} lets an operator remove another player's. */
    public static Result untag(ServerPlayer player, ServerLevel level, BlockPos pos, boolean force) {
        return change(player, level, pos, force, null);
    }

    public static Result setPriority(ServerPlayer player, ServerLevel level, BlockPos pos, int priority, boolean force) {
        return change(player, level, pos, force, tag -> tag.withPriority(priority));
    }

    public static Result setName(ServerPlayer player, ServerLevel level, BlockPos pos, String name, boolean force) {
        return change(player, level, pos, force, tag -> tag.withName(name));
    }

    /** Sets one line of a request chest: keep {@code count} of {@code item}. Zero removes the line. */
    public static Result want(ServerPlayer player, ServerLevel level, BlockPos pos, net.minecraft.resources.ResourceLocation item, int count, boolean force) {
        ChestTag tag = tagAt(level, pos);
        if (tag != null && tag.role() != ChestRole.REQUEST) {
            return Result.of(Outcome.NO_TAG);
        }
        return change(player, level, pos, force, old -> old.withFilter(old.filter().want(item, count)));
    }

    private static Result change(ServerPlayer player, ServerLevel level, BlockPos pos, boolean force,
            @Nullable java.util.function.UnaryOperator<ChestTag> edit) {
        StorageLedger ledger = StorageLedger.get(level.getServer());
        ChestTag tag = tagAt(level, pos);
        if (tag == null) {
            return Result.of(Outcome.NO_TAG);
        }
        if (!force && !tag.ownedBy(player.getUUID())) {
            return Result.of(Outcome.NOT_YOURS);
        }
        if (edit == null) {
            ledger.remove(tag.pos());
            return new Result(Outcome.OK, tag);
        }
        ChestTag next = edit.apply(tag);
        ledger.put(next);
        return new Result(Outcome.OK, next);
    }

    /** The tag of the chest at a block, asked through either half of a double chest. Null without one. */
    public static ChestTag tagAt(ServerLevel level, BlockPos pos) {
        if (level == null || pos == null) {
            return null;
        }
        StorageLedger ledger = StorageLedger.get(level.getServer());
        ChestTag tag = ledger.tag(ChestSpots.normal(level, pos));
        // A tag taken over while its chunk was not loaded may still sit on the other half.
        return tag != null ? tag : ledger.tag(GlobalPos.of(level.dimension(), pos.immutable()));
    }

    public static StorageNet netOfPort(ServerLevel level, BlockPos port) {
        return StorageLedger.get(level.getServer()).net(NetKey.placed(GlobalPos.of(level.dimension(), port.immutable())));
    }

    public static StorageNet netOfPlayer(MinecraftServer server, UUID player) {
        return StorageLedger.get(server).net(NetKey.personal(player));
    }

    public static List<ChestTag> list(MinecraftServer server, UUID owner) {
        return new ArrayList<>(StorageLedger.get(server).ownedBy(owner));
    }

    // The old single bound chest.

    /** A port block entity has loaded. Its bound chest is looked at on the next tick, not while the chunk loads. */
    public static void portLoaded(ServerLevel level, BlockPos port) {
        LOADED_PORTS.add(GlobalPos.of(level.dimension(), port.immutable()));
    }

    /** Turns the bound chest of each newly loaded port into a storage tag, once per port. */
    public static void adoptLoadedPorts(MinecraftServer server) {
        if (LOADED_PORTS.isEmpty()) {
            return;
        }
        StorageLedger ledger = StorageLedger.get(server);
        for (GlobalPos at : List.copyOf(LOADED_PORTS)) {
            LOADED_PORTS.remove(at);
            ServerLevel level = server.getLevel(at.dimension());
            if (level == null || !level.isLoaded(at.pos())
                    || !(level.getBlockEntity(at.pos()) instanceof WrightportBlockEntity port)) {
                continue;
            }
            if (ledger.adoptPort(at) && port.supplyChest() != null) {
                bind(ledger, level, port.supplyChest(), port.owner(), at);
            }
        }
    }

    /** Turns the player's bound chest into a storage tag in their personal net, once per player. */
    public static void adoptPlayer(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        StorageLedger ledger = StorageLedger.get(server);
        GlobalPos chest = SchematicLibrary.get(server).supply(player.getUUID());
        if (ledger.adoptPlayer(player.getUUID()) && chest != null) {
            ServerLevel level = server.getLevel(chest.dimension());
            if (level != null) {
                bind(ledger, level, chest.pos(), player.getUUID(), null);
            }
        }
    }

    /** The port's bound chest changed. The tag that followed the old one goes, the new chest gets one. */
    public static void portChestBound(ServerLevel level, BlockPos port, @Nullable BlockPos chest, @Nullable UUID owner) {
        StorageLedger ledger = StorageLedger.get(level.getServer());
        GlobalPos at = GlobalPos.of(level.dimension(), port.immutable());
        ledger.adoptPort(at);
        unbind(ledger, NetKey.placed(at));
        if (chest != null) {
            bind(ledger, level, chest, owner, at);
        }
    }

    /** The player's bound chest changed. */
    public static void playerChestBound(ServerPlayer player, @Nullable GlobalPos chest) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        StorageLedger ledger = StorageLedger.get(server);
        ledger.adoptPlayer(player.getUUID());
        unbind(ledger, NetKey.personal(player.getUUID()));
        ServerLevel level = chest == null ? null : server.getLevel(chest.dimension());
        if (level != null) {
            bind(ledger, level, chest.pos(), player.getUUID(), null);
        }
    }

    private static void unbind(StorageLedger ledger, NetKey net) {
        for (ChestTag tag : ledger.net(net).chests()) {
            if (tag.bound()) {
                ledger.remove(tag.pos());
            }
        }
    }

    /** A chest that already has a tag keeps it. */
    private static void bind(StorageLedger ledger, ServerLevel level, BlockPos chest, @Nullable UUID owner, @Nullable GlobalPos port) {
        // The chest may be in a chunk that is not loaded. Then the tag is put where the binding points,
        // and the index moves it to the right half of a double chest when it first looks.
        GlobalPos spot = ChestSpots.normal(level, chest);
        if (ledger.tag(spot) != null || ledger.tag(GlobalPos.of(level.dimension(), chest.immutable())) != null) {
            return;
        }
        ledger.put(new ChestTag(spot, level.isLoaded(chest) ? ChestSpots.partnerOf(level, chest, spot.pos()) : null,
                owner, port, ChestRole.STORAGE, ChestFilter.any(), 0, "", true));
    }
}
