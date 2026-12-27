package com.wrights.research;

import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.player.Player;

import com.wrights.drone.WrightTier;

/** How many blocks a wright of each tier does at a time, by what its owner has researched. Wrights that are already built follow along. */
public final class WorkLevels {
    /** Basic to Apex: the projects that each add a step of {@link WrightTier#actions}. */
    private static final List<List<ResearchNode>> STEPS = List.of(
            List.of(),
            List.of(ResearchNode.WORK_SCOUT_1),
            List.of(ResearchNode.WORK_RANGER_1, ResearchNode.WORK_RANGER_2),
            List.of(ResearchNode.WORK_VECTOR_1, ResearchNode.WORK_VECTOR_2),
            List.of(ResearchNode.WORK_TEMPEST_1, ResearchNode.WORK_TEMPEST_2),
            List.of(ResearchNode.WORK_APEX_1, ResearchNode.WORK_APEX_2, ResearchNode.WORK_APEX_3));

    private WorkLevels() {
    }

    /** The projects of that tier, in their order. */
    public static List<ResearchNode> of(int tier) {
        return STEPS.get(WrightTier.clamp(tier));
    }

    /** Blocks at a time for the wrights of this player, on the server and on the client. */
    public static int atOnce(@Nullable Player player, int tier) {
        return atOnce(tier, node -> Research.has(player, node));
    }

    /** The same for a player who may be offline. */
    public static int atOnce(MinecraftServer server, UUID owner, int tier) {
        return atOnce(tier, node -> Research.has(server, owner, node));
    }

    /** The same where no player is at hand, as in a tooltip. */
    public static int known(int tier) {
        return atOnce(tier, Research::knownToClient);
    }

    /** The same with the projects that {@code has} says are done. */
    public static int atOnce(int tier, Predicate<ResearchNode> has) {
        int level = 0;
        for (ResearchNode node : of(tier)) {
            if (!has.test(node)) {
                break;
            }
            level++;
        }
        return WrightTier.actions(tier, level);
    }
}
