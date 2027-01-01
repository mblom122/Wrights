package com.wrights.blueprint;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

import com.wrights.WrightsMod;

/**
 * What falls off a block while it is taken, told apart from what lay there. From 26.1 the game does not show what lies in a
 * chunk that was only just loaded, so each item is also noted as it comes. Made before the block goes, and {@link #take} ends it.
 */
@EventBusSubscriber(modid = WrightsMod.MOD_ID)
public final class FallenItems {
    /** The one that notes what comes now. Only the server's own thread takes blocks. */
    @Nullable
    private static FallenItems current;

    private final ServerLevel level;
    private final AABB around;
    private final Set<UUID> lay = new HashSet<>();
    private final List<ItemEntity> came = new ArrayList<>();
    /** The one this began within, if another mod takes a block because we do. */
    @Nullable
    private final FallenItems outer;

    private FallenItems(ServerLevel level, BlockPos pos) {
        this.level = level;
        around = new AABB(pos).inflate(1.0D);
        here().forEach(item -> lay.add(item.getUUID()));
        outer = current;
    }

    public static FallenItems watch(ServerLevel level, BlockPos pos) {
        current = new FallenItems(level, pos);
        return current;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onJoin(EntityJoinLevelEvent event) {
        FallenItems watching = current;
        if (watching != null && event.getLevel() == watching.level && event.getEntity() instanceof ItemEntity item && watching.around.intersects(item.getBoundingBox())) {
            watching.came.add(item);
        }
    }

    private List<ItemEntity> here() {
        return level.getEntitiesOfClass(ItemEntity.class, around);
    }

    /** Picks up what fell, merged by item. Where it goes is up to the caller. */
    public List<ItemStack> take() {
        return take(item -> true);
    }

    /** Only those, and the others stay. */
    public List<ItemStack> take(Predicate<ItemEntity> which) {
        if (current == this) {
            current = outer;
        }
        Set<ItemEntity> all = new java.util.LinkedHashSet<>(came);
        all.addAll(here());
        came.clear();
        List<ItemStack> taken = new ArrayList<>();
        for (ItemEntity item : all) {
            if (!item.isAlive() || lay.contains(item.getUUID()) || !which.test(item)) {
                continue;
            }
            ItemStack stack = item.getItem().copy();
            item.discard();
            if (!stack.isEmpty()) {
                MirrorLaunch.mergeClaim(taken, stack);
            }
        }
        return taken;
    }
}
