//? if <26.1 {
package com.wrights.compat.rs;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;

import com.refinedmods.refinedstorage.api.autocrafting.task.ExternalPatternSink.Result;
import com.refinedmods.refinedstorage.api.core.Action;
import com.refinedmods.refinedstorage.api.resource.ResourceAmount;
import com.refinedmods.refinedstorage.common.api.RefinedStorageApi;
import com.refinedmods.refinedstorage.common.api.autocrafting.PlatformPatternProviderExternalPatternSink;
import com.refinedmods.refinedstorage.common.support.resource.ItemResource;

import com.wrights.block.AdvancedAssemblerBlockEntity;

/**
 * Lets an Autocrafter that faces an Advanced Assembler start work there. Each delivery becomes an order of its own. The
 * Autocrafter gives the same delivery to every sink it finds, so the assembler has no item slots on the side of one: see
 * {@link com.wrights.block.AdvancedAssemblerBlock#pipes}.
 */
public record RsAssemblerSink(ServerLevel level, BlockPos pos) implements PlatformPatternProviderExternalPatternSink {
    public static void register() {
        RefinedStorageApi.INSTANCE.addPatternProviderExternalPatternSinkFactory((level, pos, side) -> new RsAssemblerSink(level, pos));
    }

    @Nullable
    private AdvancedAssemblerBlockEntity assembler() {
        return level.isLoaded(pos) && level.getBlockEntity(pos) instanceof AdvancedAssemblerBlockEntity it ? it : null;
    }

    @Override
    public Result accept(Collection<ResourceAmount> resources, Action action) {
        AdvancedAssemblerBlockEntity assembler = assembler();
        if (assembler == null) {
            return Result.SKIPPED;
        }
        Map<Item, Integer> brought = new HashMap<>();
        for (ResourceAmount each : resources) {
            if (!(each.resource() instanceof ItemResource item) || !item.components().isEmpty()) {
                return Result.REJECTED;
            }
            brought.merge(item.item(), (int) Math.min(each.amount(), 9999L), Integer::sum);
        }
        return assembler.bring(brought, makes -> true, action == Action.SIMULATE) ? Result.ACCEPTED : Result.REJECTED;
    }

    @Override
    public boolean isEmpty() {
        AdvancedAssemblerBlockEntity assembler = assembler();
        return assembler == null || assembler.done().isEmpty() && assembler.job() == null && assembler.orders().isEmpty();
    }
}
//?}
