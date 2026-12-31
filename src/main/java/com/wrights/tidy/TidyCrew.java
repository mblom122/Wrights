package com.wrights.tidy;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;

import com.wrights.WrightsConfig;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.crew.CrewBook;
import com.wrights.crew.CrewChoice;
import com.wrights.crew.JobType;
import com.wrights.drone.PortMoves;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightHomes;
import com.wrights.drone.Wrightports;
import com.wrights.job.CrewRoster;
import com.wrights.platform.Players;

/**
 * Who may go to tidy a player's inventory: a free wright of the port they wear, or else one of a placed port around them. It is work of the
 * kind {@link JobType#HAUL}, so what the player says of that on the Crew page holds here.
 */
final class TidyCrew {
    /** @param home the placed port it lives in, or null for the worn one */
    record Wright(Swarm.Unit unit, @Nullable BlockPos home) {
        int carry() {
            return Math.max(1, WrightsConfig.haulCarry(unit.fabricator()));
        }
    }

    private final List<Wright> free = new ArrayList<>();
    private TidyWait why = TidyWait.NO_WRIGHT;

    private TidyCrew() {
    }

    /** @param spare those that a job waits for are left alone */
    static TidyCrew of(ServerPlayer player, boolean spare) {
        TidyCrew crew = new TidyCrew();
        CrewChoice choice = CrewBook.get(player.level().getServer()).going(player.getUUID(), JobType.HAUL, null);
        crew.look(player, Wrightports.swarm(player), null, choice, spare);
        for (WrightportBlockEntity port : PortMoves.around(player)) {
            crew.look(player, port.swarm(), port, choice, spare);
        }
        return crew;
    }

    private void look(ServerPlayer player, Swarm swarm, @Nullable WrightportBlockEntity port, CrewChoice choice, boolean spare) {
        BlockPos home = port == null ? null : port.getBlockPos().immutable();
        List<Swarm.Unit> whole = swarm.units().stream().filter(unit -> unit.parts().complete()).toList();
        if (whole.isEmpty()) {
            return;
        }
        // The port on the player's back is the one whose page is open, so that does not keep its wrights in.
        List<Swarm.Unit> idle = whole.stream().filter(unit -> CrewRoster.free(player, unit.id()) && !(spare && CrewRoster.wanted(player, unit.id(), home))).toList();
        if (idle.isEmpty()) {
            say(TidyWait.BUSY);
            return;
        }
        List<Swarm.Unit> may = choice.order(idle.stream().sorted(Comparator.comparingInt((Swarm.Unit unit) -> WrightsConfig.haulCarry(unit.fabricator())).reversed()).toList(), Swarm.Unit::id);
        if (may.isEmpty()) {
            say(TidyWait.OTHER_WORK);
        } else if (home != null && !WrightHomes.canLaunch(Players.level(player), home)) {
            say(TidyWait.BLOCKED);
        } else {
            may.forEach(unit -> free.add(new Wright(unit, home)));
        }
    }

    /** One that will come home says more than one that the player has to do something about. */
    private void say(TidyWait found) {
        why = found == TidyWait.BUSY || why == TidyWait.NO_WRIGHT ? found : why;
    }

    /** The best first. */
    List<Wright> free() {
        return free;
    }

    /** Why nobody can go, or NONE when somebody can. */
    TidyWait why() {
        return free.isEmpty() ? why : TidyWait.NONE;
    }
}
