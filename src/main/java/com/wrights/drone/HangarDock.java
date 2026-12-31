package com.wrights.drone;

import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import com.wrights.entity.DroneEntity;
import com.wrights.entity.ModEntities;
import com.wrights.platform.Players;
import com.wrights.sound.ModSounds;
import com.wrights.sound.WrightSounds;

/**
 * The short flight that shows a wright going into its port from a distance. The wright is in its bay already, so nothing waits
 * for it. One that the player puts in close by out of their own inventory is just there, with the sound of the port and no flight.
 */
public final class HangarDock {
    /**
     * How near a placed port's lower block the player's eyes are when they put wrights in it by hand: a little more than the
     * farthest its screen can be open by standing at it. From farther off, as with the controller, the wrights fly in.
     */
    public static final double CLOSE_BLOCKS = 10.0D;

    private HangarDock() {
    }

    /** Whether the player is at that port. The one they carry is always close. */
    private static boolean close(ServerPlayer player, CraftDeliveries.Hangar hangar) {
        return !hangar.placed() || hangar.dimension().equals(player.level().dimension())
                && player.getEyePosition().distanceToSqr(Vec3.atCenterOf(hangar.pos())) <= CLOSE_BLOCKS * CLOSE_BLOCKS;
    }

    /** Uses the hangar currently pushed on {@link CraftDeliveries}. The first {@code byHand} come from the player's own inventory, the others from storage. */
    public static void show(ServerPlayer player, List<Loadout> tiers, int byHand) {
        show(player, CraftDeliveries.active(), tiers.subList(0, byHand), true);
        show(player, CraftDeliveries.active(), tiers.subList(byHand, tiers.size()), false);
    }

    /** @param byHand the player had them. What comes out of a chest or digital storage flies in, also close by */
    public static void show(ServerPlayer player, @Nullable CraftDeliveries.Hangar hangar, List<Loadout> tiers, boolean byHand) {
        if (player == null || tiers == null || tiers.isEmpty()) {
            return;
        }
        com.wrights.learn.Lessons.did(player, com.wrights.learn.Lesson.WAKE);
        if (hangar == null) {
            return;
        }
        if (hangar.placed()) {
            ServerLevel level = player.level().getServer() == null ? null : player.level().getServer().getLevel(hangar.dimension());
            if (level == null || level != player.level() || !level.isLoaded(hangar.pos())) {
                return;
            }
        }
        if (byHand && close(player, hangar)) {
            if (hangar.placed()) {
                WrightSounds.port(Players.level(player), hangar.pos(), ModSounds.WRIGHTPORT_DOCK.get());
            } else {
                WrightSounds.pack(player, ModSounds.WRIGHT_DOCK.get());
            }
            return;
        }
        for (int i = 0; i < tiers.size(); i++) {
            fly(player, Players.level(player), hangar, tiers.get(i), i, tiers.size());
        }
    }

    /** Lets one wright fly in to its port. */
    public static void flyIn(ServerPlayer player, CraftDeliveries.Hangar hangar, Loadout parts) {
        ServerLevel level = hangar.placed() ? player.level().getServer().getLevel(hangar.dimension()) : Players.level(player);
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
