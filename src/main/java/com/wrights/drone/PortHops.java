package com.wrights.drone;

import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import com.wrights.block.WrightportBlockEntity;

/**
 * The way between two places of work by the portals of two wrightports, for wrights of every tier whose player has the Wormhole
 * research: to the port nearest to where the wright is, in through its portal, out of the portal of the port nearest to where it
 * goes, and on from there. Any two ports of that player will do, placed or worn. It is taken only when it is clearly quicker than
 * flying straight.
 */
public final class PortHops {
    /** Below the portal of a placed port, outside its roof, just as far as a wright at its work is below its own. */
    private static final double BELOW = PortalTrip.PORTAL_Y - PortalTrip.OPEN_Y;
    /** Ticks the way has to save, and it has to save a fifth of the time as well. */
    static final int SAVES = 5;
    /** The port the wright's player wears. */
    public static final End WORN = new End(null);

    private PortHops() {
    }

    /**
     * One of the two ports.
     *
     * @param port where it stands, or null for the one the player wears
     */
    public record End(@Nullable BlockPos port) {
        public boolean worn() {
            return port == null;
        }

        /** Where a wright goes into its portal and comes out of it. Null when the port is not there, not the player's, or nothing moves around it. */
        @Nullable
        public Vec3 spot(ServerLevel level, @Nullable UUID owner) {
            if (!worn()) {
                return level.isPositionEntityTicking(port) && PortMoves.port(level, owner, port) != null ? Vec3.atBottomCenterOf(port).add(0.0D, BELOW, 0.0D) : null;
            }
            ServerPlayer player = owner == null ? null : level.getServer().getPlayerList().getPlayer(owner);
            if (player == null || player.level() != level || !player.isAlive()) {
                return null;
            }
            Vec3 door = WrightHomes.doorApproach(player);
            return level.isPositionEntityTicking(BlockPos.containing(door)) ? door : null;
        }

        /** Whether its portal can open now: there is room above the port, or the player does wear one. */
        public boolean open(ServerLevel level, @Nullable UUID owner) {
            if (spot(level, owner) == null) {
                return false;
            }
            return worn() ? !Wrightports.worn(level.getServer().getPlayerList().getPlayer(owner)).isEmpty() : WrightHomes.canLaunch(level, port);
        }

        /** What its wrights take turns at, see {@link PortalTrip#turn}. */
        public Object key(ServerLevel level, UUID owner) {
            return worn() ? owner : GlobalPos.of(level.dimension(), port);
        }
    }

    public record Way(End in, End out) {
        public boolean open(ServerLevel level, @Nullable UUID owner) {
            return in.open(level, owner) && out.open(level, owner);
        }

        /** Whether it is clearly quicker than to fly, from where the wright is now. */
        public boolean quicker(ServerLevel level, @Nullable UUID owner, Vec3 from, Vec3 to, int rotor) {
            Vec3 first = in.spot(level, owner);
            Vec3 second = out.spot(level, owner);
            return first != null && second != null && saves(from.distanceTo(to), from.distanceTo(first), second.distanceTo(to), rotor);
        }
    }

    /** The placed port in whose portal a wright at that spot is. */
    public static End under(Vec3 spot) {
        return new End(BlockPos.containing(spot.x, spot.y - BELOW + 0.5D, spot.z));
    }

    /** Whether it saves enough time to go so far to one port and so far from the other, in place of the straight way. */
    static boolean saves(double straight, double first, double last, int rotor) {
        int flies = PortalTrip.flown(straight, rotor);
        int crosses = PortalTrip.flown(first, rotor) + PortalTrip.CROSSES + PortalTrip.flown(last, rotor);
        return crosses + SAVES <= flies && crosses * 5 <= flies * 4;
    }

    /**
     * The two ports to go by, or null when it is better to fly. It looks only at the player's own ports that are loaded, which the
     * ledger knows, so it never searches the world.
     */
    @Nullable
    public static Way choose(ServerLevel level, @Nullable UUID owner, Vec3 from, Vec3 to, int rotor) {
        if (owner == null || !saves(from.distanceTo(to), 0.0D, 0.0D, rotor) || !Wormholes.ports(level, owner)
                || !level.isPositionEntityTicking(BlockPos.containing(from)) || !level.isPositionEntityTicking(BlockPos.containing(to))) {
            return null;
        }
        End in = null;
        End out = null;
        double first = Double.MAX_VALUE;
        double last = Double.MAX_VALUE;
        List<WrightportBlockEntity> placed = PortMoves.loaded(level, owner);
        for (int i = -1; i < placed.size(); i++) {
            End end = i < 0 ? WORN : new End(placed.get(i).getBlockPos().immutable());
            Vec3 spot = end.spot(level, owner);
            double here = spot == null ? Double.MAX_VALUE : spot.distanceTo(from);
            double there = spot == null ? Double.MAX_VALUE : spot.distanceTo(to);
            if (here >= first && there >= last || !end.open(level, owner)) {
                continue;
            }
            if (here < first) {
                first = here;
                in = end;
            }
            if (there < last) {
                last = there;
                out = end;
            }
        }
        // With the same port nearest to both, no two others are quicker than the straight way.
        return in != null && !in.equals(out) && saves(from.distanceTo(to), first, last, rotor) ? new Way(in, out) : null;
    }
}
