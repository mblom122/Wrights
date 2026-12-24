package com.wrights.job;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.capabilities.Capabilities;

import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.stacks.GenericStack;
import appeng.blockentity.crafting.PatternProviderBlockEntity;

/** A small AE2 network that can make things in a chest. Loaded only when AE2 is. */
public final class WrightsGameTestsAe2Network {
    private WrightsGameTestsAe2Network() {
    }

    /** Builds it with the controller at {@code pos}. What the machine should get lands in the chest two blocks above it. */
    static void build(GameTestHelper helper, BlockPos pos, ItemStack in, ItemStack out) {
        helper.assertTrue(build(helper.getLevel(), pos, in, out), "The AE2 network could not be built");
    }

    /** An access point with nothing at its plug, which is on the side it faces away from. */
    public static void accessPoint(net.minecraft.server.level.ServerLevel level, BlockPos pos) {
        WrightsGameTestsAssembler.place(level, pos, "ae2:wireless_access_point");
        level.setBlockAndUpdate(pos, level.getBlockState(pos).setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING, Direction.UP));
    }

    public static boolean build(net.minecraft.server.level.ServerLevel level, BlockPos pos, ItemStack in, ItemStack out) {
        return build(level, pos, java.util.Map.of(out, List.of(in)));
    }

    /** With a pattern for each of the keys. */
    static boolean build(net.minecraft.server.level.ServerLevel level, BlockPos pos, java.util.Map<ItemStack, List<ItemStack>> patterns) {
        WrightsGameTestsAssembler.place(level, pos, "ae2:controller");
        WrightsGameTestsAssembler.place(level, pos.south(), "ae2:creative_energy_cell");
        WrightsGameTestsAssembler.place(level, pos.east(), "ae2:drive");
        WrightsGameTestsAssembler.place(level, pos.west(), "ae2:1k_crafting_storage");
        WrightsGameTestsAssembler.place(level, pos.above(), "ae2:pattern_provider");
        WrightsGameTestsAssembler.place(level, pos.above(2), "minecraft:chest");
        var drive = level.getCapability(Capabilities.ItemHandler.BLOCK, pos.east(), Direction.UP);
        boolean cell = drive.insertItem(0, new ItemStack(WrightsGameTestsAssembler.item("ae2:item_storage_cell_1k")), false).isEmpty();
        var provider = (PatternProviderBlockEntity) level.getBlockEntity(pos.above());
        for (var each : patterns.entrySet()) {
            ItemStack pattern = PatternDetailsHelper.encodeProcessingPattern(each.getValue().stream().map(GenericStack::fromItemStack).toList(), List.of(GenericStack.fromItemStack(each.getKey())));
            cell &= provider.getLogic().getPatternInv().addItems(pattern).isEmpty();
        }
        provider.getLogic().updatePatterns();
        return cell;
    }
}
