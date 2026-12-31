package com.wrights.platform;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;

public final class Registering {
    private Registering() {}

    //? if >=26.1 {
    /*public static <T extends BlockEntity> BlockEntityType<T> blockEntity(BlockEntityType.BlockEntitySupplier<T> maker, Block... blocks) {
        return new BlockEntityType<>(maker, blocks);
    }
    *///?} else {
    /** What the given blocks remember. */
    public static <T extends BlockEntity> BlockEntityType<T> blockEntity(BlockEntityType.BlockEntitySupplier<T> maker, Block... blocks) {
        return BlockEntityType.Builder.of(maker, blocks).build(null);
    }
    //?}
}
