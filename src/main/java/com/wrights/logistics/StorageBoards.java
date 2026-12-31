package com.wrights.logistics;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.WrightsConfig;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.drone.Swarm;
import com.wrights.logistics.StorageNets.Outcome;
import com.wrights.logistics.StorageNets.Result;
import com.wrights.network.BlueprintPayloads;
import com.wrights.network.StoragePayloads;
import com.wrights.storage.DigitalLink;

/**
 * The server's side of the Storage page: what one net looks like to the player who owns it, and the changes
 * that player makes from the page. A player is only ever shown, and only ever changes, their own chests.
 */
public final class StorageBoards {
    private static final ResourceLocation UNKNOWN_BLOCK = BuiltInRegistries.BLOCK.getKey(Blocks.AIR);

    /** The net and page each player last asked for, so that a change they make shows at once. */
    private record Watch(Optional<GlobalPos> port, int page) {
    }

    private static final Map<UUID, Watch> WATCHING = new HashMap<>();

    private StorageBoards() {
    }

    public static void reset() {
        WATCHING.clear();
        DigitalItems.reset();
        OwnedCounts.reset();
    }

    public static void forget(ServerPlayer player) {
        WATCHING.remove(player.getUUID());
        DigitalItems.forget(player);
        OwnedCounts.forget(player);
    }

    /** Tells the player how many chests they have and how many things are wrong. */
    public static StorageBoard.Counts askCounts(ServerPlayer player) {
        StorageBoard.Counts counts = counts(player);
        PacketDistributor.sendToPlayer(player, new StoragePayloads.CountView(counts));
        return counts;
    }

    /** All the player's own chests in numbers. */
    public static StorageBoard.Counts counts(ServerPlayer player) {
        if (!WrightsConfig.chestSorting() || !StorageEdits.unlocked(player)) {
            return StorageBoard.Counts.NONE;
        }
        UUID id = player.getUUID();
        StorageLedger ledger = StorageLedger.get(player.level().getServer());
        List<Integer> roles = new ArrayList<>(java.util.Collections.nCopies(ChestRole.values().length, 0));
        for (ChestTag chest : ledger.ownedBy(id)) {
            roles.set(chest.role().ordinal(), roles.get(chest.role().ordinal()) + 1);
        }
        List<GlobalPos> nets = nets(ledger, player);
        boolean out = nets.stream().map(port -> home(player.level().getServer(), port)).anyMatch(home -> home != null && digitalOut(player, ledger, home));
        int problems = (int) StorageSync.waits(player).stream().filter(wait -> wait.reason().warns()).count() + heldPorts(ledger, player).size() + (out ? 1 : 0);
        return new StorageBoard.Counts(nets.size() + (own(ledger.net(NetKey.personal(id)), id).isEmpty() ? 0 : 1), problems, out, roles);
    }

    @javax.annotation.Nullable
    private static WrightportBlockEntity home(MinecraftServer server, GlobalPos port) {
        ServerLevel level = server.getLevel(port.dimension());
        return level != null && level.isLoaded(port.pos()) && level.getBlockEntity(port.pos()) instanceof WrightportBlockEntity home ? home : null;
    }

    /** Whether the wrights of this port of the player's should carry to the digital storage, and cannot get to it. */
    private static boolean digitalOut(ServerPlayer player, StorageLedger ledger, WrightportBlockEntity home) {
        GlobalPos port = GlobalPos.of(home.getLevel().dimension(), home.getBlockPos());
        DigitalLink link = DigitalStore.link(player.level().getServer(), player.getUUID());
        return player.getUUID().equals(home.owner()) && link.bound() && ledger.storage(port).digital() && ledger.digital(port, home.owner()).on()
                && !DigitalStore.reachable((ServerLevel) home.getLevel(), link);
    }

    /** The player's ports where something waits because no chest took it, the nearest first. */
    private static List<GlobalPos> heldPorts(StorageLedger ledger, ServerPlayer player) {
        List<GlobalPos> ports = new ArrayList<>();
        for (GlobalPos port : ledger.heldPorts()) {
            WrightportBlockEntity home = ledger.held(port).isEmpty() ? null : home(player.level().getServer(), port);
            if (home != null && player.getUUID().equals(home.owner())) {
                ports.add(port);
            }
        }
        ports.sort(Comparator.comparing((GlobalPos at) -> !at.dimension().equals(player.level().dimension()))
                .thenComparingDouble(at -> at.pos().distSqr(player.blockPosition())));
        return ports;
    }

    /** Answers the page: sends the net it asked for. */
    public static StoragePayloads.PageView ask(ServerPlayer player, StoragePayloads.PageAsk ask) {
        StoragePayloads.PageView view = view(player, ask.port(), ask.auto(), ask.page());
        WATCHING.put(player.getUUID(), new Watch(view.port(), view.page()));
        PacketDistributor.sendToPlayer(player, view);
        StorageSync.sendWaits(player, false);
        askCounts(player);
        return view;
    }

    /**
     * One net as the page shows it to this player.
     *
     * @param asked the placed port whose net is wanted, or empty for the personal net
     * @param auto  pick for the player: their nearest port with tagged chests, else the personal net
     */
    public static StoragePayloads.PageView view(ServerPlayer player, Optional<GlobalPos> asked, boolean auto, int page) {
        MinecraftServer server = player.level().getServer();
        UUID id = player.getUUID();
        if (!WrightsConfig.chestSorting() || !StorageEdits.unlocked(player)) {
            return new StoragePayloads.PageView(asked, false, List.of(), List.of(), 0, 0, List.of(), 0, 1, List.of());
        }
        StorageLedger ledger = StorageLedger.get(server);
        List<GlobalPos> nets = nets(ledger, player);
        Optional<GlobalPos> port = auto ? nets.stream().findFirst() : asked;
        NetKey key = port.map(NetKey::placed).orElseGet(() -> NetKey.personal(id));
        List<ChestTag> mine = own(ledger.net(key), id);

        List<StorageBoard.Row> rows = new ArrayList<>();
        Map<ResourceLocation, Long> counts = new LinkedHashMap<>();
        // The network block of a placed port's owner, to mark the chests that network sees.
        GlobalPos network = port.map(at -> server.getLevel(at.dimension()) instanceof ServerLevel world && world.isLoaded(at.pos())
                && world.getBlockEntity(at.pos()) instanceof WrightportBlockEntity home ? DigitalStore.link(server, home.owner()).pos() : null).orElse(null);
        long now = server.overworld().getGameTime();
        for (ChestTag chest : mine) {
            StorageIndex.Entry seen = StorageIndex.of(chest.pos());
            rows.add(StorageBoard.row(chest, seen, block(server, chest.pos())).inDigital(network != null && DigitalSeen.part(chest.pos(), network, now))
                    .stopped(ledger.stopped(chest.pos())).looks(chest.label().color(), ChestPlates.icon(chest, seen), machine(server, chest.pos())));
            if (!DigitalItems.counted(player, chest.pos())) {
                seen.counts().forEach((item, count) -> counts.merge(BuiltInRegistries.ITEM.getKey(item), (long) count, Long::sum));
            }
        }
        List<StorageBoard.Total> totals = StorageBoard.totals(counts);
        int pages = StorageBoard.pages(totals.size());
        int shown = Math.clamp(page, 0, pages - 1);

        int wrights = 0;
        int carrying = 0;
        Optional<StorageBoard.Digital> digital = Optional.empty();
        Map<ResourceLocation, Long> waiting = new LinkedHashMap<>();
        Map<ResourceLocation, Long> held = new LinkedHashMap<>();
        ServerLevel level = port.map(at -> server.getLevel(at.dimension())).orElse(null);
        if (level != null && level.isLoaded(port.get().pos()) && level.getBlockEntity(port.get().pos()) instanceof WrightportBlockEntity home
                && (home.owner() == null || home.owner().equals(id))) {
            Set<UUID> out = new HashSet<>();
            for (HaulTrip trip : ledger.trips()) {
                if (trip.port().equals(port.get())) {
                    out.add(trip.unit());
                }
            }
            for (Swarm.Unit unit : home.swarm().units()) {
                wrights++;
                carrying += out.contains(unit.id()) ? 1 : 0;
            }
            stuck(server, ledger, level, port.get(), mine)
                    .forEach((item, count) -> waiting.merge(BuiltInRegistries.ITEM.getKey(item), (long) count, Long::sum));
            // Only the port's owner is told what waits at it, and only they can take it.
            if (id.equals(home.owner())) {
                ledger.held(port.get()).forEach(stack -> held.merge(BuiltInRegistries.ITEM.getKey(stack.getItem()), (long) stack.getCount(), Long::sum));
            }
            DigitalLink link = DigitalStore.link(server, home.owner());
            if (link.bound()) {
                // What the network holds is not counted here: the page asks for that by itself, see DigitalItems.
                DigitalMember member = ledger.digital(port.get(), home.owner()).of(id);
                digital = Optional.of(new StorageBoard.Digital(link.pos(), block(server, link.pos()), member.on(), member.priority(), DigitalStore.reachable(level, link),
                        ledger.storage(port.get()).digital()));
            }
        }
        if (port.isEmpty()) {
            // The personal net has no port to carry for it. The switch is the player's own, for all their ports.
            DigitalLink link = DigitalStore.link(server, id);
            ServerLevel there = link.bound() ? server.getLevel(link.pos().dimension()) : null;
            if (link.bound()) {
                DigitalMember member = ledger.digital(id);
                digital = Optional.of(new StorageBoard.Digital(link.pos(), block(server, link.pos()), member.on(), member.priority(),
                        there != null && DigitalStore.reachable(there, link), true));
            }
        }
        // A port without the storage network ticked shares nothing, whatever ports it works with.
        int sharing = port.isEmpty() || !ledger.storage(port.get()).network() ? 0
                : (int) SharedNets.with(server, port.get()).stream().map(at -> GlobalPos.of(port.get().dimension(), at))
                        .filter(at -> !at.equals(port.get()) && ledger.storage(at).network()).count();
        // Nothing waits at the port shown: what waits at another of the player's ports is told of, the nearest first,
        // so the page says it wherever it was opened from. Each port's is taken on its own.
        Optional<GlobalPos> heldPort = held.isEmpty() ? Optional.empty() : port;
        int heldMore = 0;
        List<GlobalPos> others = heldPorts(ledger, player);
        port.ifPresent(others::remove);
        if (held.isEmpty() && !others.isEmpty()) {
            heldPort = Optional.of(others.removeFirst());
            ledger.held(heldPort.get()).forEach(stack -> held.merge(BuiltInRegistries.ITEM.getKey(stack.getItem()), (long) stack.getCount(), Long::sum));
        }
        heldMore = others.size();
        return new StoragePayloads.PageView(port, !own(ledger.net(NetKey.personal(id)), id).isEmpty(), nets, StorageBoard.ordered(rows), carrying, wrights,
                StorageBoard.page(totals, shown), shown, pages, StorageBoard.noRoom(waiting), digital, StorageBoard.noRoom(held), heldPort, heldMore, sharing);
    }

    /**
     * The owner takes what waits at their port, from the Storage page: into the inventory as far as it has room,
     * and the rest stays. From anywhere the page is read: the port is theirs, and what waits at it is too.
     */
    public static Outcome takeHeld(ServerPlayer player, StoragePayloads.PageHeld ask) {
        Outcome outcome = player.isSpectator() ? Outcome.LOOK_ONLY : !WrightsConfig.chestSorting() ? Outcome.DISABLED
                : !StorageEdits.unlocked(player) ? Outcome.NEEDS_RESEARCH : Outcome.OK;
        ServerLevel level = player.level().getServer().getLevel(ask.port().dimension());
        if (outcome == Outcome.OK && (level == null || !level.isLoaded(ask.port().pos()) || !(level.getBlockEntity(ask.port().pos()) instanceof WrightportBlockEntity))) {
            outcome = Outcome.NO_ACCESS;
        }
        if (outcome == Outcome.OK && !player.getUUID().equals(((WrightportBlockEntity) level.getBlockEntity(ask.port().pos())).owner())) {
            outcome = Outcome.NOT_YOURS;
        }
        if (outcome != Outcome.OK) {
            PacketDistributor.sendToPlayer(player, new BlueprintPayloads.Notice(StorageEdits.message(outcome), false, 0));
            return outcome;
        }
        StorageLedger ledger = StorageLedger.get(player.level().getServer());
        boolean had = !ledger.held(ask.port()).isEmpty();
        int given = HeldCargo.give(ledger, ask.port(), player);
        if (had && given == 0) {
            PacketDistributor.sendToPlayer(player, new BlueprintPayloads.Notice(Component.translatable("message.wrights.storage_held_no_room"), false, 0));
        }
        Watch watch = WATCHING.get(player.getUUID());
        // The page stays on the net it shows, also when what was taken waited at another port.
        PacketDistributor.sendToPlayer(player, view(player, watch == null ? Optional.of(ask.port()) : watch.port(), false, watch == null ? 0 : watch.page()));
        return Outcome.OK;
    }

    /** What in the port's own dump chests no wright of any port has a place for. A port that shares them may have one the others do not. */
    private static Map<net.minecraft.world.item.Item, Integer> stuck(MinecraftServer server, StorageLedger ledger, ServerLevel level, GlobalPos port, List<ChestTag> mine) {
        List<ChestTag> dumps = mine.stream().filter(chest -> chest.role() == ChestRole.DUMP && PortStorage.mayUse(server, ledger, port, chest)).toList();
        Map<net.minecraft.world.item.Item, Integer> stuck = new LinkedHashMap<>();
        Map<List<GlobalPos>, HaulRound> rounds = new java.util.HashMap<>();
        for (ChestTag dump : dumps) {
            Map<net.minecraft.world.item.Item, Integer> here = null;
            for (List<GlobalPos> team : SharedNets.serving(server, ledger, dump)) {
                Map<net.minecraft.world.item.Item, Integer> one = rounds
                        .computeIfAbsent(team, ports -> new HaulRound(ledger, level, PortStorage.hauls(server, ledger, ports.getFirst()))).stuck(List.of(dump));
                if (here == null) {
                    here = one;
                } else {
                    here.keySet().retainAll(one.keySet());
                }
            }
            if (here != null) {
                here.forEach((item, count) -> stuck.merge(item, count, Integer::sum));
            }
        }
        return stuck;
    }

    private static List<ChestTag> own(StorageNet net, UUID player) {
        List<ChestTag> own = new ArrayList<>();
        for (ChestTag chest : net.chests()) {
            if (chest.ownedBy(player)) {
                own.add(chest);
            }
        }
        return own;
    }

    /**
     * The player's placed ports that have chests they tagged: those in the player's dimension first, the nearest
     * first. A port without an owner is not listed for everyone; its net is reached through the port itself.
     */
    private static List<GlobalPos> nets(StorageLedger ledger, ServerPlayer player) {
        Set<GlobalPos> found = new LinkedHashSet<>();
        for (ChestTag chest : ledger.all()) {
            if (chest.owner().equals(player.getUUID())) {
                ledger.netsOf(chest).stream().filter(NetKey::isPlaced).forEach(net -> found.add(net.port()));
            }
        }
        List<GlobalPos> nets = new ArrayList<>(found);
        // A port where something waits because no chest took it comes first: that is what the player has to see.
        nets.sort(Comparator.comparing((GlobalPos at) -> ledger.held(at).isEmpty())
                .thenComparing((GlobalPos at) -> !at.dimension().equals(player.level().dimension()))
                .thenComparingDouble(at -> at.pos().distSqr(player.blockPosition())));
        return nets.subList(0, Math.min(StorageBoard.MAX_NETS, nets.size()));
    }

    static ResourceLocation block(MinecraftServer server, GlobalPos pos) {
        ServerLevel level = server.getLevel(pos.dimension());
        return level == null || !level.isLoaded(pos.pos()) ? UNKNOWN_BLOCK : BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos.pos()).getBlock());
    }

    private static boolean machine(MinecraftServer server, GlobalPos pos) {
        ServerLevel level = server.getLevel(pos.dimension());
        return level != null && level.isLoaded(pos.pos()) && MachineAccess.is(level, pos.pos());
    }

    // ------------------------------------------------------------------ changes from the page

    /**
     * The player's own tag at {@code pos}, or why they may not change it. A chest that stands where they may not use
     * blocks, as under spawn protection, is not changed either.
     */
    static Result mine(ServerPlayer player, GlobalPos pos) {
        Result found = owned(player, pos);
        ServerLevel level = found.ok() ? player.level().getServer().getLevel(pos.dimension()) : null;
        return level != null && level.isLoaded(pos.pos()) && !level.mayInteract(player, pos.pos()) ? Result.of(Outcome.NO_ACCESS) : found;
    }

    /** As {@link #mine}, wherever the chest stands: a player can always take away a tag of their own. */
    private static Result owned(ServerPlayer player, GlobalPos pos) {
        if (player.isSpectator()) {
            // A spectator may read the page, and change nothing on it.
            return Result.of(Outcome.LOOK_ONLY);
        }
        if (!WrightsConfig.chestSorting()) {
            return Result.of(Outcome.DISABLED);
        }
        if (!StorageEdits.unlocked(player)) {
            return Result.of(Outcome.NEEDS_RESEARCH);
        }
        ChestTag tag = StorageLedger.get(player.level().getServer()).tag(pos);
        if (tag == null) {
            return Result.of(Outcome.NO_TAG);
        }
        return tag.ownedBy(player.getUUID()) ? new Result(Outcome.OK, tag) : Result.of(Outcome.NOT_YOURS);
    }

    /** Sets how a chest's name is shown on its front: whether it glows, the colour of the text, or the item beside it. */
    public static Result label(ServerPlayer player, StoragePayloads.LabelSet ask) {
        Result found = mine(player, ask.pos());
        if (!found.ok()) {
            return done(player, found);
        }
        ChestLabel old = found.tag().label();
        ChestLabel next;
        switch (ask.action()) {
            case StoragePayloads.LabelSet.GLOW -> next = old.withGlow(ask.value() != 0);
            case StoragePayloads.LabelSet.COLOR -> next = old.withColor(ask.value());
            case StoragePayloads.LabelSet.ICON -> {
                // Only the kind of item is kept. The item itself is never asked for or taken.
                if (ask.item().isPresent() && BuiltInRegistries.ITEM.get(ask.item().get()) == Items.AIR) {
                    return done(player, Result.of(Outcome.NO_TAG));
                }
                next = old.withIcon(ask.item().orElse(null));
            }
            default -> {
                return done(player, Result.of(Outcome.NO_ACCESS));
            }
        }
        return done(player, put(player, found.tag().withLabel(next)));
    }

    /**
     * Switches the use of the player's digital storage network on or off, or sets where it stands among the storage
     * chests. It is one network and one switch for all the ports they own; which ports use it at all is ticked in the
     * hangar and stays as it is. Only from the net of a port the player owns or their personal one, and only with a network bound.
     */
    public static Outcome digital(ServerPlayer player, StoragePayloads.PageDigital ask) {
        Outcome outcome = digitalFor(player, ask.port());
        if (outcome != Outcome.OK) {
            PacketDistributor.sendToPlayer(player, new BlueprintPayloads.Notice(StorageEdits.message(outcome), false, 0));
            return outcome;
        }
        StorageLedger ledger = StorageLedger.get(player.level().getServer());
        UUID id = player.getUUID();
        java.util.function.UnaryOperator<DigitalMember> change;
        switch (ask.action()) {
            case StoragePayloads.PageDigital.SWITCH -> change = member -> member.switched(id, ask.value() != 0);
            case StoragePayloads.PageDigital.PRIORITY -> change = member -> member.withPriority(id, ask.value());
            default -> {
                return Outcome.NO_ACCESS;
            }
        }
        if (ask.port() != null) {
            ledger.setDigital(ask.port(), change.apply(ledger.digital(ask.port(), id)));
        }
        ledger.setDigital(id, change);
        // The nets may have something to do now.
        HaulPlanner.wake(player.level().getServer(), ask.port());
        nets(ledger, player).forEach(port -> HaulPlanner.wake(player.level().getServer(), port));
        Watch watch = WATCHING.get(id);
        PacketDistributor.sendToPlayer(player, view(player, Optional.ofNullable(ask.port()), false, watch == null ? 0 : watch.page()));
        return Outcome.OK;
    }

    private static Outcome digitalFor(ServerPlayer player, @javax.annotation.Nullable GlobalPos port) {
        if (player.isSpectator()) {
            return Outcome.LOOK_ONLY;
        }
        if (!WrightsConfig.chestSorting()) {
            return Outcome.DISABLED;
        }
        if (!StorageEdits.unlocked(player)) {
            return Outcome.NEEDS_RESEARCH;
        }
        WrightportBlockEntity home = port == null ? null : home(player.level().getServer(), port);
        if (port != null && home == null) {
            return Outcome.NO_ACCESS;
        }
        if (home != null && !player.getUUID().equals(home.owner())) {
            return Outcome.NOT_YOURS;
        }
        return DigitalStore.link(player.level().getServer(), player.getUUID()).bound() ? Outcome.OK : Outcome.NO_NETWORK;
    }

    public static Result rename(ServerPlayer player, StoragePayloads.PageRename ask) {
        Result found = mine(player, ask.pos());
        if (!found.ok()) {
            return done(player, found);
        }
        return done(player, put(player, found.tag().withName(cleanName(ask.name()))));
    }

    /** A name as it is kept: no line breaks or other control marks, no space at the ends, not too long. */
    public static String cleanName(String name) {
        StringBuilder clean = new StringBuilder();
        name.codePoints().filter(letter -> !Character.isISOControl(letter)).forEach(clean::appendCodePoint);
        String kept = clean.toString().strip();
        return kept.length() > ChestTag.MAX_NAME ? kept.substring(0, ChestTag.MAX_NAME).strip() : kept;
    }

    public static Result set(ServerPlayer player, StoragePayloads.PageSet ask) {
        Result found = ask.action() == StoragePayloads.PageSet.REMOVE ? owned(player, ask.pos()) : mine(player, ask.pos());
        if (!found.ok()) {
            return done(player, found);
        }
        ChestTag tag = found.tag();
        StorageLedger ledger = StorageLedger.get(player.level().getServer());
        switch (ask.action()) {
            case StoragePayloads.PageSet.PRIORITY -> {
                return done(player, put(player, tag.withPriority(Math.clamp(ask.value(), -99, 99))));
            }
            case StoragePayloads.PageSet.REMOVE -> {
                ServerLevel level = player.level().getServer().getLevel(tag.pos().dimension());
                if (level != null && StorageNets.fixedRole(level, tag.pos().pos())) {
                    return done(player, Result.of(Outcome.ROLE_FIXED));
                }
                ledger.remove(tag.pos());
                return done(player, new Result(Outcome.OK, tag));
            }
            case StoragePayloads.PageSet.ROLE -> {
                return done(player, role(player, tag, ask.role()));
            }
            case StoragePayloads.PageSet.MODE -> {
                if (tag.role() != ChestRole.STORAGE) {
                    return done(player, Result.of(Outcome.NO_TAG));
                }
                ChestFilter old = tag.filter();
                ChestFilter next = switch (ask.mode()) {
                    case ANY -> ChestFilter.any();
                    case REMEMBER -> old.mode() == ChestFilter.Mode.REMEMBER ? old : ChestFilter.remember(List.of());
                    // Picking starts from what the chest was keeping, or from what lies in it now.
                    case PICK -> old.mode() == ChestFilter.Mode.PICK ? old
                            : ChestFilter.pick(old.mode() == ChestFilter.Mode.REMEMBER ? old.items() : held(tag.pos()), List.of());
                };
                Result put = put(player, tag.withFilter(next));
                // A chest that remembers learns what is in it right away.
                ChestTag seen = StorageIndex.look(player.level().getServer(), ledger, tag.pos());
                return done(player, seen == null ? put : new Result(Outcome.OK, seen));
            }
            default -> {
                return done(player, Result.of(Outcome.NO_ACCESS));
            }
        }
    }

    /** Gives one of the player's tagged chests another role, by the same rules as with the controller. It stays in the net it is in. */
    private static Result role(ServerPlayer player, ChestTag tag, @javax.annotation.Nullable ChestRole role) {
        ServerLevel level = player.level().getServer().getLevel(tag.pos().dimension());
        if (role == null || level == null || !level.isLoaded(tag.pos().pos())) {
            return Result.of(role == null ? Outcome.NO_ACCESS : Outcome.NOT_LOADED);
        }
        if (role == ChestRole.MACHINE && !com.wrights.research.Research.has(player, StorageEdits.MACHINES)) {
            return Result.of(Outcome.NEEDS_MACHINES);
        }
        if (StorageNets.fixedRole(level, tag.pos().pos())) {
            return Result.of(Outcome.ROLE_FIXED);
        }
        if (tag.sided()) {
            return Result.of(Outcome.HAS_SIDES);
        }
        if (ItemAccess.at(level, tag.pos().pos()) == null) {
            return Result.of(Outcome.NOT_STORAGE);
        }
        if (role == ChestRole.MACHINE && !MachineAccess.is(level, tag.pos().pos())) {
            return Result.of(Outcome.NOT_MACHINE);
        }
        if (role == tag.role()) {
            return new Result(Outcome.OK, tag);
        }
        // What the chest was told under its old role is kept with it, unused, for when that role comes back.
        ChestTag.Settings kept = ChestTag.settings(tag, role, null);
        StorageLedger ledger = StorageLedger.get(player.level().getServer());
        ledger.put(new ChestTag(tag.pos(), tag.other(), tag.owner(), tag.port(), role, kept.filter(), tag.priority(), tag.name(), false, tag.label(),
                kept.restRules(), kept.restLines(), tag.fuel()).withOut(tag.out()));
        ledger.resume(tag.pos());
        // A remembering chest learns what is in it right away.
        ChestTag seen = StorageIndex.look(player.level().getServer(), ledger, tag.pos());
        return new Result(Outcome.OK, seen == null ? ledger.tag(tag.pos()) : seen);
    }

    private static List<ResourceLocation> held(GlobalPos pos) {
        List<ResourceLocation> held = new ArrayList<>();
        for (Item item : StorageIndex.of(pos).counts().keySet()) {
            if (held.size() < StoragePayloads.MAX_NAMES) {
                held.add(BuiltInRegistries.ITEM.getKey(item));
            }
        }
        return held;
    }

    /** The tag of the block an edit is about, as a tag of its own. Null when the block has no such tag, or has several and the edit names none. */
    @javax.annotation.Nullable
    private static ChestTag one(ChestTag block, int part) {
        if (part == 0) {
            return block.sided() ? null : block.view(block.tags().getFirst());
        }
        SideTag side = block.part(part);
        return side == null ? null : block.view(side);
    }

    /** Whether the tag goes by rules: a Storage chest, a machine, and what a Dump or Supply tag gives. */
    private static boolean ruled(ChestTag tag) {
        return tag.role() != ChestRole.REQUEST;
    }

    /** Whether things are only taken out by this tag, so that the player chooses between everything and their picks. */
    private static boolean gives(ChestTag tag) {
        return tag.role() == ChestRole.DUMP || tag.role() == ChestRole.SUPPLY;
    }

    /**
     * The filter with other rules. Only a Storage chest has them in an order of the player's. What is taken out stays all, or what
     * is picked, as it was, whatever the rules now look like; with something new to pick it is the picks.
     */
    private static ChestFilter told(ChestTag tag, List<ChestFilter.Rule> next, boolean picks) {
        ChestFilter filter = tag.filter().withRules(next);
        if (tag.role() == ChestRole.STORAGE) {
            return filter;
        }
        filter = filter.arranged();
        return !gives(tag) ? filter : filter.withTaking(filter.taking().withAll(!picks && tag.filter().everything()));
    }

    public static Result toggle(ServerPlayer player, StoragePayloads.PageToggle ask) {
        Result found = mine(player, ask.pos());
        if (!found.ok()) {
            return done(player, found);
        }
        ChestTag tag = one(found.tag(), ask.part());
        if (tag == null || !ruled(tag) || tag.filter().mode() != ChestFilter.Mode.PICK || BuiltInRegistries.ITEM.get(ask.item()) == Items.AIR) {
            return done(player, Result.of(Outcome.NO_TAG));
        }
        // A rule for the item, whichever way it decides, is taken away; without one a "Take" rule goes to the bottom.
        List<ChestFilter.Rule> rules = tag.filter().rules();
        ChestFilter.Rule take = ChestFilter.Rule.take(ask.item());
        int at = -1;
        for (int i = 0; i < rules.size(); i++) {
            if (rules.get(i).sameThing(take)) {
                at = i;
            }
        }
        ChestFilter next = told(tag, at >= 0 ? FilterRules.remove(rules, at) : FilterRules.add(rules, take), at < 0);
        return done(player, put(player, found.tag().edit(ask.part(), old -> old.withFilter(next))));
    }

    /**
     * One change to what a machine is given as fuel: an item more at the end, one less, or the usual ones again.
     * Only what burns and leaves nothing behind can be a fuel: see {@link MachineFeed#burns}.
     */
    public static Result fuel(ServerPlayer player, StoragePayloads.FuelEdit ask) {
        Result found = mine(player, ask.pos());
        if (!found.ok()) {
            return done(player, found);
        }
        ChestTag tag = one(found.tag(), ask.part());
        if (tag == null || tag.role() != ChestRole.MACHINE) {
            return done(player, Result.of(Outcome.NO_TAG));
        }
        List<ResourceLocation> fuels = new ArrayList<>(tag.fuels());
        ResourceLocation item = ask.item().orElse(null);
        if (ask.action() == StoragePayloads.FuelEdit.ADD && item != null && !fuels.contains(item)
                && !MachineFeed.burns(new net.minecraft.world.item.ItemStack(BuiltInRegistries.ITEM.get(item)))) {
            return done(player, Result.of(Outcome.NOT_FUEL));
        }
        boolean changed = switch (ask.action()) {
            case StoragePayloads.FuelEdit.ADD -> item != null && !fuels.contains(item) && fuels.size() < ChestTag.MAX_FUELS && fuels.add(item);
            case StoragePayloads.FuelEdit.REMOVE -> item != null && fuels.remove(item);
            case StoragePayloads.FuelEdit.USUAL -> tag.fuel() != null;
            default -> false;
        };
        if (!changed) {
            return done(player, Result.of(Outcome.NO_TAG));
        }
        ChestFilter filter = ask.action() == StoragePayloads.FuelEdit.REMOVE ? tag.filter().withAmount(false, item, 0) : tag.filter();
        return done(player, put(player, found.tag().edit(ask.part(), old -> old.withFilter(filter).withFuel(ask.action() == StoragePayloads.FuelEdit.USUAL ? null : fuels))));
    }

    /**
     * Sets how many of a thing one of a block's tags keeps: see {@link ChestFilter#amounts}. For a Request tag this is a line of
     * its own, and zero takes it away. For the others it is a number on a rule or a fuel the tag has, and zero is the usual.
     */
    public static Result amount(ServerPlayer player, StoragePayloads.SetAmount ask) {
        Result found = mine(player, ask.pos());
        if (!found.ok()) {
            return done(player, found);
        }
        ChestTag tag = one(found.tag(), ask.part());
        ChestFilter filter = tag == null ? null : tag.filter();
        boolean request = tag != null && tag.role() == ChestRole.REQUEST;
        boolean known = ask.tag() ? StorageEdits.knownTags(List.of(ask.id())) : BuiltInRegistries.ITEM.get(ask.id()) != Items.AIR;
        // A whole chest asks for items by name only: its lines are counted in the chest index, by kind.
        boolean fits = tag == null ? false : request ? (!ask.tag() || ask.part() != 0) && (ask.count() == 0 || known && (filter.wanted(ask.id()) > 0 && !ask.tag()
                || filter.amount(ask.tag(), ask.id()) > 0 || filter.wanted().size() + filter.amounts().size() < StoragePayloads.MAX_NAMES))
                : ruled(tag) && tag.role() != ChestRole.STORAGE && (ask.count() == 0 || !ask.tag() && tag.role() == ChestRole.MACHINE && tag.fuels().contains(ask.id())
                        || filter.rules().stream().anyMatch(rule -> rule.take() && rule.tag() == ask.tag() && rule.id().equals(ask.id())));
        if (!fits) {
            return done(player, Result.of(Outcome.NO_TAG));
        }
        ChestFilter next = request && !ask.tag() ? filter.want(ask.id(), ask.count()) : filter.withAmount(ask.tag(), ask.id(), ask.count());
        return done(player, put(player, found.tag().edit(ask.part(), old -> old.withFilter(next))));
    }

    /** One change to the rules of a storage chest's picked filter. */
    public static Result rule(ServerPlayer player, StoragePayloads.RuleEdit ask) {
        Result found = mine(player, ask.pos());
        if (!found.ok()) {
            return done(player, found);
        }
        ChestTag tag = one(found.tag(), ask.part());
        if (tag == null || !ruled(tag) || !tag.filter().ruled()) {
            return done(player, Result.of(Outcome.NO_TAG));
        }
        List<ChestFilter.Rule> rules = tag.filter().rules();
        ChestFilter.Rule rule = ask.rule().orElse(null);
        // An item that is not in the game, or a tag with nothing in it, is not made a rule of.
        boolean known = rule != null && (rule.tag() ? BuiltInRegistries.ITEM.getTag(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM, rule.id())).isPresent()
                : BuiltInRegistries.ITEM.get(rule.id()) != Items.AIR);
        List<ChestFilter.Rule> next = switch (ask.action()) {
            case StoragePayloads.RuleEdit.ADD -> known ? FilterRules.add(rules, rule) : rules;
            case StoragePayloads.RuleEdit.NOT_THIS -> known ? FilterRules.notThis(rules, new ChestFilter.Rule(false, rule.tag(), rule.id())) : rules;
            case StoragePayloads.RuleEdit.REMOVE -> FilterRules.remove(rules, ask.index());
            case StoragePayloads.RuleEdit.FLIP -> FilterRules.flip(rules, ask.index());
            case StoragePayloads.RuleEdit.MOVE -> FilterRules.move(rules, ask.index(), ask.to());
            case StoragePayloads.RuleEdit.TO_TAG -> known && rule.tag() ? FilterRules.toTag(rules, ask.index(), rule.id()) : rules;
            default -> rules;
        };
        // Picked once more while everything is taken: the picks are used again, and it is one of them.
        boolean picks = ask.action() == StoragePayloads.RuleEdit.ADD && known && rule.take() && rules.stream().anyMatch(rule::sameThing) == (next == rules)
                && (next != rules || rules.contains(rule) && gives(tag) && tag.filter().everything());
        if (next == rules && !picks) {
            return done(player, Result.of(Outcome.NO_TAG));
        }
        // A rule that names a tag instead of its item keeps the number that was set for it.
        int kept = ask.action() == StoragePayloads.RuleEdit.TO_TAG && ask.index() >= 0 && ask.index() < rules.size()
                ? tag.filter().amount(rules.get(ask.index()).tag(), rules.get(ask.index()).id()) : 0;
        ChestFilter told = told(tag, next, picks);
        if (kept > 0 && tag.filter().amount(true, rule.id()) == 0) {
            told = told.withAmount(true, rule.id(), kept);
        }
        if (ask.action() == StoragePayloads.RuleEdit.TO_TAG && ask.index() >= 0 && ask.index() < rules.size()) {
            // And so does what it waits for.
            Integer waits = tag.filter().taking().waits().get(new ChestFilter.Rule(true, rules.get(ask.index()).tag(), rules.get(ask.index()).id()));
            told = waits == null || told.taking().waits().containsKey(new ChestFilter.Rule(true, true, rule.id())) ? told : told.withTaking(told.taking().withWait(true, rule.id(), waits));
        }
        ChestFilter changed = told;
        return done(player, put(player, found.tag().edit(ask.part(), old -> old.withFilter(changed))));
    }

    /** How a tag takes things out: everything or the picks, how much must lie there first, and how much of everything stays. See {@link ChestFilter.Taking}. */
    public static Result taking(ServerPlayer player, StoragePayloads.TakingEdit ask) {
        Result found = mine(player, ask.pos());
        if (!found.ok()) {
            return done(player, found);
        }
        ChestTag tag = one(found.tag(), ask.part());
        // What a Supply tag gives is only fetched when something asks for it, and what a machine is fed is always picked.
        boolean waits = tag != null && (tag.role() == ChestRole.DUMP || tag.role() == ChestRole.MACHINE);
        ChestFilter.Taking old = tag == null ? null : tag.filter().taking();
        ChestFilter.Taking next = tag == null ? null : switch (ask.action()) {
            case StoragePayloads.TakingEdit.ALL -> gives(tag) ? old.withAll(ask.count() != 0) : null;
            case StoragePayloads.TakingEdit.LEAVE -> gives(tag) ? old.withLeave(ask.count()) : null;
            case StoragePayloads.TakingEdit.WAIT -> waits ? old.withWait(ask.count()) : null;
            case StoragePayloads.TakingEdit.PICK_WAIT -> tag.role() == ChestRole.DUMP && ask.thing().filter(thing -> tag.filter().rules().contains(new ChestFilter.Rule(true, thing.tag(), thing.id()))).isPresent()
                    ? old.withWait(ask.thing().get().tag(), ask.thing().get().id(), ask.count()) : null;
            default -> null;
        };
        if (next == null) {
            return done(player, Result.of(Outcome.NO_TAG));
        }
        return done(player, put(player, found.tag().edit(ask.part(), one -> one.withFilter(one.filter().withTaking(next)))));
    }

    /** Sorts one of the player's tagged chests, or changes the way it sorts. Nothing in it is added, lost or changed. */
    public static Result sort(ServerPlayer player, StoragePayloads.SortAsk ask) {
        Result found = mine(player, ask.pos());
        if (!found.ok()) {
            return done(player, found);
        }
        ChestTag tag = found.tag();
        if (ask.change()) {
            return done(player, put(player, tag.withLabel(tag.label().withSort(tag.label().sort().next()))));
        }
        ServerLevel level = player.level().getServer().getLevel(tag.pos().dimension());
        ItemAccess access = level == null || !level.isLoaded(tag.pos().pos()) ? null : ItemAccess.at(level, tag.pos().pos());
        if (access == null) {
            return done(player, Result.of(Outcome.NOT_STORAGE));
        }
        if (!ChestSorter.sort(level, tag.pos().pos(), access, tag.label().sort())) {
            return done(player, Result.of(Outcome.NOT_SORTED));
        }
        StorageIndex.look(player.level().getServer(), StorageLedger.get(player.level().getServer()), tag.pos());
        return done(player, new Result(Outcome.OK, tag));
    }

    /** Sets how many of an item a request chest keeps; zero takes the line away. */
    public static Result want(ServerPlayer player, StoragePayloads.PageWant ask) {
        Result found = mine(player, ask.pos());
        if (!found.ok()) {
            return done(player, found);
        }
        ChestTag tag = found.tag();
        var wanted = tag.filter().wanted();
        boolean full = ask.count() > 0 && !wanted.containsKey(ask.item()) && wanted.size() >= StoragePayloads.MAX_NAMES;
        if (tag.role() != ChestRole.REQUEST || BuiltInRegistries.ITEM.get(ask.item()) == Items.AIR || full) {
            return done(player, Result.of(Outcome.NO_TAG));
        }
        return done(player, put(player, tag.withFilter(tag.filter().want(ask.item(), ask.count()))));
    }

    private static Result put(ServerPlayer player, ChestTag next) {
        StorageLedger.get(player.level().getServer()).put(next);
        return new Result(Outcome.OK, next);
    }

    /** Shows the player the page again with the change in it, or tells them why nothing changed. */
    private static Result done(ServerPlayer player, Result result) {
        if (!result.ok()) {
            PacketDistributor.sendToPlayer(player, new BlueprintPayloads.Notice(StorageEdits.message(result.outcome()), false, 0));
            return result;
        }
        Watch watch = WATCHING.get(player.getUUID());
        Optional<GlobalPos> port = watch != null ? watch.port() : Optional.ofNullable(result.tag().port());
        PacketDistributor.sendToPlayer(player, view(player, port, false, watch == null ? 0 : watch.page()));
        StorageSync.push(player);
        // The plate on the chest's front, for everyone who sees it.
        ChestPlates.changed(player.level().getServer(), result.tag());
        return result;
    }
}
