package com.wrights.tidy;

import com.wrights.platform.Nbt;
import com.wrights.platform.Stacks;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;

/** The wrights that are out to tidy, with what they hold, and what waits for room in a player's inventory. Kept with the world. */
final class TidyTrips extends SavedData {
    static final String DATA_ID = "wrights_tidy_trips";
    static final SavedData.Factory<TidyTrips> FACTORY = new SavedData.Factory<>(TidyTrips::new, TidyTrips::load, null);

    private final List<TidyTrip> trips = new ArrayList<>();
    private final Map<UUID, List<ItemStack>> piles = new HashMap<>();

    static TidyTrips get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, DATA_ID);
    }

    /** Never change this list. */
    List<TidyTrip> all() {
        return trips;
    }

    List<TidyTrip> of(UUID player) {
        return trips.isEmpty() ? List.of() : trips.stream().filter(trip -> trip.owner.equals(player)).toList();
    }

    void add(TidyTrip trip) {
        trips.add(trip);
        setDirty();
    }

    void remove(TidyTrip trip) {
        trips.remove(trip);
        setDirty();
    }

    /** Keeps this for the player until they have room. */
    void keep(UUID player, ItemStack stack) {
        if (stack.isEmpty()) {
            return;
        }
        List<ItemStack> pile = piles.computeIfAbsent(player, id -> new ArrayList<>());
        for (ItemStack there : pile) {
            if (ItemStack.isSameItemSameComponents(there, stack)) {
                there.grow(stack.getCount());
                setDirty();
                return;
            }
        }
        pile.add(stack.copy());
        setDirty();
    }

    /** Never change this list. */
    List<ItemStack> pile(UUID player) {
        return piles.getOrDefault(player, List.of());
    }

    /** Takes the pile. Whoever asks gives back what they cannot use. */
    List<ItemStack> takePile(UUID player) {
        List<ItemStack> pile = piles.remove(player);
        if (pile == null) {
            return List.of();
        }
        setDirty();
        return pile;
    }

    static TidyTrips load(CompoundTag tag, HolderLookup.Provider registries) {
        TidyTrips book = new TidyTrips();
        for (Tag each : Nbt.getList(tag, "trips", Tag.TAG_COMPOUND)) {
            TidyTrip trip = TidyTrip.load((CompoundTag) each, registries);
            if (trip != null) {
                book.trips.add(trip);
            }
        }
        for (Tag each : Nbt.getList(tag, "piles", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) each;
            for (Tag item : Nbt.hasUUID(entry, "id") ? Nbt.getList(entry, "items", Tag.TAG_COMPOUND) : new ListTag()) {
                book.keep(Nbt.getUUID(entry, "id"), Stacks.parseOptional(registries, (CompoundTag) item));
            }
        }
        book.setDirty(false);
        return book;
    }

    /** Saved after the chunks with the chests that wrights have changed. Else a crash could leave things in neither of them. */
    @Override
    public void save(java.io.File file, HolderLookup.Provider registries) {
        com.wrights.job.JobSaves.write(this, file, tag -> {
            save(tag, registries);
            return rest -> { };
        });
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag flying = new ListTag();
        trips.forEach(trip -> flying.add(trip.save(registries)));
        tag.put("trips", flying);
        ListTag waiting = new ListTag();
        piles.forEach((id, pile) -> {
            ListTag items = new ListTag();
            for (ItemStack stack : pile) {
                // A pile may hold more of one item than the game saves as one stack.
                for (int left = stack.getCount(); left > 0; left -= Item.ABSOLUTE_MAX_STACK_SIZE) {
                    items.add(Stacks.save(stack.copyWithCount(Math.min(left, Item.ABSOLUTE_MAX_STACK_SIZE)), registries));
                }
            }
            CompoundTag entry = new CompoundTag();
            Nbt.putUUID(entry, "id", id);
            entry.put("items", items);
            waiting.add(entry);
        });
        tag.put("piles", waiting);
        return tag;
    }
}
