package com.wrights.job;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.wrights.dig.DigCells;
import com.wrights.dig.DigSpeed;
import com.wrights.drone.WrightTier;
import com.wrights.entity.DroneEntity;
import com.wrights.job.JobManager.PlaceResult;
import com.wrights.schematic.Schematic;
import com.wrights.schematic.SchematicLibrary;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;

/**
 * One wright at work on a digging job that gives its blocks. It works on as many blocks at a time as its build head
 * can, all within reach of where it hangs, and each takes as long as {@link DigSpeed} says. A block is paid for, and
 * its drops are handed out, in the tick it breaks.
 */
final class HandDig {
    private HandDig() {
    }

    /** False for void and for Apex, which break a whole reach in one tick like any other work. */
    static boolean takesTime(BuildJob job, BuildJob.Hand hand) {
        return job.keepsBlocks() && WrightTier.clamp(hand.fabricator) < WrightTier.APEX;
    }

    /** The wright, while it has started on something. Null when it is free to go on. */
    static DroneEntity at(ServerLevel level, BuildJob job, BuildJob.Hand hand) {
        if (!takesTime(job, hand) || !hand.digs.busy(level.getGameTime())) {
            return null;
        }
        if (hand.entityId != null && level.getEntity(hand.entityId) instanceof DroneEntity drone && drone.isAlive()) {
            return drone;
        }
        hand.digs.drop();
        return null;
    }

    /**
     * @param aim the block it flew here for, or -1 when it goes on with what it has
     * @return DONE, or what stopped it: the caller leaves the job for this tick on PAUSE and FULL, and on ENERGY this wright flies home and the others go on
     */
    static PlaceResult tick(ServerLevel level, ServerPlayer player, SchematicLibrary library, BuildJob job, Schematic schematic,
            BuildJob.Hand hand, DroneEntity drone, int aim) {
        long now = level.getGameTime();
        DigCells digs = hand.digs;
        // Drops what is left from before, as after a pause.
        digs.busy(now);
        BlockPos stand = BlockPos.containing(drone.getX(), drone.getY() - 0.85D, drone.getZ());
        boolean broke = false;
        for (Map.Entry<Integer, DigCells.Cell> started : new ArrayList<>(digs.cells().entrySet())) {
            int index = started.getKey();
            DigCells.Cell cell = started.getValue();
            Schematic.Entry entry = schematic.entry(index);
            if (level.isLoaded(cell.pos()) && level.getBlockState(cell.pos()) != cell.state()) {
                // Someone else dug it, or put something else there. It is looked at anew.
                digs.stop(index);
                continue;
            }
            if (WorkPicker.barred(level, job, entry)) {
                // Its owner went into Adventure on the way.
                digs.stop(index);
                continue;
            }
            if (!cell.ripe(now)) {
                continue;
            }
            PlaceResult done = CellPlacement.actOne(level, player, job, cell.pos(), entry, false, hand);
            if (done != PlaceResult.DONE) {
                return stopped(level, player, library, job, hand, done);
            }
            digs.stop(index);
            JobManager.noteProgress(schematic, job, hand, entry, index);
            broke = true;
        }
        int room = CellPlacement.actionBudget(hand) - digs.cells().size();
        if (room > 0 && aim >= 0 && start(level, player, job, schematic, hand, aim, now)) {
            room--;
        }
        if (room > 0) {
            for (int index : inReach(job, schematic, hand, stand)) {
                if (start(level, player, job, schematic, hand, index, now) && --room <= 0) {
                    break;
                }
            }
        }
        // A plant or a torch breaks at a touch: it is taken in the next tick with the ripe ones.
        digs.show(level);
        if (broke) {
            HoverWork.countOp(job, hand, stand);
            library.setDirty();
        }
        return PlaceResult.DONE;
    }

    private static PlaceResult stopped(ServerLevel level, ServerPlayer player, SchematicLibrary library, BuildJob job, BuildJob.Hand hand,
            PlaceResult why) {
        hand.digs.drop();
        switch (why) {
            case PAUSE -> {
                job.setWaitKind(BuildJob.WAIT_CHUNK);
                library.setDirty();
                if (job.tickMessage()) {
                    JobManager.noteChunk(player, library, job);
                }
            }
            case WAIT -> DroneFleet.parkForItems(level, player, hand);
            case ENERGY -> DroneFleet.charge(level, player, library, job, hand);
            case FULL -> {
                if (!DroneFleet.full(level, player, library, job, hand)) {
                    // Only the wrights of its port wait.
                    return PlaceResult.ENERGY;
                }
            }
            default -> {
            }
        }
        return why;
    }

    private static boolean start(ServerLevel level, ServerPlayer player, BuildJob job, Schematic schematic, BuildJob.Hand hand, int index, long now) {
        if (hand.digs.has(index) || WorkPicker.aimedByOther(job, hand, index)) {
            return false;
        }
        Schematic.Entry entry = schematic.entry(index);
        BlockPos pos = job.min().offset(entry.x(), entry.y(), entry.z());
        if (!level.isLoaded(pos) || WorkPicker.satisfied(level, job, entry) || WorkPicker.tooHard(level, job, hand, entry)
                || WorkPicker.falling(level, schematic, job, entry) != WorkPicker.Falling.READY
                || DigStands.covered(level, schematic, job, hand, entry)) {
            return false;
        }
        BlockState state = level.getBlockState(pos);
        hand.digs.start(level, index, pos, state, ticks(state.getDestroySpeed(level, pos), hand));
        return true;
    }

    /** How long that wright takes over a block. Also what breaks at a touch takes a slow wright a moment. */
    static int ticks(float hardness, BuildJob.Hand hand) {
        return Math.max(DigStands.slow(hand), DigSpeed.ticks(hardness, hand.fabricator));
    }

    /** Blocks of the job it can reach from there and no other wright is on, its own share first and then the nearest. */
    static List<Integer> inReach(BuildJob job, Schematic schematic, BuildJob.Hand hand, BlockPos stand) {
        List<Integer> own = new ArrayList<>();
        List<Integer> others = new ArrayList<>();
        int reach = WrightTier.operationReachSqr(ShapeJobs.handFabricator(hand));
        for (int far = 0; far <= reach; far++) {
            for (int row = 1; row >= -1; row--) {
                int dy = job.mining() ? row : -row;
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if (dx * dx + dy * dy + dz * dz != far) {
                            continue;
                        }
                        int index = schematic.indexAt(stand.getX() + dx - job.min().getX(), stand.getY() + dy - job.min().getY(),
                                stand.getZ() + dz - job.min().getZ());
                        if (index >= 0) {
                            (WorkPicker.ownsEntry(job, hand, schematic.entry(index)) ? own : others).add(index);
                        }
                    }
                }
            }
        }
        own.addAll(others);
        return own;
    }
}
