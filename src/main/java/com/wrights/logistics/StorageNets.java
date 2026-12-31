package com.wrights.logistics;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import com.wrights.WrightsConfig;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.drone.WrightHomes;
import com.wrights.platform.Nbt;
import com.wrights.platform.Players;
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
        /** The chest is in a chunk that is not loaded, and what was asked for has to look at it. */
        NOT_LOADED,
        /** Outside the port's area, or too far from the player for a personal chest. */
        TOO_FAR,
        /** The chest, or the port, belongs to another player. */
        NOT_YOURS,
        /** There is no tag to change. */
        NO_TAG,
        /** The chest is one of the mod's own: its role is built in, and only breaking it takes the tag away. */
        ROLE_FIXED,
        /** Tagging chests is a research project the player has not done. */
        NEEDS_RESEARCH,
        /** The chest is one of the mod's own, which are a research project the player has not done. */
        NEEDS_CHESTS,
        /** The item cannot be a machine's fuel: it does not burn, or burning it leaves something behind, as a bucket of lava does. */
        NOT_FUEL,
        /** The Machine role was asked for on a block that has no sides of its own for what goes in and comes out. */
        NOT_MACHINE,
        /** Feeding machines is a research project the player has not done. */
        NEEDS_MACHINES,
        /** The player has bound no digital storage network with the controller. */
        NO_NETWORK,
        /** The player is in Spectator, and may look but change nothing. Refused without a message. */
        LOOK_ONLY,
        /** The chest would not let its contents be moved about. Everything is where it was. */
        NOT_SORTED,
        /** The block has tags for its sides, and what was asked is for a block with one tag. */
        HAS_SIDES,
        /** The block has as many tags as one can have. */
        TOO_MANY_TAGS;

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
        return tag(player, level, pos, role, filter, port, List.of());
    }

    /**
     * Gives a block these tags for its sides, in place of what it had. Its name, priority and label stay.
     *
     * @param parts never empty: {@link #untag} takes the last one away
     */
    public static Result tagSides(ServerPlayer player, ServerLevel level, BlockPos pos, List<SideTag> parts) {
        if (!level.isLoaded(pos) || !MachineAccess.sided(level, pos)) {
            return Result.of(Outcome.NOT_STORAGE);
        }
        if (parts.stream().anyMatch(part -> part.role() == ChestRole.MACHINE) && !MachineAccess.is(level, pos)) {
            return Result.of(Outcome.NOT_MACHINE);
        }
        return tag(player, level, pos, ChestRole.MACHINE, null, null, parts);
    }

    private static Result tag(ServerPlayer player, ServerLevel level, BlockPos pos, ChestRole role, ChestFilter filter, @Nullable BlockPos port, List<SideTag> parts) {
        if (!WrightsConfig.chestSorting()) {
            return Result.of(Outcome.DISABLED);
        }
        // The same checks as binding a supply chest: a block the player may use, that holds items.
        if (!level.isLoaded(pos) || !level.mayInteract(player, pos)) {
            return Result.of(Outcome.NO_ACCESS);
        }
        if (parts.isEmpty() ? ItemAccess.at(level, pos) == null : ItemAccess.anySide(level, pos) == null) {
            return Result.of(Outcome.NOT_STORAGE);
        }
        if (parts.isEmpty() && role == ChestRole.MACHINE && !MachineAccess.is(level, pos)) {
            return Result.of(Outcome.NOT_MACHINE);
        }
        ChestRole fixed = com.wrights.block.RoleChestBlock.fixedRole(level.getBlockState(pos));
        if (fixed != null && fixed != role) {
            return Result.of(Outcome.ROLE_FIXED);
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
        // A change of role keeps the rules and the lines the chest had, unused, for when the role comes back.
        ChestTag.Settings kept = ChestTag.settings(old, role, filter);
        ChestTag tag = new ChestTag(spot, ChestSpots.partnerOf(level, pos, spot.pos()), player.getUUID(),
                home == null ? null : GlobalPos.of(level.dimension(), home.immutable()), role, kept.filter(),
                old == null ? 0 : old.priority(), old == null ? "" : old.name(), false, old == null ? ChestLabel.DEFAULT : old.label(),
                kept.restRules(), kept.restLines(), old == null ? null : old.fuel()).withOut(old == null ? null : old.out());
        tag = parts.isEmpty() ? tag : tag.withParts(parts);
        ledger.put(tag);
        if (!parts.isEmpty()) {
            // What it took or did not take was under its old tags.
            HaulPlanner.forgive(spot, level.getGameTime());
        }
        if (old == null || old.role() != role || !parts.isEmpty()) {
            // Tagged anew: a machine that was stopped for not holding what it was given gets another try.
            ledger.resume(spot);
        }
        // A remembering chest learns what is in it right away.
        ChestTag seen = StorageIndex.look(level.getServer(), ledger, spot);
        return new Result(Outcome.OK, seen == null ? tag : seen);
    }

    /** Removes a chest's tag. {@code force} lets an operator remove another player's. */
    public static Result untag(ServerPlayer player, ServerLevel level, BlockPos pos, boolean force) {
        if (!force && fixedRole(level, pos)) {
            return Result.of(Outcome.ROLE_FIXED);
        }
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
        return want(player, level, pos, 0, item, count, force);
    }

    /** @param part the block's tag the line is for: see {@link ChestTag#edit} */
    static Result want(ServerPlayer player, ServerLevel level, BlockPos pos, int part, net.minecraft.resources.ResourceLocation item, int count, boolean force) {
        ChestTag tag = tagAt(level, pos);
        SideTag side = tag == null || part == 0 ? null : tag.part(part);
        tag = side == null ? tag : tag.view(side);
        if (tag != null && tag.role() != ChestRole.REQUEST) {
            return Result.of(Outcome.NO_TAG);
        }
        // No more lines than the Storage page allows and a message to the client carries, by whatever way they are set.
        if (tag != null && count > 0 && !tag.filter().wanted().containsKey(item) && tag.filter().wanted().size() >= com.wrights.network.StoragePayloads.MAX_NAMES) {
            return Result.of(Outcome.NO_TAG);
        }
        return change(player, level, pos, force, old -> old.edit(part, one -> one.withFilter(one.filter().want(item, count))));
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
        if (next == null) {
            return Result.of(Outcome.NO_TAG);
        }
        ledger.put(next);
        return new Result(Outcome.OK, next);
    }

    /** True for one of the mod's own chests, whose tag stays for as long as the chest stands. */
    public static boolean fixedRole(ServerLevel level, BlockPos pos) {
        return level.isLoaded(pos) && com.wrights.block.RoleChestBlock.fixedRole(level.getBlockState(pos)) != null;
    }

    /** The version written into a carried tag, so later versions can still read it. */
    private static final int CARRIED_VERSION = 1;

    /**
     * Takes the tag off the chest at a block, for when the chest itself is taken out of the world, and gives it back
     * as data to keep: the role, the filter with any request lines, the priority, the name with its label and the owner. Hauls that
     * fetch from or carry to the chest are ended. {@link #putTag} puts it on a chest again, in any level.
     *
     * @return the tag as data, with its version under "v"; empty when the chest has no tag
     */
    public static CompoundTag takeTag(ServerLevel level, BlockPos pos) {
        ChestTag tag = tagAt(level, pos);
        if (tag == null) {
            return new CompoundTag();
        }
        MinecraftServer server = level.getServer();
        StorageLedger.get(server).remove(tag.pos());
        // After the tag is gone, so that nothing a wright carries is put back into the chest that is leaving.
        HaulFleet.endAt(server, tag.pos());
        CompoundTag data = new CompoundTag();
        data.putInt("v", CARRIED_VERSION);
        data.putString("role", tag.role().id());
        data.put("filter", tag.filter().save());
        data.putInt("priority", tag.priority());
        data.putString("name", tag.name());
        Nbt.putUUID(data, "owner", tag.owner());
        if (StorageLedger.get(server).routes().uses(tag.pos())) {
            // The player's own routes that end here follow the chest to where it is put down.
            ChestTag.writePos(data, "route", tag.pos());
        }
        // How the name is shown on the chest's front. Only what differs from the plain label is written, so data from before
        // there were labels reads as it always did and the version stays the same.
        tag.label().save(data);
        // What the chest keeps unused from other roles. Written only when there is any, so the version stays the same.
        if (tag.restRules() != null) {
            data.put("rest_rules", tag.restRules().save());
        }
        if (tag.restLines() != null) {
            data.put("rest_lines", tag.restLines().save());
        }
        if (tag.fuel() != null) {
            data.put("fuel", ChestTag.saveFuel(tag.fuel()));
        }
        if (tag.sided()) {
            data.put("parts", ChestTag.saveParts(tag.parts()));
        }
        if (tag.out() != null) {
            data.put("out", tag.out().save());
        }
        sync(server, tag.owner());
        return data;
    }

    /**
     * Puts a tag that {@link #takeTag} gave on the chest at a block. The owner is kept. The chest joins the net of
     * the owner's nearest placed port that covers the new place, and the owner's personal net when there is none.
     * The owner need not be online or near: the chest was theirs before it was moved. A chest that cannot be opened
     * where it stands, under a solid block, is tagged all the same and is out of reach until it is freed.
     *
     * @return false, with nothing changed, when the data is empty, damaged or from a newer version, the block is not
     *         loaded or holds no items, the chest already has a tag, or the tag had no owner and no port covers the place
     */
    public static boolean putTag(ServerLevel level, BlockPos pos, CompoundTag data) {
        if (level == null || pos == null || data == null || data.isEmpty() || Nbt.getInt(data, "v") < 1 || Nbt.getInt(data, "v") > CARRIED_VERSION
                || !Nbt.hasUUID(data, "owner")) {
            return false;
        }
        ChestRole role = ChestRole.byId(Nbt.getString(data, "role"));
        // A chest set down where it cannot be opened is tagged all the same, and is out of reach until it is freed.
        if (role == null || !level.isLoaded(pos) || ItemAccess.anySide(level, pos) == null && !ChestSpots.blocked(level, pos)) {
            return false;
        }
        ChestRole fixed = com.wrights.block.RoleChestBlock.fixedRole(level.getBlockState(pos));
        if (fixed != null && fixed != role) {
            return false;
        }
        MinecraftServer server = level.getServer();
        StorageLedger ledger = StorageLedger.get(server);
        GlobalPos spot = ChestSpots.normal(level, pos);
        if (ledger.tag(spot) != null) {
            return false;
        }
        UUID owner = Nbt.getUUID(data, "owner");
        BlockPos home = WrightHomes.closestPort(level, pos, owner, true);
        if (home == null && owner.equals(ChestTag.NOBODY)) {
            // Nobody's chest belongs to a port without an owner, and has no personal net to fall back on.
            return false;
        }
        ledger.put(new ChestTag(spot, ChestSpots.partnerOf(level, pos, spot.pos()), owner, home == null ? null : GlobalPos.of(level.dimension(), home.immutable()),
                role, ChestFilter.load(Nbt.getCompound(data, "filter")), Nbt.getInt(data, "priority"), Nbt.getString(data, "name"), false, ChestLabel.load(data),
                data.contains("rest_rules") ? ChestFilter.load(Nbt.getCompound(data, "rest_rules")) : null,
                data.contains("rest_lines") ? ChestFilter.load(Nbt.getCompound(data, "rest_lines")) : null, ChestTag.loadFuel(data), ChestTag.loadParts(data), ChestTag.loadOut(data)));
        GlobalPos before = ChestTag.readPos(data, "route");
        if (before != null && ledger.tag(before) == null) {
            ledger.routes().chestMoved(owner, before, spot);
        }
        StorageIndex.look(server, ledger, spot);
        sync(server, owner);
        return true;
    }

    /**
     * A chest whose port is gone is not left in a net that nothing hauls for. It joins its owner's nearest placed
     * port that covers it, and their personal net when there is none, where it waits for a port: see
     * {@link #takeIn}. Role, filter, name and all else are kept. Called when the index looks at the chest, so no
     * tick scans for it. A port in a chunk that is not loaded is not gone.
     */
    static ChestTag rehome(MinecraftServer server, StorageLedger ledger, ServerLevel level, ChestTag chest) {
        GlobalPos port = chest.port();
        if (port == null) {
            // One of the mod's own chests is there for wrights. An ordinary chest from before the port was, waits to be tagged again.
            BlockPos near = !chest.bound() && fixedRole(level, chest.pos().pos()) ? WrightHomes.closestPort(level, chest.pos().pos(), chest.owner(), true) : null;
            return near == null ? chest : join(server, ledger, chest, GlobalPos.of(level.dimension(), near.immutable()));
        }
        if (chest.bound()) {
            // The chest a port was bound to follows that port. With the port gone it follows another one bound to it.
            return letGo(server, chest) ? handOver(server, ledger, chest, port) : chest;
        }
        ServerLevel home = server.getLevel(port.dimension());
        if (home == null || !home.isLoaded(port.pos()) || home.getBlockEntity(port.pos()) instanceof WrightportBlockEntity) {
            return chest;
        }
        BlockPos next = WrightHomes.closestPort(level, chest.pos().pos(), chest.owner(), true);
        if (next == null && chest.owner().equals(ChestTag.NOBODY)) {
            // Nobody's chest has no personal net to wait in.
            return chest;
        }
        ChestTag moved = chest.withPort(next == null ? null : GlobalPos.of(level.dimension(), next.immutable()));
        ledger.put(moved);
        ledger.portless(moved.pos(), next == null);
        joined(server, moved);
        return moved;
    }

    private static ChestTag join(MinecraftServer server, StorageLedger ledger, ChestTag chest, GlobalPos port) {
        ChestTag moved = chest.withPort(port);
        ledger.put(moved);
        ledger.portless(moved.pos(), false);
        joined(server, moved);
        return moved;
    }

    /**
     * A port stands here now. The owner's chests that lost their port, and the mod's own chests that never had one, join
     * a port when this one covers them: the nearest, when more than one has come. A chest that is not loaded joins when
     * the index looks at it.
     */
    private static void takeIn(MinecraftServer server, StorageLedger ledger, ServerLevel level, GlobalPos at, WrightportBlockEntity port) {
        if (port.owner() == null) {
            return;
        }
        Set<GlobalPos> waiting = new java.util.LinkedHashSet<>(ledger.portless());
        for (ChestTag chest : ledger.ownedBy(port.owner())) {
            if (chest.port() == null && !chest.bound() && chest.pos().dimension().equals(level.dimension()) && fixedRole(level, chest.pos().pos())) {
                waiting.add(chest.pos());
            }
        }
        for (GlobalPos pos : waiting) {
            ChestTag chest = ledger.tag(pos);
            if (chest == null || chest.port() != null) {
                ledger.portless(pos, false);
            } else if (chest.owner().equals(port.owner()) && WrightHomes.portCovers(level.dimension(), at.pos(), pos.dimension(), pos.pos())) {
                BlockPos nearest = WrightHomes.closestPort(level, pos.pos(), chest.owner(), true);
                join(server, ledger, chest, nearest == null ? at : GlobalPos.of(level.dimension(), nearest));
            }
        }
    }

    /** Whether the port that a bound chest's tag names is gone or bound to something else. A port that is not loaded is neither. */
    private static boolean letGo(MinecraftServer server, ChestTag chest) {
        ServerLevel level = server.getLevel(chest.port().dimension());
        if (level == null || !level.isLoaded(chest.port().pos())) {
            return false;
        }
        return !(level.getBlockEntity(chest.port().pos()) instanceof WrightportBlockEntity port) || port.supplyChest() == null
                || !chest.standsAt(GlobalPos.of(level.dimension(), port.supplyChest()));
    }

    /**
     * The tag of a bound chest goes to another port bound to the same chest, as {@code from} has let it go.
     *
     * @return the tag as it is now: the same one when no other port is bound to the chest
     */
    private static ChestTag handOver(MinecraftServer server, StorageLedger ledger, ChestTag chest, @Nullable GlobalPos from) {
        for (GlobalPos port : ledger.portsBoundTo(chest)) {
            ServerLevel level = server.getLevel(port.dimension());
            if (port.equals(from) || level == null) {
                continue;
            }
            UUID owner = chest.owner();
            if (level.isLoaded(port.pos())) {
                if (!(level.getBlockEntity(port.pos()) instanceof WrightportBlockEntity next)) {
                    continue;
                }
                owner = next.owner() == null ? ChestTag.NOBODY : next.owner();
            }
            // What the player has set on it stays. To another player's port it is a newly bound chest.
            ChestTag moved = owner.equals(chest.owner()) ? chest.withPort(port)
                    : new ChestTag(chest.pos(), chest.other(), owner, port, ChestRole.STORAGE, ChestFilter.any(), 0, "", true);
            ledger.put(moved);
            joined(server, moved);
            return moved;
        }
        return chest;
    }

    /** A placed port was taken away. A chest it shared with other ports goes on as theirs. */
    public static void portGone(ServerLevel level, BlockPos port) {
        MinecraftServer server = level.getServer();
        StorageLedger ledger = StorageLedger.get(server);
        GlobalPos at = GlobalPos.of(level.dimension(), port.immutable());
        ledger.setBinding(at, null);
        ledger.setStorage(at, null);
        ledger.routes().portGone(at);
        for (ChestTag chest : ledger.net(NetKey.placed(at)).chests()) {
            if (chest.bound()) {
                handOver(server, ledger, chest, at);
            }
        }
    }

    /** Half of a double chest was broken. The ports bound to that half are bound to the half that is left. */
    static void halfGone(MinecraftServer server, StorageLedger ledger, GlobalPos gone, GlobalPos left) {
        ChestTag there = new ChestTag(gone, null, ChestTag.NOBODY, null, ChestRole.STORAGE, ChestFilter.any(), 0, "", false);
        for (GlobalPos port : ledger.portsBoundTo(there)) {
            ledger.setBinding(port, left);
            ServerLevel level = server.getLevel(port.dimension());
            if (level != null && level.isLoaded(port.pos()) && level.getBlockEntity(port.pos()) instanceof WrightportBlockEntity entity) {
                entity.setSupplyChest(left.pos());
            }
        }
    }

    private static void joined(MinecraftServer server, ChestTag chest) {
        HaulPlanner.wake(server, chest.port());
        ChestPlates.changed(server, chest);
        sync(server, chest.owner());
    }

    /** Sends the owner their tags again when they are online. */
    private static void sync(MinecraftServer server, UUID owner) {
        ServerPlayer player = server.getPlayerList().getPlayer(owner);
        if (player != null) {
            StorageSync.push(player);
        }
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

    /** The player's personal net, with the chest their job is bound to when its tag names a port. */
    public static StorageNet storesOfPlayer(MinecraftServer server, UUID player, @Nullable ChestTag bound) {
        StorageNet net = netOfPlayer(server, player);
        if (bound == null || net.chests().contains(bound)) {
            return net;
        }
        List<ChestTag> chests = new ArrayList<>(net.chests());
        chests.add(bound);
        return new StorageNet(net.key(), chests);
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
            // Every time, not once: a world from before several ports could share a chest has no such note.
            ledger.setBinding(at, port.supplyChest() == null ? null : GlobalPos.of(at.dimension(), port.supplyChest()));
            if (ledger.adoptPort(at) && port.supplyChest() != null) {
                bind(ledger, level, port.supplyChest(), port.owner(), at);
            }
            ledger.setStorage(at, port.pickedStorage());
            takeIn(server, ledger, level, at, port);
        }
    }

    /** Turns the player's bound chest into a storage tag in their personal net, once per player. */
    public static void adoptPlayer(ServerPlayer player) {
        MinecraftServer server = player.level().getServer();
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
        ledger.setBinding(at, chest == null ? null : GlobalPos.of(level.dimension(), chest.immutable()));
        if (chest == null && ledger.storage(at) == PortStorage.Choice.CHEST) {
            // It would be left with nothing to use. It goes back to what a port without a chest uses.
            if (level.getBlockEntity(port) instanceof WrightportBlockEntity entity) {
                entity.setStorage(null);
            }
            ledger.setStorage(at, null);
        }
        unbind(level.getServer(), ledger, NetKey.placed(at));
        if (chest != null) {
            bind(ledger, level, chest, owner, at);
        }
    }

    /**
     * The player picks which storage a port uses. Only its owner may. What its wrights carry between chests now is brought
     * where it still may go, and else back.
     *
     * @return false, with nothing changed, when the port is not theirs or not there
     */
    public static boolean pickStorage(ServerPlayer player, BlockPos at, PortStorage.Choice picked) {
        ServerLevel level = Players.level(player);
        if (!level.isLoaded(at) || !(level.getBlockEntity(at) instanceof WrightportBlockEntity port)
                || port.owner() != null && !port.owner().equals(player.getUUID())) {
            return false;
        }
        GlobalPos spot = GlobalPos.of(level.dimension(), at.immutable());
        port.setStorage(picked);
        StorageLedger.get(level.getServer()).setStorage(spot, picked);
        HaulPlanner.wake(level.getServer(), spot);
        return true;
    }

    /** The player ticks one place on or off for a port, and the other places stay as they are. As {@link #pickStorage}. */
    public static boolean tickStorage(ServerPlayer player, BlockPos at, PortStorage.Place place, boolean on) {
        ServerLevel level = Players.level(player);
        return level.isLoaded(at) && level.getBlockEntity(at) instanceof WrightportBlockEntity port && pickStorage(player, at, port.storage().with(place, on));
    }

    /** The player's bound chest changed. */
    public static void playerChestBound(ServerPlayer player, @Nullable GlobalPos chest) {
        MinecraftServer server = player.level().getServer();
        if (server == null) {
            return;
        }
        StorageLedger ledger = StorageLedger.get(server);
        ledger.adoptPlayer(player.getUUID());
        unbind(server, ledger, NetKey.personal(player.getUUID()));
        ServerLevel level = chest == null ? null : server.getLevel(chest.dimension());
        if (level != null) {
            bind(ledger, level, chest.pos(), player.getUUID(), null);
        }
    }

    private static void unbind(MinecraftServer server, StorageLedger ledger, NetKey net) {
        for (ChestTag tag : ledger.net(net).chests()) {
            // A chest that is here because the port shares it has its tag from another port.
            if (tag.bound() && tag.net().equals(net) && handOver(server, ledger, tag, net.port()) == tag) {
                ledger.remove(tag.pos());
            }
        }
    }

    /** A chest that already has a tag keeps it. */
    private static void bind(StorageLedger ledger, ServerLevel level, BlockPos chest, @Nullable UUID owner, @Nullable GlobalPos port) {
        // The chest may be in a chunk that is not loaded. Then the tag is put where the binding points,
        // and the index moves it to the right half of a double chest when it first looks.
        GlobalPos spot = ChestSpots.normal(level, chest);
        ChestTag old = tagAt(level, chest);
        if (old != null) {
            if (port != null && old.bound() && old.port() != null && letGo(level.getServer(), old)) {
                handOver(level.getServer(), ledger, old, old.port());
            }
            return;
        }
        ledger.put(new ChestTag(spot, level.isLoaded(chest) ? ChestSpots.partnerOf(level, chest, spot.pos()) : null,
                owner, port, ChestRole.STORAGE, ChestFilter.any(), 0, "", true));
    }
}
