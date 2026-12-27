package com.wrights.job;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.wrights.dig.DigStops;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** Picks where each wright hangs while a build is undone, by {@link DigStops}, and what it takes back from there. */
final class UndoStops {
    private UndoStops() {
    }

    /** The stop this wright works from, or null when nothing of its share is left. It keeps the one it has until nothing is left to take there. */
    static BlockPos stand(ServerLevel level, BuildJob job, BuildJob.Hand hand) {
        if (hand.digStand == null || next(job, hand, hand.digStand, job.refundCount()) < 0) {
            int index = WorkPicker.refundIndex(level, job, hand);
            hand.digStand = index < 0 ? null : pick(level, job, hand, job.refunds().get(index));
        }
        return hand.digStand;
    }

    /** The block put up last of those before {@code end} within reach of that stop, or -1. What hangs on another block is put up after it. */
    static int next(BuildJob job, BuildJob.Hand hand, BlockPos stand, int end) {
        List<BuildJob.Refund> refunds = job.refunds();
        int reach = DigStands.reach(hand);
        for (int i = Math.min(end, refunds.size()) - 1; i >= 0; i--) {
            BuildJob.Refund refund = refunds.get(i);
            int dx = job.min().getX() + refund.x() - stand.getX();
            int dy = job.min().getY() + refund.y() - stand.getY();
            int dz = job.min().getZ() + refund.z() - stand.getZ();
            if (dx * dx + dy * dy + dz * dz <= reach) {
                return i;
            }
        }
        return -1;
    }

    private static BlockPos pick(ServerLevel level, BuildJob job, BuildJob.Hand hand, BuildJob.Refund sent) {
        BlockPos middle = job.min().offset(sent.x(), sent.y(), sent.z());
        DigStops.Field field = new DigStops.Field();
        Set<BlockPos> blocks = new HashSet<>();
        for (BuildJob.Refund refund : job.refunds()) {
            int x = refund.x() - sent.x();
            int y = refund.y() - sent.y();
            int z = refund.z() - sent.z();
            if (Math.abs(x) > DigStops.EDGE || Math.abs(y) > DigStops.EDGE || Math.abs(z) > DigStops.EDGE) {
                continue;
            }
            BlockPos pos = middle.offset(x, y, z);
            if (!DigStands.takenFromAnotherStop(job, hand, pos)) {
                field.open(x, y, z, DigStands.slow(hand), WorkPicker.ownsRefund(hand, job, refund));
                blocks.add(pos);
            }
        }
        return DigStands.best(level, job, hand, middle, field, blocks::contains);
    }
}
