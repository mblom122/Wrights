package com.wrights.job;

import com.wrights.job.DroneFleet.Owed;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import com.wrights.WrightsConfig;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.blueprint.BlueprintSessions;
import com.wrights.network.BlueprintNetwork;
import com.wrights.network.BlueprintPayloads;
import com.wrights.drone.WrightTier;
import com.wrights.drone.Wrightports;
import com.wrights.drone.WrightHomes;
import com.wrights.drone.Swarm;
import com.wrights.entity.DroneEntity;
import com.wrights.item.ControllerItem;
import com.wrights.platform.Ids;
import com.wrights.schematic.Schematic;
import com.wrights.schematic.SchematicLibrary;
import com.wrights.util.Messages;

/** Who is on which job: crew slots, quotas, moving units between jobs, resuming parked crews and explaining crew gaps. */
public final class CrewRoster {
    private CrewRoster() {
    }

    public static void bindCrewIds(ServerPlayer player, SchematicLibrary library) {
        Set<UUID> taken = new HashSet<>();
        boolean dirty = false;
        for (BuildJob job : library.jobsFor(player.getUUID())) {
            if (!usesDrones(job) || job.awaitingDrones()) {
                if (!job.crewUnits().isEmpty()) {
                    job.setCrewUnits(List.of());
                    dirty = true;
                }
                continue;
            }
            ServerLevel jobLevel = player.level().getServer().getLevel(job.dimension());
            List<UUID> current = new ArrayList<>();
            List<UUID> crew = job.crewUnits();
            for (int i = 0; i < crew.size(); i++) {
                UUID unit = crew.get(i);
                BuildJob.Hand hand = i < job.hands().size() ? job.hands().get(i) : null;
                if (hand != null && hand.sheltering && taken.add(unit)) {
                    current.add(unit);
                    continue;
                }
                BlockPos home = hand == null ? null : hand.homePort;
                if (missingParts(player, jobLevel, job, home, unit)) {
                    // Docked between trips and a part was taken out in the hangar: it leaves the crew.
                    continue;
                }
                if (WrightHomes.stillThere(jobLevel, player, home, unit) && taken.add(unit)) {
                    current.add(unit);
                } else if (WrightHomes.dockGone(jobLevel, player, home, unit) && taken.add(unit)) {
                    current.add(unit);
                } else if (moved(jobLevel, player, job, hand, unit) && taken.add(unit)) {
                    current.add(unit);
                    dirty = true;
                }
            }
            int had = assignedCount(job);
            if (current.size() < had) {
                dirty |= job.rememberCrewQuota(had);
            }
            if (current.isEmpty() && job.crewUnits().isEmpty() && !job.queued() && !(job.paused() && job.crewQuota() > 0)) {
                int need = job.hasCrew() ? job.hands().size() : (JobManager.instant(player) ? 0 : 1);
                int jobCap = WrightsConfig.maxWrightsPerJob(job);
                for (WrightHomes.FreeWright free : freeUnits(player, library, job, need)) {
                    if (current.size() >= need || current.size() >= jobCap) {
                        break;
                    }
                    if (taken.add(free.unit().id())) {
                        current.add(free.unit().id());
                    }
                }
            }
            if (current.isEmpty() && had > 0) {
                dirty |= detachCrew(player, job);
                continue;
            }
            int jobCap = WrightsConfig.maxWrightsPerJob(job);
            if (current.size() > jobCap) {
                current.subList(jobCap, current.size()).clear();
            }
            if (job.crewQuota() == 0 && !current.isEmpty()) {
                job.setCrewQuota(current.size());
                dirty = true;
            }
            if (!current.equals(job.crewUnits())) {
                job.setCrewUnits(current);
                dirty = true;
            }
            taken.addAll(current);
            if (job.hasCrew() && current.size() != job.hands().size()) {
                fitCrew(player, library, job, current);
                dirty = true;
            } else if (job.hasCrew() && !current.isEmpty()) {
                for (int i = 0; i < job.hands().size() && i < current.size(); i++) {
                    if (job.hands().get(i).sheltering) {
                        continue;
                    }
                    WrightHomes.FreeWright found = WrightHomes.locate(jobLevel, player, current.get(i), JobManager.jobBox(job));
                    if (found != null) {
                        lives(job.hands().get(i), found.homePort());
                        if (!unitIsOut(player, job, current.get(i))) {
                            // Docked: parts changed in the hangar count from its next trip.
                            job.hands().get(i).fit(found.unit().parts());
                        }
                    }
                }
            }
        }
        if (dirty) {
            library.setDirty();
        }
    }

    /** Whether it lives in another port that reaches the job than the one the job was saved with, as after a crash. The job then gets to know. */
    private static boolean moved(ServerLevel level, ServerPlayer player, BuildJob job, BuildJob.Hand hand, UUID unit) {
        WrightHomes.FreeWright found = level == null || hand == null || hand.homePort == null ? null : com.wrights.drone.PortMoves.find(level, player.getUUID(), unit);
        if (found == null || !coversJob(player, job, found.homePort())) {
            return false;
        }
        hand.homePort = found.homePort();
        return true;
    }

    static int assignedCount(BuildJob job) {
        return Math.max(job.crewUnits().size(), job.hasCrew() ? job.hands().size() : 0);
    }

    /** True when this job has wrights of its own, at work or docked and waiting. */
    static boolean holdsWrights(BuildJob job) {
        return job.holdsWrights();
    }

    /**
     * True when this player already has {@link WrightsConfig#maxWorkingJobs()} other jobs that hold
     * wrights, so this one may not take any yet. A job that already has wrights is never asked.
     */
    static boolean atWorkingCap(ServerPlayer player, SchematicLibrary library, BuildJob job) {
        if (JobManager.instant(player) || holdsWrights(job)) {
            return false;
        }
        // It holds none itself, so it is not among those that are counted.
        return library.workingJobCount(player.getUUID()) >= WrightsConfig.maxWorkingJobs();
    }

    /** Like {@link #atWorkingCap}, and tells the player why the job got no wrights. True when refused. */
    static boolean refuseAtWorkingCap(ServerPlayer player, SchematicLibrary library, BuildJob job) {
        if (!atWorkingCap(player, library, job)) {
            return false;
        }
        Messages.actionBar(player, "message.wrights.working_limit", WrightsConfig.maxWorkingJobs());
        return true;
    }

    /** True when a new job would get no wright right now: none is free, or the player is at the working-job cap. */
    static boolean noCrewNow(ServerPlayer player, SchematicLibrary library, BuildJob job) {
        return atWorkingCap(player, library, job) || freeUnits(player, library, job, 1).isEmpty();
    }

    /** Drops wright ids that left the port, but keeps the job's work split for a later resume. */
    private static boolean detachCrew(ServerPlayer player, BuildJob job) {
        boolean changed = false;
        boolean flying = job.droneId() != null;
        if (!flying) {
            for (BuildJob.Hand hand : job.hands()) {
                if (hand.entityId != null) {
                    flying = true;
                    break;
                }
            }
        }
        if (flying) {
            DroneFleet.discardDrone(player.level().getServer(), job);
            changed = true;
        }
        if (!job.crewUnits().isEmpty()) {
            job.setCrewUnits(List.of());
            changed = true;
        }
        return waitForWrights(job) || changed;
    }

    /**
     * A job that lost its wrights waits in line for others and goes on by itself. Only the player pauses a job, and one
     * that the player paused stays so. Undoing has no line, and looks for a wright itself.
     *
     * @return whether anything changed
     */
    static boolean waitForWrights(BuildJob job) {
        if (job.paused() || job.finished()) {
            return false;
        }
        if (job.undoing()) {
            boolean told = job.hold() == BuildJob.HOLD_NO_WRIGHTS;
            job.noteHold(BuildJob.HOLD_NO_WRIGHTS, null);
            return !told;
        }
        boolean changed = !job.queued() || job.hold() != BuildJob.HOLD_NONE;
        job.setCrewQuota(Math.max(1, job.crewQuota()));
        job.setQueued(true);
        job.clearHold();
        return changed;
    }

    /**
     * Jobs card − / +: set how many wrights this job should keep assigned.
     * Raises wait for recruits in range; lowers send surplus home when the count drops below the live crew.
     */
    public static void setJobQuota(ServerPlayer player, UUID id, int wanted) {
        if (!com.wrights.item.ControllerItem.isCarried(player)) {
            Messages.actionBar(player, "message.wrights.need_controller_carried");
            return;
        }
        SchematicLibrary library = SchematicLibrary.get(player.level().getServer());
        bindCrewIds(player, library);
        BuildJob job = library.job(id).orElse(null);
        if (job == null || !job.owner().equals(player.getUUID()) || !usesDrones(job) || job.finished()) {
            BlueprintNetwork.syncJobs(player);
            return;
        }
        int cap = WrightsConfig.maxWrightsPerJob(job);
        // A harvest with nobody on it would never end and never do anything. Pause is for that.
        int quota = Math.max(job.harvests() ? 1 : 0, Math.min(cap, wanted));
        if (job.harvests()) {
            job.setHarvestCrew(quota);
        }
        job.setCrewFixed(quota > 0);
        int live = assignedCount(job);
        if (quota == job.crewQuota() && live <= quota) {
            BlueprintNetwork.syncJobs(player);
            return;
        }
        if (live > quota) {
            List<UUID> ids = new ArrayList<>(job.crewUnits());
            while (ids.size() > quota) {
                ids.remove(ids.size() - 1);
            }
            placeCrew(player, library, job, ids);
            job.setCrewQuota(quota);
        } else {
            job.setCrewQuota(quota);
        }
        if (quota > assignedCount(job)) {
            job.setQueued(true);
            job.setPaused(false);
            if (job.hold() == BuildJob.HOLD_NO_WRIGHTS) {
                job.clearHold();
            }
            topUpQueued(player, library, job);
        }
        library.setDirty();
        BlueprintNetwork.syncJobs(player);
    }

    public static void setJobDrones(ServerPlayer player, UUID id, UUID unitId, boolean add) {
        if (!com.wrights.item.ControllerItem.isCarried(player)) {
            Messages.actionBar(player, "message.wrights.need_controller_carried");
            return;
        }
        SchematicLibrary library = SchematicLibrary.get(player.level().getServer());
        bindCrewIds(player, library);
        BuildJob job = library.job(id).orElse(null);
        if (job == null || !job.owner().equals(player.getUUID()) || !usesDrones(job)) {
            BlueprintNetwork.syncJobs(player);
            return;
        }
        Swarm.Unit unit = WrightHomes.findUnit(player, unitId);
        if (add && unit == null) {
            BlueprintNetwork.syncJobs(player);
            return;
        }
        if (add && job.resting()) {
            Messages.actionBar(player, "message.wrights.harvest_resting");
            BlueprintNetwork.syncJobs(player);
            return;
        }
        if (add && refuseGear(player, job, unit)) {
            BlueprintNetwork.syncJobs(player);
            return;
        }
        if (add && (WrightFlights.isReturning(unitId) || onAnotherJob(player, library, job.id(), unitId))) {
            Messages.actionBar(player, "message.wrights.drones_busy");
            BlueprintNetwork.syncJobs(player);
            return;
        }
        if (add && com.wrights.drone.ManageLock.blocks(player, unitId)) {
            Messages.actionBar(player, "message.wrights.wright_locked");
            BlueprintNetwork.syncJobs(player);
            return;
        }
        if (add && !job.crewUnits().contains(unitId) && job.crewUnits().size() >= WrightsConfig.maxWrightsPerJob(job)) {
            Messages.actionBar(player, "message.wrights.job_wright_cap", WrightsConfig.maxWrightsPerJob(job));
            BlueprintNetwork.syncJobs(player);
            return;
        }
        List<UUID> ids = new ArrayList<>(job.crewUnits());
        if (add) {
            if (!ids.contains(unitId)) {
                ids.add(unitId);
            }
            job.picked().add(unitId);
        } else {
            ids.remove(unitId);
            job.picked().remove(unitId);
        }
        if (ids.equals(job.crewUnits()) && (ids.isEmpty() || job.hands().size() == ids.size())) {
            BlueprintNetwork.syncJobs(player);
            return;
        }
        placeCrew(player, library, job, ids);
        library.setDirty();
        BlueprintNetwork.syncJobs(player);
    }

    public static void moveDrone(ServerPlayer player, UUID unitId, UUID targetId) {
        if (!com.wrights.item.ControllerItem.isCarried(player)) {
            Messages.actionBar(player, "message.wrights.need_controller_carried");
            return;
        }
        SchematicLibrary library = SchematicLibrary.get(player.level().getServer());
        bindCrewIds(player, library);
        boolean free = targetId == null || (targetId.getMostSignificantBits() == 0L && targetId.getLeastSignificantBits() == 0L);
        BuildJob target = null;
        if (!free) {
            target = library.job(targetId).orElse(null);
            if (target == null || !target.owner().equals(player.getUUID()) || !usesDrones(target)) {
                BlueprintNetwork.syncJobs(player);
                return;
            }
        }
        if (WrightHomes.findUnit(player, unitId) == null) {
            BlueprintNetwork.syncJobs(player);
            return;
        }
        if (target != null && com.wrights.drone.ManageLock.blocks(player, unitId)) {
            Messages.actionBar(player, "message.wrights.wright_locked");
            BlueprintNetwork.syncJobs(player);
            return;
        }
        if (target != null && target.resting()) {
            Messages.actionBar(player, "message.wrights.harvest_resting");
            BlueprintNetwork.syncJobs(player);
            return;
        }
        if (target != null && carries(player, unitId)) {
            Messages.actionBar(player, "message.wrights.drones_busy");
            BlueprintNetwork.syncJobs(player);
            return;
        }
        if (target != null && refuseGear(player, target, WrightHomes.findUnit(player, unitId))) {
            BlueprintNetwork.syncJobs(player);
            return;
        }
        BuildJob source = null;
        for (BuildJob job : library.jobsFor(player.getUUID())) {
            if (usesDrones(job) && !job.awaitingDrones() && job.crewUnits().contains(unitId)) {
                source = job;
                break;
            }
        }
        if (source == null && free) {
            BlueprintNetwork.syncJobs(player);
            return;
        }
        if (source != null && target != null && source.id().equals(target.id())) {
            BlueprintNetwork.syncJobs(player);
            return;
        }
        if (target != null && (source == null || !source.id().equals(target.id()))
                && !target.crewUnits().contains(unitId)
                && target.crewUnits().size() >= WrightsConfig.maxWrightsPerJob(target)) {
            Messages.actionBar(player, "message.wrights.job_wright_cap", WrightsConfig.maxWrightsPerJob(target));
            BlueprintNetwork.syncJobs(player);
            return;
        }
        if (source != null) {
            List<UUID> ids = new ArrayList<>(source.crewUnits());
            ids.remove(unitId);
            source.picked().remove(unitId);
            placeCrew(player, library, source, ids);
        }
        if (target != null) {
            List<UUID> ids = new ArrayList<>(target.crewUnits());
            if (!ids.contains(unitId)) {
                ids.add(unitId);
            }
            target.picked().add(unitId);
            placeCrew(player, library, target, ids);
        }
        library.setDirty();
        BlueprintNetwork.syncJobs(player);
    }

    static void placeCrew(ServerPlayer player, SchematicLibrary library, BuildJob job, List<UUID> ids) {
        if (ids.isEmpty()) {
            DroneFleet.sendHome(player.level().getServer(), player, job);
            job.setCrewQuota(0);
            job.clearAssigned();
            // The player took the last one off it, so it does not call another.
            job.noteHold(BuildJob.HOLD_NO_WRIGHTS, null);
            job.setPaused(true);
        } else {
            fitCrew(player, library, job, ids);
            job.setCrewQuota(assignedCount(job));
        }
    }

    private static int placeableBlocks(Schematic schematic, BuildJob job) {
        if (schematic == null) {
            return Integer.MAX_VALUE;
        }
        if (job.clipX() == Integer.MAX_VALUE) {
            return Math.max(0, schematic.blockCount());
        }
        int count = 0;
        for (Schematic.Entry entry : schematic.entries()) {
            if (!job.outsideClip(entry)) {
                count++;
            }
        }
        return count;
    }

    /** Cap crew by useful parallel share (cluster multi-place), not one wright per block. */
    static int crewRoom(Schematic schematic, BuildJob job) {
        // Shape/Exchange stream with no schematic used to pass Integer.MAX_VALUE into usefulCrewFor,
        // which overflowed to "1 block" and ejected the whole crew when Manage tried to add one.
        int blocks;
        if (job.kind() == BuildJob.Kind.SHAPE || schematic == null) {
            blocks = Math.max(1, job.total());
        } else {
            blocks = Math.max(0, placeableBlocks(schematic, job));
        }
        if (blocks <= 0) {
            return 0;
        }
        int sizeX;
        int sizeY;
        int sizeZ;
        if (job.kind() == BuildJob.Kind.SHAPE) {
            sizeX = Math.max(1, job.boxSizeX());
            sizeY = Math.max(1, job.boxSizeY());
            sizeZ = Math.max(1, job.boxSizeZ());
        } else if (schematic != null) {
            sizeX = schematic.sizeX();
            sizeY = schematic.sizeY();
            sizeZ = schematic.sizeZ();
            if (job.clipX() != Integer.MAX_VALUE) {
                sizeX = Math.min(sizeX, job.clipX());
                sizeY = Math.min(sizeY, job.clipY());
                sizeZ = Math.min(sizeZ, job.clipZ());
            }
        } else {
            sizeX = Math.max(1, job.spanX());
            sizeY = Math.max(1, job.spanY());
            sizeZ = Math.max(1, job.spanZ());
        }
        int useful = job.kind() == BuildJob.Kind.SHAPE
                ? ShapeJobs.usefulCrew(job, blocks, WrightTier.APEX)
                : WrightsConfig.usefulCrewFor(blocks, sizeX, sizeY, sizeZ, WrightTier.APEX);
        return Math.min(useful, WrightsConfig.maxWrightsPerJob(job));
    }

    static int crewRoom(Schematic schematic, BuildJob job, int fabricator) {
        int blocks;
        if (job.kind() == BuildJob.Kind.SHAPE || schematic == null) {
            blocks = Math.max(1, job.total());
        } else {
            blocks = Math.max(0, placeableBlocks(schematic, job));
        }
        if (blocks <= 0) {
            return 0;
        }
        int sizeX;
        int sizeY;
        int sizeZ;
        if (job.kind() == BuildJob.Kind.SHAPE) {
            sizeX = Math.max(1, job.boxSizeX());
            sizeY = Math.max(1, job.boxSizeY());
            sizeZ = Math.max(1, job.boxSizeZ());
        } else if (schematic != null) {
            sizeX = schematic.sizeX();
            sizeY = schematic.sizeY();
            sizeZ = schematic.sizeZ();
            if (job.clipX() != Integer.MAX_VALUE) {
                sizeX = Math.min(sizeX, job.clipX());
                sizeY = Math.min(sizeY, job.clipY());
                sizeZ = Math.min(sizeZ, job.clipZ());
            }
        } else {
            sizeX = Math.max(1, job.spanX());
            sizeY = Math.max(1, job.spanY());
            sizeZ = Math.max(1, job.spanZ());
        }
        int useful = job.kind() == BuildJob.Kind.SHAPE
                ? ShapeJobs.usefulCrew(job, blocks, fabricator)
                : WrightsConfig.usefulCrewFor(blocks, sizeX, sizeY, sizeZ, fabricator);
        return Math.min(useful, WrightsConfig.maxWrightsPerJob(job));
    }

    static boolean usesDrones(BuildJob job) {
        return (job.kind() == BuildJob.Kind.PASTE || job.kind() == BuildJob.Kind.SHAPE) && !job.finished();
    }

    static boolean claimedByOther(ServerPlayer player, SchematicLibrary library, UUID jobId, UUID unitId) {
        return WrightFlights.isReturning(unitId) || atOtherWork(player, unitId) || onAnotherJob(player, library, jobId, unitId);
    }

    /** Whether it is out looking for ore, carrying between chests or on its way from a far port. No job takes it from that, but the player may by hand. */
    static boolean atOtherWork(ServerPlayer player, UUID unitId) {
        return com.wrights.ore.SurveyFleet.out(player.level().getServer(), unitId)
                || com.wrights.logistics.Reservation.flying(com.wrights.logistics.StorageLedger.get(player.level().getServer()).trips(), unitId)
                || com.wrights.tidy.TidyFleet.out(player.level().getServer(), unitId)
                || FarWrights.travels(player.level().getServer(), unitId);
    }

    /**
     * Whether a job without wrights waits for that one, which has just done a part of a survey or a load between chests. Then it goes
     * home instead of on to the next, so that a long survey does not keep it from a job.
     */
    public static boolean wanted(@org.jetbrains.annotations.Nullable ServerPlayer player, UUID unitId, @org.jetbrains.annotations.Nullable BlockPos home) {
        if (player == null || player.level().getServer() == null || JobManager.instant(player)) {
            return false;
        }
        SchematicLibrary library = SchematicLibrary.get(player.level().getServer());
        for (BuildJob job : library.jobsFor(player.getUUID())) {
            if (!usesDrones(job) || !job.queued() || job.paused() || job.resting() || job.undoing() || holdsWrights(job) || job.crewQuota() <= 0) {
                continue;
            }
            ServerLevel level = player.level().getServer().getLevel(job.dimension());
            if (level != null && !HardWait.rests(level, job) && !atWorkingCap(player, library, job) && !JobManager.areaBlocksStart(library, job)
                    && !handOver(player, library, job, List.of(unitId), java.util.Collections.singletonList(home), owedFor(library, level, job), job.crewQuota()).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    /** At home with nothing to do. The player may be looking at the port it sits in. */
    public static boolean free(ServerPlayer player, UUID unitId) {
        return !claimedByOther(player, SchematicLibrary.get(player.level().getServer()), null, unitId);
    }

    /** At home with nothing to do and nobody working on it. */
    public static boolean idle(ServerPlayer player, UUID unitId) {
        return !claimedByOther(player, SchematicLibrary.get(player.level().getServer()), null, unitId) && !com.wrights.drone.ManageLock.blocks(player, unitId);
    }

    /** True when another unfinished job has this wright on its crew, or it carries a block for its player. */
    static boolean onAnotherJob(ServerPlayer player, SchematicLibrary library, UUID jobId, UUID unitId) {
        if (carries(player, unitId)) {
            return true;
        }
        for (BuildJob other : library.jobsWith(player.getUUID(), unitId)) {
            // On a job means busy, docked or flying. Queue builds waits for a free wright
            // instead of pulling one off the job that already has it.
            if ((jobId == null || !other.id().equals(jobId)) && usesDrones(other) && !other.awaitingDrones()) {
                return true;
            }
        }
        return false;
    }

    static boolean unitIsOut(ServerPlayer player, BuildJob job, UUID unitId) {
        int index = job.crewUnits().indexOf(unitId);
        if (index < 0 || index >= job.hands().size() || player.level().getServer() == null) {
            return false;
        }
        UUID entityId = job.hands().get(index).entityId;
        if (entityId == null) {
            return false;
        }
        ServerLevel level = player.level().getServer().getLevel(job.dimension());
        return level != null && level.getEntity(entityId) instanceof DroneEntity drone && drone.isAlive();
    }

    /** A crew wright at home whose rotor, fabricator or core was taken out; it may not fly until refitted. */
    private static boolean missingParts(ServerPlayer player, ServerLevel level, BuildJob job, @org.jetbrains.annotations.Nullable BlockPos home, UUID unitId) {
        if (unitIsOut(player, job, unitId)) {
            return false;
        }
        Swarm swarm;
        if (home == null) {
            swarm = com.wrights.drone.Wrightports.swarm(player);
        } else if (level != null && level.isLoaded(home)
                && level.getBlockEntity(home) instanceof com.wrights.block.WrightportBlockEntity port) {
            swarm = port.swarm();
        } else {
            return false;
        }
        for (Swarm.Unit unit : swarm.units()) {
            if (unit.id().equals(unitId)) {
                return !unit.parts().complete() || !suits(job, unit);
            }
        }
        return false;
    }

    static boolean carries(ServerPlayer player, UUID unitId) {
        return player.level().getServer() != null && com.wrights.drone.carry.CarryLedger.get(player.level().getServer()).carries(unitId);
    }

    /** True when this wright has a live flyer on any unfinished job (on site or heading home), whoever the job's owner is, carries a block, or is out to tidy. */
    public static boolean isOutOnJob(ServerPlayer player, UUID unitId) {
        if (player == null || unitId == null || player.level().getServer() == null) {
            return false;
        }
        if (carries(player, unitId) || com.wrights.tidy.TidyFleet.out(player.level().getServer(), unitId)) {
            return true;
        }
        SchematicLibrary library = SchematicLibrary.get(player.level().getServer());
        for (BuildJob job : library.jobs()) {
            if (!job.finished() && unitIsOut(player, job, unitId)) {
                return true;
            }
        }
        return false;
    }

    /** A personal port counts while you are near the build. A block port counts while its area, or that of a port it works with, meets the build. */
    static boolean coversJob(ServerPlayer player, BuildJob job, BlockPos home) {
        BlockPos[] box = JobManager.jobBox(job);
        if (home == null) {
            return WrightHomes.playerCovers(player, job.dimension(), box[0], box[1]);
        }
        ServerLevel level = player.level().getServer().getLevel(job.dimension());
        return level != null && com.wrights.drone.PortMoves.covers(level, player.getUUID(), home, box[0], box[1]);
    }

    /**
     * One rule for whether a wright from {@code home} may take a queued job, whether it starts from its
     * home or flies straight on from a finished job: the home reaches the build, its supply is ready, it can
     * pay for what is still owed, and a job that had personal wrights refills only from the player. When only what is in
     * its port keeps it, it may go if it can move to a port that has more.
     */
    static boolean canJoin(ServerPlayer player, ServerLevel level, BuildJob job, WrightHomes.FreeWright wright, Owed owed, CrewHomes homes) {
        CrewWhy.Stop stop = level == null ? CrewWhy.Stop.PORT_WORLD : homeStop(player, level, job, wright.homePort());
        if (stop == null && staysAway(player, level, job, wright.homePort(), wright.unit().id())) {
            return false;
        }
        return stop == null && canPay(player, level, job, wright.homePort(), owed)
                || (stop == null || stop == CrewWhy.Stop.STORAGE) && homes.helps(wright.unit(), wright.homePort());
    }

    /** Whether it is set to stay at its port, and the work is where only other ports reach. */
    static boolean staysAway(ServerPlayer player, ServerLevel level, BuildJob job, BlockPos home, UUID wright) {
        BlockPos[] box = JobManager.jobBox(job);
        return WrightHomes.keptFrom(level, player.getUUID(), home, wright, box[0], box[1]);
    }

    /** What keeps every wright from {@code home} off a queued job, or null. {@link CrewWhy} tells the player about it. */
    @org.jetbrains.annotations.Nullable
    static CrewWhy.Stop homeStop(ServerPlayer player, ServerLevel level, BuildJob job, BlockPos home) {
        // Jobs that had any personal wrights (pure or mixed) refill from you after a range dock —
        // not from a wrightport on the build, which looks like a snap onto the site.
        boolean personalOnly = job.crewSource() == 1 || job.crewSource() == 3;
        if (personalOnly && home != null) {
            return CrewWhy.Stop.OWN_ONLY;
        }
        if (!coversJob(player, job, home)) {
            return home == null ? CrewWhy.Stop.PLAYER_FAR : CrewWhy.Stop.PORT_FAR;
        }
        return JobSupply.portReady(level, player, job, home) && !DropRoom.full(level, job, home) ? null : CrewWhy.Stop.STORAGE;
    }

    /** Whether a wright from {@code home} has something to go on with. */
    static boolean canPay(ServerPlayer player, ServerLevel level, BuildJob job, BlockPos home, Owed owed) {
        return (owed == null || owed.allowed(player, level, job, home)) && ShapeJobs.homeCanPay(player, level, job, home);
    }

    /** {@link DroneFleet#owedLately} for a job that may have no schematic, with the chests looked at anew. */
    static Owed owedLately(SchematicLibrary library, ServerLevel level, BuildJob job) {
        Schematic schematic = level == null || job.schematicId() == null ? null : library.schematic(job.schematicId()).orElse(null);
        Owed owed = schematic == null ? null : DroneFleet.owedLately(level, schematic, job);
        if (owed != null) {
            owed.look();
        }
        return owed;
    }

    /** What a queued job still owes, or null for a shape stream that has no schematic. */
    static Owed owedFor(SchematicLibrary library, ServerLevel level, BuildJob job) {
        if (level == null || job.schematicId() == null) {
            return null;
        }
        Schematic schematic = library.schematic(job.schematicId()).orElse(null);
        return schematic == null ? null : DroneFleet.owed(level, schematic, job);
    }

    /**
     * Adds free wrights until the queued count is met.
     * Homes that cannot reach the build are left alone, and ones already reserved from out of range are sent back.
     */
    static void topUpQueued(ServerPlayer player, SchematicLibrary library, BuildJob job) {
        if (job.paused() || !job.queued() || job.resting()) {
            return;
        }
        ServerLevel level = player.level().getServer().getLevel(job.dimension());
        if (level != null && HardWait.rests(level, job)) {
            return;
        }
        // Past the working-job cap a queued job keeps waiting, however many wrights are free.
        if (atWorkingCap(player, library, job)) {
            return;
        }
        // Another live or earlier queued job still owns this box — wait before sending wrights.
        if (JobManager.areaBlocksStart(library, job)) {
            return;
        }
        int quota = job.crewQuota();
        if (quota <= 0) {
            job.setQueued(false);
            return;
        }
        List<UUID> ids = new ArrayList<>();
        boolean changed = false;
        for (UUID id : job.crewUnits()) {
            BlockPos home = homeOfCrew(job, id);
            if (!coversJob(player, job, home) || !WrightHomes.stillThere(level, player, home, id)) {
                changed = true;
                continue;
            }
            if (!unitIsOut(player, job, id) && !ShapeJobs.homeCanPay(player, level, job, home)) {
                changed = true;
                continue;
            }
            ids.add(id);
        }
        int need = quota - ids.size();
        Owed owed = null;
        if (need > 0 && level != null && job.schematicId() != null) {
            Schematic schematic = library.schematic(job.schematicId()).orElse(null);
            if (schematic != null) {
                owed = DroneFleet.owedLately(level, schematic, job);
                if (owed.idle() && ids.isEmpty()) {
                    // It is only over when that is still so.
                    job.waitOwed = null;
                    owed = DroneFleet.owedLately(level, schematic, job);
                }
                owed.look();
                if (owed.idle() && ids.isEmpty()) {
                    JobManager.finishPaste(player.level().getServer(), library, player, job);
                    return;
                }
            }
        }
        List<DroneEntity> turned = new ArrayList<>();
        if (need > 0 && level != null) {
            // A wright already flying home with nothing to do turns around instead of docking first.
            java.util.Map<UUID, DroneEntity> flying = new java.util.HashMap<>();
            List<WrightHomes.FreeWright> can = new ArrayList<>();
            CrewHomes homes = new CrewHomes(player, level, job);
            if (!JobManager.instant(player)) {
                for (DroneEntity drone : WrightFlights.returningIn(level, player.getUUID())) {
                    Swarm.Unit unit = WrightHomes.findUnit(player, drone.unitId());
                    if (unit != null && !ids.contains(unit.id()) && !onAnotherJob(player, library, job.id(), unit.id()) && canJoin(player, level, job, new WrightHomes.FreeWright(unit, drone.homePort()), owed, homes)
                            && hasPower(player, job, unit, drone.homePort(), homes)) {
                        flying.put(unit.id(), drone);
                        can.add(new WrightHomes.FreeWright(unit, drone.homePort()));
                    }
                }
            }
            for (WrightHomes.FreeWright free : freeUnits(player, library, job, Integer.MAX_VALUE)) {
                if (!ids.contains(free.unit().id()) && !flying.containsKey(free.unit().id()) && canJoin(player, level, job, free, owed, homes)) {
                    can.add(free);
                }
            }
            List<WrightHomes.FreeWright> ordered = choiceFor(player, library, job).order(bestFirst(job, can), unit -> unit.unit().id());
            for (WrightHomes.FreeWright free : job.crewFixed() ? ordered.stream().filter(unit -> tooWeak(library, job, unit.unit()) == null).limit(need).toList()
                    : pick(player, library, job, List.copyOf(ids), ordered, quota)) {
                UUID id = free.unit().id();
                // A wright lent from a job that waits for items leaves that job, or both would claim it.
                DroneFleet.releaseHomeWaiter(player, library, id, job.id());
                ids.add(id);
                if (flying.containsKey(id)) {
                    turned.add(flying.get(id));
                }
                changed = true;
            }
        }
        boolean enough = !ids.isEmpty() && (ids.size() >= quota || !job.crewFixed() && !someoneCouldHelp(player, library, job, ids));
        if (ids.isEmpty()) {
            if (job.hasCrew() || !job.crewUnits().isEmpty()) {
                DroneFleet.sendHome(player.level().getServer(), player, job);
                job.clearAssigned();
                job.setQueued(true);
                job.setPaused(false);
                job.clearHold();
                // Docked because supply cannot continue — surface Stalled, not Running 0/N.
                if (job.waitKind() != BuildJob.WAIT_ENERGY && job.waitKind() != BuildJob.WAIT_CHUNK) {
                    job.setWaitKind(BuildJob.WAIT_ITEMS);
                }
                library.setDirty();
            }
            FarWrights.forJob(player, library, job, level);
            return;
        }
        boolean launched = job.hasCrew()
                && job.hands().size() == ids.size()
                && job.crewUnits().size() == ids.size()
                && job.crewUnits().containsAll(ids);
        if (changed || !launched) {
            fitCrew(player, library, job, ids);
            // Hand each turned-around flyer its slot, so no second wright is launched from home for it.
            for (DroneEntity drone : turned) {
                int index = job.crewUnits().indexOf(drone.unitId());
                if (index < 0 || index >= job.hands().size() || job.hands().get(index).entityId != null) {
                    continue;
                }
                drone.continueTo(job.id());
                job.hands().get(index).entityId = drone.getUUID();
                CrewHomes.turn(level, player, job, job.hands().get(index), drone);
            }
            if (job.queued() && !job.hasCrew()) {
                job.setPaused(false);
                job.clearHold();
                job.setQueued(true);
            }
            library.setDirty();
        }
        if (job.queued() && !job.deferSupplies() && job.hasCrew() && enough && job.crewUnits().size() >= Math.min(quota, ids.size())) {
            job.setQueued(false);
            job.setCrewQuota(job.crewUnits().size());
            library.setDirty();
            BlueprintNetwork.syncJobs(player);
            if (job.harvests()) {
                // They come and go all the time.
                return;
            }
            int count = job.crewUnits().size();
            Component detail = Component.translatable("hud.wrights.wrights_rejoined_detail", count);
            BlueprintNetwork.jobDone(
                    player,
                    Component.translatable("hud.wrights.wrights_rejoined"),
                    Component.literal(JobTitles.jobCardTitle(job, library)),
                    detail,
                    -1);
            JobAnnouncements.noteHistory(player, library, job, JobEventLog.REJOINED, detail.getString());
        }
    }

    static List<WrightHomes.FreeWright> freeUnits(ServerPlayer player, SchematicLibrary library, BuildJob job, int limit) {
        return freeUnits(player, library, job, choiceFor(player, library, job), limit);
    }

    private static List<WrightHomes.FreeWright> freeUnits(ServerPlayer player, SchematicLibrary library, BuildJob job, com.wrights.crew.CrewChoice choice, int limit) {
        Predicate<WrightHomes.FreeWright> power = powered(player, job, new CrewHomes(player, player.level().getServer().getLevel(job.dimension()), job));
        return atHome(player, library, job, choice).stream().filter(power).limit(limit).toList();
    }

    /**
     * Whether a wright has power for a block of this job, where it lives or in a port it can move to, and can leave its port. One that
     * has not is as little free as one with a job. Taking back costs nothing.
     */
    private static Predicate<WrightHomes.FreeWright> powered(ServerPlayer player, BuildJob job, CrewHomes homes) {
        ServerLevel level = player.level().getServer().getLevel(job.dimension());
        if (level == null || JobManager.instant(player)) {
            return unit -> true;
        }
        if (job.undoing()) {
            return wright -> WrightHomes.canLaunch(level, wright.homePort());
        }
        com.wrights.energy.WrightPower.Check check = new com.wrights.energy.WrightPower.Check(player);
        return wright -> {
            if (!WrightHomes.canLaunch(level, wright.homePort())) {
                return false;
            }
            int price = homes.price(wright.unit());
            if (wright.homePort() == null) {
                return !check.lacks(null, wright.unit(), price);
            }
            return level.isLoaded(wright.homePort()) && level.getBlockEntity(wright.homePort()) instanceof WrightportBlockEntity port
                    && (!check.lacks(port, wright.unit(), price) || homes.helps(wright.unit(), wright.homePort()));
        };
    }

    static boolean hasPower(ServerPlayer player, BuildJob job, Swarm.Unit unit, BlockPos home, CrewHomes homes) {
        return powered(player, job, homes).test(new WrightHomes.FreeWright(unit, home));
    }

    /** Those without a job, with power or not, for what has nothing to do with power. */
    static List<WrightHomes.FreeWright> atHome(ServerPlayer player, SchematicLibrary library, BuildJob job) {
        return atHome(player, library, job, choiceFor(player, library, job));
    }

    private static List<WrightHomes.FreeWright> atHome(ServerPlayer player, SchematicLibrary library, BuildJob job, com.wrights.crew.CrewChoice choice) {
        ServerLevel level = player.level().getServer().getLevel(job.dimension());
        if (level == null) {
            return List.of();
        }
        boolean playerFirst = com.wrights.blueprint.BlueprintSessions.get(player).portPlayerFirst();
        BlockPos[] box = JobManager.jobBox(job);
        boolean near = WrightHomes.playerCovers(player, job.dimension(), box[0], box[1]);
        List<WrightHomes.FreeWright> free = WrightHomes.freeFor(player, level, box[0], box[1], near, playerFirst,
                id -> !claimedByOther(player, library, job.id(), id), Integer.MAX_VALUE);
        return choice.order(bestFirst(job, free), unit -> unit.unit().id());
    }

    /** Those that have what the job digs with, the highest tier first. */
    private static List<WrightHomes.FreeWright> bestFirst(BuildJob job, List<WrightHomes.FreeWright> free) {
        return free.stream().filter(unit -> suits(job, unit.unit()))
                .sorted(java.util.Comparator.comparingInt((WrightHomes.FreeWright unit) -> -WrightTier.clamp(unit.unit().fabricator()))
                        .thenComparingInt(unit -> -WrightTier.clamp(unit.unit().rotor())))
                .toList();
    }

    /** How much there is to do, for {@link com.wrights.crew.CrewPick}. */
    private static com.wrights.crew.CrewPick.Work work(SchematicLibrary library, BuildJob job) {
        if (job.crewWork == null || !java.util.Objects.equals(job.crewWorkFor, job.schematicId())) {
            job.crewWork = measure(job.schematicId() == null ? null : library.schematic(job.schematicId()).orElse(null), job);
            job.crewWorkFor = job.schematicId();
        }
        return job.crewWork;
    }

    private static com.wrights.crew.CrewPick.Work measure(Schematic schematic, BuildJob job) {
        if (job.kind() == BuildJob.Kind.SHAPE) {
            return ShapeJobs.work(job);
        }
        if (schematic == null) {
            return com.wrights.crew.CrewPick.Work.box(Math.max(1, job.total()), job.spanX(), job.spanY(), job.spanZ(), 0F);
        }
        boolean clipped = job.clipX() != Integer.MAX_VALUE;
        com.wrights.crew.CrewPick.Work all = com.wrights.crew.CrewPick.Work.box(Math.max(1, placeableBlocks(schematic, job)), clipped ? Math.min(schematic.sizeX(), job.clipX()) : schematic.sizeX(),
                clipped ? Math.min(schematic.sizeY(), job.clipY()) : schematic.sizeY(), clipped ? Math.min(schematic.sizeZ(), job.clipZ()) : schematic.sizeZ(), 0F);
        if (!job.keepsBlocks()) {
            return all;
        }
        double hardness = 0;
        for (Schematic.Entry entry : schematic.entries()) {
            hardness += Math.max(0F, entry.state().getDestroySpeed(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO));
            for (int tier = WrightTier.TEMPEST; tier > WrightTier.BASIC; tier--) {
                if (!com.wrights.dig.DigSpeed.canHarvest(entry.state(), tier - 1)) {
                    // One that nobody gets anything out of is left by all of them.
                    if (com.wrights.dig.DigSpeed.canHarvest(entry.state(), WrightTier.TEMPEST)) {
                        all.needs()[tier]++;
                    }
                    break;
                }
            }
        }
        return new com.wrights.crew.CrewPick.Work(all.blocks(), all.needs(), all.stops(), all.lanes(), (float) (hardness / Math.max(1, schematic.blockCount())), all.reach());
    }

    /**
     * Those of them that are sent, when nobody told how many: as many as make the job end sooner.
     *
     * @param on    already on the job, and they stay
     * @param more  others, in the order they are asked
     * @param limit no more than this all in all
     * @return the ones to send as well
     */
    static List<WrightHomes.FreeWright> pick(ServerPlayer player, SchematicLibrary library, BuildJob job, List<UUID> on, List<WrightHomes.FreeWright> more, int limit) {
        com.wrights.crew.CrewChoice choice = choiceFor(player, library, job);
        com.wrights.crew.CrewPick.Work all = work(library, job);
        // Do again asks before the job starts over, and then all of it is left.
        com.wrights.crew.CrewPick.Work work = job.finished() ? all : all.left(Math.max(1, job.total() - job.placed() - job.skipped()));
        List<com.wrights.crew.CrewPick.Hand> hands = new ArrayList<>();
        for (UUID id : on) {
            Swarm.Unit unit = WrightHomes.findUnit(player, id);
            hands.add(new com.wrights.crew.CrewPick.Hand(true, unit == null ? 0 : unit.rotor(), unit == null ? 0 : unit.fabricator(), 0));
        }
        for (WrightHomes.FreeWright free : more) {
            hands.add(new com.wrights.crew.CrewPick.Hand(choice.first(free.unit().id()), free.unit().rotor(), free.unit().fabricator(), away(player, job, free.homePort())));
        }
        Schematic schematic = job.schematicId() == null ? null : library.schematic(job.schematicId()).orElse(null);
        int most = Math.min(limit <= 0 ? Integer.MAX_VALUE : limit, Math.max(1, crewRoom(schematic, job)));
        return com.wrights.crew.CrewPick.pick(hands, work, most).stream().filter(at -> at >= on.size()).map(at -> more.get(at - on.size())).toList();
    }

    /** Which of those that just finished another job fly on to this one. */
    static List<UUID> handOver(ServerPlayer player, SchematicLibrary library, BuildJob next, List<UUID> units, List<BlockPos> homes, Owed owed, int quota) {
        ServerLevel level = player.level().getServer().getLevel(next.dimension());
        List<UUID> on = next.crewUnits();
        List<WrightHomes.FreeWright> can = new ArrayList<>();
        CrewHomes ports = new CrewHomes(player, level, next);
        for (int i = 0; i < units.size(); i++) {
            Swarm.Unit unit = WrightHomes.findUnit(player, units.get(i));
            if (unit != null && !on.contains(unit.id()) && canJoin(player, level, next, new WrightHomes.FreeWright(unit, homes.get(i)), owed, ports) && hasPower(player, next, unit, homes.get(i), ports)) {
                can.add(new WrightHomes.FreeWright(unit, homes.get(i)));
            }
        }
        List<WrightHomes.FreeWright> ordered = choiceFor(player, library, next).order(bestFirst(next, can), unit -> unit.unit().id());
        List<WrightHomes.FreeWright> go = next.crewFixed() ? ordered.stream().filter(unit -> tooWeak(library, next, unit.unit()) == null).limit(Math.max(0, quota - on.size())).toList() : pick(player, library, next, on, ordered, quota);
        return go.stream().map(unit -> unit.unit().id()).toList();
    }

    private static double away(ServerPlayer player, BuildJob job, BlockPos port) {
        BlockPos[] box = JobManager.jobBox(job);
        BlockPos home = port == null ? player.blockPosition() : port;
        return Math.sqrt(home.distSqr(new BlockPos(Math.clamp(home.getX(), box[0].getX(), box[1].getX()), Math.clamp(home.getY(), box[0].getY(), box[1].getY()),
                Math.clamp(home.getZ(), box[0].getZ(), box[1].getZ()))));
    }

    /** Whether somebody who is away or busy now would make it end sooner. Until then the ones on it are enough. */
    private static boolean someoneCouldHelp(ServerPlayer player, SchematicLibrary library, BuildJob job, List<UUID> on) {
        ServerLevel level = player.level().getServer().getLevel(job.dimension());
        BlockPos[] box = JobManager.jobBox(job);
        com.wrights.crew.CrewChoice choice = choiceFor(player, library, job);
        List<WrightHomes.FreeWright> all = level == null ? List.of() : WrightHomes.freeFor(player, level, box[0], box[1],
                WrightHomes.playerCovers(player, job.dimension(), box[0], box[1]), false, id -> !on.contains(id), Integer.MAX_VALUE);
        return !pick(player, library, job, on, choice.order(bestFirst(job, all), unit -> unit.unit().id()), 0).isEmpty();
    }

    /** A free wright joins a job that already runs, when that makes it end sooner. Nobody is sent home for it. */
    static void joinRunning(ServerPlayer player, SchematicLibrary library, BuildJob job) {
        if (job.queued() || job.paused() || job.undoing() || job.crewFixed() || !job.hasCrew() || job.awaitingDrones() || job.waitKind() != BuildJob.WAIT_NONE || JobManager.instant(player)
                || (player.level().getServer().getTickCount() + job.id().hashCode()) % JOIN_TICKS != 0) {
            return;
        }
        List<UUID> ids = new ArrayList<>(job.crewUnits());
        if (ids.size() != job.hands().size() || job.crewLimit() > 0 && ids.size() >= job.crewLimit()) {
            return;
        }
        ServerLevel level = player.level().getServer().getLevel(job.dimension());
        List<WrightHomes.FreeWright> free = freeUnits(player, library, job, Integer.MAX_VALUE).stream().filter(unit -> !ids.contains(unit.unit().id())).toList();
        if (level == null || free.isEmpty() || pick(player, library, job, ids, free, job.crewLimit()).isEmpty()) {
            return;
        }
        Owed owed = owedFor(library, level, job);
        CrewHomes homes = new CrewHomes(player, level, job);
        for (WrightHomes.FreeWright join : pick(player, library, job, ids, free.stream().filter(unit -> canJoin(player, level, job, unit, owed, homes)).toList(), job.crewLimit())) {
            DroneFleet.releaseHomeWaiter(player, library, join.unit().id(), job.id());
            ids.add(join.unit().id());
        }
        if (ids.size() > job.crewUnits().size()) {
            fitCrew(player, library, job, ids);
            job.setCrewQuota(assignedCount(job));
            library.setDirty();
            BlueprintNetwork.syncJobs(player);
        }
    }

    private static final int JOIN_TICKS = 20;

    /** When every wright of a job is without power or room, others that may go and have both take over, by the same rule as for a new job. */
    static boolean relieveDry(ServerPlayer player, SchematicLibrary library, BuildJob job) {
        if (job.paused() || (player.level().getServer().getTickCount() + job.id().hashCode()) % JOIN_TICKS != 0) {
            return false;
        }
        ServerLevel level = player.level().getServer().getLevel(job.dimension());
        List<UUID> dry = job.crewUnits();
        Owed owed = owedFor(library, level, job);
        CrewHomes homes = new CrewHomes(player, level, job);
        if (freeUnits(player, library, job, Integer.MAX_VALUE).stream().noneMatch(unit -> !dry.contains(unit.unit().id()) && canJoin(player, level, job, unit, owed, homes))) {
            return false;
        }
        int quota = Math.max(1, Math.max(job.crewQuota(), dry.size()));
        DroneFleet.sendHome(player.level().getServer(), player, job);
        job.clearAssigned();
        job.setCrewQuota(quota);
        job.clearHold();
        library.setDirty();
        return true;
    }

    /** That some of its wrights went home because their port no longer reaches it. Null when none did, and when the port does again. */
    @org.jetbrains.annotations.Nullable
    static Component cutOff(ServerPlayer player, BuildJob job) {
        ServerLevel level = player.level().getServer().getLevel(job.dimension());
        if (job.cutOff > 0 && (level == null || !level.isLoaded(job.cutOffPort) || !com.wrights.block.WrightportBlock.isPort(level, job.cutOffPort) || coversJob(player, job, job.cutOffPort))) {
            job.cutOff = 0;
        }
        if (job.cutOff == 0) {
            return null;
        }
        String name = portLabel(player, level, job.cutOffPort);
        BlockPos at = job.cutOffPort;
        Component port = name.isBlank() ? Component.translatable("message.wrights.cut_off_port", at.getX(), at.getY(), at.getZ())
                : Component.translatable("message.wrights.cut_off_port_named", name, at.getX(), at.getY(), at.getZ());
        return job.cutOff == 1 ? Component.translatable("message.wrights.cut_off_one", port) : Component.translatable("message.wrights.cut_off", job.cutOff, port);
    }

    /** How many of its wrights are charging, or cannot leave their port, while the others work. Else null. */
    private static Component charging(BuildJob job) {
        int all = job.hands().size();
        int home = DroneFleet.charging(job);
        if (home == 0 || home == all) {
            return null;
        }
        int blocked = (int) job.hands().stream().filter(hand -> hand.charging > 0 && hand.blocked).count();
        int charging = home - blocked;
        Component shut = Component.translatable(blocked == 1 ? "message.wrights.shut_in_one" : "message.wrights.shut_in", blocked, all);
        Component low = Component.translatable(charging == 1 ? "message.wrights.charging_one" : "message.wrights.charging", charging, all);
        return blocked == 0 ? low : charging == 0 ? shut : Component.translatable("message.wrights.two_notes", low, shut);
    }

    /** How many of its wrights wait at home for room while the others work, and for what, or null. */
    private static Component noRoom(BuildJob job) {
        List<BuildJob.Hand> waiting = job.hands().stream().filter(hand -> job.portWaits.containsKey(hand.homePort)).toList();
        Component why = waiting.isEmpty() || waiting.size() == job.hands().size() ? null : CrewWhy.waits(job.portWaits.get(waiting.getFirst().homePort).kind());
        return why == null ? null : Component.translatable(waiting.size() == 1 ? "message.wrights.no_room_one" : "message.wrights.no_room", waiting.size(), job.hands().size(), why);
    }

    /**
     * What the job needs and how many have it, or that those who went are enough. Null when there is nothing to tell.
     * Why nobody goes is told by {@link #waitingText}.
     */
    @org.jetbrains.annotations.Nullable
    public static Component note(ServerPlayer player, SchematicLibrary library, BuildJob job) {
        ServerLevel level = player.level().getServer().getLevel(job.dimension());
        if (level == null || job.finished() || job.undoing() || job.resting() || !usesDrones(job) || JobManager.instant(player)) {
            return null;
        }
        List<Swarm.Unit> may = mayGo(player, library, job, level);
        int can = (int) may.stream().filter(unit -> suits(job, unit)).count();
        Component gear = gear(player, library, job, may);
        Component hard = hard(library, job, may);
        Component charging = charging(job) != null ? charging(job) : noRoom(job);
        Component cut = cutOff(player, job);
        if (cut != null) {
            return charging == null ? cut : Component.translatable("message.wrights.two_notes", cut, charging);
        }
        if (charging != null) {
            Component other = hard != null ? hard : gear;
            return other == null ? charging : Component.translatable("message.wrights.two_notes", charging, other);
        }
        if (hard != null) {
            return gear == null ? hard : Component.translatable("message.wrights.two_notes", hard, gear);
        }
        List<UUID> on = job.crewUnits();
        if (gear != null || on.isEmpty() || job.queued() || job.crewFixed() || on.size() < can && someoneCouldHelp(player, library, job, on)) {
            return gear;
        }
        String first = com.wrights.crew.CrewBook.get(player.level().getServer()).called(player.getUUID(), on.get(0));
        return first.isEmpty() ? null : com.wrights.crew.CrewNeed.enough(Component.literal(first), on.size(), can);
    }

    /** What of a digging job is too hard for all of them, and which wright it takes. Null when nothing is, or nobody is there. */
    @org.jetbrains.annotations.Nullable
    private static Component hard(SchematicLibrary library, BuildJob job, List<Swarm.Unit> may) {
        HardBlocks blocks = hardBlocks(library, job);
        return blocks == null || may.stream().noneMatch(unit -> suits(job, unit)) ? null : blocks.word(best(job, may));
    }

    private static int best(BuildJob job, List<Swarm.Unit> may) {
        return may.stream().filter(unit -> suits(job, unit)).mapToInt(unit -> WrightTier.clamp(unit.fabricator())).max().orElse(0);
    }

    @org.jetbrains.annotations.Nullable
    private static HardBlocks hardBlocks(SchematicLibrary library, BuildJob job) {
        if (!job.keepsBlocks() || job.undoing() || job.schematicId() == null) {
            return null;
        }
        if (job.hardBlocks == null) {
            library.schematic(job.schematicId()).ifPresent(schematic -> job.hardBlocks = new HardBlocks(schematic.entries()));
        }
        return job.hardBlocks;
    }

    /** What to tell when none of the wrights that may go, free or not, gets anything out of a single block of it. Else null. */
    @org.jetbrains.annotations.Nullable
    static Component nobodyCan(ServerPlayer player, SchematicLibrary library, BuildJob job) {
        ServerLevel level = player.level().getServer().getLevel(job.dimension());
        HardBlocks blocks = level == null || JobManager.instant(player) ? null : hardBlocks(library, job);
        if (blocks == null || blocks.left(WrightTier.SCOUT) == 0) {
            return null;
        }
        List<Swarm.Unit> may = mayGo(player, library, job, level);
        return may.stream().anyMatch(unit -> suits(job, unit)) && blocks.nothingFor(best(job, may)) ? blocks.word(best(job, may)) : null;
    }

    /** What to tell when there is nothing in the job for that wright, because all of it is too hard. Else null. */
    @org.jetbrains.annotations.Nullable
    static Component tooWeak(SchematicLibrary library, BuildJob job, Swarm.Unit unit) {
        HardBlocks blocks = hardBlocks(library, job);
        int tier = WrightTier.clamp(unit.fabricator());
        return blocks != null && blocks.nothingFor(tier) ? blocks.word(tier) : null;
    }

    /** Which block a job that waits for a better wright has left, and which wright that takes. Null for any other job. */
    @org.jetbrains.annotations.Nullable
    static Component needsBetter(SchematicLibrary library, BuildJob job) {
        HardBlocks blocks = job.waitsForBetter() ? hardBlocks(library, job) : null;
        return blocks == null ? null : blocks.word(WrightTier.SCOUT);
    }

    /** What it needs in the digging slot, when not everyone near has that. */
    @org.jetbrains.annotations.Nullable
    static Component gear(ServerPlayer player, SchematicLibrary library, BuildJob job) {
        ServerLevel level = player.level().getServer().getLevel(job.dimension());
        return level == null ? null : gear(player, library, job, mayGo(player, library, job, level));
    }

    @org.jetbrains.annotations.Nullable
    private static Component gear(ServerPlayer player, SchematicLibrary library, BuildJob job, List<Swarm.Unit> may) {
        return com.wrights.crew.CrewNeed.gear(job.digMode(), (int) may.stream().filter(unit -> suits(job, unit)).count(), may.size(),
                choiceFor(player, library, job).works() == com.wrights.crew.CrewChoice.Mode.ONLY);
    }

    /** Those the player lets do it, free or not, from the ports that reach it. */
    private static List<Swarm.Unit> mayGo(ServerPlayer player, SchematicLibrary library, BuildJob job, ServerLevel level) {
        com.wrights.crew.CrewChoice choice = choiceFor(player, library, job);
        BlockPos[] box = JobManager.jobBox(job);
        return WrightHomes.freeFor(player, level, box[0], box[1], WrightHomes.playerCovers(player, job.dimension(), box[0], box[1]), false, choice::allows, Integer.MAX_VALUE)
                .stream().map(WrightHomes.FreeWright::unit).toList();
    }

    public static com.wrights.crew.JobType typeOf(SchematicLibrary library, BuildJob job) {
        return com.wrights.crew.JobType.of(job, job.schematicId() == null ? null : library.schematic(job.schematicId()).orElse(null));
    }

    /** Who goes on it: those the player wants, without the wrights that are set to other work. */
    static com.wrights.crew.CrewChoice choiceFor(ServerPlayer player, SchematicLibrary library, BuildJob job) {
        com.wrights.crew.CrewChoice wish = wishFor(player, library, job);
        return wish.without(setToOther(player, library, job, wish));
    }

    /** Those the player wants on it, but that are set to other work. One picked by name for this very job goes on it all the same. */
    static Set<UUID> setToOther(ServerPlayer player, SchematicLibrary library, BuildJob job, com.wrights.crew.CrewChoice wish) {
        Set<UUID> others = com.wrights.crew.CrewBook.get(player.level().getServer()).setToOther(player.getUUID(), typeOf(library, job));
        if (others.isEmpty()) {
            return others;
        }
        // A standing order picks from its own network by itself.
        boolean byHand = job.crewChoice() != null && !com.wrights.ore.OreOrders.fills(player.level().getServer(), job.id());
        return others.stream().filter(wright -> wish.allows(wright) && !job.picked().contains(wright) && !(byHand && job.crewChoice().first(wright)))
                .collect(java.util.stream.Collectors.toSet());
    }

    /** Whether nobody who is free may go, and somebody could if it was not set to other work. */
    static boolean freeAreSetToOther(ServerPlayer player, SchematicLibrary library, BuildJob job, com.wrights.crew.CrewChoice wish) {
        Set<UUID> others = setToOther(player, library, job, wish);
        return !others.isEmpty() && freeUnits(player, library, job, wish.without(others), 1).isEmpty()
                && freeUnits(player, library, job, wish, Integer.MAX_VALUE).stream().anyMatch(free -> others.contains(free.unit().id()) && tooWeak(library, job, free.unit()) == null);
    }

    /** The player says which kinds of job that wright takes. A job it is on already it does to the end. */
    public static void setWork(ServerPlayer player, UUID wright, Set<com.wrights.crew.JobType> kinds) {
        if (!kinds.isEmpty() && !owns(player, wright)) {
            return;
        }
        com.wrights.crew.CrewBook book = com.wrights.crew.CrewBook.get(player.level().getServer());
        book.work(player.getUUID(), wright, kinds);
        SchematicLibrary library = SchematicLibrary.get(player.level().getServer());
        for (BuildJob job : library.jobsFor(player.getUUID())) {
            // A harvest never ends, so there it is the round it is on.
            if (usesDrones(job) && !job.harvests() && job.crewUnits().contains(wright) && !book.takes(player.getUUID(), wright, typeOf(library, job)) && job.picked().add(wright)) {
                library.setDirty();
            }
        }
    }

    /** Whether it lives in one of the player's ports: placed, worn or carried along. */
    private static boolean owns(ServerPlayer player, UUID wright) {
        return WrightHomes.findUnit(player, wright) != null || com.wrights.drone.WrightportPlaces.list(player).stream()
                .anyMatch(spot -> Swarm.from(com.wrights.drone.WrightportPlaces.stack(player, spot.kind(), spot.index())).contains(wright));
    }

    /** Who the player wants on it: what they chose for this job, or else for its kind. Taking back what it did is for everyone. */
    static com.wrights.crew.CrewChoice wishFor(ServerPlayer player, SchematicLibrary library, BuildJob job) {
        if (job.undoing()) {
            return com.wrights.crew.CrewChoice.EVERYONE;
        }
        return job.crewChoice() != null ? job.crewChoice() : com.wrights.crew.CrewBook.get(player.level().getServer()).choice(player.getUUID(), typeOf(library, job));
    }

    /**
     * Gives a new job what the player just answered about who goes. True when it has to wait in the queue, also when they
     * do not use the queue, because only some may go and none of them can now, because those at home are without power, or
     * because somebody has to come from a port that sleeps.
     */
    static boolean settleChoice(ServerPlayer player, SchematicLibrary library, BuildJob job) {
        com.wrights.crew.CrewChoice answer = com.wrights.crew.CrewBook.get(player.level().getServer()).takeAnswer(player, typeOf(library, job));
        if (answer != null) {
            job.setCrewChoice(answer);
        }
        BlockPos[] box = JobManager.jobBox(job);
        return !JobManager.instant(player) && freeUnits(player, library, job, 1).isEmpty()
                && (choiceFor(player, library, job).works() == com.wrights.crew.CrewChoice.Mode.ONLY || !atHome(player, library, job).isEmpty()
                        || FarWrights.any(player, player.level().getServer().getLevel(job.dimension()), box[0], box[1]));
    }

    /** Why nobody comes, and what the player can do. Null when someone is on it or can go now, and when the job itself says what it lacks. */
    @org.jetbrains.annotations.Nullable
    public static Component waitingText(ServerPlayer player, SchematicLibrary library, BuildJob job) {
        if (job.waitKind() == BuildJob.WAIT_ADVENTURE) {
            return null;
        }
        Component far = job.queued() && !job.paused() && !job.hasCrew() ? FarWrights.says(player, job.id()) : null;
        if (far != null) {
            return far;
        }
        CrewWhy.Why why = CrewWhy.of(player, library, job);
        if (why == null && job.waitKind() == BuildJob.WAIT_ITEMS && !job.hands().isEmpty()) {
            // The blocks may be there, and the storage they lie in cannot be used.
            ServerLevel level = player.level().getServer().getLevel(job.dimension());
            List<Component> storage = level == null ? List.of() : job.hands().stream().map(hand -> JobSupply.portProblem(level, player, hand.homePort)).toList();
            return storage.stream().anyMatch(java.util.Objects::isNull) ? null : storage.isEmpty() ? null : storage.getFirst();
        }
        // Its page then tells which blocks.
        return why == null || why.stop() == CrewWhy.Stop.ITEMS && job.waitKind() == BuildJob.WAIT_ITEMS ? null : why.text();
    }

    /** The player says who does this one job, or with null that its kind decides again. Those who may not stay go home, and the chosen take over. */
    public static void setJobChoice(ServerPlayer player, UUID id, @org.jetbrains.annotations.Nullable com.wrights.crew.CrewChoice choice) {
        if (!com.wrights.item.ControllerItem.isCarried(player)) {
            Messages.actionBar(player, "message.wrights.need_controller_carried");
            return;
        }
        SchematicLibrary library = SchematicLibrary.get(player.level().getServer());
        bindCrewIds(player, library);
        BuildJob job = library.job(id).orElse(null);
        if (job == null || !job.owner().equals(player.getUUID()) || !usesDrones(job)) {
            BlueprintNetwork.syncJobs(player);
            return;
        }
        job.setCrewChoice(choice);
        job.picked().clear();
        library.setDirty();
        if (!job.undoing() && !job.awaitingDrones() && holdsWrights(job)) {
            changeOver(player, library, job, choiceFor(player, library, job));
        }
        CrewWhy.Why why = CrewWhy.of(player, library, job);
        if (why != null) {
            Messages.actionBar(player, why.text());
            CrewWhy.show(player, job, why);
        }
        BlueprintNetwork.syncJobs(player);
    }

    private static void changeOver(ServerPlayer player, SchematicLibrary library, BuildJob job, com.wrights.crew.CrewChoice now) {
        int room = crewRoom(job.schematicId() == null ? null : library.schematic(job.schematicId()).orElse(null), job);
        // Others may help better than those who had to go before.
        int quota = Math.max(job.crewFixed() ? job.crewQuota() : job.crewLimit() > 0 ? Math.min(job.crewLimit(), room) : room, job.crewUnits().size());
        // One that was set to other work since it came does this job to the end.
        List<UUID> stay = new ArrayList<>(wishFor(player, library, job).order(job.crewUnits(), wright -> wright));
        // A chosen one that is free takes the place of one that only helps.
        long waiting = freeUnits(player, library, job, Integer.MAX_VALUE).stream().map(unit -> unit.unit().id()).filter(wright -> now.first(wright) && !stay.contains(wright)).count();
        while (waiting > quota - stay.size() && !stay.isEmpty() && !now.first(stay.get(stay.size() - 1))) {
            stay.remove(stay.size() - 1);
        }
        if (stay.size() == job.crewUnits().size() && stay.size() >= quota) {
            return;
        }
        boolean paused = job.paused();
        if (stay.isEmpty()) {
            DroneFleet.sendHome(player.level().getServer(), player, job);
            job.clearAssigned();
        } else if (stay.size() < job.crewUnits().size()) {
            List<UUID> crew = new ArrayList<>(job.crewUnits());
            crew.retainAll(stay);
            placeCrew(player, library, job, crew);
        }
        job.setCrewQuota(quota);
        job.setPaused(paused);
        if (!paused) {
            job.clearHold();
            job.setQueued(true);
            topUpQueued(player, library, job);
        }
    }

    /** Only wrights with Fortune or Silk Touch can work on it. */
    static boolean needsGear(BuildJob job) {
        return job.digMode() != null && job.digMode().special();
    }

    static boolean suits(BuildJob job, Swarm.Unit unit) {
        return unit != null && job.suits(com.wrights.drone.WrightModules.of(unit));
    }

    /** False, with a word to the player, when that wright lacks what the job digs with. */
    private static boolean refuseGear(ServerPlayer player, BuildJob job, Swarm.Unit unit) {
        if (unit == null || suits(job, unit)) {
            return false;
        }
        Messages.actionBar(player, noGearKey(job));
        return true;
    }

    static String noGearKey(BuildJob job) {
        return "message.wrights.no_gear_" + job.digMode().id();
    }

    /** Whether the player's wrights that can reach the build, busy or not, all lack what the job digs with. */
    private static boolean gearMissing(ServerPlayer player, BuildJob job) {
        ServerLevel level = player.level().getServer().getLevel(job.dimension());
        if (!needsGear(job) || level == null) {
            return false;
        }
        BlockPos[] box = JobManager.jobBox(job);
        List<WrightHomes.FreeWright> all = WrightHomes.freeFor(player, level, box[0], box[1],
                WrightHomes.playerCovers(player, job.dimension(), box[0], box[1]), false, id -> true, Integer.MAX_VALUE);
        return !all.isEmpty() && all.stream().noneMatch(unit -> suits(job, unit.unit()));
    }

    /** Who goes on with a paused job: its own wrights that are there, and in the places of the others the ones a new job would get. */
    private static List<UUID> pickResume(ServerPlayer player, SchematicLibrary library, BuildJob job, int wanted) {
        ServerLevel level = player.level().getServer().getLevel(job.dimension());
        if (level == null) {
            return List.of();
        }
        com.wrights.crew.CrewChoice choice = choiceFor(player, library, job);
        BlockPos[] box = JobManager.jobBox(job);
        List<WrightHomes.FreeWright> can = bestFirst(job, WrightHomes.freeFor(player, level, box[0], box[1], WrightHomes.playerCovers(player, job.dimension(), box[0], box[1]), true,
                id -> !claimedByOther(player, library, job.id(), id), Integer.MAX_VALUE));
        // Those with power go on with it. When none has, it keeps its own and waits with them.
        CrewHomes homes = new CrewHomes(player, level, job);
        List<WrightHomes.FreeWright> charged = can.stream().filter(unit -> choice.allows(unit.unit().id()) || job.crewUnits().contains(unit.unit().id())).filter(powered(player, job, homes)).toList();
        if (!charged.isEmpty()) {
            can = charged;
        }
        List<UUID> there = can.stream().map(unit -> unit.unit().id()).toList();
        List<UUID> ids = new ArrayList<>(job.crewUnits().stream().filter(there::contains).distinct().limit(wanted).toList());
        List<WrightHomes.FreeWright> others = choice.order(can, unit -> unit.unit().id()).stream().filter(unit -> !ids.contains(unit.unit().id())).toList();
        // One whose port has no storage to work with comes last, as it would only wait.
        for (boolean ready : new boolean[] {true, false}) {
            for (WrightHomes.FreeWright free : others) {
                if (ids.size() < wanted && ready == (free.homePort() == null || JobSupply.portReady(level, player, job, free.homePort()) || homes.helps(free.unit(), free.homePort()))) {
                    ids.add(free.unit().id());
                }
            }
        }
        return ids;
    }

    static void explainResume(ServerPlayer player, BuildJob job) {
        if (tellSetToOther(player, job, false)) {
            return;
        }
        ServerLevel level = player.level().getServer().getLevel(job.dimension());
        boolean fromBlock = false;
        BlockPos origin = null;
        for (BuildJob.Hand hand : job.hands()) {
            if (hand.homePort != null) {
                fromBlock = true;
                origin = hand.homePort;
                break;
            }
        }
        BlockPos[] box = JobManager.jobBox(job);
        boolean playerNear = WrightHomes.playerCovers(player, job.dimension(), box[0], box[1]);
        int ports = level == null ? 0 : WrightHomes.reach(player, level, box[0], box[1], playerNear, id -> true).ports();
        if (fromBlock && origin != null && level != null && !level.isLoaded(origin)) {
            Messages.actionBar(player, "message.wrights.paused_chunk");
        } else if (fromBlock && origin != null && !coversJob(player, job, origin) && !playerNear) {
            tellPortAt(player, level, origin, "message.wrights.resume_port_far", "message.wrights.resume_port_far_named");
        } else if (!fromBlock && !playerNear && ports == 0) {
            Messages.actionBar(player, "message.wrights.resume_player_far");
        } else {
            Messages.actionBar(player, "message.wrights.resume_none");
        }
    }

    private static BlockPos homeOfCrew(BuildJob job, UUID unit) {
        int index = job.crewUnits().indexOf(unit);
        if (index >= 0 && index < job.hands().size()) {
            return job.hands().get(index).homePort;
        }
        return null;
    }

    /** Whole wrights near the player that have power and are not out on a job. Home wrights waiting on items count as free. */
    public static int freeWrightCount(ServerPlayer player) {
        SchematicLibrary library = SchematicLibrary.get(player.level().getServer());
        Set<UUID> unpowered = WrightHomes.nearby(player).unpowered();
        return WrightHomes.countUnits(player, unit -> unit.parts().complete() && !unpowered.contains(unit.id()) && !claimedByOther(player, library, null, unit.id()));
    }

    /** Wrights in the worn port and in nearby placed wrightports, including ones already out. */
    public static int storedWrightCount(ServerPlayer player) {
        return WrightHomes.countUnits(player, unit -> true);
    }

    /** What was found out about the port it had does not hold for another. */
    private static void lives(BuildJob.Hand hand, BlockPos home) {
        if (!java.util.Objects.equals(hand.homePort, home)) {
            hand.homePort = home;
            hand.leaves = null;
            hand.lookAt = 0;
        }
    }

    private static void fitCrew(ServerPlayer player, SchematicLibrary library, BuildJob job, List<UUID> ids) {
        List<Integer> rotors = new ArrayList<>();
        List<Swarm.Unit> fitted = new ArrayList<>();
        List<UUID> kept = new ArrayList<>();
        List<BlockPos> homes = new ArrayList<>();
        int bestFabricator = WrightTier.BASIC;
        ServerLevel jobLevel = player.level().getServer().getLevel(job.dimension());
        for (UUID unitId : ids) {
            DroneFleet.releaseHomeWaiter(player, library, unitId, job.id());
            WrightHomes.FreeWright found = WrightHomes.locate(jobLevel, player, unitId, JobManager.jobBox(job));
            if (found == null || !found.unit().parts().complete()) {
                continue;
            }
            rotors.add(WrightTier.clamp(found.unit().rotor()));
            int fabricator = WrightTier.clamp(found.unit().fabricator());
            fitted.add(found.unit());
            bestFabricator = Math.max(bestFabricator, fabricator);
            kept.add(unitId);
            homes.add(found.homePort());
        }
        Schematic schematic = job.schematicId() == null ? null : library.schematic(job.schematicId()).orElse(null);
        int room = kept.isEmpty() ? 0 : crewRoom(schematic, job, bestFabricator);
        // Never eject wrights already on the job when Manage adds one — only cap growth.
        int already = 0;
        for (UUID unitId : kept) {
            if (job.crewUnits().contains(unitId)) {
                already++;
            }
        }
        int limit = Math.max(room, already);
        if (kept.size() > limit) {
            if (kept.size() > room) {
                Messages.actionBar(player, "message.wrights.drone_block_cap", Math.max(0, room));
            }
            while (kept.size() > limit) {
                kept.remove(kept.size() - 1);
                rotors.remove(rotors.size() - 1);
                if (!fitted.isEmpty()) {
                    fitted.remove(fitted.size() - 1);
                }
                if (!homes.isEmpty()) {
                    homes.remove(homes.size() - 1);
                }
            }
        }
        if (kept.isEmpty()) {
            DroneFleet.discardDrone(player.level().getServer(), job);
            boolean stayQueued = job.queued();
            job.clearAssigned();
            if (stayQueued) {
                job.setQueued(true);
                job.setPaused(false);
                job.clearHold();
                return;
            }
            waitForWrights(job);
            return;
        }
        if (!job.hasCrew() && job.droneId() != null) {
            DroneFleet.discardId(player.level().getServer().getLevel(job.dimension()), job.droneId());
            job.setDroneId(null);
        }
        List<UUID> dropped = new ArrayList<>();
        if (!job.hasCrew() || schematic == null) {
            int sizeX = Math.max(1, job.spanX());
            int sizeY = Math.max(1, job.spanY());
            int sizeZ = Math.max(1, job.spanZ());
            if (schematic != null) {
                sizeX = schematic.sizeX();
                sizeY = schematic.sizeY();
                sizeZ = schematic.sizeZ();
                if (job.clipX() != Integer.MAX_VALUE) {
                    sizeX = Math.min(sizeX, job.clipX());
                    sizeY = Math.min(sizeY, job.clipY());
                    sizeZ = Math.min(sizeZ, job.clipZ());
                }
            }
            int carried = job.hasCrew() ? 0 : job.cursor();
            if (schematic == null) {
                dropped = job.resizeCrew(rotors, sizeX, sizeY, sizeZ, job.hasCrew() || job.cursor() > 0);
            } else {
                job.setCrew(rotors, sizeX, sizeY, sizeZ);
                if (carried > 0) {
                    for (BuildJob.Hand hand : job.hands()) {
                        hand.cursor = carried;
                    }
                }
                HandSlices.evenOut(job, schematic);
            }
        } else {
            int before = job.hands().size();
            HandSlices.ensureSlices(job, true);
            while (job.hands().size() > rotors.size()) {
                BuildJob.Hand removed = job.hands().remove(job.hands().size() - 1);
                if (removed.entityId != null) {
                    dropped.add(removed.entityId);
                }
                if (!job.hands().isEmpty()) {
                    job.hands().get(0).slices.addAll(removed.slices);
                }
            }
            while (job.hands().size() < rotors.size()) {
                BuildJob.Hand extra = new BuildJob.Hand();
                extra.idle = true;
                job.hands().add(extra);
            }
            for (int i = 0; i < job.hands().size(); i++) {
                BuildJob.Hand hand = job.hands().get(i);
                hand.lane = i;
                hand.lanes = job.hands().size();
                hand.rotor = WrightTier.clamp(rotors.get(i));
                if (i < fitted.size()) {
                    hand.fit(fitted.get(i));
                }
            }
            if (job.hands().size() != before) {
                HandSlices.evenOut(job, schematic);
            }
        }
        ServerLevel level = player.level().getServer().getLevel(job.dimension());
        int slot = 0;
        for (UUID droppedId : dropped) {
            DroneFleet.recall(level, player, droppedId, slot++, dropped.size());
        }
        job.setCrewUnits(kept);
        for (int i = 0; i < job.hands().size() && i < homes.size(); i++) {
            lives(job.hands().get(i), homes.get(i));
            if (i < fitted.size()) {
                job.hands().get(i).fit(fitted.get(i));
            }
        }
    }

    private static boolean missingDrones(ServerPlayer player, BuildJob job) {
        if (JobManager.instant(player) || job.kind() != BuildJob.Kind.PASTE) {
            return false;
        }
        if (crewStillThere(player, job)) {
            return false;
        }
        SchematicLibrary library = SchematicLibrary.get(player.level().getServer());
        return job.awaitingDrones() || freeUnits(player, library, job, 1).isEmpty();
    }

    private static boolean crewStillThere(ServerPlayer player, BuildJob job) {
        if (job.crewUnits().isEmpty()) {
            return false;
        }
        for (BuildJob.Hand hand : job.hands()) {
            if (hand.sheltering) {
                return true;
            }
        }
        ServerLevel level = player.level().getServer().getLevel(job.dimension());
        for (UUID unit : job.crewUnits()) {
            if (WrightHomes.stillThere(level, player, homeOfCrew(job, unit), unit)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Puts the crew back to the size it had when the personal wrightport was taken off.
     * Uses wrights that are still in the port, then fills the rest from whatever is free.
     */
    static boolean restorePausedCrew(ServerPlayer player, SchematicLibrary library, BuildJob job) {
        if (JobManager.instant(player) || job.kind() != BuildJob.Kind.PASTE || job.finished()) {
            return true;
        }
        int quota = job.crewQuota();
        if (quota <= 0) {
            return !job.awaitingDrones() && (job.hasCrew() || !job.crewUnits().isEmpty());
        }
        Schematic schematic = job.schematicId() == null ? null : library.schematic(job.schematicId()).orElse(null);
        int room = crewRoom(schematic, job);
        if (room <= 0) {
            return false;
        }
        int wanted = Math.min(quota, room);
        List<UUID> ids = pickResume(player, library, job, wanted);
        if (ids.isEmpty()) {
            return false;
        }
        if (!job.awaitingDrones() && job.hasCrew() && ids.size() == job.hands().size() && ids.size() == job.crewUnits().size() && ids.containsAll(job.crewUnits())) {
            return true;
        }
        boolean fresh = !job.hasCrew();
        fitCrew(player, library, job, ids);
        if (fresh && job.hasCrew()) {
            for (BuildJob.Hand hand : job.hands()) {
                hand.cursor = 0;
                hand.rescan = true;
                for (BuildJob.Slice slice : hand.slices) {
                    slice.cursor = 0;
                }
            }
        }
        return job.hasCrew() && !job.awaitingDrones();
    }

    static boolean holdWithoutDrones(ServerPlayer player, SchematicLibrary library, BuildJob job) {
        if (job.queued() || !missingDrones(player, job)) {
            return false;
        }
        job.rememberCrewQuota(Math.max(1, assignedCount(job)));
        if (job.undoing() && restorePausedCrew(player, library, job)) {
            job.clearHold();
            library.setDirty();
            return false;
        }
        if (!job.undoing()) {
            DroneFleet.sendHome(player.level().getServer(), player, job);
            job.clearAssigned();
        }
        if (waitForWrights(job)) {
            library.setDirty();
            tellNoCrew(player, job, false);
            CrewGap gap = crewGap(player, job);
            if (gap != CrewGap.NONE_AVAILABLE && gap != CrewGap.NO_GEAR) {
                glowClosestPort(player, player.level().getServer().getLevel(job.dimension()), job.min());
            }
            BlueprintNetwork.syncJobs(player);
        }
        return true;
    }

    /** Why a build cannot take a wright right now. Queue mode never asks. */
    enum CrewGap {
        OUT_OF_RANGE,
        NONE_AVAILABLE,
        PORT_EMPTY,
        /** None that can reach it has the Fortune or Silk Touch it digs with. */
        NO_GEAR
    }

    /** Tells the player when it is what their wrights are set to that keeps them all. @param back it is about taking back what the job did */
    private static boolean tellSetToOther(ServerPlayer player, BuildJob job, boolean back) {
        SchematicLibrary library = SchematicLibrary.get(player.level().getServer());
        if (!freeAreSetToOther(player, library, job, back ? com.wrights.crew.CrewChoice.EVERYONE : wishFor(player, library, job))) {
            return false;
        }
        Messages.actionBar(player, "message.wrights.crew_other_work");
        return true;
    }

    static void tellNoCrew(ServerPlayer player, BuildJob job, boolean paused) {
        tellNoCrew(player, job, paused, false);
    }

    /** @param back it is about taking back what the job did */
    private static void tellNoCrew(ServerPlayer player, BuildJob job, boolean paused, boolean back) {
        Component waiting = waitingText(player, SchematicLibrary.get(player.level().getServer()), job);
        if (waiting != null) {
            Messages.actionBar(player, waiting);
            return;
        }
        if (crewGap(player, job) == CrewGap.PORT_EMPTY) {
            ServerLevel level = player.level().getServer().getLevel(job.dimension());
            tellEmptyPort(player, level, job.min(), paused);
            return;
        }
        int homeward = paused || crewGap(player, job) != CrewGap.NONE_AVAILABLE ? 0 : homeward(player, job, back);
        if (homeward > 0) {
            Messages.actionBar(player, homeward == 1 ? "message.wrights.none_available_homeward_one" : "message.wrights.none_available_homeward");
            return;
        }
        Messages.actionBar(player, noCrewMessage(player, job, paused));
    }

    private static void tellEmptyPort(ServerPlayer player, ServerLevel level, BlockPos site, boolean paused) {
        BlockPos covered = level == null || site == null ? null : WrightHomes.closestPort(level, site, player.getUUID(), true);
        String name = portLabel(player, level, covered);
        if (name.isBlank()) {
            Messages.actionBar(player, paused ? "message.wrights.paused_port_empty" : "message.wrights.port_empty");
        } else {
            Messages.actionBar(player, paused ? "message.wrights.paused_port_empty_named" : "message.wrights.port_empty_named", name);
        }
    }

    static void tellPortAt(ServerPlayer player, ServerLevel level, BlockPos pos, String plainKey, String namedKey) {
        String name = portLabel(player, level, pos);
        if (name.isBlank() || pos == null) {
            Messages.actionBar(player, plainKey, pos == null ? 0 : pos.getX(), pos == null ? 0 : pos.getY(), pos == null ? 0 : pos.getZ());
        } else {
            Messages.actionBar(player, namedKey, name, pos.getX(), pos.getY(), pos.getZ());
        }
    }

    private static String portLabel(ServerPlayer player, ServerLevel level, BlockPos pos) {
        if (pos == null) {
            return "";
        }
        if (level != null && level.getBlockEntity(pos) instanceof WrightportBlockEntity port && !port.label().isBlank()) {
            return port.label();
        }
        if (player.level().getServer() == null || level == null) {
            return "";
        }
        return com.wrights.drone.WrightLedger.get(player.level().getServer()).label(Ids.of(level.dimension()).toString(), pos);
    }

    private static String noCrewMessage(ServerPlayer player, BuildJob job, boolean paused) {
        return switch (crewGap(player, job)) {
            case NONE_AVAILABLE -> paused ? "message.wrights.paused_none_available" : "message.wrights.none_available";
            case PORT_EMPTY -> paused ? "message.wrights.paused_port_empty" : "message.wrights.port_empty";
            case NO_GEAR -> noGearKey(job);
            case OUT_OF_RANGE -> paused ? "message.wrights.paused_none_in_range" : "message.wrights.none_in_range";
        };
    }

    /** How many of those that may go on it are flying home with nothing else to do, so that asking again soon helps. */
    private static int homeward(ServerPlayer player, BuildJob job, boolean back) {
        ServerLevel level = player.level().getServer().getLevel(job.dimension());
        if (level == null) {
            return 0;
        }
        SchematicLibrary library = SchematicLibrary.get(player.level().getServer());
        com.wrights.crew.CrewChoice wish = back ? com.wrights.crew.CrewChoice.EVERYONE : wishFor(player, library, job);
        com.wrights.crew.CrewChoice choice = wish.without(setToOther(player, library, job, wish));
        BlockPos[] box = JobManager.jobBox(job);
        return (int) WrightHomes.freeFor(player, level, box[0], box[1], WrightHomes.playerCovers(player, job.dimension(), box[0], box[1]), false,
                id -> WrightFlights.isReturning(id) && choice.allows(id) && !atOtherWork(player, id) && !onAnotherJob(player, library, job.id(), id), Integer.MAX_VALUE)
                .stream().filter(unit -> back || suits(job, unit.unit()) && tooWeak(library, job, unit.unit()) == null).count();
    }

    static CrewGap crewGap(ServerPlayer player, BuildJob job) {
        ServerLevel level = player.level().getServer().getLevel(job.dimension());
        SchematicLibrary library = SchematicLibrary.get(player.level().getServer());
        BlockPos[] box = JobManager.jobBox(job);
        boolean near = WrightHomes.playerCovers(player, job.dimension(), box[0], box[1]);
        WrightHomes.Reach reach = WrightHomes.reach(player, level, box[0], box[1], near, id -> !claimedByOther(player, library, job.id(), id));
        int owned = (near ? reach.personal() : 0) + reach.portWrights();
        int free = (near ? reach.personalFree() : 0) + reach.portFree();
        if (gearMissing(player, job)) {
            return CrewGap.NO_GEAR;
        }
        if (needsGear(job) && owned > 0) {
            return CrewGap.NONE_AVAILABLE;
        }
        if (owned > 0 && free == 0) {
            return CrewGap.NONE_AVAILABLE;
        }
        if (reach.ports() > 0 && reach.portWrights() == 0 && reach.personal() == 0) {
            return CrewGap.PORT_EMPTY;
        }
        return CrewGap.OUT_OF_RANGE;
    }

    /**
     * Why a queued job may never start: no wright of this player can reach it at all, busy or not. Null when
     * one can, so the plain queue message stands. A personal wrightport counts only in its Curios slot.
     */
    static String queueBlocker(ServerPlayer player, BuildJob job) {
        ServerLevel level = player.level().getServer().getLevel(job.dimension());
        if (level == null) {
            return null;
        }
        SchematicLibrary library = SchematicLibrary.get(player.level().getServer());
        if (atWorkingCap(player, library, job)) {
            return "message.wrights.queued_working_limit";
        }
        if (JobManager.areaBlocksStart(library, job)) {
            return "message.wrights.queued_overlap";
        }
        BlockPos[] box = JobManager.jobBox(job);
        boolean near = WrightHomes.playerCovers(player, job.dimension(), box[0], box[1]);
        WrightHomes.Reach reach = WrightHomes.reach(player, level, box[0], box[1], near, id -> true);
        if ((near ? reach.personal() : 0) + reach.portWrights() > 0) {
            if (gearMissing(player, job)) {
                return noGearKey(job);
            }
            // Shape jobs may start without storage, so only jobs that go through assignCrew are held back by it.
            if (job.kind() == BuildJob.Kind.SHAPE) {
                return null;
            }
            List<BlockPos> homes = new ArrayList<>();
            for (WrightHomes.FreeWright unit : WrightHomes.freeFor(player, level, box[0], box[1], near, false, id -> true, Integer.MAX_VALUE)) {
                homes.add(unit.homePort());
            }
            return supplyBlocker(homes, home -> JobSupply.portReady(level, player, job, home));
        }
        if (FarWrights.any(player, level, box[0], box[1])) {
            return null;
        }
        boolean wearing = !Wrightports.worn(player).isEmpty();
        if (!wearing && player.getInventory().hasAnyMatching(stack -> stack.getItem() instanceof com.wrights.item.PersonalWrightportItem)) {
            return "message.wrights.queued_wear_port";
        }
        if (reach.personal() > 0) {
            return "message.wrights.queued_out_of_range";
        }
        if (wearing || reach.ports() > 0) {
            return "message.wrights.queued_port_empty";
        }
        return "message.wrights.queued_no_wrights";
    }

    /** What is wrong with the storage the player picked for the first of these ports. Null when they only lack any storage at all. */
    @org.jetbrains.annotations.Nullable
    static Component storageProblem(ServerPlayer player, ServerLevel level, List<BlockPos> homes) {
        BlockPos home = homes.stream().filter(java.util.Objects::nonNull).findFirst().orElse(null);
        return home == null || com.wrights.logistics.PortStorage.of(level, home).choice() == com.wrights.logistics.PortStorage.Choice.ALL ? null : JobSupply.portProblem(level, player, home);
    }

    /** The same for a job that waits in the queue. */
    @org.jetbrains.annotations.Nullable
    static Component storageProblem(ServerPlayer player, SchematicLibrary library, BuildJob job) {
        ServerLevel level = player.level().getServer().getLevel(job.dimension());
        return level == null ? null : storageProblem(player, level, freeUnits(player, library, job, Integer.MAX_VALUE).stream().map(WrightHomes.FreeWright::homePort).toList());
    }

    /**
     * The queue message when every wright in reach, busy or not, lives in a wrightport without storage. Null when
     * one home is ready, since the job then only waits for a wright. A null home is the player.
     */
    static String supplyBlocker(List<BlockPos> homes, Predicate<BlockPos> ready) {
        return homes.isEmpty() || homes.stream().anyMatch(ready) ? null : "message.wrights.queued_no_storage";
    }

    /** Points at the nearest wrightport for ten seconds when a build cannot take one. */
    static void glowClosestPort(ServerPlayer player, ServerLevel level, BlockPos site) {
        if (level == null || site == null) {
            return;
        }
        BlockPos covered = WrightHomes.closestPort(level, site, player.getUUID(), true);
        if (covered != null) {
            PacketDistributor.sendToPlayer(player, new com.wrights.network.BlueprintPayloads.PortGlow(
                    Ids.of(level.dimension()).toString(), covered, true, site));
            return;
        }
        BlockPos near = WrightHomes.closestPort(level, site, player.getUUID(), false);
        if (near == null) {
            return;
        }
        PacketDistributor.sendToPlayer(player, new com.wrights.network.BlueprintPayloads.PortGlow(
                Ids.of(level.dimension()).toString(), near, false, BlockPos.ZERO));
    }

    static boolean assignCrew(ServerPlayer player, BuildJob job, Schematic schematic, int requested) {
        int sizeX = schematic.sizeX();
        int sizeY = schematic.sizeY();
        int sizeZ = schematic.sizeZ();
        if (job.clipX() != Integer.MAX_VALUE) {
            sizeX = Math.min(sizeX, job.clipX());
            sizeY = Math.min(sizeY, job.clipY());
            sizeZ = Math.min(sizeZ, job.clipZ());
        }
        SchematicLibrary library = SchematicLibrary.get(player.level().getServer());
        bindCrewIds(player, library);
        if (refuseAtWorkingCap(player, library, job)) {
            return false;
        }
        int blocks = placeableBlocks(schematic, job);
        if (blocks <= 0) {
            Messages.actionBar(player, "message.wrights.drone_block_cap", 0);
            return false;
        }
        job.setCrewLimit(requested);
        ServerLevel level = player.level().getServer().getLevel(job.dimension());
        // Those from a port without storage are left out before counting how many go, so that they take nobody's place.
        List<WrightHomes.FreeWright> free = freeUnits(player, library, job, Integer.MAX_VALUE);
        java.util.Map<BlockPos, Boolean> ready = new java.util.HashMap<>();
        CrewHomes homes = new CrewHomes(player, level, job);
        List<WrightHomes.FreeWright> units = pick(player, library, job, List.of(), free.stream()
                .filter(unit -> level == null || unit.homePort() == null
                        || ready.computeIfAbsent(unit.homePort(), home -> JobSupply.portReady(level, player, job, home))
                        || homes.helps(unit.unit(), unit.homePort()))
                .toList(), requested);
        if (units.isEmpty()) {
            Component weak = free.isEmpty() ? null : hard(library, job, free.stream().map(WrightHomes.FreeWright::unit).toList());
            if (weak != null && free.stream().allMatch(unit -> tooWeak(library, job, unit.unit()) != null)) {
                Messages.actionBar(player, weak);
            } else if (level != null && !free.isEmpty()) {
                Component storage = storageProblem(player, level, free.stream().map(WrightHomes.FreeWright::homePort).toList());
                Messages.actionBar(player, storage != null ? storage : Component.translatable("message.wrights.port_need_supply"));
            } else {
                tellNoCrew(player, job, false);
                CrewGap gap = crewGap(player, job);
                if (gap != CrewGap.NONE_AVAILABLE && gap != CrewGap.NO_GEAR) {
                    glowClosestPort(player, level, job.min());
                }
            }
            return false;
        }
        startCrew(player, library, job, units, sizeX, sizeY, sizeZ);
        HandSlices.evenOut(job, schematic);
        return job.hasCrew();
    }

    /** Undo may outlive the source schematic. Split its refund positions among available wrights. */
    static boolean assignUndoCrew(ServerPlayer player, SchematicLibrary library, BuildJob job) {
        bindCrewIds(player, library);
        if (refuseAtWorkingCap(player, library, job)) {
            return false;
        }
        int wanted = Math.min(Math.max(1, job.crewQuota()), Math.min(job.refundCount(), WrightsConfig.maxWrightsPerJob(job)));
        // Whoever is home can take back what others did, but not one that is set to other work.
        com.wrights.crew.CrewChoice all = com.wrights.crew.CrewChoice.EVERYONE;
        List<WrightHomes.FreeWright> units = atHome(player, library, job, all.without(setToOther(player, library, job, all))).stream().limit(wanted).toList();
        if (units.isEmpty()) {
            if (!tellSetToOther(player, job, true)) {
                tellNoCrew(player, job, false, true);
            }
            return false;
        }
        startCrew(player, library, job, units, job.boxSizeX(), job.boxSizeY(), job.boxSizeZ());
        return true;
    }

    private static void startCrew(ServerPlayer player, SchematicLibrary library, BuildJob job,
            List<WrightHomes.FreeWright> units, int sizeX, int sizeY, int sizeZ) {
        List<Integer> rotors = new ArrayList<>();
        List<UUID> ids = new ArrayList<>();
        for (WrightHomes.FreeWright unit : units) {
            DroneFleet.releaseHomeWaiter(player, library, unit.unit().id(), job.id());
            rotors.add(WrightTier.clamp(unit.unit().rotor()));
            ids.add(unit.unit().id());
        }
        job.setCrew(rotors, sizeX, sizeY, sizeZ);
        job.setCrewUnits(ids);
        for (int i = 0; i < job.hands().size() && i < units.size(); i++) {
            job.hands().get(i).homePort = units.get(i).homePort();
            job.hands().get(i).fit(units.get(i).unit());
        }
        job.setCrewQuota(ids.size());
        job.refreshCrewSource();
    }
}
