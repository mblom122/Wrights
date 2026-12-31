package com.wrights.platform;

import net.minecraft.world.level.block.Block;
//? if >=26.1 {
/*import net.minecraft.world.level.block.VegetationBlock;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
*///?} else {
import net.minecraft.world.level.block.BushBlock;
//?}
import net.minecraft.world.level.block.state.properties.IntegerProperty;

import java.util.List;

/** What the game calls its blocks, and what only newer blocks have. */
public final class BlockKinds {
    private BlockKinds() {}

    //? if >=26.1 {
    /*public static final List<IntegerProperty> NEWER_AMOUNTS = List.of(BlockStateProperties.SEGMENT_AMOUNT);
    public static final List<IntegerProperty> NEWER_CONTENTS = List.of(BlockStateProperties.DRIED_GHAST_HYDRATION_LEVELS);

    public static boolean plant(Block block) { return block instanceof VegetationBlock; }
    *///?} else {
    /** Of blocks this version does not have: each is one more of the same item in the same block. */
    public static final List<IntegerProperty> NEWER_AMOUNTS = List.of();
    /** Of blocks this version does not have: what a player waited for, and the block's item does not pay for. */
    public static final List<IntegerProperty> NEWER_CONTENTS = List.of();

    /** Flowers, crops, saplings and the like, which stand on the ground. */
    public static boolean plant(Block block) { return block instanceof BushBlock; }
    //?}
}
