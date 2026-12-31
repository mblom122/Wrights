package com.wrights.logistics;

import com.wrights.platform.Nbt;
import com.wrights.platform.Stacks;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Every chest tag in the world. Tags are kept here and not in the chest, so a chest from any mod can have
 * one, and a tag survives while its chunk is not loaded.
 */
public final class StorageLedger extends SavedData {
    public static final String DATA_ID = "wrights_storage";
    public static final SavedData.Factory<StorageLedger> FACTORY = new SavedData.Factory<>(
            StorageLedger::new,
            StorageLedger::load,
            null);

    private final Map<GlobalPos, ChestTag> tags = new LinkedHashMap<>();
    /** Ports and players whose old bound chest has been turned into a tag. Done once each. */
    private final Set<GlobalPos> adoptedPorts = new HashSet<>();
    private final Set<UUID> adoptedPlayers = new HashSet<>();
    /**
     * The chest each placed port is bound to, by port. A chest has one tag and the tag names one port, but any
     * number of ports may be bound to the same chest, and it is in the net of each of them.
     */
    private final Map<GlobalPos, GlobalPos> bindings = new LinkedHashMap<>();
    /** Which storage each placed port uses, where the player picked it. The port keeps it too: this is for when it is not loaded. */
    private final Map<GlobalPos, PortStorage.Choice> storages = new LinkedHashMap<>();
    /** Every net that has a chest, or null when a tag or a binding has changed since they were put together. */
    @Nullable
    private Map<NetKey, StorageNet> nets;
    /** Hauls under way. Saved, because a trip owns the items its wright carries. */
    private final Map<UUID, HaulTrip> trips = new LinkedHashMap<>();
    /** Placed ports whose owner lets hauling use their digital storage network, and how. */
    private final Map<GlobalPos, DigitalMember> digital = new HashMap<>();
    /**
     * How each player's digital storage network is used, by player. A player has one network and one switch for it, on
     * the Storage page, and a port they place later starts with it. What each port has is kept beside it.
     */
    private final Map<UUID, DigitalMember> digitalOwners = new LinkedHashMap<>();
    /**
     * What wrights brought home because no chest took it, by port. Saved with the world, so it stays while the
     * port's chunk is not loaded and over a stop of the server, and it is never an item lying in the world.
     */
    private final Map<GlobalPos, List<ItemStack>> held = new LinkedHashMap<>();
    /** Held items this version cannot read, as they were saved: of a mod that is not there now. Written back as they are. */
    private final Map<GlobalPos, List<CompoundTag>> heldUnread = new LinkedHashMap<>();
    /** What the player said about carrying, and their own routes. */
    private final RouteBook routes = new RouteBook(this::setDirty);
    /** Goes up on every change, so a list made earlier can tell it is old. */
    private int version;

    public static StorageLedger get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, DATA_ID);
    }

    public static StorageLedger load(CompoundTag tag, HolderLookup.Provider registries) {
        StorageLedger ledger = new StorageLedger();
        ListTag chests = Nbt.getList(tag, "chests", Tag.TAG_COMPOUND);
        for (int i = 0; i < chests.size(); i++) {
            // A damaged entry is skipped so the other tags still load.
            ChestTag chest = ChestTag.load(Nbt.getCompound(chests, i));
            if (chest != null) {
                ledger.tags.put(chest.pos(), chest);
            }
        }
        ListTag ports = Nbt.getList(tag, "adoptedPorts", Tag.TAG_COMPOUND);
        for (int i = 0; i < ports.size(); i++) {
            GlobalPos port = ChestTag.readPos(Nbt.getCompound(ports, i), "");
            if (port != null) {
                ledger.adoptedPorts.add(port);
            }
        }
        ListTag players = Nbt.getList(tag, "adoptedPlayers", Tag.TAG_INT_ARRAY);
        for (Tag player : players) {
            ledger.adoptedPlayers.add(Nbt.loadUUID(player));
        }
        ListTag trips = Nbt.getList(tag, "trips", Tag.TAG_COMPOUND);
        for (int i = 0; i < trips.size(); i++) {
            HaulTrip trip = HaulTrip.load(Nbt.getCompound(trips, i), registries);
            if (trip != null) {
                ledger.trips.put(trip.id(), trip);
            }
        }
        ListTag digital = Nbt.getList(tag, "digital", Tag.TAG_COMPOUND);
        for (int i = 0; i < digital.size(); i++) {
            GlobalPos port = ChestTag.readPos(Nbt.getCompound(digital, i), "port");
            if (port != null) {
                ledger.digital.put(port, DigitalMember.load(Nbt.getCompound(digital, i)));
            }
        }
        ListTag owners = Nbt.getList(tag, "digitalOwners", Tag.TAG_COMPOUND);
        for (int i = 0; i < owners.size(); i++) {
            DigitalMember member = DigitalMember.load(Nbt.getCompound(owners, i));
            if (member.owner() != null) {
                ledger.digitalOwners.put(member.owner(), member);
            }
        }
        // A world from when each port had a switch of its own: the player's is on when one of them was.
        for (DigitalMember member : ledger.digital.values()) {
            if (member.owner() != null && !tag.contains("digitalOwners")) {
                ledger.digitalOwners.merge(member.owner(), member, (one, other) -> one.on() ? one : other);
            }
        }
        ListTag stops = Nbt.getList(tag, "stopped", Tag.TAG_COMPOUND);
        for (int i = 0; i < stops.size(); i++) {
            GlobalPos pos = ChestTag.readPos(Nbt.getCompound(stops, i), "pos");
            if (pos != null) {
                ledger.stopped.add(pos);
            }
        }
        ListTag left = Nbt.getList(tag, "portless", Tag.TAG_COMPOUND);
        for (int i = 0; i < left.size(); i++) {
            GlobalPos pos = ChestTag.readPos(Nbt.getCompound(left, i), "pos");
            if (pos != null) {
                ledger.portless.add(pos);
            }
        }
        ListTag bindings = Nbt.getList(tag, "bindings", Tag.TAG_COMPOUND);
        for (int i = 0; i < bindings.size(); i++) {
            GlobalPos port = ChestTag.readPos(Nbt.getCompound(bindings, i), "port");
            GlobalPos chest = ChestTag.readPos(Nbt.getCompound(bindings, i), "chest");
            if (port != null && chest != null) {
                ledger.bindings.put(port, chest);
            }
        }
        ListTag storages = Nbt.getList(tag, "storages", Tag.TAG_COMPOUND);
        for (int i = 0; i < storages.size(); i++) {
            GlobalPos port = ChestTag.readPos(Nbt.getCompound(storages, i), "port");
            PortStorage.Choice picked = PortStorage.Choice.byId(Nbt.getString(Nbt.getCompound(storages, i), "storage"));
            if (port != null && picked != null) {
                ledger.storages.put(port, picked);
            }
        }
        ListTag waiting = Nbt.getList(tag, "held", Tag.TAG_COMPOUND);
        for (int i = 0; i < waiting.size(); i++) {
            GlobalPos port = ChestTag.readPos(Nbt.getCompound(waiting, i), "port");
            ListTag stacks = Nbt.getList(Nbt.getCompound(waiting, i), "items", Tag.TAG_COMPOUND);
            for (int at = 0; port != null && at < stacks.size(); at++) {
                CompoundTag entry = Nbt.getCompound(stacks, at);
                ItemStack stack = Stacks.parseOptional(registries, Nbt.getCompound(entry, "stack"));
                if (stack.isEmpty()) {
                    ledger.heldUnread.computeIfAbsent(port, key -> new ArrayList<>()).add(entry.copy());
                } else {
                    ledger.held.computeIfAbsent(port, key -> new ArrayList<>()).add(stack.copyWithCount(Math.max(1, Nbt.getInt(entry, "count"))));
                }
            }
        }
        ledger.routes.load(Nbt.getCompound(tag, "logistics"));
        return ledger;
    }

    /** Saved after the chunks that wrights have changed, so that a crash leaves the two together. */
    @Override
    public void save(java.io.File file, HolderLookup.Provider registries) {
        com.wrights.job.JobSaves.write(this, file, tag -> {
            save(tag, registries);
            return rest -> { };
        });
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag chests = new ListTag();
        for (ChestTag chest : tags.values()) {
            chests.add(chest.save());
        }
        tag.put("chests", chests);
        ListTag ports = new ListTag();
        for (GlobalPos port : adoptedPorts) {
            CompoundTag entry = new CompoundTag();
            ChestTag.writePos(entry, "", port);
            ports.add(entry);
        }
        tag.put("adoptedPorts", ports);
        ListTag players = new ListTag();
        for (UUID player : adoptedPlayers) {
            players.add(Nbt.createUUID(player));
        }
        tag.put("adoptedPlayers", players);
        ListTag hauls = new ListTag();
        for (HaulTrip trip : trips.values()) {
            hauls.add(trip.save(registries));
        }
        tag.put("trips", hauls);
        ListTag networks = new ListTag();
        digital.forEach((port, member) -> {
            CompoundTag entry = member.save();
            ChestTag.writePos(entry, "port", port);
            networks.add(entry);
        });
        tag.put("digital", networks);
        ListTag owners = new ListTag();
        digitalOwners.values().forEach(member -> owners.add(member.save()));
        tag.put("digitalOwners", owners);
        ListTag waiting = new ListTag();
        Set<GlobalPos> holding = new java.util.LinkedHashSet<>(held.keySet());
        holding.addAll(heldUnread.keySet());
        for (GlobalPos port : holding) {
            ListTag stacks = new ListTag();
            for (ItemStack stack : held.getOrDefault(port, List.of())) {
                if (!stack.isEmpty()) {
                    // As a trip saves its cargo: one of the item, and the count beside it.
                    CompoundTag entry = new CompoundTag();
                    entry.put("stack", Stacks.save(stack.copyWithCount(1), registries));
                    entry.putInt("count", stack.getCount());
                    stacks.add(entry);
                }
            }
            for (CompoundTag entry : heldUnread.getOrDefault(port, List.of())) {
                stacks.add(entry.copy());
            }
            if (!stacks.isEmpty()) {
                CompoundTag entry = new CompoundTag();
                ChestTag.writePos(entry, "port", port);
                entry.put("items", stacks);
                waiting.add(entry);
            }
        }
        tag.put("held", waiting);
        ListTag stops = new ListTag();
        for (GlobalPos pos : stopped) {
            CompoundTag entry = new CompoundTag();
            ChestTag.writePos(entry, "pos", pos);
            stops.add(entry);
        }
        tag.put("stopped", stops);
        ListTag left = new ListTag();
        for (GlobalPos pos : portless) {
            CompoundTag entry = new CompoundTag();
            ChestTag.writePos(entry, "pos", pos);
            left.add(entry);
        }
        tag.put("portless", left);
        ListTag picks = new ListTag();
        storages.forEach((port, picked) -> {
            CompoundTag entry = new CompoundTag();
            ChestTag.writePos(entry, "port", port);
            entry.putString("storage", picked.id());
            picks.add(entry);
        });
        tag.put("storages", picks);
        ListTag bound = new ListTag();
        bindings.forEach((port, chest) -> {
            CompoundTag entry = new CompoundTag();
            ChestTag.writePos(entry, "port", port);
            ChestTag.writePos(entry, "chest", chest);
            bound.add(entry);
        });
        tag.put("bindings", bound);
        tag.put("logistics", routes.save());
        return tag;
    }

    /** What the player has paused, who carries, and their own routes. */
    public RouteBook routes() {
        return routes;
    }

    /** What waits at this port because no chest took it. A copy: change it with {@link #hold} and {@link #takeHeld}. */
    public List<ItemStack> held(GlobalPos port) {
        List<ItemStack> copy = new ArrayList<>();
        for (ItemStack stack : held.getOrDefault(port, List.of())) {
            copy.add(stack.copy());
        }
        return copy;
    }

    /** Every port that has something waiting. */
    public Set<GlobalPos> heldPorts() {
        return java.util.Collections.unmodifiableSet(held.keySet());
    }

    public int heldCount(GlobalPos port, Item item) {
        int total = 0;
        for (ItemStack stack : held.getOrDefault(port, List.of())) {
            total += stack.is(item) ? stack.getCount() : 0;
        }
        return total;
    }

    /** How many stacks wait at this port, each kind counted in the stacks it would fill in a chest. */
    public int heldStacks(GlobalPos port) {
        int total = 0;
        for (ItemStack stack : held.getOrDefault(port, List.of())) {
            total += (stack.getCount() + stack.getMaxStackSize() - 1) / stack.getMaxStackSize();
        }
        return total;
    }

    /** Lays the whole stack with what waits at this port. The stack given is emptied. */
    public void hold(GlobalPos port, ItemStack stack) {
        if (stack.isEmpty()) {
            return;
        }
        List<ItemStack> waiting = held.computeIfAbsent(port, key -> new ArrayList<>());
        for (ItemStack there : waiting) {
            if (ItemStack.isSameItemSameComponents(there, stack)) {
                there.grow(stack.getCount());
                stack.setCount(0);
                setDirty();
                return;
            }
        }
        waiting.add(stack.copy());
        stack.setCount(0);
        setDirty();
    }

    /** Takes up to {@code count} of the item out of what waits at this port: one stack for each kind of it, as large as it is. */
    public List<ItemStack> takeHeld(GlobalPos port, Item item, int count) {
        List<ItemStack> taken = new ArrayList<>();
        List<ItemStack> waiting = held.get(port);
        if (waiting == null) {
            return taken;
        }
        int want = count;
        for (java.util.Iterator<ItemStack> all = waiting.iterator(); all.hasNext() && want > 0;) {
            ItemStack there = all.next();
            if (!there.is(item)) {
                continue;
            }
            ItemStack part = there.split(Math.min(want, there.getCount()));
            want -= part.getCount();
            taken.add(part);
            if (there.isEmpty()) {
                all.remove();
            }
        }
        if (waiting.isEmpty()) {
            held.remove(port);
        }
        if (!taken.isEmpty()) {
            setDirty();
        }
        return taken;
    }

    /** Takes everything that waits at this port, for when the port is taken away. */
    public List<ItemStack> takeAllHeld(GlobalPos port) {
        List<ItemStack> all = held.remove(port);
        if (all != null) {
            setDirty();
        }
        return all == null ? new ArrayList<>() : all;
    }

    public ChestTag tag(GlobalPos pos) {
        return pos == null ? null : tags.get(pos);
    }

    /** Notes which chest a placed port is bound to, by either half of a double chest. Null when it is bound to none. */
    public void setBinding(GlobalPos port, @Nullable GlobalPos chest) {
        GlobalPos old = chest == null ? bindings.remove(port) : bindings.put(port, chest);
        if (!java.util.Objects.equals(old, chest)) {
            changed();
        }
    }

    /** The chest that port is bound to, or null. */
    @Nullable
    public GlobalPos binding(GlobalPos port) {
        return bindings.get(port);
    }

    /** Which storage that port uses, also while it is not loaded. */
    public PortStorage.Choice storage(GlobalPos port) {
        return PortStorage.Choice.of(storages.get(port), bindings.containsKey(port));
    }

    /** Notes what the player picked for that port. Null when they picked nothing, or the port is gone. */
    public void setStorage(GlobalPos port, @Nullable PortStorage.Choice picked) {
        if ((picked == null ? storages.remove(port) : storages.put(port, picked)) != picked) {
            changed();
        }
    }

    /** The placed ports bound to the chest with this tag, by either half, in the order they were bound. */
    public List<GlobalPos> portsBoundTo(ChestTag chest) {
        List<GlobalPos> ports = new ArrayList<>();
        bindings.forEach((port, at) -> {
            if (chest.standsAt(at)) {
                ports.add(port);
            }
        });
        return ports;
    }

    /** Every net this chest is in: the one its tag names, and that of each port bound to it. */
    public Set<NetKey> netsOf(ChestTag chest) {
        Set<NetKey> keys = new java.util.LinkedHashSet<>();
        keys.add(chest.net());
        portsBoundTo(chest).forEach(port -> keys.add(NetKey.placed(port)));
        return keys;
    }

    /** Adds a tag, or replaces the one at the same place. */
    public void put(ChestTag chest) {
        tags.put(chest.pos(), chest);
        changed();
    }

    /** Machines that did not hold what they were given. They are not fed until they are tagged anew. */
    private final java.util.Set<GlobalPos> stopped = new java.util.LinkedHashSet<>();

    public java.util.Set<GlobalPos> stopped() {
        return java.util.Collections.unmodifiableSet(stopped);
    }

    public boolean stopped(GlobalPos machine) {
        return stopped.contains(machine);
    }

    public void stop(GlobalPos machine) {
        if (stopped.add(machine)) {
            changed();
        }
    }

    /** The machine was tagged anew, or its tag is gone: it may be fed again. */
    public void resume(GlobalPos machine) {
        if (stopped.remove(machine)) {
            changed();
        }
    }

    /**
     * Chests whose port was broken with no other port to take them. They wait in their owner's personal net, and
     * join the next port of the owner that covers them. A chest the player tagged with no port near is not one.
     */
    private final java.util.Set<GlobalPos> portless = new java.util.LinkedHashSet<>();

    public java.util.Set<GlobalPos> portless() {
        return java.util.Collections.unmodifiableSet(portless);
    }

    /** @param waits true when the chest lost its port, false when it has one again */
    public void portless(GlobalPos chest, boolean waits) {
        if (waits ? portless.add(chest) : portless.remove(chest)) {
            changed();
        }
    }

    public ChestTag remove(GlobalPos pos) {
        stopped.remove(pos);
        portless.remove(pos);
        ChestTag removed = tags.remove(pos);
        if (removed != null) {
            changed();
        }
        return removed;
    }

    public Collection<ChestTag> all() {
        return java.util.Collections.unmodifiableCollection(tags.values());
    }

    public int version() {
        return version;
    }

    public List<ChestTag> ownedBy(UUID owner) {
        List<ChestTag> owned = new ArrayList<>();
        for (ChestTag chest : tags.values()) {
            if (chest.owner().equals(owner)) {
                owned.add(chest);
            }
        }
        return owned;
    }

    /** The chests of one net, in the order they were tagged. Never null. */
    public StorageNet net(NetKey key) {
        StorageNet net = nets().get(key);
        return net == null ? new StorageNet(key, List.of()) : net;
    }

    /** All nets in one round over the chests, so that a change costs the same however many ports there are. */
    private Map<NetKey, StorageNet> nets() {
        if (nets == null) {
            Map<GlobalPos, List<NetKey>> bound = new HashMap<>();
            bindings.forEach((port, chest) -> bound.computeIfAbsent(chest, at -> new ArrayList<>()).add(NetKey.placed(port)));
            Map<NetKey, List<ChestTag>> chests = new LinkedHashMap<>();
            for (ChestTag chest : tags.values()) {
                Set<NetKey> in = new java.util.LinkedHashSet<>();
                in.add(chest.net());
                in.addAll(bound.getOrDefault(chest.pos(), List.of()));
                if (chest.other() != null && !bound.isEmpty()) {
                    in.addAll(bound.getOrDefault(GlobalPos.of(chest.pos().dimension(), chest.other()), List.of()));
                }
                in.forEach(key -> chests.computeIfAbsent(key, net -> new ArrayList<>()).add(chest));
            }
            Map<NetKey, StorageNet> made = new LinkedHashMap<>();
            chests.forEach((key, list) -> made.put(key, new StorageNet(key, list)));
            nets = made;
        }
        return nets;
    }

    /** Every net that has at least one chest. */
    public Set<NetKey> netKeys() {
        return java.util.Collections.unmodifiableSet(nets().keySet());
    }

    /** True the first time it is asked for a port: the caller then turns the old bound chest into a tag. */
    public boolean adoptPort(GlobalPos port) {
        boolean first = adoptedPorts.add(port);
        if (first) {
            setDirty();
        }
        return first;
    }

    public boolean adoptPlayer(UUID player) {
        boolean first = adoptedPlayers.add(player);
        if (first) {
            setDirty();
        }
        return first;
    }

    /** How the port at {@code port} uses its owner's digital storage network. Never null; off when nothing was set. */
    public DigitalMember digital(GlobalPos port) {
        return digital.getOrDefault(port, DigitalMember.OFF);
    }

    public void setDigital(GlobalPos port, DigitalMember member) {
        digital.put(port, member);
        changed();
    }

    /** How that port of this player's uses their network: as it was set there, or as the player has it when nothing was. */
    public DigitalMember digital(GlobalPos port, @Nullable UUID owner) {
        DigitalMember here = digital(port);
        return owner == null || owner.equals(here.owner()) ? here : digital(owner);
    }

    /** How the player's network is used by the ports they place. Never null; off when they set nothing. */
    public DigitalMember digital(UUID owner) {
        return digitalOwners.getOrDefault(owner, DigitalMember.OFF);
    }

    /** Sets how a player's network is used, for every port of theirs. */
    public void setDigital(UUID owner, java.util.function.UnaryOperator<DigitalMember> change) {
        digitalOwners.put(owner, change.apply(digital(owner)));
        digital.replaceAll((port, member) -> owner.equals(member.owner()) ? change.apply(member) : member);
        changed();
    }

    public Collection<HaulTrip> trips() {
        return java.util.Collections.unmodifiableCollection(trips.values());
    }

    public HaulTrip trip(UUID id) {
        return id == null ? null : trips.get(id);
    }

    public void addTrip(HaulTrip trip) {
        trips.put(trip.id(), trip);
        setDirty();
    }

    public void removeTrip(UUID id) {
        if (trips.remove(id) != null) {
            setDirty();
        }
    }

    private void changed() {
        nets = null;
        version++;
        setDirty();
    }
}
