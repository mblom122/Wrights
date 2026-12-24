package com.wrights.logistics;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;

/** Keeps the chest index fresh, flies the hauls and takes old bound chests into the storage nets. */
@EventBusSubscriber(modid = WrightsMod.MOD_ID)
public final class LogisticsEvents {
    private LogisticsEvents() {
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        // Old bound chests become tags even while sorting is off, so nothing is missing when it is turned on.
        StorageNets.adoptLoadedPorts(event.getServer());
        // Hauls are stepped even while sorting is off: that is how the ones under way are put away.
        HaulFleet.tick(event.getServer());
        if (!WrightsConfig.chestSorting()) {
            return;
        }
        StorageIndex.tick(event.getServer());
        HaulPlanner.tick(event.getServer());
        StorageSync.tick(event.getServer());
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            StorageNets.adoptPlayer(player);
            StorageSync.forget(player);
            StorageBoards.forget(player);
        }
    }
}
