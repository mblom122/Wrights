package com.wrights.util;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import com.wrights.WrightsMod;

/**
 * The game mode a spectator came from. The game has a place for it on the server, but never fills it in, so it is kept here,
 * with what the game saves for the player. Then it is still there after a restart.
 */
@EventBusSubscriber(modid = WrightsMod.MOD_ID)
public final class EarlierMode {
    private static final String KEY = "wrights_mode_before_spectator";

    private EarlierMode() {
    }

    /** The mode the player's jobs go by: the one they are in, or for a spectator the one before. Survival when that is not known. */
    public static GameType of(ServerPlayer player) {
        if (!player.isSpectator()) {
            return player.gameMode.getGameModeForPlayer();
        }
        GameType before = GameType.byName(player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getString(KEY), GameType.SURVIVAL);
        return before == GameType.SPECTATOR ? GameType.SURVIVAL : before;
    }

    /** Creative, or a spectator who came from there. */
    public static boolean creative(Player player) {
        return player.getAbilities().instabuild || player.isSpectator() && player instanceof ServerPlayer there && of(there) == GameType.CREATIVE;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onChange(PlayerEvent.PlayerChangeGameModeEvent event) {
        if (event.getNewGameMode() == GameType.SPECTATOR && event.getCurrentGameMode() != GameType.SPECTATOR) {
            CompoundTag data = event.getEntity().getPersistentData();
            CompoundTag kept = data.getCompound(Player.PERSISTED_NBT_TAG);
            kept.putString(KEY, event.getCurrentGameMode().getName());
            data.put(Player.PERSISTED_NBT_TAG, kept);
        } else {
            forget(event.getEntity());
        }
    }

    /** The server can put a player in another mode as they come back. */
    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!event.getEntity().isSpectator()) {
            forget(event.getEntity());
        }
    }

    private static void forget(Player player) {
        player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).remove(KEY);
    }
}
