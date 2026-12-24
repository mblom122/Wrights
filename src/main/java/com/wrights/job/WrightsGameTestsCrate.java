package com.wrights.job;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.items.ItemStackHandler;

import com.wrights.WrightsMod;

/**
 * A storage block as other mods make them: no vanilla container, only the item capability.
 * Test builds give reinforced deepslate that capability where a test has placed a crate.
 * This class is left out of the released jar, so the game itself is never changed.
 */
@EventBusSubscriber(modid = WrightsMod.MOD_ID)
public final class WrightsGameTestsCrate {
    private static final Map<GlobalPos, ItemStackHandler> CRATES = new ConcurrentHashMap<>();

    private WrightsGameTestsCrate() {
    }

    @SubscribeEvent
    public static void register(RegisterCapabilitiesEvent event) {
        event.registerBlock(
                Capabilities.ItemHandler.BLOCK,
                (level, pos, state, entity, side) -> level instanceof ServerLevel server
                        ? CRATES.get(GlobalPos.of(server.dimension(), pos)) : null,
                Blocks.REINFORCED_DEEPSLATE);
    }

    static ItemStackHandler place(ServerLevel level, BlockPos pos, int slots) {
        return place(level, pos, slots, 64);
    }

    /** A crate whose slots hold no more than {@code limit} of anything, as some mods' storage does. */
    static ItemStackHandler place(ServerLevel level, BlockPos pos, int slots, int limit) {
        ItemStackHandler items = new ItemStackHandler(slots) {
            @Override
            public int getSlotLimit(int slot) {
                return limit;
            }
        };
        CRATES.put(GlobalPos.of(level.dimension(), pos.immutable()), items);
        level.setBlockAndUpdate(pos, Blocks.REINFORCED_DEEPSLATE.defaultBlockState());
        level.invalidateCapabilities(pos);
        return items;
    }
}
