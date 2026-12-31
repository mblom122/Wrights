package com.wrights.ore;

import com.wrights.platform.Nbt;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/** The surveys that are not done yet, one for each port at most. Kept with the world. */
public final class SurveyBook extends SavedData {
    public static final String DATA_ID = "wrights_surveys";
    public static final SavedData.Factory<SurveyBook> FACTORY = new SavedData.Factory<>(SurveyBook::new, SurveyBook::load, null);

    private final Map<GlobalPos, SurveyJob> jobs = new LinkedHashMap<>();

    public static SurveyBook get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, DATA_ID);
    }

    public Collection<SurveyJob> jobs() {
        return Collections.unmodifiableCollection(jobs.values());
    }

    @Nullable
    public SurveyJob at(GlobalPos port) {
        return jobs.get(port);
    }

    void add(SurveyJob job) {
        jobs.put(job.port(), job);
        setDirty();
    }

    void remove(SurveyJob job) {
        if (jobs.remove(job.port(), job)) {
            setDirty();
        }
    }

    /** Takes the survey of that port from a saved book, as when a world is opened. */
    public void restore(CompoundTag saved, GlobalPos port) {
        SurveyJob job = load(saved, null).at(port);
        if (job != null) {
            add(job);
        }
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        jobs.values().forEach(job -> list.add(job.save()));
        tag.put("jobs", list);
        return tag;
    }

    static SurveyBook load(CompoundTag tag, HolderLookup.Provider registries) {
        SurveyBook book = new SurveyBook();
        for (Tag each : Nbt.getList(tag, "jobs", Tag.TAG_COMPOUND)) {
            SurveyJob job = SurveyJob.load((CompoundTag) each);
            if (job != null) {
                book.jobs.put(job.port(), job);
            }
        }
        return book;
    }
}
