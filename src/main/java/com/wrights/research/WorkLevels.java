package com.wrights.research;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.function.ToIntFunction;

import javax.annotation.Nullable;

import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.player.Player;

import com.wrights.drone.WrightTier;

/** How many blocks a wright of each tier does at a time, by what its owner has researched. Wrights that are already built follow along. */
public final class WorkLevels {
    /** Basic to Apex: the project whose levels each add a step of {@link WrightTier#actions}. */
    private static final List<ResearchNode> NODES = Arrays.asList(null, ResearchNode.WORK_SCOUT, ResearchNode.WORK_RANGER, ResearchNode.WORK_VECTOR,
            ResearchNode.WORK_TEMPEST, ResearchNode.WORK_APEX);

    private WorkLevels() {
    }

    /** The project of that tier, or null for a Basic wright. */
    @Nullable
    public static ResearchNode of(int tier) {
        return NODES.get(WrightTier.clamp(tier));
    }

    /** Blocks at a time for the wrights of this player, on the server and on the client. */
    public static int atOnce(@Nullable Player player, int tier) {
        return atOnce(tier, node -> Research.level(player, node));
    }

    /** The same for a player who may be offline. */
    public static int atOnce(MinecraftServer server, UUID owner, int tier) {
        return atOnce(tier, node -> Research.level(server, owner, node));
    }

    /** The same where no player is at hand, as in a tooltip. */
    public static int known(int tier) {
        return atOnce(tier, Research.known()::level);
    }

    /** The same with the levels that {@code level} says projects have. */
    public static int atOnce(int tier, ToIntFunction<ResearchNode> level) {
        ResearchNode node = of(tier);
        return WrightTier.actions(tier, node == null ? 0 : level.applyAsInt(node));
    }
}
