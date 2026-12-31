package com.wrights;

import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

import com.wrights.blueprint.BlueprintSessions;
import com.wrights.blueprint.MirrorLaunch;
import com.wrights.blueprint.OreScan;
import com.wrights.energy.PortGenerators;
import com.wrights.drone.CraftDeliveries;
import com.wrights.drone.DockRecovery;
import com.wrights.drone.ManageLock;
import com.wrights.job.WrightFlights;
import com.wrights.schematic.GlobalBlueprintStore;
import com.wrights.storage.DigitalNetworks;

/**
 * Server-side caches live in statics. A singleplayer session can close one world and open another
 * without restarting the JVM, so anything keyed by player or unit id has to be dropped at both ends.
 */
@EventBusSubscriber(modid = WrightsMod.MOD_ID)
public final class ServerLifecycle {
    private ServerLifecycle() {
    }

    @SubscribeEvent
    public static void onServerStarting(ServerStartingEvent event) {
        resetCaches();
        if (WrightsConfig.allowGlobal()) {
            GlobalBlueprintStore.reload();
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        WrightsConfig.saveMoved();
        com.wrights.drone.PortWake.stop(event.getServer());
        if (WrightsConfig.HELP_CLOSING.get()) {
            CleanClose.start(event.getServer());
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        CleanClose.stop();
        GlobalBlueprintStore.flushPending();
        com.wrights.dig.DigCracks.forget();
        resetCaches();
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            ManageLock.clear(player);
            DockRecovery.clear(player.getUUID());
            com.wrights.drone.PortWake.leave(player.level().getServer(), player.getUUID());
            DigitalNetworks.disconnect(player.getUUID());
            com.wrights.drone.ModuleStore.forget(player.getUUID());
        }
    }

    @SubscribeEvent
    public static void onDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            ManageLock.clear(player);
        }
    }

    private static void resetCaches() {
        BlueprintSessions.reset();
        OreScan.reset();
        com.wrights.ore.OreSight.reset();
        com.wrights.ore.OreSurvey.reset();
        com.wrights.ore.OreDig.reset();
        com.wrights.ore.OreStock.reset();
        com.wrights.job.DropRoom.reset();
        com.wrights.job.FarWrights.reset();
        com.wrights.drone.PortWake.reset();
        PortGenerators.reset();
        WrightFlights.reset();
        CraftDeliveries.reset();
        ManageLock.reset();
        DockRecovery.reset();
        MirrorLaunch.reset();
        DigitalNetworks.reset();
        com.wrights.drone.ModuleStore.reset();
        com.wrights.power.CableNets.reset();
        com.wrights.logistics.StorageIndex.reset();
        com.wrights.logistics.HaulPlanner.reset();
        com.wrights.logistics.SharedNets.reset();
        com.wrights.logistics.StorageSync.reset();
        com.wrights.logistics.ChestPlates.reset();
        com.wrights.logistics.ChestSorter.reset();
        com.wrights.logistics.StorageBoards.reset();
    }
}
