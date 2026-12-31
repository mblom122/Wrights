package com.wrights.job;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import com.wrights.network.BlueprintPayloads;
import com.wrights.drone.WrightHomes;
import com.wrights.entity.DroneEntity;
import com.wrights.platform.Ids;
import com.wrights.platform.Players;
import com.wrights.schematic.SchematicLibrary;
import com.wrights.util.Messages;

/**
 * Tracks wrights that are flying: which ones are on their way home, and where a lost one was last
 * seen. Also answers "where is my wright" for the wright list and the creative teleport.
 */
public final class WrightFlights {
    private WrightFlights() {
    }

    /** Wrights still flying home. A queued job must not launch a second flyer for the same one. */
    private static final Set<UUID> RETURNING = new HashSet<>();
    /** Last place a wright was seen flying, so a lost one can be highlighted after the entity is gone. */
    private static final Map<UUID, Flyer> FLYERS = new HashMap<>();
    private static int returnClock;

    /** Drops flight bookkeeping so a world opened later in the same session starts clean. */
    public static void reset() {
        RETURNING.clear();
        FLYERS.clear();
        returnClock = 0;
    }

    public static void noteFlyer(UUID unitId, DroneEntity drone) {
        if (unitId == null || drone == null || drone.level().isClientSide()) {
            return;
        }
        Flyer flyer = FLYERS.computeIfAbsent(unitId, id -> new Flyer());
        flyer.entityId = drone.getUUID();
        flyer.dimension = drone.level().dimension();
        flyer.pos = drone.blockPosition();
        flyer.returning = drone.returning();
        flyer.seen = returnClock;
        if (drone.returning()) {
            holdReturn(unitId);
        }
    }

    /** Drops a return lock when the flyer has been gone long enough that it is not coming back. */
    static void sweepReturns() {
        returnClock++;
        int now = returnClock;
        RETURNING.removeIf(id -> {
            Flyer flyer = FLYERS.get(id);
            return flyer == null || !flyer.returning || now - flyer.seen > 100;
        });
        FLYERS.entrySet().removeIf(entry -> now - entry.getValue().seen > 200);
    }

    public static List<BlueprintPayloads.WrightSpot> wrightSpots(ServerPlayer player) {
        List<BlueprintPayloads.WrightSpot> spots = new ArrayList<>();
        if (player == null || player.level().getServer() == null) {
            return spots;
        }
        SchematicLibrary library = SchematicLibrary.get(player.level().getServer());
        Set<UUID> seen = new HashSet<>();
        DroneEntity carrier = com.wrights.drone.carry.CarryFollow.wright(player.getUUID());
        if (carrier != null && seen.add(carrier.unitId())) {
            spots.add(new BlueprintPayloads.WrightSpot(carrier.unitId(), Ids.of(carrier.level().dimension()).toString(), carrier.blockPosition(), 0));
        }
        for (DroneEntity surveyor : com.wrights.ore.SurveyFleet.flyers(player.level().getServer(), player.getUUID())) {
            if (seen.add(surveyor.unitId())) {
                spots.add(new BlueprintPayloads.WrightSpot(surveyor.unitId(), Ids.of(surveyor.level().dimension()).toString(), surveyor.blockPosition(), BlueprintPayloads.WrightSpot.SURVEYING));
            }
        }
        for (DroneEntity carrying : com.wrights.tidy.TidyFleet.flyers(player.level().getServer(), player.getUUID())) {
            if (seen.add(carrying.unitId())) {
                spots.add(new BlueprintPayloads.WrightSpot(carrying.unitId(), Ids.of(carrying.level().dimension()).toString(), carrying.blockPosition(), BlueprintPayloads.WrightSpot.TIDYING));
            }
        }
        int now = returnClock;
        for (BuildJob job : library.jobsFor(player.getUUID())) {
            if (job.finished()) {
                continue;
            }
            ServerLevel level = player.level().getServer().getLevel(job.dimension());
            List<UUID> crew = job.crewUnits();
            for (int i = 0; i < crew.size(); i++) {
                UUID unit = crew.get(i);
                if (unit == null || !seen.add(unit)) {
                    continue;
                }
                BuildJob.Hand hand = i < job.hands().size() ? job.hands().get(i) : null;
                spots.add(spotFor(player.level().getServer(), job, hand, unit, level, now));
            }
        }
        return spots;
    }

    public static void visitWright(ServerPlayer player, UUID unit) {
        if (player == null || unit == null) {
            return;
        }
        if (!player.getAbilities().instabuild || player.isSpectator()) {
            Messages.actionBar(player, "message.wrights.visit_survival");
            return;
        }
        if (!ownsWright(player, unit)) {
            Messages.actionBar(player, "message.wrights.visit_wright_missing");
            return;
        }
        BlueprintPayloads.WrightSpot spot = null;
        for (BlueprintPayloads.WrightSpot found : wrightSpots(player)) {
            if (unit.equals(found.unit())) {
                spot = found;
                break;
            }
        }
        if (spot == null || player.level().getServer() == null) {
            Messages.actionBar(player, "message.wrights.visit_wright_missing");
            return;
        }
        ServerLevel level = null;
        for (ServerLevel candidate : player.level().getServer().getAllLevels()) {
            if (Ids.of(candidate.dimension()).toString().equals(spot.dimension())) {
                level = candidate;
                break;
            }
        }
        if (level == null) {
            Messages.actionBar(player, "message.wrights.visit_wright_missing");
            return;
        }
        BlockPos pos = spot.pos();
        if (pos == null) {
            Messages.actionBar(player, "message.wrights.visit_wright_missing");
            return;
        }
        // A dock can occupy two blocks. Check headroom too, including partial blocks.
        int rise = 0;
        while (rise < 3 && !JobManager.openStand(level, pos)) {
            pos = pos.above();
            rise++;
        }
        if (!JobManager.openStand(level, pos)) {
            Messages.actionBar(player, "message.wrights.visit_wright_blocked");
            return;
        }
        Players.teleport(player, level, pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D, player.getYRot(), player.getXRot());
        Messages.actionBar(player, "message.wrights.visited", pos.getX(), pos.getY(), pos.getZ());
    }

    private static boolean ownsWright(ServerPlayer player, UUID unit) {
        if (WrightHomes.findUnit(player, unit) != null) {
            return true;
        }
        SchematicLibrary library = SchematicLibrary.get(player.level().getServer());
        for (BuildJob job : library.jobsFor(player.getUUID())) {
            if (job.crewUnits().contains(unit)) {
                return true;
            }
        }
        return false;
    }

    private static BlueprintPayloads.WrightSpot spotFor(MinecraftServer server, BuildJob job, BuildJob.Hand hand, UUID unit, ServerLevel level, int now) {
        DroneEntity drone = livingFlyer(server, level, hand, unit, now);
        if (drone != null && drone.level() instanceof ServerLevel) {
            return new BlueprintPayloads.WrightSpot(unit, Ids.of(drone.level().dimension()).toString(), drone.blockPosition(), drone.returning() ? 1 : 0);
        }
        Flyer flyer = FLYERS.get(unit);
        BlockPos pos = flyer == null ? null : flyer.pos;
        String dimension = Ids.of(job.dimension()).toString();
        if (flyer != null && flyer.dimension != null) {
            dimension = Ids.of(flyer.dimension).toString();
        }
        if (pos == null && hand != null && hand.lastPos != null) {
            pos = hand.lastPos;
        }
        if (pos == null && hand != null && hand.homePort != null) {
            pos = hand.homePort;
        }
        if (pos == null) {
            pos = job.anchor() != null ? job.anchor() : job.min();
        }
        return new BlueprintPayloads.WrightSpot(unit, dimension, pos, 2);
    }

    private static DroneEntity livingFlyer(MinecraftServer server, ServerLevel level, BuildJob.Hand hand, UUID unit, int now) {
        if (level != null && hand != null && hand.entityId != null && level.getEntity(hand.entityId) instanceof DroneEntity drone && drone.isAlive()) {
            return drone;
        }
        Flyer flyer = FLYERS.get(unit);
        if (flyer == null || flyer.entityId == null || flyer.dimension == null || now - flyer.seen > 40) {
            return null;
        }
        ServerLevel flyerLevel = server.getLevel(flyer.dimension);
        if (flyerLevel != null && flyerLevel.getEntity(flyer.entityId) instanceof DroneEntity drone && drone.isAlive()) {
            return drone;
        }
        return null;
    }

    private static final class Flyer {
        private UUID entityId;
        private ResourceKey<Level> dimension;
        private BlockPos pos;
        private boolean returning;
        private int seen;
    }

    public static void holdReturn(UUID unitId) {
        if (unitId != null) {
            RETURNING.add(unitId);
            Flyer flyer = FLYERS.get(unitId);
            if (flyer != null) {
                flyer.returning = true;
                flyer.seen = returnClock;
            }
        }
    }

    public static void releaseReturn(UUID unitId) {
        if (unitId != null) {
            RETURNING.remove(unitId);
        }
    }

    public static boolean isReturning(UUID unitId) {
        return unitId != null && RETURNING.contains(unitId);
    }

    /** This player's wrights that are flying home in {@code level} right now, so a queued job can turn them around. */
    static List<DroneEntity> returningIn(ServerLevel level, UUID owner) {
        List<DroneEntity> found = new ArrayList<>();
        if (level == null || owner == null) {
            return found;
        }
        for (UUID unit : RETURNING) {
            Flyer flyer = FLYERS.get(unit);
            if (flyer == null || flyer.entityId == null || !level.dimension().equals(flyer.dimension)) {
                continue;
            }
            if (level.getEntity(flyer.entityId) instanceof DroneEntity drone && drone.isAlive() && drone.returning()
                    && !drone.stranded() && unit.equals(drone.unitId()) && owner.equals(drone.ownerId())) {
                found.add(drone);
            }
        }
        return found;
    }
}
