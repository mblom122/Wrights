package com.wrights.job;

import com.wrights.job.WorkPicker.Falling;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import com.wrights.WrightsConfig;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.drone.DockRecovery;
import com.wrights.drone.WrightportPlaces;
import com.wrights.drone.WrightHomes;
import com.wrights.drone.Swarm;
import com.wrights.entity.DroneEntity;
import com.wrights.entity.ModEntities;
import com.wrights.item.ControllerData;
import com.wrights.item.ControllerItem;
import com.wrights.platform.Entities;
import com.wrights.schematic.Schematic;
import com.wrights.schematic.SchematicLibrary;
import com.wrights.sound.ModSounds;
import com.wrights.sound.WrightSounds;
import com.wrights.util.BlockCost;
import com.wrights.util.BlockFilters;

/** Wright flights for a job: launching and docking, retiring and lending, recalling and discarding, and what each crew is owed. */
public final class DroneFleet {
    private DroneFleet() {
    }

    static DroneEntity ensureDrone(ServerLevel level, ServerPlayer player, BuildJob job, BlockPos workPos) {
        if (job.droneId() != null) {
            Entity existing = level.getEntity(job.droneId());
            if (existing instanceof DroneEntity drone && drone.isAlive()) {
                paint(drone, job);
                bindUnit(job, drone, 0);
                return drone;
            }
            BlockPos last = job.lastDronePos();
            if (last != null && !level.isLoaded(last) && !level.isLoaded(workPos)) {
                return null;
            }
        }
        // Never adopt a leftover flyer on the site — that looks like a snap. Always leave from home.
        discardUnownedJobFlyers(level, job, workPos);
        if (stillFlyingHome(job, 0)) {
            return null;
        }
        BuildJob.Hand lead = job.hands().isEmpty() ? null : job.hands().get(0);
        BlockPos door = lead == null ? null : CrewHomes.door(level, lead);
        if (!WrightHomes.canLaunch(level, door)) {
            return null;
        }
        if (lead != null) {
            CrewHomes.leave(level, player, job, lead);
        }
        Vec3 site = Vec3.atCenterOf(workPos).add(0.0D, 1.15D, 0.0D);
        DroneEntity drone = new DroneEntity(ModEntities.DRONE.get(), level);
        drone.setJobId(job.id());
        bindUnit(job, drone, 0);
        job.setDroneId(drone.getUUID());
        level.addFreshEntity(drone);
        // Its parts first: how it travels depends on them.
        paint(drone, job);
        depart(drone, player, site, 0, 1, door, lead == null ? null : lead.homePort);
        if (lead != null) {
            lead.leaves = null;
        }
        job.setLastDronePos(drone.blockPosition());
        return drone;
    }

    private static void bindUnit(BuildJob job, DroneEntity drone, int handIndex) {
        if (handIndex >= 0 && handIndex < job.crewUnits().size()) {
            drone.assignUnit(job.crewUnits().get(handIndex));
        }
    }

    /** The flyer for this wright is still on its way back, so another one must not launch. */
    private static boolean stillFlyingHome(BuildJob job, int handIndex) {
        return handIndex >= 0 && handIndex < job.crewUnits().size() && WrightFlights.isReturning(job.crewUnits().get(handIndex));
    }

    private static void paint(DroneEntity drone, BuildJob job) {
        BuildJob.Hand lead = job.hands().isEmpty() ? null : job.hands().get(0);
        drone.setParts(lead == null ? com.wrights.drone.Loadout.SCOUT : lead.parts());
    }

    static DroneEntity ensureHand(ServerLevel level, ServerPlayer player, BuildJob job, BuildJob.Hand hand, BlockPos workPos) {
        if (hand.entityId != null) {
            Entity existing = level.getEntity(hand.entityId);
            if (existing instanceof DroneEntity drone && drone.isAlive()) {
                carryStrand(job, hand, drone);
                bindUnit(job, drone, job.hands().indexOf(hand));
                return drone;
            }
            BlockPos last = hand.lastPos;
            if (last != null && !level.isLoaded(last) && !level.isLoaded(workPos)) {
                return null;
            }
            hand.entityId = null;
        }
        // Never adopt a leftover flyer on the site — that looks like a snap. Always leave from home.
        discardUnownedJobFlyers(level, job, workPos);
        BlockPos door = CrewHomes.door(level, hand);
        if (stillFlyingHome(job, job.hands().indexOf(hand)) || !WrightHomes.canLaunch(level, door)) {
            return null;
        }
        CrewHomes.leave(level, player, job, hand);
        Vec3 site = Vec3.atCenterOf(workPos).add(0.0D, 1.15D, 0.0D);
        DroneEntity drone = new DroneEntity(ModEntities.DRONE.get(), level);
        drone.setJobId(job.id());
        bindUnit(job, drone, job.hands().indexOf(hand));
        hand.entityId = drone.getUUID();
        carryStrand(job, hand, drone);
        level.addFreshEntity(drone);
        drone.setParts(hand.parts());
        depart(drone, player, site, hand.lane, hand.lanes, door, hand.homePort);
        hand.leaves = null;
        hand.lastPos = drone.blockPosition();
        return drone;
    }

    /** Drops stray flyers still tagged for this job so a later spawn cannot reuse them on site. */
    private static void discardUnownedJobFlyers(ServerLevel level, BuildJob job, BlockPos workPos) {
        if (level == null || job == null || workPos == null) {
            return;
        }
        AABB search = new AABB(workPos).inflate(96.0D);
        for (DroneEntity drone : level.getEntitiesOfClass(
                DroneEntity.class,
                search,
                entity -> entity.isAlive() && entity.jobId().filter(job.id()::equals).isPresent())) {
            if (!job.ownsDrone(drone.getUUID())) {
                drone.discard();
            }
        }
    }

    private static void carryStrand(BuildJob job, BuildJob.Hand hand, DroneEntity drone) {
        if (!hand.stranded) {
            return;
        }
        int index = job.hands().indexOf(hand);
        UUID unit = index >= 0 && index < job.crewUnits().size() ? job.crewUnits().get(index) : null;
        drone.strand(unit, hand.wrightName, hand.wrightExtra);
    }

    /**
     * The crew from this dock is kept on its jobs, and recovered from there. A wright that was taken out of the dock before is
     * somewhere else now, so its job lets go of it.
     */
    public static Set<UUID> strandFromDock(ServerLevel level, BlockPos pos) {
        Set<UUID> away = new HashSet<>();
        if (level == null || pos == null || level.getServer() == null) {
            return away;
        }
        SchematicLibrary library = SchematicLibrary.get(level.getServer());
        WrightportBlockEntity dock = level.getBlockEntity(pos) instanceof WrightportBlockEntity port ? port : null;
        Swarm docked = dock == null ? null : dock.swarm();
        boolean dirty = false;
        for (BuildJob job : library.jobs()) {
            if (job.finished() || !level.dimension().equals(job.dimension())) {
                continue;
            }
            List<UUID> units = job.crewUnits();
            for (int i = Math.min(units.size(), job.hands().size()) - 1; i >= 0; i--) {
                BuildJob.Hand hand = job.hands().get(i);
                if (hand.homePort == null || !hand.homePort.equals(pos)) {
                    continue;
                }
                if (docked != null && !hand.stranded && !docked.contains(units.get(i))) {
                    retire(level.getServer(), library, job, i);
                    continue;
                }
                away.add(units.get(i));
                hand.stranded = true;
                hand.alone = dock == null ? hand.alone : !dock.joins();
                if (docked != null) {
                    for (Swarm.Unit unit : docked.units()) {
                        if (unit.id().equals(units.get(i))) {
                            hand.wrightName = unit.name();
                            hand.wrightExtra = unit.extra();
                            break;
                        }
                    }
                }
                dirty = true;
                if (hand.entityId != null && level.getEntity(hand.entityId) instanceof DroneEntity drone && drone.isAlive()) {
                    drone.strand(units.get(i), hand.wrightName, hand.wrightExtra);
                }
            }
        }
        if (dirty) {
            library.setDirty();
        }
        return away;
    }

    /**
     * When the ports of a job no longer hang together, as when one between them is broken or switched off, only the wrights that no
     * longer reach it go home. The others go on, and the job says why it lost some. When none reaches it, all of it waits.
     */
    static void cutOff(ServerPlayer player, SchematicLibrary library, BuildJob job) {
        ServerLevel level = player.level().getServer().getLevel(job.dimension());
        if (level == null || job.hands().size() < 2 || job.crewUnits().size() != job.hands().size()) {
            return;
        }
        List<Integer> cut = new ArrayList<>();
        for (int i = 0; i < job.hands().size(); i++) {
            BuildJob.Hand hand = job.hands().get(i);
            if (hand.homePort != null && !hand.sheltering && !hand.stranded && !CrewRoster.coversJob(player, job, hand.homePort)) {
                cut.add(i);
            }
        }
        if (cut.isEmpty() || cut.size() == job.hands().size()) {
            return;
        }
        BlockPos port = job.hands().get(cut.getFirst()).homePort;
        for (int index : cut.reversed()) {
            recallHand(level, player, job.hands().get(index));
            retire(level.getServer(), library, job, index);
        }
        job.cutOff = cut.size();
        job.cutOffPort = port;
        if (job.crewFixed()) {
            // The player said how many, so others take their places when they can.
            job.setQueued(true);
        } else {
            job.setCrewQuota(CrewRoster.assignedCount(job));
        }
        job.refreshCrewSource();
        net.minecraft.network.chat.Component why = CrewRoster.cutOff(player, job);
        if (why != null) {
            com.wrights.util.Messages.actionBar(player, why);
            JobAnnouncements.noteHistory(player, library, job, JobEventLog.OUT_OF_RANGE, why.getString());
        }
        library.setDirty();
        com.wrights.network.BlueprintNetwork.syncJobs(player);
    }

    /**
     * A wright whose dock is gone should not hover there. Fly it to another port that
     * covers the build and has a free slot. Otherwise put it in digital storage, or drop it.
     */
    static void shelterLost(ServerLevel level, ServerPlayer player, SchematicLibrary library, BuildJob job) {
        if (level == null || job == null || job.finished() || !job.hasCrew()) {
            return;
        }
        List<UUID> units = job.crewUnits();
        Map<BlockPos, Integer> reserved = new HashMap<>();
        BlockPos[] box = JobManager.jobBox(job);
        boolean dirty = false;
        int flying = 0;
        for (int i = Math.min(job.hands().size(), units.size()) - 1; i >= 0; i--) {
            if (i >= job.hands().size()) {
                continue;
            }
            BuildJob.Hand hand = job.hands().get(i);
            UUID id = units.get(i);
            if (hand.sheltering) {
                Entity entity = hand.entityId == null ? null : level.getEntity(hand.entityId);
                if (entity instanceof DroneEntity drone && drone.isAlive() && drone.returning()) {
                    continue;
                }
                if (player != null && WrightHomes.stillThere(level, player, hand.homePort, id)) {
                    hand.sheltering = false;
                    hand.stranded = false;
                    hand.entityId = null;
                    dirty = true;
                    continue;
                }
                hand.sheltering = false;
            }
            BlockPos home = hand.homePort;
            boolean gone = WrightHomes.dockGone(level, player, home, id);
            if (!gone && hand.stranded && player != null) {
                gone = !WrightHomes.stillThere(level, player, home, id);
            }
            if (!gone) {
                continue;
            }
            WrightHomes.FreeWright lives = home == null ? null : com.wrights.drone.PortMoves.find(level, job.owner(), id);
            if (lives != null) {
                // It is safe in another port already.
                if (hand.entityId != null && level.getEntity(hand.entityId) instanceof DroneEntity drone) {
                    drone.forgetStrand();
                    drone.discard();
                }
                noteDocked(level.getServer(), id, lives.homePort());
                dirty = true;
                continue;
            }
            Swarm.Unit carried = home == null ? WrightportPlaces.unit(player, id) : null;
            if (home == null && !hand.stranded && carried == null) {
                // Taken out, or its personal port was put away with the wright in it. It is there, so there is none to recover.
                retire(level.getServer(), library, job, i);
                continue;
            }
            String name = hand.wrightName == null ? "" : hand.wrightName;
            if (player != null) {
                Swarm.Unit known = carried != null ? carried : WrightHomes.findUnit(player, id);
                if (known != null) {
                    if (!known.name().isBlank()) {
                        name = known.name();
                        hand.wrightName = name;
                    }
                    hand.wrightExtra = known.extra();
                }
            }
            WrightportPlaces.removeUnit(player, id);
            BlockPos next = WrightHomes.openPort(level, box[0], box[1], hand.alone ? null : home, job.owner(), reserved);
            DroneEntity drone = null;
            if (hand.entityId != null && level.getEntity(hand.entityId) instanceof DroneEntity found && found.isAlive()) {
                drone = found;
            }
            if (player != null && drone != null && next != null) {
                reserved.merge(next, 1, Integer::sum);
                hand.homePort = next;
                hand.stranded = true;
                hand.sheltering = true;
                hand.idle = false;
                hand.waitingOnOthers = false;
                drone.strand(id, name, hand.wrightExtra);
                drone.setHomePort(next);
                drone.flyHome(player, flying, Math.max(1, job.hands().size()), next);
                flying++;
                dirty = true;
                continue;
            }
            BlockPos where = next != null
                    ? next
                    : (drone != null ? drone.blockPosition() : (hand.lastPos != null ? hand.lastPos : job.min()));
            BlockPos docked = DockRecovery.recover(level, player, job.owner(), where, new Swarm.Unit(id, hand.parts(), name, hand.wrightExtra));
            dirty = true;
            if (docked != null) {
                noteDocked(level.getServer(), id, docked);
                if (drone != null && drone.isAlive()) {
                    drone.forgetStrand();
                    drone.discard();
                }
            } else {
                noteReleased(level.getServer(), id);
            }
        }
        if (dirty) {
            library.setDirty();
        }
    }

    /** The wright reached a real port and is stored there under the same id. */
    public static void noteDocked(MinecraftServer server, UUID unitId, BlockPos port) {
        if (server == null || unitId == null || port == null) {
            return;
        }
        SchematicLibrary library = SchematicLibrary.get(server);
        for (BuildJob job : library.jobs()) {
            int index = job.crewUnits().indexOf(unitId);
            if (index < 0 || index >= job.hands().size()) {
                continue;
            }
            BuildJob.Hand hand = job.hands().get(index);
            hand.homePort = port.immutable();
            hand.stranded = false;
            hand.sheltering = false;
            hand.entityId = null;
            library.setDirty();
            return;
        }
    }

    /** The wright was stored in digital storage or dropped, so the job must let go of it. */
    public static void noteReleased(MinecraftServer server, UUID unitId) {
        if (server == null || unitId == null) {
            return;
        }
        SchematicLibrary library = SchematicLibrary.get(server);
        for (BuildJob job : library.jobs()) {
            int index = job.crewUnits().indexOf(unitId);
            if (index < 0 || index >= job.hands().size()) {
                continue;
            }
            retire(server, library, job, index);
            return;
        }
    }

    private static void retire(MinecraftServer server, SchematicLibrary library, BuildJob job, int index) {
        List<BuildJob.Hand> hands = job.hands();
        if (index < 0 || index >= hands.size()) {
            return;
        }
        BuildJob.Hand hand = hands.get(index);
        ServerLevel level = server.getLevel(job.dimension());
        if (level != null && hand.entityId != null && level.getEntity(hand.entityId) instanceof DroneEntity drone) {
            drone.forgetStrand();
            drone.discard();
        }
        hand.sheltering = false;
        hand.stranded = false;
        hand.entityId = null;
        if (hands.size() <= 1) {
            job.setCrewUnits(List.of());
            if (job.queued()) {
                job.setPaused(false);
                job.clearHold();
            } else {
                CrewRoster.waitForWrights(job);
            }
            library.setDirty();
            return;
        }
        for (int i = 0; i < hands.size(); i++) {
            if (i == index) {
                continue;
            }
            hands.get(i).slices.addAll(hand.slices);
            break;
        }
        hands.remove(index);
        List<UUID> units = new ArrayList<>(job.crewUnits());
        if (index < units.size()) {
            units.remove(index);
        }
        job.setCrewUnits(units);
        for (int i = 0; i < hands.size(); i++) {
            hands.get(i).lane = i;
            hands.get(i).lanes = hands.size();
        }
        library.setDirty();
    }

    /**
     * Every launch leaves from home: personal → behind the player, placed → wrightport lip.
     * Never appear on the job first. TELEPORT mode is the only path that starts at the work.
     *
     * @param door the port it leaves from, which is another one than {@code homePort} when it has just moved
     */
    private static void depart(DroneEntity drone, ServerPlayer player, Vec3 work, int lane, int lanes, BlockPos door, BlockPos homePort) {
        drone.setHomePort(homePort);
        float yaw = player == null ? 0.0F : player.getYRot();
        if (!WrightsConfig.flyToJob()) {
            Entities.put(drone, work.x, work.y, work.z, yaw, 0.0F);
            drone.setYRot(yaw);
            return;
        }
        boolean playerHere = player != null && player.level() == drone.level();
        if (homePort != null) {
            if (drone.level() instanceof ServerLevel server && server.isLoaded(door)) {
                drone.departFromBlock(door, homePort, work, lane, lanes);
                return;
            }
            if (playerHere) {
                drone.departFromPlayer(player, work, lane, lanes);
                drone.setHomePort(homePort);
                return;
            }
            Entities.put(drone, work.x, work.y + 8.0D, work.z, yaw, 0.0F);
            drone.setYRot(yaw);
            return;
        }
        if (playerHere) {
            drone.departFromPlayer(player, work, lane, lanes);
            return;
        }
        Entities.put(drone, work.x, work.y + 8.0D, work.z, yaw, 0.0F);
        drone.setYRot(yaw);
    }

    /** The crew goes home after ENERGY or FULL. */
    static void stallFor(ServerLevel level, ServerPlayer player, SchematicLibrary library, BuildJob job, JobManager.PlaceResult why) {
        if (why == JobManager.PlaceResult.FULL) {
            stall(level, player, library, job, job.waitKind());
        } else {
            stallForEnergy(level, player, library, job);
        }
    }

    /** A wright whose port ran dry goes out again when the port can pay for this many blocks, or for all that are left. */
    private static final int CHARGE_BLOCKS = 8;

    /** Its port cannot pay for the next block, and no other it could move to. Only this wright goes home, and the others take over what it had left. */
    static void charge(ServerLevel level, ServerPlayer player, SchematicLibrary library, BuildJob job, BuildJob.Hand hand) {
        if (CrewHomes.refuel(level, player, job, hand)) {
            com.wrights.network.BlueprintNetwork.syncJobs(player);
            return;
        }
        hand.charging = Math.max(1, hand.charging);
        letGo(hand);
        if (hand.entityId != null && level.getEntity(hand.entityId) instanceof DroneEntity drone) {
            WrightSounds.at(drone, ModSounds.WRIGHT_LOW_POWER.get(), 0.6F, 1.0F);
        }
        recallHand(level, player, hand);
        library.setDirty();
        com.wrights.network.BlueprintNetwork.syncJobs(player);
    }

    private static void letGo(BuildJob.Hand hand) {
        hand.digs.drop();
        hand.aim = -1;
        hand.idle = false;
        hand.idleTicks = 0;
        hand.awaitingItems = false;
        hand.waitingOnOthers = false;
    }

    /**
     * The port of this wright has no room for what it digs. Its wrights move to a port that works with it and has room, and go on.
     * Where there is none they go home, and the others take over what they had left.
     *
     * @return true when nobody is left to go on, and the whole job waits
     */
    static boolean full(ServerLevel level, ServerPlayer player, SchematicLibrary library, BuildJob job, @org.jetbrains.annotations.Nullable BuildJob.Hand hand) {
        if (hand != null) {
            BlockPos shut = hand.homePort;
            CrewHomes.toRoom(level, player, job);
            for (BuildJob.Hand each : job.hands()) {
                each.noRoom |= java.util.Objects.equals(each.homePort, shut);
            }
        }
        if (hand == null || allCharging(job)) {
            stall(level, player, library, job, job.waitKind());
            return true;
        }
        job.setWaitKind(BuildJob.WAIT_NONE);
        for (BuildJob.Hand each : job.hands()) {
            if (each.noRoom && each.entityId != null) {
                letGo(each);
                recallHand(level, player, each);
            }
        }
        library.setDirty();
        com.wrights.network.BlueprintNetwork.syncJobs(player);
        return false;
    }

    /** Whether the port of this wright still has no room, so that the wright stays at home. */
    static boolean noRoom(BuildJob job, BuildJob.Hand hand) {
        hand.noRoom = job.portWaits.containsKey(hand.homePort);
        return hand.noRoom;
    }

    /** True while this wright stays at home because its port cannot pay, has no room, or has something above it. One that is at home does not even set out. */
    static boolean charges(ServerLevel level, ServerPlayer player, SchematicLibrary library, BuildJob job, BuildJob.Hand hand) {
        if (noRoom(job, hand)) {
            if (hand.entityId != null) {
                letGo(hand);
                recallHand(level, player, hand);
            }
            return true;
        }
        int before = hand.charging;
        if (before == 0 && hand.entityId != null) {
            return false;
        }
        CrewHomes.relieve(level, player, job);
        // Something stands above its port. It stays there as one without power does, and the others take over what it had left.
        boolean only = hand.blocked;
        hand.blocked = hand.entityId == null && !WrightHomes.canLaunch(level, CrewHomes.door(level, hand));
        int cost = 0;
        if (!CellPlacement.freePlace(player)) {
            int base = job.digMode() == null ? com.wrights.WrightsConfig.energyCost(job, false, CellPlacement.mirrorPlace(job))
                    : com.wrights.WrightsConfig.energyCost(job, hand, false, false);
            cost = com.wrights.energy.PortEnergy.costFor(player, job, hand, base);
            // The block it could not pay for can cost more than the others.
            cost = cost <= 0 || only ? cost : Math.max(cost, before);
        }
        int blocks = before == 0 || only ? 1 : Math.clamp(job.total() - job.placed() - job.skipped(), 1, CHARGE_BLOCKS);
        hand.charging = hand.blocked ? Math.max(1, cost) : com.wrights.energy.PortEnergy.canPay(level, player, hand, cost, blocks) ? 0 : cost;
        if (before == 0 != (hand.charging == 0)) {
            hand.aim = hand.charging == 0 ? hand.aim : -1;
            hand.idle = false;
            library.setDirty();
            com.wrights.network.BlueprintNetwork.syncJobs(player);
        }
        return hand.charging > 0;
    }

    static int charging(BuildJob job) {
        return (int) job.hands().stream().filter(hand -> hand.charging > 0).count();
    }

    /** Whether every wright stays at home, for power or for room. */
    static boolean allCharging(BuildJob job) {
        return !job.hands().isEmpty() && job.hands().stream().allMatch(BuildJob.Hand::staysHome);
    }

    /** Everybody stays at home: the job waits for power, or for room when that is all that is missing. */
    static void stallHome(ServerLevel level, ServerPlayer player, SchematicLibrary library, BuildJob job) {
        BuildJob.PortWait room = job.portWaits.get(job.hands().getFirst().homePort);
        if (charging(job) > 0 || room == null) {
            stallForEnergy(level, player, library, job);
        } else {
            stall(level, player, library, job, room.kind());
        }
    }

    /** Whether a job that stands still for energy can go on: some wright of it can pay again, or another one takes over. */
    static boolean poweredAgain(ServerLevel level, ServerPlayer player, SchematicLibrary library, BuildJob job, int base) {
        if (job.hands().isEmpty()) {
            return CellPlacement.freePlace(player) || com.wrights.energy.PortEnergy.canFund(level, player, job, base);
        }
        boolean goes = false;
        for (BuildJob.Hand hand : job.hands()) {
            goes |= !charges(level, player, library, job, hand);
        }
        return goes || CrewRoster.relieveDry(player, library, job);
    }

    /** Dock the crew, keep the job and its ghost, and wait until the port can pay for another block. */
    static void stallForEnergy(ServerLevel level, ServerPlayer player, SchematicLibrary library, BuildJob job) {
        // One wright speaks for the crew, and none does when they had not left home yet.
        java.util.stream.Stream.concat(java.util.stream.Stream.ofNullable(job.droneId()), job.hands().stream().map(hand -> hand.entityId))
                .filter(java.util.Objects::nonNull).map(level::getEntity).filter(DroneEntity.class::isInstance).findFirst()
                .ifPresent(wright -> WrightSounds.at(wright, ModSounds.WRIGHT_LOW_POWER.get(), 0.6F, 1.0F));
        stall(level, player, library, job, BuildJob.WAIT_ENERGY);
    }

    /**
     * Dock the crew, keep the job and its ghost, and wait. {@code waitKind} says what for:
     * {@link BuildJob#WAIT_ENERGY} or {@link BuildJob#WAIT_CREDITS}. The crew keeps its places on the job.
     */
    static void stall(ServerLevel level, ServerPlayer player, SchematicLibrary library, BuildJob job, int waitKind) {
        job.setWaitKind(waitKind);
        job.setQueued(true);
        job.setCrewQuota(Math.max(1, Math.max(job.crewQuota(), job.hands().size())));
        int returned = 0;
        for (BuildJob.Hand hand : job.hands()) {
            hand.awaitingItems = false;
            hand.idle = false;
            if (hand.entityId != null || waitKind == BuildJob.WAIT_ENERGY && hand.charging > 0 || waitKind != BuildJob.WAIT_ENERGY && hand.noRoom) {
                returned++;
            }
            recallHand(level, player, hand);
        }
        if (job.hands().isEmpty()) {
            if (job.droneId() != null) {
                returned++;
            }
            parkSolo(level, player, job);
        }
        String reason = switch (waitKind) {
            case BuildJob.WAIT_CREDITS -> "credits";
            case BuildJob.WAIT_ADVENTURE -> "adventure";
            case BuildJob.WAIT_CHUNK -> "chunk";
            default -> java.util.Objects.requireNonNullElse(BuildJob.storageWait(waitKind), "energy");
        };
        JobAnnouncements.stalled(player, library, job, reason, returned);
        library.setDirty();
    }

    static void parkForItems(ServerLevel level, ServerPlayer player, BuildJob.Hand hand) {
        hand.awaitingItems = true;
        hand.idle = false;
        hand.waitingOnOthers = false;
        recallHand(level, player, hand);
    }

    /** A crew wright with no work for this long flies home instead of hovering on site. */
    static final int IDLE_HOME_TICKS = 100;

    /**
     * Count one idle tick for a wright still on site; after {@link #IDLE_HOME_TICKS} send it home.
     * It keeps its crew slot and relaunches from home once a cell opens up again.
     */
    static void tickIdle(ServerLevel level, ServerPlayer player, BuildJob.Hand hand) {
        if (hand.entityId == null) {
            hand.idleTicks = 0;
            return;
        }
        if (++hand.idleTicks < IDLE_HOME_TICKS) {
            return;
        }
        hand.idleTicks = 0;
        hand.awaitingItems = false;
        hand.waitingOnOthers = false;
        recallHand(level, player, hand);
    }

    /** Send this wright home. It stays on the crew and comes back when it has something to place. */
    private static void recallHand(ServerLevel level, ServerPlayer player, BuildJob.Hand hand) {
        if (hand.entityId == null) {
            return;
        }
        recall(level, player, hand.entityId, 0, 1, hand.homePort);
        hand.entityId = null;
    }

    static void parkSolo(ServerLevel level, ServerPlayer player, BuildJob job) {
        if (job.droneId() == null) {
            return;
        }
        recall(level, player, job.droneId(), 0, 1, null);
        job.setDroneId(null);
    }

    /**
     * A wright with nothing left it can pay for on this job can join another build that its supply can continue.
     * Runs for paste and Shape/Exchange so one stalled job does not sit on docked crew forever.
     */
    static void lendStocked(MinecraftServer server, SchematicLibrary library) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            // Not all players in the same tick.
            if (Math.floorMod(server.getTickCount() + player.getUUID().hashCode(), 20) != 0) {
                continue;
            }
            for (BuildJob job : new ArrayList<>(library.jobsFor(player.getUUID()))) {
                if (job.finished() || job.paused() || job.undoing() || !job.hasCrew()) {
                    continue;
                }
                if (job.kind() != BuildJob.Kind.PASTE && job.kind() != BuildJob.Kind.SHAPE) {
                    continue;
                }
                ServerLevel level = server.getLevel(job.dimension());
                Schematic schematic = job.schematicId() == null ? null : library.schematic(job.schematicId()).orElse(null);
                if (level == null || schematic == null) {
                    continue;
                }
                List<UUID> units = job.crewUnits();
                for (int i = 0; i < job.hands().size() && i < units.size(); i++) {
                    BuildJob.Hand hand = job.hands().get(i);
                    if (!hand.awaitingItems || hand.entityId != null) {
                        continue;
                    }
                    BuildJob target = lendTarget(server, library, player, job, hand);
                    if (target == null) {
                        continue;
                    }
                    moveUnit(player, library, job, target, units.get(i));
                    // One lend per source job per second; other stalled jobs still get a turn.
                    break;
                }
            }
        }
    }

    private static BuildJob lendTarget(MinecraftServer server, SchematicLibrary library, ServerPlayer player, BuildJob source, BuildJob.Hand hand) {
        BuildJob best = null;
        for (BuildJob job : library.jobsFor(player.getUUID())) {
            if (job == source || job.finished() || job.undoing() || job.resting()) {
                continue;
            }
            if (job.kind() != BuildJob.Kind.PASTE && job.kind() != BuildJob.Kind.SHAPE) {
                continue;
            }
            int cap = WrightsConfig.maxWrightsPerJob(job);
            if (job.crewUnits().size() >= cap || !job.suits(hand.modules()) || !CrewRoster.coversJob(player, job, hand.homePort)) {
                continue;
            }
            ServerLevel level = server.getLevel(job.dimension());
            Schematic schematic = job.schematicId() == null ? null : library.schematic(job.schematicId()).orElse(null);
            if (level == null || schematic == null) {
                continue;
            }
            int room = CrewRoster.crewRoom(schematic, job);
            if (job.crewUnits().size() >= Math.min(room, cap)) {
                continue;
            }
            if (!owedLately(level, schematic, job).allows(player, level, job, hand.homePort)) {
                continue;
            }
            boolean waiting = job.queued() || !job.hasCrew();
            if (!waiting) {
                for (BuildJob.Hand other : job.hands()) {
                    if (other.awaitingItems) {
                        waiting = true;
                        break;
                    }
                }
            }
            if (waiting) {
                return job;
            }
            if (best == null) {
                best = job;
            }
        }
        return best;
    }

    /**
     * A stalled job does not keep wrights that have gone home. The wanted count stays, and whoever is free
     * when the items arrive can continue it.
     */
    static void releaseStalledHome(ServerPlayer player, SchematicLibrary library, BuildJob job) {
        if (player == null || job.paused() || job.finished() || job.waitKind() != BuildJob.WAIT_ITEMS) {
            return;
        }
        List<UUID> units = job.crewUnits();
        if (units.isEmpty()) {
            return;
        }
        List<UUID> keepIds = new ArrayList<>();
        List<BuildJob.Hand> keepHands = new ArrayList<>();
        List<BuildJob.Slice> spare = new ArrayList<>();
        for (int i = 0; i < units.size(); i++) {
            BuildJob.Hand hand = i < job.hands().size() ? job.hands().get(i) : null;
            if (CrewRoster.unitIsOut(player, job, units.get(i))) {
                keepIds.add(units.get(i));
                if (hand != null) {
                    keepHands.add(hand);
                }
            } else if (hand != null) {
                spare.addAll(hand.slices);
            }
        }
        if (keepIds.size() == units.size()) {
            return;
        }
        int quota = Math.max(1, Math.max(job.crewQuota(), units.size()));
        if (keepIds.isEmpty()) {
            sendHome(player.level().getServer(), player, job);
            job.clearAssigned();
            job.setCrewQuota(quota);
            job.setQueued(true);
            job.setPaused(false);
            job.clearHold();
            job.setWaitKind(BuildJob.WAIT_ITEMS);
            library.setDirty();
            return;
        }
        if (!spare.isEmpty() && !keepHands.isEmpty()) {
            keepHands.get(0).slices.addAll(spare);
        }
        job.hands().clear();
        job.hands().addAll(keepHands);
        for (int i = 0; i < job.hands().size(); i++) {
            BuildJob.Hand hand = job.hands().get(i);
            hand.lane = i;
            hand.lanes = job.hands().size();
        }
        job.setCrewUnits(keepIds);
        job.setCrewQuota(quota);
        job.setPaused(false);
        job.clearHold();
        library.setDirty();
    }

    /** True when the blocks still open need items that no free wright can pay for yet. */
    static boolean shortOnItems(ServerPlayer player, SchematicLibrary library, BuildJob job) {
        ServerLevel level = player.level().getServer() == null ? null : player.level().getServer().getLevel(job.dimension());
        // Digging brings nothing, so its blocks need not be gone through.
        if (level == null || job.schematicId() == null || job.mining()) {
            return false;
        }
        Schematic schematic = library.schematic(job.schematicId()).orElse(null);
        if (schematic == null) {
            return false;
        }
        Owed owed = owedLately(level, schematic, job);
        if (owed.items.isEmpty() && (owed.open || owed.pending || owed.far.isEmpty())) {
            return false;
        }
        CrewHomes homes = new CrewHomes(player, level, job);
        for (WrightHomes.FreeWright free : CrewRoster.atHome(player, library, job)) {
            if (owed.allowed(player, level, job, free.homePort()) || homes.helps(free.unit(), free.homePort())) {
                return false;
            }
        }
        return !owed.allowed(player, level, job, null);
    }

    /** Takes a wright that went home to wait for items off that job, so a new job can have it. */
    static void releaseHomeWaiter(ServerPlayer player, SchematicLibrary library, UUID unitId, UUID keepJob) {
        for (BuildJob other : new ArrayList<>(library.jobsFor(player.getUUID()))) {
            if (keepJob != null && other.id().equals(keepJob)) {
                continue;
            }
            if (!CrewRoster.usesDrones(other) || other.awaitingDrones() || other.waitKind() != BuildJob.WAIT_ITEMS) {
                continue;
            }
            if (!other.crewUnits().contains(unitId) || CrewRoster.unitIsOut(player, other, unitId)) {
                continue;
            }
            leaveCrew(player, library, other, unitId);
        }
    }

    private static void leaveCrew(ServerPlayer player, SchematicLibrary library, BuildJob source, UUID unitId) {
        List<UUID> from = new ArrayList<>(source.crewUnits());
        if (!from.remove(unitId)) {
            return;
        }
        int quota = Math.max(source.crewQuota(), from.size() + 1);
        if (from.isEmpty()) {
            sendHome(player.level().getServer(), player, source);
            source.clearAssigned();
            source.setCrewQuota(Math.max(1, quota));
            source.setQueued(true);
            source.setPaused(false);
            source.clearHold();
        } else {
            CrewRoster.placeCrew(player, library, source, from);
            source.setCrewQuota(Math.max(source.crewQuota(), quota));
            source.setQueued(true);
            source.setPaused(false);
            source.clearHold();
        }
        library.setDirty();
    }

    private static void moveUnit(ServerPlayer player, SchematicLibrary library, BuildJob source, BuildJob target, UUID unitId) {
        leaveCrew(player, library, source, unitId);
        List<UUID> to = new ArrayList<>(target.crewUnits());
        if (!to.contains(unitId)) {
            to.add(unitId);
        }
        CrewRoster.placeCrew(player, library, target, to);
        target.setPaused(false);
        target.clearHold();
        if (target.crewQuota() < target.crewUnits().size()) {
            target.setCrewQuota(target.crewUnits().size());
        }
        library.setDirty();
    }

    /** How long a job without wrights uses one answer to what it still lacks, in ticks, and the most for one with many blocks. */
    private static final int OWED_TICKS = 20;
    private static final int OWED_MOST_TICKS = 100;
    /** With this many blocks for each tick it waits. */
    private static final int OWED_BLOCKS = 32;

    /**
     * What a job still lacks. A job that waits for wrights or materials asks this every tick, for days, and going through all its
     * blocks takes time. So without wrights one answer is used for a while. With wrights it is always looked up.
     */
    static Owed owedLately(ServerLevel level, Schematic schematic, BuildJob job) {
        if (job.holdsWrights()) {
            return owed(level, schematic, job);
        }
        long now = level.getGameTime();
        if (job.waitOwed == null || job.waitOwedOf != schematic || now >= job.waitOwedUntil || job.waitOwedUntil > now + OWED_MOST_TICKS) {
            int ticks = Math.clamp(schematic.blockCount() / OWED_BLOCKS, OWED_TICKS, OWED_MOST_TICKS);
            job.waitOwed = owed(level, schematic, job);
            job.waitOwedOf = schematic;
            // They do not all look in the same tick, also when they all began in one.
            job.waitOwedUntil = now + ticks - Math.floorMod(job.id().hashCode() + now, ticks / 2);
        }
        return job.waitOwed;
    }

    /** What is still unplaced, and whether any of it needs no item. */
    static Owed owed(ServerLevel level, Schematic schematic, BuildJob job) {
        Owed owed = new Owed();
        int count = Math.min(job.total(), schematic.blockCount());
        for (int i = 0; i < count; i++) {
            if (job.mining() && !owed.idle()) {
                // Digging owes no items, so one block that is left says it all.
                break;
            }
            Schematic.Entry entry = schematic.entry(i);
            if (job.outsideClip(entry) || WorkPicker.satisfied(level, job, entry)) {
                continue;
            }
            if (!level.isLoaded(job.min().offset(entry.x(), entry.y(), entry.z()))) {
                Item block = job.mining() || entry.secondary() ? null : BlockFilters.payment(entry.state());
                if (block == null) {
                    owed.open = true;
                } else if (owed.far.size() < 64 && !owed.far.contains(block)) {
                    owed.far.add(block);
                }
                continue;
            }
            Falling hold = WorkPicker.falling(level, schematic, job, entry);
            if (hold == Falling.WAIT) {
                owed.pending = true;
                continue;
            }
            if (hold == Falling.SKIP || entry.secondary()) {
                owed.open = true;
                continue;
            }
            // A mining job's entries are the blocks to break, not materials to bring: it never owes items.
            if (job.mining()) {
                owed.open = true;
                continue;
            }
            Item payment = BlockFilters.payment(entry.state());
            if (payment == null && com.wrights.util.BlockExtras.of(entry).isEmpty()) {
                owed.open = true;
                continue;
            }
            if (payment != null && owed.items.size() < 64 && !owed.items.contains(payment)) {
                owed.items.add(payment);
            }
            if (payment != null) {
                owed.least.merge(payment, BlockCost.count(BlockCost.placed(entry.state())), Math::min);
            }
            if (WorkPicker.willApplyExtras(null, job, entry)) {
                for (Item extra : com.wrights.util.BlockExtras.of(entry)) {
                    if (owed.items.size() >= 64) {
                        break;
                    }
                    if (!owed.items.contains(extra)) {
                        owed.items.add(extra);
                    }
                }
            }
        }
        return owed;
    }

    static final class Owed {
        boolean open;
        boolean pending;
        final List<Item> items = new ArrayList<>();
        /** The fewest of an item that some block needs, such as two slabs. With less a wright would come for nothing. */
        final java.util.Map<Item, Integer> least = new java.util.HashMap<>();
        /** For places in chunks that are not loaded. Without any of these a wright would come, find that out and leave again, every tick. */
        final List<Item> far = new ArrayList<>();
        /** What {@link #allows} said about each home in this look. */
        private final java.util.Map<BlockPos, Boolean> asked = new java.util.HashMap<>();

        /** All the wrights of one port take from the same chests, so one look asks once for each port. */
        void look() {
            asked.clear();
        }

        /** Like {@link #allows}, as it was when this look first asked. */
        boolean allowed(ServerPlayer player, ServerLevel level, BuildJob job, BlockPos home) {
            Boolean known = asked.get(home);
            if (known == null) {
                known = allows(player, level, job, home);
                asked.put(home, known);
            }
            return known;
        }

        boolean idle() {
            return !open && !pending && items.isEmpty() && far.isEmpty();
        }

        boolean allows(ServerPlayer player, ServerLevel level, BuildJob job, BlockPos home) {
            // Placed ports with no chest/digital must not relaunch — that caused fly-out/home loops.
            if (!JobSupply.portReady(level, player, job, home)) {
                return false;
            }
            BuildJob.Hand hand = new BuildJob.Hand();
            hand.homePort = home;
            if (!items.isEmpty()) {
                for (Item item : items) {
                    if (JobSupply.hasAmount(player, level, job, hand, item, least.getOrDefault(item, 1))) {
                        return true;
                    }
                }
                // Still owes materials — do not relaunch just because some unpaid/open cells remain.
                return false;
            }
            if (open || pending) {
                return true;
            }
            for (Item item : far) {
                if (JobSupply.hasItem(player, level, job, hand, item)) {
                    return true;
                }
            }
            return false;
        }
    }

    static void sendHome(MinecraftServer server, ServerPlayer player, BuildJob job) {
        ServerLevel level = server.getLevel(job.dimension());
        if (player == null || level == null || player.level() != level) {
            discardDrone(server, job);
            return;
        }
        List<UUID> ids = new ArrayList<>();
        List<BlockPos> homes = new ArrayList<>();
        if (job.droneId() != null) {
            ids.add(job.droneId());
            homes.add(job.hands().isEmpty() ? null : job.hands().get(0).homePort);
        }
        for (BuildJob.Hand hand : job.hands()) {
            if (hand.entityId != null && !ids.contains(hand.entityId)) {
                ids.add(hand.entityId);
                homes.add(hand.homePort);
            }
        }
        int slot = 0;
        for (UUID id : ids) {
            recall(level, player, id, slot, ids.size(), homes.get(slot));
            slot++;
        }
        job.setDroneId(null);
        for (BuildJob.Hand hand : job.hands()) {
            hand.entityId = null;
        }
    }

    static void recall(ServerLevel level, ServerPlayer player, UUID id, int slot, int count) {
        recall(level, player, id, slot, count, null);
    }

    static void recall(ServerLevel level, ServerPlayer player, UUID id, int slot, int count, BlockPos homePort) {
        if (level == null || id == null) {
            return;
        }
        if (player == null || player.level() != level) {
            discardId(level, id);
            return;
        }
        Entity entity = level.getEntity(id);
        if (entity instanceof DroneEntity drone && drone.isAlive()) {
            BlockPos home = homePort != null ? homePort : drone.homePort();
            drone.flyHome(player, slot, count, home);
        }
    }

    static void discardDrone(MinecraftServer server, BuildJob job) {
        ServerLevel level = server.getLevel(job.dimension());
        discardId(level, job.droneId());
        job.setDroneId(null);
        for (BuildJob.Hand hand : job.hands()) {
            discardId(level, hand.entityId);
            hand.entityId = null;
        }
    }

    static void discardId(ServerLevel level, UUID id) {
        if (level == null || id == null) {
            return;
        }
        Entity entity = level.getEntity(id);
        if (entity instanceof DroneEntity drone) {
            drone.recoverIfStranded();
        }
        if (entity != null) {
            entity.discard();
        }
    }

    static ItemStack findController(ServerPlayer player, UUID controllerId) {
        Inventory inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (stack.getItem() instanceof ControllerItem && controllerId.equals(ControllerData.from(stack).controllerId().orElse(null))) {
                return stack;
            }
        }
        return ItemStack.EMPTY;
    }

    /**
     * A finished job's wrights fly straight to the next queued job instead of docking first.
     * True when this method took the flyers (continued, or sent them home itself).
     */
    static boolean releaseToQueue(MinecraftServer server, ServerPlayer player, SchematicLibrary library, BuildJob finished) {
        if (server == null || player == null || library == null || finished == null || JobManager.instant(player)) {
            return false;
        }
        ServerLevel level = server.getLevel(finished.dimension());
        if (level == null) {
            return false;
        }
        List<DroneEntity> flyers = new ArrayList<>();
        List<UUID> units = new ArrayList<>();
        List<BlockPos> homes = new ArrayList<>();
        collectFlyers(level, finished, flyers, units, homes);
        if (flyers.isEmpty() || units.isEmpty()) {
            return false;
        }
        BuildJob next = nextQueued(player, library, finished, units);
        if (next == null) {
            return false;
        }
        finished.setDroneId(null);
        for (BuildJob.Hand hand : finished.hands()) {
            hand.entityId = null;
        }
        finished.setCrewUnits(List.of());
        if (CrewRoster.atWorkingCap(player, library, next)) {
            flyHome(player, flyers, homes);
            return true;
        }
        int quota = Math.max(1, next.crewQuota());
        // Same rule as a queued start from home, so a wright never flies on to a job it could not start.
        Owed owed = CrewRoster.owedFor(library, level, next);
        List<UUID> take = new ArrayList<>(next.crewUnits());
        take.addAll(CrewRoster.handOver(player, library, next, units, homes, owed, quota));
        if (take.size() == next.crewUnits().size()) {
            flyHome(player, flyers, homes);
            return true;
        }
        CrewRoster.placeCrew(player, library, next, take);
        if (!next.hasCrew()) {
            flyHome(player, flyers, homes);
            return true;
        }
        for (int i = 0; i < next.hands().size() && i < next.crewUnits().size(); i++) {
            UUID unit = next.crewUnits().get(i);
            DroneEntity drone = takeFlyer(flyers, units, homes, unit);
            if (drone == null) {
                continue;
            }
            drone.continueTo(next.id());
            next.hands().get(i).entityId = drone.getUUID();
            CrewHomes.turn(level, player, next, next.hands().get(i), drone);
        }
        flyHome(player, flyers, homes);
        next.setPaused(false);
        next.clearHold();
        if (next.crewUnits().size() >= next.crewQuota()) {
            next.setQueued(false);
        }
        library.setDirty();
        return true;
    }

    private static void collectFlyers(ServerLevel level, BuildJob job, List<DroneEntity> flyers, List<UUID> units, List<BlockPos> homes) {
        List<UUID> crew = job.crewUnits();
        if (job.droneId() != null && level.getEntity(job.droneId()) instanceof DroneEntity solo && solo.isAlive()) {
            UUID unit = crew.isEmpty() ? solo.unitId() : crew.get(0);
            if (unit != null && !units.contains(unit)) {
                flyers.add(solo);
                units.add(unit);
                homes.add(job.hands().isEmpty() ? solo.homePort() : job.hands().get(0).homePort);
            }
        }
        for (int i = 0; i < job.hands().size(); i++) {
            BuildJob.Hand hand = job.hands().get(i);
            if (hand.entityId == null || !(level.getEntity(hand.entityId) instanceof DroneEntity drone) || !drone.isAlive()) {
                continue;
            }
            UUID unit = i < crew.size() ? crew.get(i) : drone.unitId();
            if (unit == null || units.contains(unit)) {
                continue;
            }
            flyers.add(drone);
            units.add(unit);
            homes.add(hand.homePort != null ? hand.homePort : drone.homePort());
        }
    }

    private static BuildJob nextQueued(ServerPlayer player, SchematicLibrary library, BuildJob finished, List<UUID> units) {
        for (BuildJob job : library.jobsFor(player.getUUID())) {
            if (job == finished || job.id().equals(finished.id()) || job.finished() || job.paused() || !job.queued() || job.resting()) {
                continue;
            }
            if (!CrewRoster.usesDrones(job) || !job.dimension().equals(finished.dimension())) {
                continue;
            }
            if (JobManager.areaBlocksStart(library, job, finished.id())) {
                continue;
            }
            if (job.waitsForBetter() && units.stream().map(id -> WrightHomes.findUnit(player, id)).allMatch(unit -> unit == null || CrewRoster.tooWeak(library, job, unit) != null)) {
                // None of them is the better one it waits for. The job after it may have work for them.
                continue;
            }
            return job;
        }
        return null;
    }

    private static DroneEntity takeFlyer(List<DroneEntity> flyers, List<UUID> units, List<BlockPos> homes, UUID unit) {
        int index = units.indexOf(unit);
        if (index < 0 || index >= flyers.size()) {
            return null;
        }
        DroneEntity drone = flyers.remove(index);
        units.remove(index);
        if (index < homes.size()) {
            homes.remove(index);
        }
        return drone;
    }

    private static void flyHome(ServerPlayer player, List<DroneEntity> flyers, List<BlockPos> homes) {
        for (int i = 0; i < flyers.size(); i++) {
            DroneEntity drone = flyers.get(i);
            if (drone == null || !drone.isAlive()) {
                continue;
            }
            BlockPos home = i < homes.size() ? homes.get(i) : drone.homePort();
            drone.flyHome(player, i, Math.max(1, flyers.size()), home);
        }
        flyers.clear();
    }
}
