package com.wrights.job;

import com.wrights.WrightsMod;
import com.wrights.schematic.SchematicLibrary;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.level.BlockEvent;

/** Undo belongs to the original placement, even if the replacement looks identical. */
@EventBusSubscriber(modid = WrightsMod.MOD_ID)
public final class UndoPlacements {
    private UndoPlacements() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void placed(BlockEvent.EntityPlaceEvent event) {
        if (event.isCanceled() || !(event.getLevel() instanceof ServerLevel level)
                || !(event.getEntity() instanceof ServerPlayer)) return;
        if (event instanceof BlockEvent.EntityMultiPlaceEvent multi) {
            for (var snapshot : multi.getReplacedBlockSnapshots()) forget(level, snapshot);
        } else {
            forget(level, event.getBlockSnapshot());
        }
    }

    private static void forget(ServerLevel level, BlockSnapshot snapshot) {
        // Preserve stacked Swap undos. A swap over a solid block can put that block back.
        if (!snapshot.getState().canBeReplaced()) return;
        var pos = snapshot.getPos();
        var library = SchematicLibrary.get(level.getServer());
        for (var job : library.jobs()) {
            if (!job.hasRefunds() || !job.dimension().equals(level.dimension()) || !job.contains(pos)) continue;
            var min = job.min();
            if (job.isSettled((short) (pos.getX() - min.getX()), (short) (pos.getY() - min.getY()),
                    (short) (pos.getZ() - min.getZ())) && job.forgetPlaced(pos)) {
                library.setDirty();
            }
        }
    }
}
