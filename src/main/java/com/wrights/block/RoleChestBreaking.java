package com.wrights.block;

import com.wrights.WrightsMod;
import com.wrights.platform.Players;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.BlockEvent;

/**
 * A Wrights chest that holds more than one item can carry is not broken: the player is told to take something out
 * first. Almost no chest is that heavy; see {@link com.wrights.item.RoleChestItem#MAX_SIZE}.
 */
@EventBusSubscriber(modid = WrightsMod.MOD_ID)
public final class RoleChestBreaking {
    private RoleChestBreaking() {
    }

    @SubscribeEvent
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (event.getLevel() instanceof ServerLevel level && event.getState().getBlock() instanceof RoleChestBlock && RoleChestBlock.tooMuch(level, event.getPos())) {
            event.setCanceled(true);
            Players.tell(event.getPlayer(), Component.translatable("block.wrights.role_chest.too_much"), true);
        }
    }
}
