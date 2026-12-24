package com.wrights.drone;

import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import com.wrights.entity.DroneEntity;
import com.wrights.entity.ModEntities;

/** The short flight that shows a wright going into its port. The wright is in its bay already, so nothing waits for it. */
public final class HangarDock {
    private HangarDock() {
    }

    /** Uses the hangar currently pushed on {@link CraftDeliveries}. */
    public static void show(ServerPlayer player, List<Loadout> tiers) {
        show(player, CraftDeliveries.active(), tiers);
    }

    public static void show(ServerPlayer player, @Nullable CraftDeliveries.Hangar hangar, List<Loadout> tiers) {
        if (player == null || tiers == null || tiers.isEmpty()) {
            return;
        }
        com.wrights.learn.Lessons.did(player, com.wrights.learn.Lesson.WAKE);
        if (hangar == null) {
            return;
        }
        if (hangar.placed()) {
            ServerLevel level = player.getServer() == null ? null : player.getServer().getLevel(hangar.dimension());
            if (level == null || level != player.level() || !level.isLoaded(hangar.pos())) {
                return;
            }
        }
        for (int i = 0; i < tiers.size(); i++) {
            fly(player, player.serverLevel(), hangar, tiers.get(i), i, tiers.size());
        }
    }

    /** Lets one wright fly in to its port. */
    public static void flyIn(ServerPlayer player, CraftDeliveries.Hangar hangar, Loadout parts) {
        ServerLevel level = hangar.placed() ? player.getServer().getLevel(hangar.dimension()) : player.serverLevel();
        if (level != null) {
            fly(player, level, hangar, parts, 0, 1);
        }
    }

    private static void fly(ServerPlayer player, ServerLevel level, CraftDeliveries.Hangar hangar, Loadout parts, int slot, int count) {
        DroneEntity drone = new DroneEntity(ModEntities.DRONE.get(), level);
        drone.setParts(parts);
        drone.dockIn(player, hangar.pos(), slot, count);
        level.addFreshEntity(drone);
    }
}
