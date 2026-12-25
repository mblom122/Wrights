package com.wrights.logistics;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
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
    private final Map<NetKey, StorageNet> nets = new HashMap<>();
    /** Hauls under way. Saved, because a trip owns the items its wright carries. */
    private final Map<UUID, HaulTrip> trips = new LinkedHashMap<>();
    /** Placed ports whose owner lets hauling use their digital storage network, and how. */
    private final Map<GlobalPos, DigitalMember> digital = new HashMap<>();
    /** Goes up on every change, so a list made earlier can tell it is old. */
    private int version;

    public static StorageLedger get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, DATA_ID);
    }

    public static StorageLedger load(CompoundTag tag, HolderLookup.Provider registries) {
        StorageLedger ledger = new StorageLedger();
        ListTag chests = tag.getList("chests", Tag.TAG_COMPOUND);
        for (int i = 0; i < chests.size(); i++) {
            // A damaged entry is skipped so the other tags still load.
            ChestTag chest = ChestTag.load(chests.getCompound(i));
            if (chest != null) {
                ledger.tags.put(chest.pos(), chest);
            }
        }
        ListTag ports = tag.getList("adoptedPorts", Tag.TAG_COMPOUND);
        for (int i = 0; i < ports.size(); i++) {
            GlobalPos port = ChestTag.readPos(ports.getCompound(i), "");
            if (port != null) {
                ledger.adoptedPorts.add(port);
            }
        }
        ListTag players = tag.getList("adoptedPlayers", Tag.TAG_INT_ARRAY);
        for (Tag player : players) {
            ledger.adoptedPlayers.add(NbtUtils.loadUUID(player));
        }
        ListTag trips = tag.getList("trips", Tag.TAG_COMPOUND);
        for (int i = 0; i < trips.size(); i++) {
            HaulTrip trip = HaulTrip.load(trips.getCompound(i), registries);
            if (trip != null) {
                ledger.trips.put(trip.id(), trip);
            }
        }
        ListTag digital = tag.getList("digital", Tag.TAG_COMPOUND);
        for (int i = 0; i < digital.size(); i++) {
            GlobalPos port = ChestTag.readPos(digital.getCompound(i), "port");
            if (port != null) {
                ledger.digital.put(port, DigitalMember.load(digital.getCompound(i)));
            }
        }
        return ledger;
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
            players.add(NbtUtils.createUUID(player));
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
        return tag;
    }

    public ChestTag tag(GlobalPos pos) {
        return pos == null ? null : tags.get(pos);
    }

    /** Adds a tag, or replaces the one at the same place. */
    public void put(ChestTag chest) {
        tags.put(chest.pos(), chest);
        changed();
    }

    public ChestTag remove(GlobalPos pos) {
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
        return nets.computeIfAbsent(key, wanted -> {
            List<ChestTag> chests = new ArrayList<>();
            for (ChestTag chest : tags.values()) {
                if (chest.net().equals(wanted)) {
                    chests.add(chest);
                }
            }
            return new StorageNet(wanted, chests);
        });
    }

    /** Every net that has at least one chest. */
    public Set<NetKey> netKeys() {
        Set<NetKey> keys = new java.util.LinkedHashSet<>();
        for (ChestTag chest : tags.values()) {
            keys.add(chest.net());
        }
        return keys;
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
        nets.clear();
        version++;
        setDirty();
    }
}
