package com.wrights.util;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

import com.wrights.platform.BlockKinds;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.AbstractCauldronBlock;
import net.minecraft.world.level.block.BambooStalkBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.GrowingPlantHeadBlock;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

/**
 * How many of {@link BlockFilters#payment} a block costs, and what it is placed as when it is paid for.
 * Without this a double slab costs one slab and gives two when it is broken.
 */
public final class BlockCost {
    /** Each of these is one more of the same item in the same block. */
    private static final List<IntegerProperty> AMOUNTS = with(BlockKinds.NEWER_AMOUNTS, BlockStateProperties.CANDLES, BlockStateProperties.PICKLES,
            BlockStateProperties.EGGS, BlockStateProperties.FLOWER_AMOUNT, BlockStateProperties.LAYERS);
    /** What a player filled in or waited for. The block's item does not pay for it. */
    private static final List<IntegerProperty> CONTENTS = with(BlockKinds.NEWER_CONTENTS, BlockStateProperties.RESPAWN_ANCHOR_CHARGES, BlockStateProperties.LEVEL_HONEY);
    /** A drop can depend on luck. The least of these tries is what is always in the block. */
    private static final int TRIES = 6;

    /** What blocks of other mods drop, by the loot tables they were read from. */
    private static Object tables;
    private static final Map<BlockState, Integer> DROPS = new ConcurrentHashMap<>();

    private BlockCost() {
    }

    private static List<IntegerProperty> with(List<IntegerProperty> newer, IntegerProperty... all) {
        return Stream.concat(Stream.of(all), newer.stream()).toList();
    }

    /** At least one. */
    public static int count(BlockState state) {
        if (state == null) {
            return 1;
        }
        int count = 1;
        if (state.hasProperty(BlockStateProperties.SLAB_TYPE) && state.getValue(BlockStateProperties.SLAB_TYPE) == SlabType.DOUBLE) {
            count = 2;
        }
        for (IntegerProperty amount : AMOUNTS) {
            if (state.hasProperty(amount)) {
                count = Math.max(count, state.getValue(amount));
            }
        }
        if (state.getBlock() instanceof MultifaceBlock) {
            count = Math.max(count, MultifaceBlock.availableFaces(state).size());
        }
        return Math.max(count, ofOtherMod(state));
    }

    /** The items this block costs beyond the first one. */
    public static List<Item> more(BlockState state) {
        Item item = BlockFilters.payment(state);
        int count = item == null ? 1 : count(state);
        return count <= 1 ? List.of() : Collections.nCopies(count - 1, item);
    }

    /** The block a paid job places: crops are planted, and cauldrons, composters, anchors and hives are empty. */
    public static BlockState placed(BlockState state) {
        if (state.getBlock() instanceof AbstractCauldronBlock && state.getBlock() != Blocks.CAULDRON
                && state.getBlock().asItem() == Blocks.CAULDRON.asItem()) {
            return Blocks.CAULDRON.defaultBlockState();
        }
        BlockState placed = harvested(state);
        for (IntegerProperty content : CONTENTS) {
            placed = least(placed, content);
        }
        return placed;
    }

    /** The block as it comes back after it was taken down and gave what it had: a crop is young again and a composter is empty. */
    public static BlockState harvested(BlockState state) {
        if (state.hasProperty(BlockStateProperties.LEVEL_COMPOSTER)) {
            return least(state, BlockStateProperties.LEVEL_COMPOSTER);
        }
        Block block = state.getBlock();
        if (!(BlockKinds.plant(block) || block instanceof BonemealableBlock) || block instanceof GrowingPlantHeadBlock || block instanceof BambooStalkBlock) {
            return state;
        }
        for (Property<?> property : state.getProperties()) {
            if (property instanceof IntegerProperty age && age.getName().equals("age")) {
                return least(state, age);
            }
        }
        return state;
    }

    private static BlockState least(BlockState state, IntegerProperty property) {
        return state.hasProperty(property) ? state.setValue(property, Collections.min(property.getPossibleValues())) : state;
    }

    /** Other mods have their own ways to put several in one block. What it always drops of its own item says how many. */
    private static int ofOtherMod(BlockState state) {
        if (BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace().equals("minecraft")) {
            return 1;
        }
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null || !server.isSameThread()) {
            return 1;
        }
        Object now = server.reloadableRegistries();
        if (tables != now) {
            tables = now;
            DROPS.clear();
        }
        Integer known = DROPS.get(state);
        if (known == null) {
            known = drops(server, state);
            DROPS.put(state, known);
        }
        return known;
    }

    private static int drops(MinecraftServer server, BlockState state) {
        Item item = state.getBlock().asItem();
        int least = Integer.MAX_VALUE;
        try {
            for (int i = 0; i < TRIES && least > 1; i++) {
                int count = 0;
                for (ItemStack drop : Block.getDrops(state, server.overworld(), BlockPos.ZERO, null, null, ItemStack.EMPTY)) {
                    count += drop.is(item) ? drop.getCount() : 0;
                }
                least = Math.min(least, count);
            }
        } catch (RuntimeException | LinkageError ex) {
            // Its drops need more than the block itself.
            return 1;
        }
        return Math.clamp(least, 1, Item.ABSOLUTE_MAX_STACK_SIZE);
    }
}
