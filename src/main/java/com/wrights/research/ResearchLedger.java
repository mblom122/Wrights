package com.wrights.research;

import com.wrights.platform.Nbt;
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
        ListTag list = Nbt.getList(tag, "players", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = Nbt.getCompound(list, i);
            if (!Nbt.hasUUID(entry, "id")) {
                continue;
            }
            ResearchProgress progress = new ResearchProgress();
            ListTag done = Nbt.getList(entry, "done", Tag.TAG_STRING);
            for (int n = 0; n < done.size(); n++) {
                // A retired one counts as what replaced it. One this version does not know is kept for the version that does.
                String id = Nbt.getString(done, n);
                ResearchNode.Level saved = ResearchNode.byName(id);
                if (saved != null) {
                    progress.finish(saved.node(), saved.level());
                } else if (ResearchNode.retired(id).isEmpty()) {
                    progress.keepDone(id);
                } else {
                    ResearchNode.retired(id).forEach(progress::finish);
                }
            }
            CompoundTag points = Nbt.getCompound(entry, "points");
            for (String key : Nbt.keys(points)) {
                ResearchNode.Level saved = ResearchNode.byName(key);
                if (saved != null) {
                    progress.restore(saved.node(), saved.level(), Nbt.getInt(points, key));
                } else if (ResearchNode.retired(key).isEmpty()) {
                    progress.keepPoints(key, Nbt.getInt(points, key));
                }
            }
            // A world from before there were ages: nothing is lost, and the player starts in the age of their best part.
            progress.setAge(entry.contains("age") ? Nbt.getInt(entry, "age") : progress.impliedAge());
            // The Research Lab was free before it was a project, and a later age is not reached without it.
            if (progress.age() > Ages.BASIC_LAB || !entry.contains("age") && !progress.mask().isEmpty()) {
                progress.finish(ResearchNode.RESEARCH_LAB);
            }
            // Quarries gave their blocks before that was a project of its own.
            if (!Nbt.getBoolean(entry, "digging") && ResearchNode.MINING.done(progress.mask())) {
                progress.finish(ResearchNode.KEEP_BLOCKS);
            }
            // Resonance Overdrive was one project before it was three. The first of them opens the Resonance Cable.
            if (!Nbt.getBoolean(entry, "overdrive") && progress.level(ResearchNode.STRONGER_OVERDRIVE) > 0) {
                progress.finish(ResearchNode.RESONANCE_OVERDRIVE_1);
            }
            // Scanning found every ore by itself before there was Ore Ping, and its marks had their colours.
            boolean before = !Nbt.getBoolean(entry, "prospecting");
            if (before && ResearchNode.SCANNING.done(progress.mask())) {
                progress.finish(ResearchNode.ORE_PING);
                progress.finish(ResearchNode.METALS_LENS);
                progress.fitLens(1);
            }
            progress.fitLens(Math.min(Nbt.getInt(entry, "lens"), com.wrights.ore.OreLens.values().length));
            progress.restoreBuilt(Nbt.getInt(entry, "built"), Nbt.getBoolean(entry, "flown"));
            progress.line().restore(Nbt.getString(entry, "target"), Nbt.getList(entry, "queue", Tag.TAG_STRING).stream().map(Tag::getAsString).toList(), progress.mask());
            if (before) {
                progress.line().putBefore(ResearchNode.ORE_PING, ResearchNode.SCANNING);
            }
            ledger.players.put(Nbt.getUUID(entry, "id"), progress);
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
            Nbt.putUUID(saved, "id", entry.getKey());
            ListTag done = new ListTag();
            CompoundTag points = new CompoundTag();
            for (int i = 0; i < ResearchNode.count(); i++) {
                ResearchNode node = ResearchNode.at(i);
                for (int level = 1; level <= progress.level(node); level++) {
                    done.add(StringTag.valueOf(node.stepId(level)));
                }
                if (progress.saved(node) > 0) {
                    points.putInt(node.stepId(node.next(progress.mask())), progress.saved(node));
                }
            }
            progress.unknownDone().forEach(id -> done.add(StringTag.valueOf(id)));
            progress.unknownPoints().forEach(points::putInt);
            saved.put("done", done);
            saved.put("points", points);
            saved.putInt("age", progress.age());
            saved.putBoolean("digging", true);
            saved.putBoolean("prospecting", true);
            saved.putBoolean("overdrive", true);
            saved.putInt("lens", progress.lens());
            saved.putInt("built", progress.built());
            saved.putBoolean("flown", progress.flown());
            if (progress.line().target() != null) {
                saved.putString("target", progress.line().savedTarget(progress.mask()));
            }
            ListTag waiting = new ListTag();
            progress.line().saved(progress.mask()).forEach(id -> waiting.add(StringTag.valueOf(id)));
            saved.put("queue", waiting);
            list.add(saved);
        }
        tag.put("players", list);
        return tag;
    }

    /** All of a player's research, for their labs. Whoever changes it calls {@link #setDirty}. */
    public ResearchProgress of(UUID player) {
        return players.computeIfAbsent(player, id -> new ResearchProgress());
    }

    /** The projects this player has finished. */
    public ResearchSet mask(UUID player) {
        ResearchProgress progress = player == null ? null : players.get(player);
        return progress == null ? ResearchSet.EMPTY : progress.mask();
    }

    public boolean has(UUID player, ResearchNode node) {
        ResearchProgress progress = player == null ? null : players.get(player);
        return progress != null && progress.has(node);
    }

    /** The level this player has of that project, 0 for none. */
    public int level(UUID player, ResearchNode node) {
        return mask(player).level(node);
    }

    public int points(UUID player, ResearchNode node, int cost) {
        ResearchProgress progress = player == null ? null : players.get(player);
        return progress == null ? 0 : progress.points(node, cost);
    }

    /** One more sample for the next level of this player's project. True when it finished that level. */
    public boolean add(UUID player, ResearchNode node, int cost) {
        if (player == null || node == null) {
            return false;
        }
        ResearchProgress progress = players.computeIfAbsent(player, id -> new ResearchProgress());
        if (!node.available(progress.mask(), progress.age())) {
            return false;
        }
        boolean finished = progress.add(node, cost);
        setDirty();
        return finished;
    }

    /** The age this player has reached. */
    public int age(UUID player) {
        ResearchProgress progress = player == null ? null : players.get(player);
        return progress == null ? Ages.FIRST : progress.age();
    }

    /** Blocks this player's wrights have placed in this age. */
    public int built(UUID player) {
        ResearchProgress progress = player == null ? null : players.get(player);
        return progress == null ? 0 : progress.built();
    }

    /** Whether a full wright of this age has placed a block for this player. */
    public boolean flown(UUID player) {
        ResearchProgress progress = player == null ? null : players.get(player);
        return progress != null && progress.flown();
    }

    /** Wrights placed blocks for this player; see {@link ResearchProgress#placed}. */
    public void placed(UUID player, int count, int lowestPartTier) {
        if (player == null || count <= 0) {
            return;
        }
        players.computeIfAbsent(player, id -> new ResearchProgress()).placed(count, lowestPartTier);
        setDirty();
    }

    public void setAge(UUID player, int age) {
        if (player == null) {
            return;
        }
        players.computeIfAbsent(player, id -> new ResearchProgress()).setAge(age);
        setDirty();
    }

    /** This player goes on to the next age. False in the last one. */
    public boolean advance(UUID player) {
        if (player == null || !players.computeIfAbsent(player, id -> new ResearchProgress()).advance()) {
            return false;
        }
        setDirty();
        return true;
    }

    /** The project with all its levels. */
    public boolean finish(UUID player, ResearchNode node) {
        return node != null && finish(player, node, node.levels());
    }

    /** The project up to that level. False when the player had it. */
    public boolean finish(UUID player, ResearchNode node, int level) {
        if (player == null || node == null) {
            return false;
        }
        boolean changed = players.computeIfAbsent(player, id -> new ResearchProgress()).finish(node, level);
        if (changed) {
            setDirty();
        }
        return changed;
    }

    /** The ore lenses this player has fitted, 0 to 4. */
    public int lens(UUID player) {
        ResearchProgress progress = player == null ? null : players.get(player);
        return progress == null ? 0 : progress.lens();
    }

    /** Fits a lens for good. False when that changes nothing. */
    public boolean fitLens(UUID player, int level) {
        if (player == null || !players.computeIfAbsent(player, id -> new ResearchProgress()).fitLens(level)) {
            return false;
        }
        setDirty();
        return true;
    }

    public void takeLenses(UUID player) {
        ResearchProgress progress = player == null ? null : players.get(player);
        if (progress != null) {
            progress.takeLenses();
            setDirty();
        }
    }

    /** Lets go of the projects of a newer version too. */
    void forgetUnknown(UUID player) {
        ResearchProgress progress = player == null ? null : players.get(player);
        if (progress != null) {
            progress.forgetUnknown();
            setDirty();
        }
    }

    public boolean forget(UUID player, ResearchNode node) {
        return forget(player, node, 1);
    }

    /** Takes that level of a project, and those after it, away again. */
    public boolean forget(UUID player, ResearchNode node, int level) {
        ResearchProgress progress = player == null ? null : players.get(player);
        boolean changed = progress != null && progress.forget(node, level);
        if (changed) {
            setDirty();
        }
        return changed;
    }
}
