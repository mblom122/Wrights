package com.wrights.tidy;

import com.wrights.platform.Nbt;
import com.wrights.platform.Players;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;

/** How each player wants their inventory kept. It is kept with the world, so it is still there after death and a restart. */
public final class TidyBook extends SavedData {
    public static final String DATA_ID = "wrights_tidy";
    public static final SavedData.Factory<TidyBook> FACTORY = new SavedData.Factory<>(TidyBook::new, TidyBook::load, null);

    private final Map<UUID, TidyRules> rules = new HashMap<>();

    public static TidyBook get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, DATA_ID);
    }

    /** What that player has chosen, or null when they have never opened the page. */
    @Nullable
    public TidyRules of(UUID player) {
        return rules.get(player);
    }

    /** The same, made from what they carry now when they have not chosen yet. */
    public TidyRules open(ServerPlayer player) {
        TidyRules known = rules.get(player.getUUID());
        if (known == null) {
            known = TidyRules.first(Players.items(player.getInventory()));
            put(player.getUUID(), known);
        }
        return known;
    }

    public void put(UUID player, TidyRules now) {
        rules.put(player, now);
        setDirty();
    }

    public static TidyBook load(CompoundTag tag, HolderLookup.Provider registries) {
        TidyBook book = new TidyBook();
        for (Tag each : Nbt.getList(tag, "players", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) each;
            if (Nbt.hasUUID(entry, "id")) {
                book.rules.put(Nbt.getUUID(entry, "id"), TidyRules.load(entry, registries));
            }
        }
        return book;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag players = new ListTag();
        rules.forEach((id, one) -> {
            CompoundTag entry = one.save(registries);
            Nbt.putUUID(entry, "id", id);
            players.add(entry);
        });
        tag.put("players", players);
        return tag;
    }
}
