package com.wrights.ore;

import com.wrights.platform.Nbt;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Predicate;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * What each player looks for among the ores and the chunks surveyed for them, kept with the world. The kinds in it are
 * the real ones, also those the player cannot tell apart yet, so a new lens names them without a new survey.
 */
public final class OreLedger extends SavedData {
    public static final String DATA_ID = "wrights_ores";
    public static final SavedData.Factory<OreLedger> FACTORY = new SavedData.Factory<>(
            OreLedger::new, (tag, registries) -> load(tag, OreKinds::exists), null);

    private static final class Prospect {
        private List<String> picks = List.of();
        /** The oldest survey first. */
        private final Map<OrePlace, OreChunk> chunks = new LinkedHashMap<>();
        /** Where the player has heard of a rich find. It stays when the chunk goes out of the map. */
        private final Set<OrePlace> told = new HashSet<>();
    }

    private final Map<UUID, Prospect> players = new HashMap<>();
    /** How many players have each chunk. */
    private final Map<OrePlace, Integer> holders = new HashMap<>();
    /** Chunks in a map whose ores have changed since they were read. */
    private final Set<OrePlace> stale = new HashSet<>();

    public static OreLedger get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, DATA_ID);
    }

    // ------------------------------------------------------------------ the filter

    /** The picks as they were made. {@link OreSight#picked} has those that count now. */
    List<String> picks(UUID player) {
        Prospect prospect = players.get(player);
        return prospect == null ? List.of() : prospect.picks;
    }

    void setPicks(UUID player, List<String> picks) {
        players.computeIfAbsent(player, id -> new Prospect()).picks = List.copyOf(picks);
        setDirty();
    }

    // ------------------------------------------------------------------ the map

    /** Every chunk surveyed for this player, the oldest first, with the real kinds. {@link OreSight#map} is what they may be told. */
    public Map<OrePlace, OreChunk> map(UUID player) {
        Prospect prospect = players.get(player);
        return prospect == null ? Map.of() : Collections.unmodifiableMap(prospect.chunks);
    }

    /** A chunk was surveyed for this player. With more than {@code most} the oldest goes. */
    void surveyed(UUID player, OrePlace place, OreChunk chunk, int most) {
        Prospect prospect = players.computeIfAbsent(player, id -> new Prospect());
        if (prospect.chunks.remove(place) == null) {
            holders.merge(place, 1, Integer::sum);
        }
        prospect.chunks.put(place, chunk);
        while (prospect.chunks.size() > Math.max(1, most)) {
            OrePlace oldest = prospect.chunks.keySet().iterator().next();
            prospect.chunks.remove(oldest);
            if (holders.merge(oldest, -1, Integer::sum) <= 0) {
                holders.remove(oldest);
                stale.remove(oldest);
            }
        }
        setDirty();
    }

    public boolean told(UUID player, OrePlace place) {
        Prospect prospect = players.get(player);
        return prospect != null && prospect.told.contains(place);
    }

    /** True the first time only: this player is to hear of a rich find there. */
    boolean tell(UUID player, OrePlace place) {
        boolean first = players.computeIfAbsent(player, id -> new Prospect()).told.add(place);
        if (first) {
            setDirty();
        }
        return first;
    }

    /** Whether anyone has that chunk in their map. */
    boolean known(OrePlace place) {
        return holders.containsKey(place);
    }

    /** The ores in that chunk have changed. It is read again when it can be, also after the world was closed. */
    void stale(OrePlace place) {
        if (known(place) && stale.add(place)) {
            setDirty();
        }
    }

    Set<OrePlace> stale() {
        return Collections.unmodifiableSet(stale);
    }

    /** A chunk was read again for everyone who has it. {@code changed} says that it changed once more on the way. */
    void correct(OrePlace place, OreChunk now, boolean changed) {
        for (Prospect prospect : players.values()) {
            prospect.chunks.computeIfPresent(place, (at, before) -> now.at(before.time()));
        }
        stale.remove(place);
        if (changed) {
            stale(place);
        }
        setDirty();
    }

    // ------------------------------------------------------------------ the file

    /** Names that come again and again are written once, and their place in the list everywhere else. */
    private static final class Names {
        private final Map<String, Integer> places = new LinkedHashMap<>();

        int place(String name) {
            return places.computeIfAbsent(name, all -> places.size());
        }

        ListTag save() {
            return strings(places.keySet());
        }
    }

    private static ListTag strings(Iterable<String> names) {
        ListTag list = new ListTag();
        names.forEach(name -> list.add(StringTag.valueOf(name)));
        return list;
    }

    private static List<String> strings(CompoundTag tag, String key) {
        return Nbt.getList(tag, key, Tag.TAG_STRING).stream().map(Tag::getAsString).toList();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        Names kinds = new Names();
        Names dimensions = new Names();
        ListTag list = new ListTag();
        players.forEach((id, prospect) -> {
            if (prospect.picks.isEmpty() && prospect.chunks.isEmpty() && prospect.told.isEmpty()) {
                return;
            }
            CompoundTag saved = new CompoundTag();
            Nbt.putUUID(saved, "id", id);
            saved.put("picks", strings(prospect.picks));
            ListTag chunks = new ListTag();
            prospect.chunks.forEach((place, chunk) -> {
                CompoundTag one = place(place, dimensions);
                one.putLong("time", chunk.time());
                one.putIntArray("kinds", chunk.counts().keySet().stream().mapToInt(kinds::place).toArray());
                one.putIntArray("counts", chunk.counts().values().stream().mapToInt(Integer::intValue).toArray());
                one.putIntArray("veins", chunk.counts().keySet().stream().mapToInt(kind -> chunk.veins().getOrDefault(kind, 1)).toArray());
                one.putIntArray("rich", chunk.counts().keySet().stream().mapToInt(kind -> chunk.rich().getOrDefault(kind, 1)).toArray());
                one.putIntArray("dots", chunk.dots().stream().mapToInt(dot -> dot.x() | dot.z() << 4 | kinds.place(dot.kind()) << 8).toArray());
                chunks.add(one);
            });
            saved.put("chunks", chunks);
            ListTag told = new ListTag();
            prospect.told.forEach(place -> told.add(place(place, dimensions)));
            saved.put("told", told);
            list.add(saved);
        });
        ListTag old = new ListTag();
        stale.forEach(place -> old.add(place(place, dimensions)));
        tag.put("players", list);
        tag.put("stale", old);
        tag.put("kinds", kinds.save());
        tag.put("dimensions", dimensions.save());
        return tag;
    }

    private static CompoundTag place(OrePlace place, Names dimensions) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("dimension", dimensions.place(place.dimension()));
        tag.putLong("chunk", place.chunk());
        return tag;
    }

    /** Null when the file does not say where it is. */
    private static OrePlace place(CompoundTag tag, List<String> dimensions) {
        int at = Nbt.contains(tag, "dimension", Tag.TAG_INT) ? Nbt.getInt(tag, "dimension") : -1;
        return at < 0 || at >= dimensions.size() || !Nbt.contains(tag, "chunk", Tag.TAG_LONG) ? null : new OrePlace(dimensions.get(at), Nbt.getLong(tag, "chunk"));
    }

    /** @param exists whether that kind of ore is in the game. One whose mod is gone is left out. */
    static OreLedger load(CompoundTag tag, Predicate<String> exists) {
        OreLedger ledger = new OreLedger();
        List<String> kinds = strings(tag, "kinds");
        List<String> dimensions = strings(tag, "dimensions");
        ListTag list = Nbt.getList(tag, "players", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag saved = Nbt.getCompound(list, i);
            if (!Nbt.hasUUID(saved, "id")) {
                continue;
            }
            UUID id = Nbt.getUUID(saved, "id");
            ledger.setPicks(id, strings(saved, "picks").stream().filter(exists).distinct().toList());
            ListTag chunks = Nbt.getList(saved, "chunks", Tag.TAG_COMPOUND);
            for (int n = 0; n < chunks.size(); n++) {
                OrePlace place = place(Nbt.getCompound(chunks, n), dimensions);
                if (place != null) {
                    ledger.surveyed(id, place, chunk(Nbt.getCompound(chunks, n), kinds).without(exists.negate()), Integer.MAX_VALUE);
                }
            }
        }
        for (int i = 0; i < list.size(); i++) {
            for (Tag told : Nbt.getList(Nbt.getCompound(list, i), "told", Tag.TAG_COMPOUND)) {
                OrePlace place = place((CompoundTag) told, dimensions);
                if (place != null && Nbt.hasUUID(Nbt.getCompound(list, i), "id")) {
                    ledger.tell(Nbt.getUUID(Nbt.getCompound(list, i), "id"), place);
                }
            }
        }
        ListTag old = Nbt.getList(tag, "stale", Tag.TAG_COMPOUND);
        for (int i = 0; i < old.size(); i++) {
            OrePlace place = place(Nbt.getCompound(old, i), dimensions);
            if (place != null) {
                ledger.stale(place);
            }
        }
        ledger.setDirty(false);
        return ledger;
    }

    private static OreChunk chunk(CompoundTag tag, List<String> names) {
        int[] kinds = Nbt.getIntArray(tag, "kinds");
        Map<String, Integer> counts = numbers(kinds, Nbt.getIntArray(tag, "counts"), names);
        List<OreChunk.Dot> dots = new ArrayList<>();
        for (int dot : Nbt.getIntArray(tag, "dots")) {
            int kind = dot >> 8;
            if (kind >= 0 && kind < names.size() && dots.size() < OreChunk.MOST_DOTS) {
                dots.add(new OreChunk.Dot(dot & 15, dot >> 4 & 15, names.get(kind)));
            }
        }
        return new OreChunk(Nbt.getLong(tag, "time"), counts, numbers(kinds, Nbt.getIntArray(tag, "veins"), names), numbers(kinds, Nbt.getIntArray(tag, "rich"), names), dots);
    }

    private static Map<String, Integer> numbers(int[] kinds, int[] numbers, List<String> names) {
        Map<String, Integer> each = new TreeMap<>();
        for (int i = 0; i < Math.min(kinds.length, numbers.length); i++) {
            if (kinds[i] >= 0 && kinds[i] < names.size() && numbers[i] > 0) {
                each.put(names.get(kinds[i]), numbers[i]);
            }
        }
        return each;
    }
}
