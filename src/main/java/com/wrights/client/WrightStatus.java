package com.wrights.client;

import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

import com.wrights.entity.DroneEntity;
import com.wrights.job.BuildJob;
import com.wrights.network.BlueprintPayloads.CrewHand;
import com.wrights.network.BlueprintPayloads.JobLine;
import com.wrights.network.BlueprintPayloads.WrightSpot;

/** The one word a port says about a wright. */
enum WrightStatus {
    READY(MenuParts.GOOD),
    BUILDING(0xFFFFC83D),
    DIGGING(0xFFFFC83D),
    WAITING(0xFFFFA62B),
    HOMEWARD(HoloStyle.LIGHT_CYAN),
    /** At the Advanced Assembler, or on its way home from there. */
    UPGRADING(HoloStyle.CYAN),
    /** At home, but it lacks parts and cannot work. */
    NOT_WHOLE(0xFFFFA62B);

    private final int color;

    WrightStatus(int color) {
        this.color = color;
    }

    int color() {
        return color;
    }

    /** It is not in its port, so nothing can be done with it. */
    boolean out() {
        return this != READY && this != NOT_WHOLE;
    }

    Component text() {
        return Component.translatable("screen.wrights.status_" + name().toLowerCase(java.util.Locale.ROOT));
    }

    /** @param hold what holds the whole job back, @param homeward seen on its way home, @param digs there is a block where it works, and it brings none */
    static WrightStatus of(@Nullable CrewHand hand, int hold, boolean homeward, boolean digs) {
        if (hand == null || !hand.out()) {
            return homeward ? HOMEWARD : READY;
        }
        if (hand.waitReason() == DroneEntity.WAIT_HOME) {
            return HOMEWARD;
        }
        if (hand.waitReason() != DroneEntity.WAIT_NONE || hold == BuildJob.HOLD_PLAYER_RANGE || hold == BuildJob.HOLD_DIMENSION || hold == BuildJob.HOLD_PORT_RANGE) {
            return WAITING;
        }
        return digs ? DIGGING : BUILDING;
    }

    /** As the server last told. @param complete it has all its parts */
    static WrightStatus of(UUID wright, boolean complete) {
        if (!WrightsClientState.wrightAway(wright)) {
            return complete ? READY : NOT_WHOLE;
        }
        WrightSpot spot = WrightsClientState.wrightSpot(wright);
        JobLine job = JobCrew.jobOf(wright);
        CrewHand hand = job == null ? null : job.crewHand(wright);
        return of(hand, job == null ? 0 : job.hold(), hand == null || spot != null && spot.state() == 1, digs(job, hand));
    }

    private static boolean digs(@Nullable JobLine job, @Nullable CrewHand hand) {
        var level = Minecraft.getInstance().level;
        if (job == null || hand == null || level == null || hand.block() != null && !hand.block().isEmpty() || hand.target() == null
                || hand.target().equals(BlockPos.ZERO) || !level.dimension().location().toString().equals(job.dimension())) {
            return false;
        }
        return level.isLoaded(hand.target()) && !level.getBlockState(hand.target()).isAir();
    }
}
