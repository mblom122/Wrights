package com.wrights.util;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.WrightsMod;
import com.wrights.network.BlueprintPayloads;
import com.wrights.platform.Nbt;

/**
 * The game mode a spectator came from. The game has a place for it on the server, but never fills it in, so it is kept here,
 * with what the game saves for the player. Then it is still there after a restart.
 */
@EventBusSubscriber(modid = WrightsMod.MOD_ID)
public final class EarlierMode {
    private static final String KEY = "wrights_mode_before_spectator";

    /** What the server last said about this client's player. Only read on the client, and only while they are in Spectator. */
    private static volatile boolean clientCreative;

    private EarlierMode() {
    }

    public static void acceptClient(boolean creative) {
        clientCreative = creative;
    }

    /** The mode the player's jobs go by: the one they are in, or for a spectator the one before. Survival when that is not known. */
    public static GameType of(ServerPlayer player) {
        if (!player.isSpectator()) {
            return player.gameMode.getGameModeForPlayer();
        }
        return kept(player);
    }

    /** Creative, or a spectator who came from there. */
    public static boolean creative(Player player) {
        return player.getAbilities().instabuild
                || player.isSpectator() && (player instanceof ServerPlayer there ? of(there) == GameType.CREATIVE : player.level().isClientSide() && clientCreative);
    }

    /** Kept at every change, and not only on the way into Spectator: a server can put a player there at login without telling of a change. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onChange(PlayerEvent.PlayerChangeGameModeEvent event) {
        keep(event.getEntity(), event.getCurrentGameMode());
        keep(event.getEntity(), event.getNewGameMode());
        tell(event.getEntity());
    }

    /** The server can put a player in another mode as they come back. */
    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            keep(player, player.gameMode.getGameModeForPlayer());
            tell(player);
        }
    }

    private static void keep(Player player, GameType mode) {
        if (mode != GameType.SPECTATOR) {
            CompoundTag data = player.getPersistentData();
            CompoundTag kept = Nbt.getCompound(data, Player.PERSISTED_NBT_TAG);
            kept.putString(KEY, mode.getName());
            data.put(Player.PERSISTED_NBT_TAG, kept);
        }
    }

    private static void tell(Player player) {
        if (player instanceof ServerPlayer there && there.connection != null) {
            PacketDistributor.sendToPlayer(there, new BlueprintPayloads.EarlierCreative(kept(there) == GameType.CREATIVE));
        }
    }

    private static GameType kept(ServerPlayer player) {
        GameType before = GameType.byName(Nbt.getString(Nbt.getCompound(player.getPersistentData(), Player.PERSISTED_NBT_TAG), KEY), GameType.SURVIVAL);
        return before == GameType.SPECTATOR ? GameType.SURVIVAL : before;
    }
}
