package com.wrights.job;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;

import com.wrights.WrightsConfig;
import com.wrights.blueprint.MineLaunch;
import com.wrights.blueprint.MirrorLaunch;
import com.wrights.dig.DigSpeed;
import com.wrights.drone.WrightTier;
import com.wrights.network.BlueprintNetwork;
import com.wrights.ore.OreOrders;
import com.wrights.schematic.Schematic;
import com.wrights.schematic.SchematicLibrary;
import com.wrights.util.Messages;

/**
 * A digging job that is done but for blocks too hard for its wrights. It goes back in line with only those, and a
 * wright that can take them goes on with it as soon as it is free. The player can delete it until then.
 */
final class HardWait {
    /** How often a waiting job looks for a wright, in ticks. It can wait for days, and each look goes through all its blocks. */
    private static final int LOOK_TICKS = 20;

    private HardWait() {
    }

    /** Whether a job that waits rests this tick. They do not all look in the same one. */
    static boolean rests(ServerLevel level, BuildJob job) {
        return job.waitsForBetter() && Math.floorMod(level.getGameTime() + job.id().hashCode(), LOOK_TICKS) != 0;
    }

    /** @return whether the job waits. False when nothing is left that a better wright could dig, and the job is done. */
    static boolean hold(ServerLevel level, SchematicLibrary library, ServerPlayer player, BuildJob job) {
        // Dig with me leaves a stretch every few steps, and an ore order looks for other ore instead.
        if (level == null || player == null || !job.keepsBlocks() || job.tooHard() <= 0 || JobManager.instant(player)
                || MineLaunch.digTitle(job.blueprintName()) || OreOrders.started(level.getServer(), job.id())
                || library.waitingJobCount(player.getUUID()) >= WrightsConfig.maxJobs()) {
            return false;
        }
        Schematic all = library.schematic(job.schematicId()).orElse(null);
        if (all == null) {
            return false;
        }
        List<Schematic.Entry> left = new ArrayList<>();
        int first = 0;
        for (int i = 0; i < all.blockCount(); i++) {
            Schematic.Entry entry = all.entry(i);
            BlockPos pos = job.min().offset(entry.x(), entry.y(), entry.z());
            if (job.outsideClip(entry)) {
                continue;
            }
            boolean there = level.isLoaded(pos);
            // One that was given up on, and whose chunk went away since, still stands there as far as anybody knows.
            if (there ? !MirrorLaunch.accepts(level, pos, entry.state().getBlock(), job.digsAny())
                    : left.size() >= job.tooHard() || !job.gaveUp(i) && !job.isSettled(entry.x(), entry.y(), entry.z())) {
                continue;
            }
            BlockState state = there ? level.getBlockState(pos) : entry.state();
            int needs = DigSpeed.needs(state);
            // One its wrights could have taken stands for another reason, such as a claim, and will not go next time either.
            if (needs <= WrightTier.SCOUT || needs > WrightTier.APEX || !job.hands().isEmpty() && job.canHarvest(state)) {
                continue;
            }
            // Another block where one is dug already, such as lava that turned to obsidian. That place is counted.
            if (!job.gaveUp(i) && !state.is(entry.state().getBlock())) {
                continue;
            }
            left.add(new Schematic.Entry(entry.x(), entry.y(), entry.z(), state, false));
            first += i < job.mineFirst() ? 1 : 0;
        }
        if (left.isEmpty()) {
            return false;
        }
        JobManager.freeCrew(level.getServer(), player, library, job);
        job.clearAssigned();
        // The whole stays in the library for Do again. A second rest takes the place of the first.
        Schematic rest = new Schematic(job.wholeId() == null ? UUID.randomUUID() : all.id(), all.name(), all.sizeX(), all.sizeY(), all.sizeZ(), left, all.sourceMin(), all.sourceMax(),
                all.sourceDimension(), all.anchorX(), all.anchorY(), all.anchorZ(), true);
        library.putSchematic(rest);
        job.takeRest(rest.id());
        job.waitForBetter(left, first);
        job.setCrewQuota(job.crewFixed() ? Math.max(1, job.crewQuota()) : Math.max(1, job.crewLimit() > 0 ? Math.min(job.crewLimit(), CrewRoster.crewRoom(rest, job)) : CrewRoster.crewRoom(rest, job)));
        job.setQueued(true);
        library.setDirty();
        Component why = new HardBlocks(left).word(WrightTier.SCOUT);
        Component told = Component.translatable("message.wrights.hard_waits", left.size(), why == null ? Component.empty() : why);
        Messages.actionBar(player, told);
        JobAnnouncements.noteHistory(player, library, job, JobEventLog.QUEUED, told.getString());
        BlueprintNetwork.showJobHologram(player, job, rest);
        BlueprintNetwork.syncJobs(player);
        return true;
    }
}
