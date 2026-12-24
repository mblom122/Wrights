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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;
import com.wrights.item.ModItems;
import com.wrights.network.LearnPayloads;
import com.wrights.research.Ages;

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
        ListTag list = tag.getList("players", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            if (entry.hasUUID("id")) {
                lessons.players.put(entry.getUUID("id"), new LearnProgress(entry.getInt("done"), entry.getInt("owed"), entry.contains("active") ? entry.getInt("active") : -1));
            }
        }
        return lessons;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        players.forEach((id, progress) -> {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("id", id);
            entry.putInt("done", progress.done());
            entry.putInt("owed", progress.owed());
            entry.putInt("active", progress.active());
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
            Lessons lessons = get(player.getServer());
            lessons.players.computeIfAbsent(player.getUUID(), id -> new LearnProgress()).start(lesson);
            lessons.setDirty();
        }
        sync(player, null, 0);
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
        if (player == null || player.getServer() == null) {
            return;
        }
        Lessons lessons = get(player.getServer());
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

    /** Hands over the samples for what is finished and not paid for. What does not fit falls at the player's feet. */
    private static int pay(ServerPlayer player) {
        Lessons lessons = get(player.getServer());
        LearnProgress progress = lessons.players.get(player.getUUID());
        int samples = progress == null ? 0 : progress.pay() * WrightsConfig.lessonSamples();
        lessons.setDirty();
        for (int left = samples; left > 0; left -= 64) {
            ItemHandlerHelper.giveItemToPlayer(player, new ItemStack(ModItems.sample(Ages.FIRST), Math.min(64, left)));
        }
        return samples;
    }

    /** @param finished the lesson that just ended, or null */
    private static void sync(ServerPlayer player, @Nullable Lesson finished, int got) {
        LearnProgress progress = get(player.getServer()).players.getOrDefault(player.getUUID(), new LearnProgress());
        PacketDistributor.sendToPlayer(player, new LearnPayloads.LessonSync(progress.done(), progress.active(), WrightsConfig.lessonSamples(),
                finished == null ? -1 : finished.ordinal(), got));
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            LearnProgress progress = get(player.getServer()).players.get(player.getUUID());
            if (progress != null && progress.owed() != 0) {
                pay(player);
            }
            sync(player, null, 0);
        }
    }
}
