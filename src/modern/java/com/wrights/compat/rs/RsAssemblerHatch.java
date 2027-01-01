package com.wrights.compat.rs;

import com.wrights.WrightsMod;
import com.wrights.block.AdvancedAssemblerBlock;
import com.wrights.block.AdvancedAssemblerBlockEntity;
import com.wrights.block.ModBlockEntities;
import com.wrights.drone.AssemblyQueue;
import com.wrights.item.ModItems;
import com.wrights.recipe.AssemblerRecipe;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.TransferPreconditions;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.SnapshotJournal;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Lets an Autocrafter that faces an Advanced Assembler start work there. Refined Storage puts one delivery in, item by item,
 * in one transfer, and here it is gathered and becomes an order of its own when the transfer is done. Only the side of an
 * Autocrafter has this, where there are no item slots: see {@link AdvancedAssemblerBlock#pipes}.
 */
@EventBusSubscriber(modid = WrightsMod.MOD_ID)
public final class RsAssemblerHatch extends SnapshotJournal<Map<Item, Integer>> implements ResourceHandler<ItemResource> {
    private final AdvancedAssemblerBlockEntity assembler;
    private Map<Item, Integer> brought = Map.of();

    private RsAssemblerHatch(AdvancedAssemblerBlockEntity assembler) {
        this.assembler = assembler;
    }

    @SubscribeEvent
    static void onCapabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.Item.BLOCK, ModBlockEntities.ADVANCED_ASSEMBLER.get(),
                (assembler, side) -> side != null && AdvancedAssemblerBlock.pipes(assembler, side) == null ? new RsAssemblerHatch(assembler) : null);
    }

    /** All of it or nothing. Which item is the last is not known here, so what is there has to be a part of something that can be made. */
    @Override
    public int insert(int index, ItemResource resource, int amount, TransactionContext transaction) {
        TransferPreconditions.checkNonEmptyNonNegative(resource, amount);
        if (amount == 0 || !resource.isComponentsPatchEmpty() || assembler.isRemoved()) {
            return 0;
        }
        Map<Item, Integer> with = new HashMap<>(brought);
        with.merge(resource.getItem(), amount, Integer::sum);
        if (AssemblerRecipe.all(assembler.getLevel()).stream().noneMatch(each -> holds(each.needs(), with) && assembler.bring(each.needs(), makes -> true, true))) {
            return 0;
        }
        updateSnapshots(transaction);
        brought = Map.copyOf(with);
        return amount;
    }

    private static boolean holds(Map<Item, Integer> needs, Map<Item, Integer> part) {
        return part.entrySet().stream().allMatch(each -> needs.getOrDefault(each.getKey(), 0) >= each.getValue());
    }

    /** A pattern that lacks something of the recipe makes no order. What it brought is laid out for the network again. */
    @Override
    protected void onRootCommit(Map<Item, Integer> before) {
        Map<Item, Integer> all = brought;
        brought = Map.of();
        if (!all.isEmpty() && !assembler.bring(all, makes -> true, false)) {
            assembler.handBack(all);
        }
    }

    @Override
    protected Map<Item, Integer> createSnapshot() {
        return brought;
    }

    @Override
    protected void revertToSnapshot(Map<Item, Integer> snapshot) {
        brought = snapshot;
    }

    @Override
    public int size() {
        return 1;
    }

    /** What is under way or lies finished, so that an Autocrafter that waits for an empty machine does. */
    @Override
    public ItemResource getResource(int index) {
        List<ItemStack> done = assembler.done();
        if (!done.isEmpty()) {
            return ItemResource.of(done.getFirst());
        }
        AssemblyQueue.Order next = assembler.job() != null ? assembler.job() : assembler.orders().isEmpty() ? null : assembler.orders().getFirst();
        return next == null ? ItemResource.EMPTY : next.component() == null ? ItemResource.of(ModItems.WRIGHT.get()) : ItemResource.of(next.component().makes());
    }

    @Override
    public long getAmountAsLong(int index) {
        return getResource(index).isEmpty() ? 0 : 1;
    }

    @Override
    public long getCapacityAsLong(int index, ItemResource resource) {
        return Item.ABSOLUTE_MAX_STACK_SIZE;
    }

    @Override
    public boolean isValid(int index, ItemResource resource) {
        return resource.isComponentsPatchEmpty();
    }

    @Override
    public int extract(int index, ItemResource resource, int amount, TransactionContext transaction) {
        return 0;
    }
}
