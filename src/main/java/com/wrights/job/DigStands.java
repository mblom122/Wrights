package com.wrights.job;

import com.wrights.dig.DigSpeed;
import com.wrights.dig.DigStops;
import com.wrights.drone.WrightTier;
import com.wrights.schematic.Schematic;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Picks where each wright of a digging job hangs, by {@link DigStops}, and what it takes from there. */
final class DigStands {
    private DigStands() {
    }

    /** Crystals are harvested one by one as they ripen, so a harvest keeps flying to each. */
    static boolean applies(BuildJob job) {
        return job.mining() && !job.harvests();
    }

    /**
     * The stop this wright works from. It keeps the one it has until nothing is left to take there.
     *
     * @param index the open block it was sent to
     */
    static BlockPos stand(ServerLevel level, Schematic schematic, BuildJob job, BuildJob.Hand hand, int index) {
        if (hand.digStand == null || next(level, schematic, job, hand) < 0) {
            hand.digStand = pick(level, schematic, job, hand, index);
        }
        return hand.digStand;
    }

    /** The nearest block it can take from its stop, its own share first, or -1. */
    static int next(ServerLevel level, Schematic schematic, BuildJob job, BuildJob.Hand hand) {
        for (int index : HandDig.inReach(job, schematic, hand, hand.digStand)) {
            if (takes(level, schematic, job, hand, index)) {
                return index;
            }
        }
        return -1;
    }

    private static boolean takes(ServerLevel level, Schematic schematic, BuildJob job, BuildJob.Hand hand, int index) {
        Schematic.Entry entry = schematic.entry(index);
        return level.isLoaded(job.min().offset(entry.x(), entry.y(), entry.z()))
                && !WorkPicker.satisfied(level, job, entry)
                && !WorkPicker.aimedByOther(job, hand, index)
                && !WorkPicker.tooHard(level, job, hand, entry)
                && WorkPicker.falling(level, schematic, job, entry) == WorkPicker.Falling.READY;
    }

    private static BlockPos pick(ServerLevel level, Schematic schematic, BuildJob job, BuildJob.Hand hand, int index) {
        Schematic.Entry sent = schematic.entry(index);
        BlockPos middle = job.min().offset(sent.x(), sent.y(), sent.z());
        boolean helping = !WorkPicker.ownsEntry(job, hand, sent);
        DigStops.Field field = new DigStops.Field();
        for (int y = -DigStops.EDGE; y <= DigStops.EDGE; y++) {
            for (int x = -DigStops.EDGE; x <= DigStops.EDGE; x++) {
                for (int z = -DigStops.EDGE; z <= DigStops.EDGE; z++) {
                    int at = schematic.indexAt(sent.x() + x, sent.y() + y, sent.z() + z);
                    BlockPos pos = middle.offset(x, y, z);
                    if (at < 0 || takenFromAnotherStop(job, hand, pos) || !takes(level, schematic, job, hand, at)) {
                        continue;
                    }
                    BlockState state = level.getBlockState(pos);
                    int ticks = HandDig.takesTime(job, hand) ? DigSpeed.ticks(state.getDestroySpeed(level, pos), hand.fabricator) : 0;
                    field.open(x, y, z, ticks, helping || WorkPicker.ownsEntry(job, hand, schematic.entry(at)));
                }
            }
        }
        Vec3 from = WorkPicker.handOrigin(level, hand);
        DigStops.Step stop = DigStops.best(field, reach(hand), CellPlacement.actionBudget(hand), step -> {
            BlockPos at = middle.offset(step.x(), step.y(), step.z());
            if (!inBox(schematic, job, at) || !level.isLoaded(at)) {
                return -1;
            }
            return from == null ? 0 : from.distanceTo(HoverWork.hoverAbove(at, hand.lane));
        }, far -> Math.ceil(far / CellPlacement.flyStep(hand.rotor, far * far)));
        // Everything near is within reach of another wright's stop: help with the block itself.
        return stop == null ? middle : middle.offset(stop.x(), stop.y(), stop.z());
    }

    private static int reach(BuildJob.Hand hand) {
        return WrightTier.operationReachSqr(ShapeJobs.handFabricator(hand));
    }

    private static boolean inBox(Schematic schematic, BuildJob job, BlockPos pos) {
        BlockPos at = pos.subtract(job.min());
        return at.getX() >= 0 && at.getY() >= 0 && at.getZ() >= 0
                && at.getX() < schematic.sizeX() && at.getY() < schematic.sizeY() && at.getZ() < schematic.sizeZ();
    }

    private static boolean takenFromAnotherStop(BuildJob job, BuildJob.Hand hand, BlockPos pos) {
        for (BuildJob.Hand other : job.hands()) {
            if (other != hand && other.digStand != null && other.entityId != null && !other.idle && other.charging <= 0
                    && other.digStand.distSqr(pos) <= reach(other)) {
                return true;
            }
        }
        return false;
    }
}
