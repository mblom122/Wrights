package com.wrights.job;

import java.util.function.Predicate;

import com.wrights.dig.DigStops;
import com.wrights.drone.WrightTier;
import com.wrights.schematic.Schematic;
import com.wrights.util.BlockFilters;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Picks where each wright of a digging job or a blueprint build hangs, by {@link DigStops}, and what it does from there. */
final class DigStands {
    private DigStands() {
    }

    /** Crystals are harvested one by one as they ripen, so a harvest keeps flying to each. */
    static boolean applies(BuildJob job) {
        return !job.harvests();
    }

    /**
     * The stop this wright works from. It keeps the one it has until nothing is left to do there.
     *
     * @param index the open block it was sent to
     */
    static BlockPos stand(ServerLevel level, ServerPlayer player, Schematic schematic, BuildJob job, BuildJob.Hand hand, int index) {
        if (hand.digStand == null || next(level, player, schematic, job, hand) < 0) {
            // A last piece of 3 by 3 by 3 or less has its own stops.
            hand.digStand = job.mining() ? null : HoverWork.smallPasteStand(level, player, schematic, job, hand, index);
            if (hand.digStand == null || next(level, player, schematic, job, hand) < 0) {
                hand.digStand = pick(level, player, schematic, job, hand, index);
            }
        }
        return hand.digStand;
    }

    /** The nearest block it can do from its stop, its own share first, or -1. */
    static int next(ServerLevel level, ServerPlayer player, Schematic schematic, BuildJob job, BuildJob.Hand hand) {
        for (int index : HandDig.inReach(job, schematic, hand, hand.digStand)) {
            if (takes(level, player, schematic, job, hand, index)) {
                return index;
            }
        }
        return -1;
    }

    /** Something of the job lies loose or grows on that block. It goes first, wherever the wright hangs, or both would be gone at once. */
    static boolean covered(ServerLevel level, Schematic schematic, BuildJob job, BuildJob.Hand hand, Schematic.Entry entry) {
        int above = job.mining() ? schematic.indexAt(entry.x(), entry.y() + 1, entry.z()) : -1;
        if (above < 0 || !loose(level, job.min().offset(entry.x(), entry.y() + 1, entry.z()))) {
            return false;
        }
        Schematic.Entry over = schematic.entry(above);
        return !WorkPicker.satisfied(level, job, over) && !WorkPicker.tooHard(level, job, hand, over)
                && WorkPicker.falling(level, schematic, job, over) == WorkPicker.Falling.READY;
    }

    private static boolean loose(ServerLevel level, BlockPos pos) {
        if (!level.isLoaded(pos)) {
            return false;
        }
        BlockState state = level.getBlockState(pos);
        return BlockFilters.falls(state) || BlockFilters.needsGround(state) || !state.blocksMotion();
    }

    private static boolean takes(ServerLevel level, ServerPlayer player, Schematic schematic, BuildJob job, BuildJob.Hand hand, int index) {
        Schematic.Entry entry = schematic.entry(index);
        return level.isLoaded(job.min().offset(entry.x(), entry.y(), entry.z()))
                && !WorkPicker.satisfied(level, job, entry)
                && !WorkPicker.aimedByOther(job, hand, index)
                && !WorkPicker.tooHard(level, job, hand, entry)
                && WorkPicker.falling(level, schematic, job, entry) == WorkPicker.Falling.READY
                && !covered(level, schematic, job, hand, entry)
                && (job.mining() || !(entry.secondary() && WorkPicker.secondaryWaiting(level, job, entry))
                        && WorkPicker.canPay(player, level, job, hand, entry));
    }

    private static BlockPos pick(ServerLevel level, ServerPlayer player, Schematic schematic, BuildJob job, BuildJob.Hand hand, int index) {
        Schematic.Entry sent = schematic.entry(index);
        BlockPos middle = job.min().offset(sent.x(), sent.y(), sent.z());
        boolean helping = !WorkPicker.ownsEntry(job, hand, sent);
        DigStops.Field field = new DigStops.Field(sent.x(), sent.y(), sent.z());
        for (int y = -DigStops.EDGE; y <= DigStops.EDGE; y++) {
            for (int x = -DigStops.EDGE; x <= DigStops.EDGE; x++) {
                for (int z = -DigStops.EDGE; z <= DigStops.EDGE; z++) {
                    int at = schematic.indexAt(sent.x() + x, sent.y() + y, sent.z() + z);
                    BlockPos pos = middle.offset(x, y, z);
                    if (at < 0 || takenFromAnotherStop(job, hand, pos) || !takes(level, player, schematic, job, hand, at)) {
                        continue;
                    }
                    BlockState state = level.getBlockState(pos);
                    int ticks = HandDig.takesTime(job, hand) ? HandDig.ticks(state.getDestroySpeed(level, pos), hand) : slow(hand);
                    field.open(x, y, z, ticks, helping || WorkPicker.ownsEntry(job, hand, schematic.entry(at)));
                }
            }
        }
        return best(level, job, hand, middle, field, at -> inBox(schematic, job, at));
    }

    /** For a wright that rests between its operations a block takes that long, also when it breaks or goes up at once. */
    static int slow(BuildJob.Hand hand) {
        int rest = WrightTier.restTicks(hand.fabricator);
        return rest > 1 ? rest : 0;
    }

    /** @param field the open blocks round {@code middle}, @param inside where it can hang */
    static BlockPos best(ServerLevel level, BuildJob job, BuildJob.Hand hand, BlockPos middle, DigStops.Field field, Predicate<BlockPos> inside) {
        Vec3 from = WorkPicker.handOrigin(level, hand);
        DigStops.Step stop = DigStops.best(field, reach(hand), corners(hand), CellPlacement.actionBudget(hand), step -> {
            BlockPos at = middle.offset(step.x(), step.y(), step.z());
            if (!inside.test(at) || !level.isLoaded(at)) {
                return -1;
            }
            return from == null ? 0 : from.distanceTo(HoverWork.hoverAbove(at, hand.lane));
        }, far -> Math.ceil(far / CellPlacement.flyStep(hand.rotor, far * far)), !job.mining() && !job.undoing());
        hand.digCorners = DigStops.corners(field, stop == null ? new DigStops.Step(0, 0, 0) : stop, corners(hand));
        // Everything near is within reach of another wright's stop: help with the block itself.
        return stop == null ? middle : middle.offset(stop.x(), stop.y(), stop.z());
    }

    private static int reach(BuildJob.Hand hand) {
        return WrightTier.operationReachSqr(ShapeJobs.handFabricator(hand));
    }

    /** How many corners of the 3×3×3 it takes from each stop, by the research of its owner. */
    private static int corners(BuildJob.Hand hand) {
        return WrightTier.corners(ShapeJobs.handFabricator(hand), CellPlacement.actionBudget(hand));
    }

    /** Whether it does that block from that place: all within its reach, and of the corners those it took on when it chose this stop. */
    static boolean reaches(BuildJob.Hand hand, BlockPos stand, BlockPos pos) {
        int dx = pos.getX() - stand.getX();
        int dy = pos.getY() - stand.getY();
        int dz = pos.getZ() - stand.getZ();
        int far = dx * dx + dy * dy + dz * dz;
        if (far <= reach(hand)) {
            return true;
        }
        int corners = far == 3 ? corners(hand) : 0;
        return corners == DigStops.CORNERS || corners > 0 && stand.equals(hand.digStand) && (hand.digCorners & DigStops.corner(dx, dy, dz)) != 0;
    }

    /**
     * Squared reach for the fixed stops of a piece of 3 by 3 by 3 or less, or 0 for none. With a part of the corners such a piece
     * is done like any other, since the fixed stops do not know which.
     */
    static int smallReach(BuildJob.Hand hand) {
        int corners = corners(hand);
        return corners == 0 ? reach(hand) : corners == DigStops.CORNERS ? 3 : 0;
    }

    private static boolean inBox(Schematic schematic, BuildJob job, BlockPos pos) {
        BlockPos at = pos.subtract(job.min());
        return at.getX() >= 0 && at.getY() >= 0 && at.getZ() >= 0
                && at.getX() < schematic.sizeX() && at.getY() < schematic.sizeY() && at.getZ() < schematic.sizeZ();
    }

    static boolean takenFromAnotherStop(BuildJob job, BuildJob.Hand hand, BlockPos pos) {
        for (BuildJob.Hand other : job.hands()) {
            if (other != hand && other.digStand != null && other.entityId != null && !other.idle && !other.staysHome() && !other.awaitingItems && !other.waitingOnOthers
                    && reaches(other, other.digStand, pos)) {
                return true;
            }
        }
        return false;
    }
}
