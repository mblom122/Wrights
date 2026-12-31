package com.wrights.learn;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;
import com.wrights.network.LearnPayloads;
import com.wrights.platform.Nbt;

/** Every player's lessons, kept with the world. Only what really happens here ends a lesson. */
@EventBusSubscriber(modid = WrightsMod.MOD_ID)
public final class Lessons extends SavedData {
    public static final String DATA_ID = "wrights_lessons";
    public static final SavedData.Factory<Lessons> FACTORY = new SavedData.Factory<>(Lessons::new, Lessons::load, null);

    private final Map<UUID, LearnProgress> players = new HashMap<>();

    public static Lessons get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, DATA_ID);
    }

    public static Lessons load(CompoundTag tag, HolderLookup.Provider registries) {
        Lessons lessons = new Lessons();
        ListTag list = Nbt.getList(tag, "players", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = Nbt.getCompound(list, i);
            if (Nbt.hasUUID(entry, "id")) {
                lessons.players.put(Nbt.getUUID(entry, "id"), new LearnProgress(Nbt.getInt(entry, "done"), Nbt.getInt(entry, "owed"), entry.contains("active") ? Nbt.getInt(entry, "active") : -1, Nbt.getInt(entry, "seen")));
            }
        }
        return lessons;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        players.forEach((id, progress) -> {
            CompoundTag entry = new CompoundTag();
            Nbt.putUUID(entry, "id", id);
            entry.putInt("done", progress.done());
            entry.putInt("owed", progress.owed());
            entry.putInt("active", progress.active());
            entry.putInt("seen", progress.seen());
            list.add(entry);
        });
        tag.put("players", list);
        return tag;
    }

    public boolean done(UUID player, Lesson lesson) {
        LearnProgress progress = players.get(player);
        return progress != null && (progress.done() & 1 << lesson.ordinal()) != 0;
    }

    /** Starts that lesson in place of the one going on, or stops it with null. */
    public static void start(ServerPlayer player, @Nullable Lesson lesson) {
        if (lesson == null || lesson.lock(player) == null) {
            Lessons lessons = get(player.level().getServer());
            lessons.players.computeIfAbsent(player.getUUID(), id -> new LearnProgress()).start(lesson);
            lessons.setDirty();
        }
        sync(player, null, 0);
    }

    /** The player has the lessons in front of them, so those they can take are not new any more. */
    public static void see(ServerPlayer player) {
        int open = 0;
        for (Lesson lesson : Lesson.values()) {
            open |= lesson.lock(player) == null ? 1 << lesson.ordinal() : 0;
        }
        Lessons lessons = get(player.level().getServer());
        if (lessons.players.computeIfAbsent(player.getUUID(), id -> new LearnProgress()).see(open)) {
            lessons.setDirty();
            sync(player, null, 0);
        }
    }

    /** This player just did what the lesson is about, also when they have left the game meanwhile. */
    public static void did(@Nullable MinecraftServer server, @Nullable UUID player, Lesson lesson) {
        if (server == null || player == null) {
            return;
        }
        Lessons lessons = get(server);
        LearnProgress progress = lessons.players.get(player);
        if (progress == null || !progress.happened(lesson)) {
            return;
        }
        lessons.setDirty();
        ServerPlayer online = server.getPlayerList().getPlayer(player);
        if (online != null) {
            finished(online, lesson);
        }
    }

    public static void did(ServerPlayer player, Lesson lesson) {
        if (player == null || player.level().getServer() == null) {
            return;
        }
        Lessons lessons = get(player.level().getServer());
        LearnProgress progress = lessons.players.get(player.getUUID());
        if (progress != null && progress.happened(lesson)) {
            lessons.setDirty();
            finished(player, lesson);
        }
    }

    private static void finished(ServerPlayer player, Lesson lesson) {
        sync(player, lesson, pay(player));
        player.playNotifySound(SoundEvents.PLAYER_LEVELUP, player.getSoundSource(), 0.6F, 1.3F);
    }

    /** Gives the experience for what is finished and not paid for. Someone who is dead gets it when they are back, or it would be lost. */
    private static int pay(ServerPlayer player) {
        Lessons lessons = get(player.level().getServer());
        LearnProgress progress = lessons.players.get(player.getUUID());
        if (progress == null || progress.owed() == 0 || !player.isAlive()) {
            return 0;
        }
        int owed = progress.pay();
        int points = 0;
        for (Lesson lesson : Lesson.values()) {
            points += (owed & 1 << lesson.ordinal()) != 0 ? lesson.experience(WrightsConfig.lessonExperiencePercent()) : 0;
        }
        lessons.setDirty();
        player.giveExperiencePoints(points);
        return points;
    }

    /** @param finished the lesson that just ended, or null */
    private static void sync(ServerPlayer player, @Nullable Lesson finished, int got) {
        LearnProgress progress = get(player.level().getServer()).players.getOrDefault(player.getUUID(), new LearnProgress());
        PacketDistributor.sendToPlayer(player, new LearnPayloads.LessonSync(progress.done(), progress.active(), progress.seen(), WrightsConfig.lessonExperiencePercent(),
                finished == null ? -1 : finished.ordinal(), got));
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            pay(player);
            sync(player, null, 0);
        }
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            pay(player);
        }
    }
}
