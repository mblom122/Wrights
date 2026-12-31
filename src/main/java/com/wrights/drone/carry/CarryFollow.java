package com.wrights.drone.carry;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.WrightsMod;
import com.wrights.drone.Swarm;
import com.wrights.drone.Wrightports;
import com.wrights.entity.DroneEntity;
import com.wrights.entity.ModEntities;
import com.wrights.network.BlueprintNetwork;
import com.wrights.network.CarryPayloads;
import com.wrights.platform.Entities;
import com.wrights.platform.Players;
import com.wrights.sound.ModSounds;
import com.wrights.sound.WrightSounds;
import com.wrights.util.Messages;

/**
 * The wright that shows a carried block. It is never saved: whenever a player has a block in the {@link CarryLedger}
 * and a wright to carry it, it is there, and made again when it is not.
 */
@EventBusSubscriber(modid = WrightsMod.MOD_ID)
public final class CarryFollow {
    /** Its place, from the player's feet. */
    private static final double BEHIND = 2.9D;
    private static final double ASIDE = 1.9D;
    private static final double ABOVE = 2.6D;
    /** Degrees the player can look to either side before it moves along. */
    private static final float SLACK = 30.0F;
    /** Blocks from the eyes: enough room for its place, and too little for any but the tight ones. */
    private static final double ROOM = 3.0D;
    private static final double TIGHT = 2.0D;
    /** Half the width of the wright with its block, and how closely the way there is looked at. */
    private static final double HALF = 0.35D;
    private static final double STEP = 0.25D;
    /** This near it goes round the player. From further off it comes straight. */
    private static final double ROUND = 6.0D;
    /** Further off than this it is put in its place at once. */
    static final double SNAP = 24.0D;
    /** The part of the way it makes up each tick. */
    private static final double EASE = 0.25D;
    /** Ticks between two looks for another wright. */
    private static final int LOOK = 10;
    /** A wright whose player has not been seen for this many ticks is taken away. */
    private static final int GONE = 20;

    private static final Map<UUID, Shown> SHOWN = new HashMap<>();

    /** The carried block each player's game has been told of. */
    private static final Map<UUID, UUID> TOLD = new HashMap<>();

    private static final class Shown {
        @Nullable
        private DroneEntity drone;
        private int seen;
        private int look;
        private boolean told;
        private float yaw;
        /** 1 for the right, -1 for the left. */
        private int side = 1;
    }

    private CarryFollow() {
    }

    @SubscribeEvent
    public static void onTick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            tick(player);
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        forget(event.getEntity().getUUID());
        TOLD.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent event) {
        SHOWN.clear();
        TOLD.clear();
    }

    public static void tick(ServerPlayer player) {
        MinecraftServer server = player.level().getServer();
        CarryLedger ledger = CarryLedger.get(server);
        CarryEntry entry = ledger.of(player.getUUID()).orElse(null);
        tellHeld(player, entry);
        if (entry == null) {
            forget(player.getUUID());
            return;
        }
        Shown shown = SHOWN.computeIfAbsent(player.getUUID(), id -> {
            Shown made = new Shown();
            made.yaw = player.getYRot();
            return made;
        });
        shown.seen = server.getTickCount();
        Swarm.Unit unit = carrier(player, ledger, entry, shown);
        if (unit == null || !player.isAlive() || player.isSpectator()) {
            dismiss(shown);
            return;
        }
        Vec3 place = beside(player, shown);
        if (!shows(shown.drone, player, unit.id())) {
            dismiss(shown);
            appear(player, shown, entry, unit, place);
            return;
        }
        follow(shown.drone, player, place);
    }

    /** The player's own game needs to know, also while no wright is there to see. */
    private static void tellHeld(ServerPlayer player, @Nullable CarryEntry entry) {
        UUID now = entry == null ? null : entry.id();
        if (Objects.equals(now, TOLD.get(player.getUUID()))) {
            return;
        }
        if (now == null) {
            TOLD.remove(player.getUUID());
        } else {
            TOLD.put(player.getUUID(), now);
        }
        PacketDistributor.sendToPlayer(player, new CarryPayloads.Held(
                entry == null ? new CompoundTag() : CarryLook.of(entry, player.registryAccess())));
    }

    /** What the player's game was told, or null for nothing. */
    @Nullable
    public static UUID told(UUID owner) {
        return TOLD.get(owner);
    }

    /** The wright that has the block, or else another free one that takes over, or null while there is none. */
    @Nullable
    private static Swarm.Unit carrier(ServerPlayer player, CarryLedger ledger, CarryEntry entry, Shown shown) {
        List<Swarm.Unit> worn = Wrightports.swarm(player).units();
        Swarm.Unit unit = find(worn, entry.unit());
        if (unit == null) {
            // Its port is somewhere else, so it is free to do other work there.
            ledger.assign(entry, null);
            if (!player.isAlive() || player.isSpectator() || --shown.look > 0) {
                return null;
            }
            shown.look = LOOK;
            unit = find(worn, CarryActions.freeWright(player));
            if (unit == null) {
                if (!shown.told) {
                    shown.told = true;
                    Messages.actionBar(player, "message.wrights.carry_waiting");
                }
                return null;
            }
            ledger.assign(entry, unit.id());
        }
        shown.told = false;
        shown.look = 0;
        return unit;
    }

    @Nullable
    private static Swarm.Unit find(List<Swarm.Unit> units, @Nullable UUID id) {
        return units.stream().filter(unit -> unit.id().equals(id)).findFirst().orElse(null);
    }

    private static boolean shows(@Nullable DroneEntity drone, ServerPlayer player, UUID unit) {
        return drone != null && !drone.isRemoved() && drone.level() == player.level() && unit.equals(drone.unitId());
    }

    private static void appear(ServerPlayer player, Shown shown, CarryEntry entry, Swarm.Unit unit, Vec3 at) {
        ServerLevel level = Players.level(player);
        DroneEntity drone = new DroneEntity(ModEntities.DRONE.get(), level);
        drone.setParts(unit.parts());
        drone.carry(player.getUUID(), unit.id(), CarryLook.of(entry, level.registryAccess()));
        Entities.put(drone, at.x, at.y, at.z, player.getYRot(), 0.0F);
        shown.drone = drone;
        level.addFreshEntity(drone);
        // The hangar shows it as out.
        BlueprintNetwork.syncJobs(player);
    }

    /**
     * Behind the player, to one side and over the head, where it is neither in the view nor in the way of building.
     * Where there is no room it takes the other side, then straight behind at head height, then right above.
     */
    private static Vec3 beside(ServerPlayer player, Shown shown) {
        // It hangs still while the player only looks around a little.
        shown.yaw = Mth.rotateIfNecessary(shown.yaw, player.getYRot(), SLACK);
        Vec3 best = reach(player, spot(shown.yaw, shown.side));
        double room = best.distanceTo(player.getEyePosition());
        if (room >= ROOM) {
            return best;
        }
        Vec3 other = reach(player, spot(shown.yaw, -shown.side));
        if (other.distanceTo(player.getEyePosition()) > room + 1.0D) {
            shown.side = -shown.side;
            best = other;
            room = other.distanceTo(player.getEyePosition());
        }
        for (Vec3 tight : new Vec3[] {spot(shown.yaw, 0).with(Direction.Axis.Y, player.getEyeHeight()), new Vec3(0.0D, ABOVE + 1.0D, 0.0D)}) {
            if (room >= TIGHT) {
                break;
            }
            Vec3 there = reach(player, tight);
            if (there.distanceTo(player.getEyePosition()) > room) {
                best = there;
                room = there.distanceTo(player.getEyePosition());
            }
        }
        return best;
    }

    /** From the player's feet: behind and above, and to the right for 1, to the left for -1. */
    private static Vec3 spot(float yaw, int side) {
        Vec3 ahead = Vec3.directionFromRotation(0.0F, yaw);
        return new Vec3(-ahead.x * BEHIND - ahead.z * ASIDE * side, ABOVE, -ahead.z * BEHIND + ahead.x * ASIDE * side);
    }

    /** As far from the eyes towards this place, given from the feet, as the wright and its block fit all the way. */
    private static Vec3 reach(ServerPlayer player, Vec3 spot) {
        Vec3 eye = player.getEyePosition();
        Vec3 way = player.position().add(spot).subtract(eye);
        int steps = Math.max(1, Mth.ceil(way.length() / STEP));
        Vec3 free = eye;
        for (int i = 1; i <= steps; i++) {
            Vec3 next = eye.add(way.scale(i / (double) steps));
            if (!player.level().noCollision(new AABB(next.x - HALF, next.y - HALF, next.z - HALF, next.x + HALF, next.y + HALF * 0.8D, next.z + HALF))) {
                break;
            }
            free = next;
        }
        return free;
    }

    private static void follow(DroneEntity drone, ServerPlayer player, Vec3 place) {
        Vec3 from = drone.position();
        Vec3 to = from.distanceTo(place) > SNAP ? place : from.lerp(place, EASE);
        if (from.distanceTo(player.position()) <= ROUND) {
            to = reach(player, round(from.subtract(player.position()), place.subtract(player.position())));
        }
        float yaw = Mth.rotLerp(0.2F, drone.getYRot(), player.getYRot());
        Entities.put(drone, to.x, to.y, to.z, yaw, 0.0F);
    }

    /** One tick on the way between two places around the player: round the player, never across the view or through the head. */
    private static Vec3 round(Vec3 from, Vec3 to) {
        double near = to.horizontalDistance();
        double off = from.horizontalDistance();
        if (near < 0.5D || off < 0.5D) {
            return from.lerp(to, EASE);
        }
        double at = Math.atan2(from.z, from.x);
        double turn = Math.toRadians(Mth.wrapDegrees(Math.toDegrees(Math.atan2(to.z, to.x) - at)));
        double angle = at + turn * EASE;
        double out = Mth.lerp(EASE, off, near);
        return new Vec3(Math.cos(angle) * out, Mth.lerp(EASE, from.y, to.y), Math.sin(angle) * out);
    }

    /** Just lifted there: the wright is over the place with the block, and comes from there. */
    static void lifted(ServerPlayer player, BlockPos from) {
        tick(player);
        DroneEntity drone = wright(player.getUUID());
        if (drone != null) {
            Entities.put(drone, from.getX() + 0.5D, from.getY() + 1.5D, from.getZ() + 0.5D, player.getYRot(), 0.0F);
            WrightSounds.at(drone, ModSounds.WRIGHT_DEPLOY.get(), 0.6F, 1.0F);
        }
    }

    /** Just set down there: the wright lets go over the place and flies home. */
    static void setDown(ServerPlayer player, BlockPos to) {
        tellHeld(player, null);
        Shown shown = SHOWN.remove(player.getUUID());
        if (shown != null && shown.drone != null && !shown.drone.isRemoved()) {
            DroneEntity drone = shown.drone;
            Entities.put(drone, to.getX() + 0.5D, to.getY() + 1.5D, to.getZ() + 0.5D, drone.getYRot(), 0.0F);
            drone.letGo();
            drone.flyHome(player, 0, 1, null);
        }
        BlueprintNetwork.syncJobs(player);
    }

    /** The wright that carries for this player and is in the world now, or null. */
    @Nullable
    public static DroneEntity wright(UUID owner) {
        Shown shown = SHOWN.get(owner);
        return shown == null || shown.drone == null || shown.drone.isRemoved() ? null : shown.drone;
    }

    /** False for one that was left behind, which then goes away by itself. */
    public static boolean keeps(DroneEntity drone) {
        Shown shown = drone.ownerId() == null ? null : SHOWN.get(drone.ownerId());
        return shown != null && shown.drone == drone && drone.level().getServer().getTickCount() - shown.seen <= GONE;
    }

    /** Takes the wright away. The block stays in the list. */
    static void forget(UUID owner) {
        Shown shown = SHOWN.remove(owner);
        if (shown != null) {
            dismiss(shown);
        }
    }

    private static void dismiss(Shown shown) {
        if (shown.drone != null) {
            shown.drone.discard();
            shown.drone = null;
        }
    }
}
