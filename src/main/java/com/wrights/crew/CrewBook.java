package com.wrights.crew;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.WrightsMod;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightHomes;
import com.wrights.network.CrewPayloads;
import com.wrights.platform.Nbt;

/** Who each player sends to which kind of job, and what their wrights are called. Kept with the world. */
@EventBusSubscriber(modid = WrightsMod.MOD_ID)
public final class CrewBook extends SavedData {
    public static final String DATA_ID = "wrights_crews";
    public static final SavedData.Factory<CrewBook> FACTORY = new SavedData.Factory<>(CrewBook::new, CrewBook::load, null);
    /** How often a player's wrights nearby are looked over for ones without a name. */
    private static final int LOOK_TICKS = 40;
    /** Names of wrights that are long gone make room for new ones past this. */
    private static final int MOST_NAMES = 200;
    /** How long an answer to "who goes?" waits for its job, in ticks. */
    private static final int ANSWER_TICKS = 100;

    private static final class Page {
        private final Map<JobType, CrewChoice> choices = new EnumMap<>(JobType.class);
        /** Kinds of job from a newer version, kept as they were. */
        private final Map<String, CompoundTag> unknown = new HashMap<>();
        private final Map<UUID, String> names = new LinkedHashMap<>();
        /** Those that never move to another port. */
        private final Set<UUID> stays = new java.util.LinkedHashSet<>();
        /** The kinds of job a wright takes, by their ids, for those that do not take all of them. Never empty. A newer version may have more kinds. */
        private final Map<UUID, Set<String>> works = new LinkedHashMap<>();
    }

    private record Answer(JobType type, CrewChoice choice, long until) {
    }

    private final Map<UUID, Page> pages = new HashMap<>();
    private final Map<UUID, Answer> answers = new HashMap<>();

    public static CrewBook get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, DATA_ID);
    }

    public static CrewBook load(CompoundTag tag, HolderLookup.Provider registries) {
        CrewBook book = new CrewBook();
        for (Tag each : Nbt.getList(tag, "players", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) each;
            if (!Nbt.hasUUID(entry, "id")) {
                continue;
            }
            Page page = book.page(Nbt.getUUID(entry, "id"));
            CompoundTag jobs = Nbt.getCompound(entry, "jobs");
            for (String id : Nbt.keys(jobs)) {
                JobType type = JobType.byId(id);
                if (type == null) {
                    page.unknown.put(id, Nbt.getCompound(jobs, id));
                } else {
                    page.choices.put(type, CrewChoice.load(Nbt.getCompound(jobs, id)));
                }
            }
            for (Tag name : Nbt.getList(entry, "names", Tag.TAG_COMPOUND)) {
                if (Nbt.hasUUID(((CompoundTag) name), "id")) {
                    page.names.put(Nbt.getUUID(((CompoundTag) name), "id"), Nbt.getString(((CompoundTag) name), "name"));
                }
            }
            for (Tag wright : Nbt.getList(entry, "stays", Tag.TAG_INT_ARRAY)) {
                page.stays.add(Nbt.loadUUID(wright));
            }
            for (Tag wright : Nbt.getList(entry, "works", Tag.TAG_COMPOUND)) {
                CompoundTag one = (CompoundTag) wright;
                Set<String> kinds = new java.util.LinkedHashSet<>();
                Nbt.getList(one, "kinds", Tag.TAG_STRING).forEach(kind -> kinds.add(kind.getAsString()));
                if (Nbt.hasUUID(one, "id") && !kinds.isEmpty()) {
                    page.works.put(Nbt.getUUID(one, "id"), kinds);
                }
            }
            WrightNames.remember(page.names);
        }
        return book;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag players = new ListTag();
        pages.forEach((id, page) -> {
            CompoundTag entry = new CompoundTag();
            Nbt.putUUID(entry, "id", id);
            CompoundTag jobs = new CompoundTag();
            page.unknown.forEach(jobs::put);
            page.choices.forEach((type, choice) -> jobs.put(type.id(), choice.save()));
            entry.put("jobs", jobs);
            ListTag names = new ListTag();
            page.names.forEach((wright, name) -> {
                CompoundTag one = new CompoundTag();
                Nbt.putUUID(one, "id", wright);
                one.putString("name", name);
                names.add(one);
            });
            entry.put("names", names);
            if (!page.stays.isEmpty()) {
                ListTag stays = new ListTag();
                page.stays.forEach(wright -> stays.add(Nbt.createUUID(wright)));
                entry.put("stays", stays);
            }
            if (!page.works.isEmpty()) {
                ListTag works = new ListTag();
                page.works.forEach((wright, kinds) -> {
                    CompoundTag one = new CompoundTag();
                    Nbt.putUUID(one, "id", wright);
                    ListTag list = new ListTag();
                    kinds.forEach(kind -> list.add(net.minecraft.nbt.StringTag.valueOf(kind)));
                    one.put("kinds", list);
                    works.add(one);
                });
                entry.put("works", works);
            }
            players.add(entry);
        });
        tag.put("players", players);
        return tag;
    }

    private Page page(UUID player) {
        return pages.computeIfAbsent(player, id -> new Page());
    }

    public CrewChoice choice(UUID player, JobType type) {
        Page page = pages.get(player);
        return page == null ? CrewChoice.EVERYONE : page.choices.getOrDefault(type, CrewChoice.EVERYONE);
    }

    public void choose(UUID player, JobType type, CrewChoice choice) {
        if (choice(player, type).equals(choice)) {
            return;
        }
        if (choice.equals(CrewChoice.EVERYONE)) {
            page(player).choices.remove(type);
        } else {
            page(player).choices.put(type, choice);
        }
        setDirty();
    }

    /** The player picked who goes on the job they are about to start. */
    public void answer(ServerPlayer player, JobType type, CrewChoice choice) {
        answers.put(player.getUUID(), new Answer(type, choice, player.level().getServer().getTickCount() + ANSWER_TICKS));
    }

    /** That pick, once, for a job of that kind. Null when there is none. */
    @Nullable
    public CrewChoice takeAnswer(ServerPlayer player, JobType type) {
        Answer answer = answers.get(player.getUUID());
        if (answer == null) {
            return null;
        }
        boolean late = player.level().getServer().getTickCount() > answer.until;
        if (late || answer.type == type) {
            answers.remove(player.getUUID());
        }
        return late || answer.type != type ? null : answer.choice;
    }

    /** What the player calls that wright, also when it is far away. Empty when it has never been seen. */
    public String called(UUID player, UUID wright) {
        Page page = pages.get(player);
        return page == null ? "" : page.names.getOrDefault(wright, "");
    }

    /** Whether that wright always comes home to the port it lives in now. */
    public boolean stays(UUID player, UUID wright) {
        Page page = pages.get(player);
        return page != null && page.stays.contains(wright);
    }

    /** The player says whether that wright always comes home to the port it lives in now. */
    public void stay(UUID player, UUID wright, boolean stays) {
        if (stays ? page(player).stays.add(wright) : page(player).stays.remove(wright)) {
            setDirty();
        }
    }

    /** The kinds of job that wright takes. Empty when it takes any. */
    public Set<JobType> works(UUID player, UUID wright) {
        Page page = pages.get(player);
        return page == null ? Set.of() : known(page.works.getOrDefault(wright, Set.of()));
    }

    private static Set<JobType> known(Set<String> kinds) {
        return kinds.stream().map(JobType::byId).filter(java.util.Objects::nonNull).collect(java.util.stream.Collectors.toUnmodifiableSet());
    }

    /** Whether that wright takes that kind of job. */
    public boolean takes(UUID player, UUID wright, JobType type) {
        Page page = pages.get(player);
        Set<String> kinds = page == null ? null : page.works.get(wright);
        return kinds == null || kinds.contains(type.id());
    }

    /** The player says which kinds of job that wright takes. None of them, or all, is any. */
    public void work(UUID player, UUID wright, Set<JobType> kinds) {
        Map<UUID, Set<String>> works = page(player).works;
        if (kinds.isEmpty() || kinds.size() == JobType.values().length) {
            if (works.remove(wright) != null) {
                setDirty();
            }
            return;
        }
        Set<String> ids = new java.util.LinkedHashSet<>();
        JobType.SHOWN.stream().filter(kinds::contains).forEach(kind -> ids.add(kind.id()));
        if (!ids.equals(works.put(wright, ids))) {
            setDirty();
        }
    }

    /** This player's wrights that are set to other work than that. */
    public Set<UUID> setToOther(UUID player, JobType type) {
        Page page = pages.get(player);
        if (page == null || page.works.isEmpty()) {
            return Set.of();
        }
        Set<UUID> others = new HashSet<>();
        page.works.forEach((wright, kinds) -> {
            if (!kinds.contains(type.id())) {
                others.add(wright);
            }
        });
        return others;
    }

    /**
     * Who may go on that kind of job: those the player lets do it, without the ones that are set to other work.
     *
     * @param picked who the player picked for this one job, or null when its kind decides. The ones picked by name go, whatever they are set to.
     */
    public CrewChoice going(UUID player, JobType type, @Nullable CrewChoice picked) {
        Set<UUID> others = setToOther(player, type);
        if (picked == null || others.isEmpty()) {
            return (picked == null ? choice(player, type) : picked).without(others);
        }
        return picked.without(others.stream().filter(wright -> !picked.first(wright)).collect(java.util.stream.Collectors.toSet()));
    }

    /** Gives a short name to each of these that has none. True when anything is new. */
    boolean nameAll(UUID player, List<Swarm.Unit> wrights) {
        Page page = page(player);
        Set<UUID> here = new HashSet<>();
        boolean changed = false;
        for (Swarm.Unit wright : wrights) {
            here.add(wright.id());
            if (!wright.name().isBlank() && !wright.name().equals(page.names.get(wright.id()))) {
                page.names.put(wright.id(), wright.name());
                changed = true;
            }
        }
        for (Swarm.Unit wright : wrights) {
            if (wright.name().isBlank() && !page.names.containsKey(wright.id())) {
                page.names.put(wright.id(), WrightNames.pick(wright.id(), page.names.values()));
                changed = true;
            }
        }
        if (page.names.size() > MOST_NAMES) {
            for (UUID old : new ArrayList<>(page.names.keySet())) {
                if (page.names.size() <= MOST_NAMES) {
                    break;
                }
                if (!here.contains(old) && page.choices.values().stream().noneMatch(choice -> choice.chosen().contains(old) || choice.never().contains(old))) {
                    page.names.remove(old);
                }
            }
        }
        if (changed) {
            WrightNames.remember(page.names);
            setDirty();
        }
        return changed;
    }

    public static void sync(ServerPlayer player) {
        Page page = get(player.level().getServer()).page(player.getUUID());
        PacketDistributor.sendToPlayer(player, new CrewPayloads.CrewSync(Map.copyOf(page.choices), Map.copyOf(page.names), Set.copyOf(page.stays),
                page.works.entrySet().stream().collect(java.util.stream.Collectors.toUnmodifiableMap(Map.Entry::getKey, each -> known(each.getValue())))));
    }

    /** Names the wrights near this player and tells their game when there are new ones. */
    public static void look(ServerPlayer player) {
        if (get(player.level().getServer()).nameAll(player.getUUID(), WrightHomes.nearby(player).units())) {
            sync(player);
        }
    }

    @SubscribeEvent
    public static void onTick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && (player.tickCount + player.getId()) % LOOK_TICKS == 0) {
            look(player);
        }
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            look(player);
            sync(player);
        }
    }

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent event) {
        WrightNames.forgetAll();
    }
}
