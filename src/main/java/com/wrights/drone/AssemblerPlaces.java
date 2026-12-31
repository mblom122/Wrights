package com.wrights.drone;

import com.wrights.platform.Ids;
import com.wrights.platform.Nbt;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/** Where each player's Advanced Assemblers stand, so a port can find one, also when its chunk is not loaded. */
public final class AssemblerPlaces extends SavedData {
    private static final String DATA_ID = "wrights_assemblers";
    private static final Factory<AssemblerPlaces> FACTORY = new Factory<>(AssemblerPlaces::new, AssemblerPlaces::load, null);

    private final Map<UUID, Set<GlobalPos>> places = new HashMap<>();

    public static AssemblerPlaces get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, DATA_ID);
    }

    public List<GlobalPos> of(UUID owner) {
        return List.copyOf(places.getOrDefault(owner, Set.of()));
    }

    /** Remembers an assembler under its owner only. */
    public void remember(UUID owner, GlobalPos place) {
        if (!places.getOrDefault(owner, Set.of()).contains(place)) {
            forget(place);
            places.computeIfAbsent(owner, id -> new HashSet<>()).add(place);
            setDirty();
        }
    }

    public void forget(GlobalPos place) {
        for (Set<GlobalPos> owned : places.values()) {
            if (owned.remove(place)) {
                setDirty();
            }
        }
        places.values().removeIf(Set::isEmpty);
    }

    private static AssemblerPlaces load(CompoundTag tag, HolderLookup.Provider registries) {
        AssemblerPlaces out = new AssemblerPlaces();
        for (Tag each : Nbt.getList(tag, "places", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) each;
            BlockPos pos = Nbt.readBlockPos(entry, "pos").orElse(null);
            ResourceLocation dimension = ResourceLocation.tryParse(Nbt.getString(entry, "dim"));
            if (pos != null && dimension != null && Nbt.hasUUID(entry, "owner")) {
                out.places.computeIfAbsent(Nbt.getUUID(entry, "owner"), id -> new HashSet<>())
                        .add(GlobalPos.of(ResourceKey.create(Registries.DIMENSION, dimension), pos));
            }
        }
        return out;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        places.forEach((owner, owned) -> owned.forEach(place -> {
            CompoundTag entry = new CompoundTag();
            Nbt.putUUID(entry, "owner", owner);
            entry.putString("dim", Ids.of(place.dimension()).toString());
            entry.put("pos", Nbt.writeBlockPos(place.pos()));
            list.add(entry);
        }));
        tag.put("places", list);
        return tag;
    }
}
