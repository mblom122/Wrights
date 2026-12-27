package com.wrights.drone;

import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import com.wrights.WrightsConfig;
import com.wrights.research.Research;
import com.wrights.research.ResearchNode;

/**
 * Who may travel by wormhole. Without research every wright flies the whole way. The Wormhole research lets all wrights go from one
 * wrightport to another, placed or worn ({@link PortHops}), and nowhere else. The Apex Wormhole research lets an Apex travel by
 * portal everywhere: from its port to its work, home, and between any two places.
 */
public final class Wormholes {
    private Wormholes() {
    }

    /** Whether the wrights of that player go from one of their ports to another by portal. */
    public static boolean ports(ServerLevel level, @Nullable UUID owner) {
        return has(level, owner, ResearchNode.WORMHOLE);
    }

    /** Whether a wright with those parts opens portals wherever it is, at its work too. Only a whole Apex can. */
    public static boolean slips(ServerLevel level, @Nullable UUID owner, Loadout parts) {
        return parts.chassis() >= WrightTier.APEX && parts.rotor() >= WrightTier.APEX && parts.fabricator() >= WrightTier.APEX && parts.core() >= WrightTier.APEX
                && has(level, owner, ResearchNode.APEX_WORMHOLE);
    }

    /** Whether a way of that length is long enough for a wormhole of its own. A shorter one is flown as fast. */
    public static boolean far(double blocks) {
        return blocks > WrightsConfig.apexWormholeBlocks();
    }

    private static boolean has(ServerLevel level, @Nullable UUID owner, ResearchNode node) {
        ServerPlayer player = owner == null ? null : level.getServer().getPlayerList().getPlayer(owner);
        // Asked of the player when there is one, so that creative mode counts as everywhere else.
        return player != null ? Research.has(player, node) : Research.has(level.getServer(), owner, node);
    }

    /**
     * Where an Apex comes out on its way to that spot: in a free block beside it, first on the side it comes from. The last block
     * it flies.
     *
     * @return null when there is no free block beside it
     */
    @Nullable
    public static Vec3 beside(ServerLevel level, Vec3 from, Vec3 to) {
        Vec3 way = from.subtract(to);
        boolean alongX = Math.abs(way.x) >= Math.abs(way.z);
        Vec3 near = alongX ? new Vec3(way.x < 0.0D ? -1.0D : 1.0D, 0.0D, 0.0D) : new Vec3(0.0D, 0.0D, way.z < 0.0D ? -1.0D : 1.0D);
        Vec3 side = alongX ? new Vec3(0.0D, 0.0D, way.z < 0.0D ? -1.0D : 1.0D) : new Vec3(way.x < 0.0D ? -1.0D : 1.0D, 0.0D, 0.0D);
        for (Vec3 step : new Vec3[] {near, side, side.reverse(), near.reverse(), new Vec3(0.0D, 1.0D, 0.0D), new Vec3(0.0D, -1.0D, 0.0D)}) {
            Vec3 at = to.add(step);
            if (free(level, at) && free(level, at.add(0.0D, PortalTrip.SLIP_Y, 0.0D))) {
                return at;
            }
        }
        return null;
    }

    private static boolean free(ServerLevel level, Vec3 at) {
        BlockPos pos = BlockPos.containing(at);
        return level.isPositionEntityTicking(pos) && level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
    }
}
