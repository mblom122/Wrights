package com.wrights.job;

import com.wrights.platform.Stacks;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

import com.refinedmods.refinedstorage.api.resource.ResourceAmount;
import com.refinedmods.refinedstorage.common.autocrafting.PatternState;
import com.refinedmods.refinedstorage.common.autocrafting.ProcessingPatternState;
import com.refinedmods.refinedstorage.common.autocrafting.patterngrid.PatternType;
import com.refinedmods.refinedstorage.common.content.DataComponents;
import com.refinedmods.refinedstorage.common.support.resource.ItemResource;

/** A small Refined Storage network that can make things in a chest. Loaded only when that mod is. */
final class WrightsGameTestsRsNetwork {
    private WrightsGameTestsRsNetwork() {
    }

    /** Builds it with the controller at {@code pos}. What the machine should get lands in the chest two blocks above it. */
    static void build(GameTestHelper helper, BlockPos pos, ItemStack in, ItemStack out) {
        build(helper, pos, java.util.Map.of(out, List.of(in)));
    }

    /** With a pattern for each of the keys. */
    static void build(GameTestHelper helper, BlockPos pos, java.util.Map<ItemStack, List<ItemStack>> made) {
        var level = helper.getLevel();
        WrightsGameTestsAssembler.place(helper, pos, "refinedstorage:creative_controller");
        WrightsGameTestsAssembler.place(helper, pos.south(), "refinedstorage:1k_storage_block");
        WrightsGameTestsAssembler.place(helper, pos.above(2), "minecraft:chest");
        WrightsGameTestsAssembler.place(helper, pos.above(), "refinedstorage:autocrafter");
        BlockState state = level.getBlockState(pos.above());
        for (Property<?> property : state.getProperties()) {
            if (property.getName().equals("direction")) {
                state = turned(state, property, Direction.UP);
            }
        }
        level.setBlockAndUpdate(pos.above(), state);
        // On 1.21.1 its pattern slots are not open to others, so the pattern goes in as if it was loaded.
        var crafter = level.getBlockEntity(pos.above());
        CompoundTag tag = crafter.saveWithFullMetadata(level.registryAccess());
        CompoundTag patterns = new CompoundTag();
        made.forEach((out, in) -> {
            ItemStack pattern = new ItemStack(WrightsGameTestsAssembler.item("refinedstorage:pattern"));
            pattern.set(DataComponents.INSTANCE.getPatternState(), new PatternState(UUID.randomUUID(), PatternType.PROCESSING));
            pattern.set(DataComponents.INSTANCE.getProcessingPatternState(), new ProcessingPatternState(
                    in.stream().map(each -> Optional.of(new ProcessingPatternState.ProcessingIngredient(amount(each), List.of()))).toList(), List.of(Optional.of(amount(out)))));
            patterns.put("i" + patterns.size(), Stacks.save(pattern, level.registryAccess()));
        });
        //? if >=26.1 {
        /*var slots = ((com.refinedmods.refinedstorage.common.autocrafting.autocrafter.AutocrafterBlockEntity) crafter).getPatternContainer();
        patterns.forEach((key, each) -> slots.setItem(Integer.parseInt(key.substring(1)), Stacks.parseOptional(level.registryAccess(), (CompoundTag) each)));
        *///?} else {
        tag.put("patterns", patterns);
        level.removeBlockEntity(pos.above());
        var loaded = net.minecraft.world.level.block.entity.BlockEntity.loadStatic(pos.above(), state, tag, level.registryAccess());
        level.setBlockEntity(loaded);
        //?}
    }

    @SuppressWarnings("unchecked")
    private static <T extends Comparable<T>> BlockState turned(BlockState state, Property<T> property, Object value) {
        return state.setValue(property, (T) value);
    }

    private static ResourceAmount amount(ItemStack stack) {
        return new ResourceAmount(ItemResource.ofItemStack(stack), stack.getCount());
    }
}
