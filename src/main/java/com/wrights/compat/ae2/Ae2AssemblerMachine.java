package com.wrights.compat.ae2;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.core.Direction;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;

import appeng.api.AECapabilities;
import appeng.api.crafting.IPatternDetails;
import appeng.api.implementations.blockentities.ICraftingMachine;
import appeng.api.implementations.blockentities.PatternContainerGroup;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.KeyCounter;

import com.wrights.block.AdvancedAssemblerBlockEntity;
import com.wrights.block.ModBlockEntities;
import com.wrights.block.ModBlocks;

/** Lets a pattern provider beside an Advanced Assembler start work there. Each pattern becomes an order of its own. */
public record Ae2AssemblerMachine(AdvancedAssemblerBlockEntity assembler) implements ICraftingMachine {
    public static void register(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(AECapabilities.CRAFTING_MACHINE, ModBlockEntities.ADVANCED_ASSEMBLER.get(), (assembler, side) -> new Ae2AssemblerMachine(assembler));
    }

    @Override
    public PatternContainerGroup getCraftingMachineInfo() {
        return new PatternContainerGroup(AEItemKey.of(ModBlocks.ADVANCED_ASSEMBLER_ITEM.get()), ModBlocks.ADVANCED_ASSEMBLER.get().getName(), List.of());
    }

    /** Always, also when it is busy: the provider then waits, and does not put the ingredients in by the slot. */
    @Override
    public boolean acceptsPlans() {
        return true;
    }

    @Override
    public boolean pushPattern(IPatternDetails pattern, KeyCounter[] inputs, Direction side) {
        Map<Item, Integer> brought = new HashMap<>();
        for (KeyCounter input : inputs) {
            for (var each : input) {
                if (each.getLongValue() == 0) {
                    continue;
                }
                if (!(each.getKey() instanceof AEItemKey key) || !key.equals(AEItemKey.of(key.getItem()))) {
                    return false;
                }
                brought.merge(key.getItem(), (int) Math.min(each.getLongValue(), 9999L), Integer::sum);
            }
        }
        // One that promises something else would have the network wait for it for ever.
        var out = pattern.getOutputs();
        return out.size() == 1 && out.getFirst().what() instanceof AEItemKey made
                && assembler.bring(brought, makes -> made.matches(makes) && out.getFirst().amount() == makes.getCount(), false);
    }
}
