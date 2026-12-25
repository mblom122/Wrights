package com.wrights.ore;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.BlockDropsEvent;

import com.wrights.WrightsMod;
import com.wrights.job.BuildJob;

/**
 * Ore gives {@linkplain ExperienceOrb orbs}. A standing order mines by itself for hours, often far under the ground. Orbs that
 * nobody is near to pick up would lie there by the thousand and only cost the server time, so they do not fall.
 */
@EventBusSubscriber(modid = WrightsMod.MOD_ID)
public final class OreOrbs {
    /** An orb flies to a player who is this close, and to nobody further away. */
    private static final double NEAR = 8;
    private static boolean none;

    private OreOrbs() {
    }

    /** Runs {@code digging} for a block of that job. */
    public static <T> T dig(ServerLevel level, BuildJob job, BlockPos pos, java.util.function.Supplier<T> digging) {
        none = OreOrders.started(level.getServer(), job.id()) && !someoneNear(level, pos);
        try {
            return digging.get();
        } finally {
            none = false;
        }
    }

    private static boolean someoneNear(ServerLevel level, BlockPos pos) {
        for (Player player : level.players()) {
            if (pos.closerToCenterThan(player.position(), NEAR)) {
                return true;
            }
        }
        return false;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDrops(BlockDropsEvent event) {
        if (none) {
            event.setDroppedExperience(0);
        }
    }
}
