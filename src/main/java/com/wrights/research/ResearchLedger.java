package com.wrights.research;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Every player's research, kept with the world. It is stored here and not on the player, so a
 * lab keeps working for its owner while the owner is offline.
 */
public final class ResearchLedger extends SavedData {
    public static final String DATA_ID = "wrights_research";
    public static final SavedData.Factory<ResearchLedger> FACTORY = new SavedData.Factory<>(
            ResearchLedger::new,
            ResearchLedger::load,
            null);

    private final Map<UUID, ResearchProgress> players = new HashMap<>();

    public static ResearchLedger get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, DATA_ID);
    }

    public static ResearchLedger load(CompoundTag tag, HolderLookup.Provider registries) {
        ResearchLedger ledger = new ResearchLedger();
        ListTag list = tag.getList("players", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            if (!entry.hasUUID("id")) {
                continue;
            }
            ResearchProgress progress = new ResearchProgress();
            ListTag done = entry.getList("done", Tag.TAG_STRING);
            for (int n = 0; n < done.size(); n++) {
                // A project this version does not know is skipped, not an error. A retired one counts as what replaced it.
                String id = done.getString(n);
                ResearchNode node = ResearchNode.byId(id);
                if (node != null) {
                    progress.finish(node);
                } else {
                    ResearchNode.retired(id).forEach(progress::finish);
                }
            }
            CompoundTag points = entry.getCompound("points");
            for (String key : points.getAllKeys()) {
                progress.restore(ResearchNode.byId(key), points.getInt(key));
            }
            ledger.players.put(entry.getUUID("id"), progress);
        }
        return ledger;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (Map.Entry<UUID, ResearchProgress> entry : players.entrySet()) {
            ResearchProgress progress = entry.getValue();
            if (progress.empty()) {
                continue;
            }
            CompoundTag saved = new CompoundTag();
            saved.putUUID("id", entry.getKey());
            ListTag done = new ListTag();
            CompoundTag points = new CompoundTag();
            for (int i = 0; i < ResearchNode.count(); i++) {
                ResearchNode node = ResearchNode.at(i);
                if (progress.has(node)) {
                    done.add(StringTag.valueOf(node.id()));
                } else if (progress.saved(node) > 0) {
                    points.putInt(node.id(), progress.saved(node));
                }
            }
            saved.put("done", done);
            saved.put("points", points);
            list.add(saved);
        }
        tag.put("players", list);
        return tag;
    }

    /** The projects this player has finished, one bit each. */
    public long mask(UUID player) {
        ResearchProgress progress = player == null ? null : players.get(player);
        return progress == null ? 0 : progress.mask();
    }

    public boolean has(UUID player, ResearchNode node) {
        ResearchProgress progress = player == null ? null : players.get(player);
        return progress != null && progress.has(node);
    }

    public int points(UUID player, ResearchNode node, int cost) {
        ResearchProgress progress = player == null ? null : players.get(player);
        return progress == null ? 0 : progress.points(node, cost);
    }

    /** One more sample for this player's project. True when it finished the project. */
    public boolean add(UUID player, ResearchNode node, int cost) {
        if (player == null || node == null) {
            return false;
        }
        ResearchProgress progress = players.computeIfAbsent(player, id -> new ResearchProgress());
        if (!node.available(progress.mask())) {
            return false;
        }
        boolean finished = progress.add(node, cost);
        setDirty();
        return finished;
    }

    public boolean finish(UUID player, ResearchNode node) {
        if (player == null || node == null) {
            return false;
        }
        boolean changed = players.computeIfAbsent(player, id -> new ResearchProgress()).finish(node);
        if (changed) {
            setDirty();
        }
        return changed;
    }

    public boolean forget(UUID player, ResearchNode node) {
        ResearchProgress progress = player == null ? null : players.get(player);
        boolean changed = progress != null && progress.forget(node);
        if (changed) {
            setDirty();
        }
        return changed;
    }
}
