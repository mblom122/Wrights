package com.wrights.job;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import com.wrights.block.WrightportBlockEntity;
import com.wrights.schematic.SchematicLibrary;
import com.wrights.crew.CrewBook;
import com.wrights.crew.CrewChoice;
import com.wrights.crew.JobType;
import com.wrights.crew.WorkHint;
import com.wrights.drone.Swarm;

/** Tells a player at a port of theirs about a job that waits only because no wright there is set to take it. */
public final class PortHints {
    /** So many jobs are looked at closely each time. With more that wait for other things, one further back is told of when those are done. */
    private static final int LOOKS = 16;

    private PortHints() {
    }

    /** The first job in the queue that a wright in that port would go on now if it was set to, when none in the port may. */
    public static Optional<WorkHint> of(ServerPlayer player, ServerLevel level, BlockPos at) {
        if (JobManager.instant(player) || !(level.getBlockEntity(at) instanceof WrightportBlockEntity port) || !player.getUUID().equals(port.owner())) {
            return Optional.empty();
        }
        List<Swarm.Unit> units = port.swarm().units();
        if (units.isEmpty()) {
            return Optional.empty();
        }
        SchematicLibrary library = SchematicLibrary.get(player.level().getServer());
        int looks = 0;
        for (BuildJob job : library.jobsFor(player.getUUID())) {
            if (!waits(job) || !level.dimension().equals(job.dimension())) {
                continue;
            }
            CrewChoice wish = CrewRoster.wishFor(player, library, job);
            Set<UUID> others = CrewRoster.setToOther(player, library, job, wish);
            if (units.stream().anyMatch(unit -> wish.allows(unit.id()) && !others.contains(unit.id())) || !CrewRoster.coversJob(player, job, at)) {
                continue;
            }
            if (HardWait.rests(level, job) || CrewRoster.atWorkingCap(player, library, job) || JobManager.areaBlocksStart(library, job)) {
                continue;
            }
            if (++looks > LOOKS) {
                break;
            }
            Optional<WorkHint> hint = hint(player, library, level, job, at, units, wish, others);
            if (hint.isPresent()) {
                return hint;
            }
        }
        return Optional.empty();
    }

    private static boolean waits(BuildJob job) {
        return CrewRoster.usesDrones(job) && job.queued() && !job.paused() && !job.resting() && !job.undoing() && !CrewRoster.holdsWrights(job) && job.crewQuota() > 0;
    }

    private static Optional<WorkHint> hint(ServerPlayer player, SchematicLibrary library, ServerLevel level, BuildJob job, BlockPos at, List<Swarm.Unit> units, CrewChoice wish, Set<UUID> others) {
        Set<UUID> could = new HashSet<>(CrewWhy.ready(player, library, level, job, at, units));
        // Whom the player picked for this one job is no setting for its kind.
        boolean own = job.crewChoice() != null;
        could.removeIf(wright -> own && !wish.allows(wright));
        if (could.isEmpty() || !CrewRoster.freeUnits(player, library, job, 1).isEmpty()) {
            return Optional.empty();
        }
        JobType kind = CrewRoster.typeOf(library, job);
        // One that only its own work keeps home is easiest to change: that is done right there.
        CrewBook book = CrewBook.get(player.level().getServer());
        List<UUID> going = units.stream().map(Swarm.Unit::id).filter(could::contains).toList();
        return going.stream().filter(others::contains).findFirst().map(wright -> new WorkHint(kind, wright, false))
                .or(() -> going.stream().filter(wright -> book.takes(player.getUUID(), wright, kind)).findFirst().or(() -> going.stream().findFirst()).map(wright -> new WorkHint(kind, wright, true)));
    }
}
