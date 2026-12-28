package com.wrights.client;

import java.util.UUID;

import javax.annotation.Nullable;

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
    /** Out looking for ores. */
    SURVEYING(HoloStyle.CYAN),
    /** Out to tidy the player's inventory. */
    CARRYING(HoloStyle.CYAN),
    WAITING(0xFFFFA62B),
    HOMEWARD(HoloStyle.LIGHT_CYAN),
    /** At the Advanced Assembler, or on its way home from there. */
    UPGRADING(HoloStyle.CYAN),
    /** At home, but it lacks parts and cannot work. */
    NOT_WHOLE(0xFFFFA62B),
    /** At home and whole, but there is no power for it to work with. */
    NO_POWER(0xFFFFA62B);

    private final int color;

    WrightStatus(int color) {
        this.color = color;
    }

    int color() {
        return color;
    }

    /** It is not in its port, so nothing can be done with it. */
    boolean out() {
        return this != READY && this != NOT_WHOLE && this != NO_POWER;
    }

    Component text() {
        return Component.translatable("screen.wrights.status_" + name().toLowerCase(java.util.Locale.ROOT));
    }

    /** @param hold what holds the whole job back, @param homeward seen on its way home, @param digs it takes blocks away */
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

    /** What it does now. One that is on its way out, or waits in its port for its turn on a job, is not ready, and neither is one without power. */
    static WrightStatus of(com.wrights.drone.Swarm.Unit unit, boolean powered) {
        WrightStatus status = of(unit.id(), unit.parts().complete());
        return status != READY ? status : JobCrew.jobOf(unit.id()) != null ? WAITING : powered ? READY : NO_POWER;
    }

    /** As the server last told. @param complete it has all its parts */
    static WrightStatus of(UUID wright, boolean complete) {
        if (!WrightsClientState.wrightAway(wright)) {
            return complete ? READY : NOT_WHOLE;
        }
        WrightSpot spot = WrightsClientState.wrightSpot(wright);
        if (spot != null && spot.state() == WrightSpot.SURVEYING) {
            return SURVEYING;
        }
        if (spot != null && spot.state() == WrightSpot.TIDYING) {
            return CARRYING;
        }
        JobLine job = JobCrew.jobOf(wright);
        CrewHand hand = job == null ? null : job.crewHand(wright);
        return of(hand, job == null ? 0 : job.hold(), hand == null || spot != null && spot.state() == 1, hand != null && hand.digs());
    }
}
