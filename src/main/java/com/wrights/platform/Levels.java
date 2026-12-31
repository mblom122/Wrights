package com.wrights.platform;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
//? if >=26.1 {
/*import net.minecraft.world.attribute.EnvironmentAttributes;
*///?}
import net.minecraft.world.level.Level;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public final class Levels {
    private Levels() {}

    //? if >=26.1 {
    /*public static int bottom(LevelHeightAccessor level) { return level.getMinY(); }
    public static int top(LevelHeightAccessor level) { return level.getMaxY() + 1; }

    public static void load(BlockEntity entity, CompoundTag saved, HolderLookup.Provider registries) {
        entity.loadWithComponents(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING, registries, saved));
    }

    public static void show(BlockEntity entity, CompoundTag sent, HolderLookup.Provider registries) {
        entity.handleUpdateTag(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING, registries, sent));
    }
    public static DustParticleOptions dust(float red, float green, float blue, float size) { return new DustParticleOptions(net.minecraft.util.ARGB.colorFromFloat(1, red, green, blue), size); }
    public static int signal(BlockState state, Level level, BlockPos pos) { return state.getAnalogOutputSignal(level, pos, net.minecraft.core.Direction.NORTH); }
    public static boolean fastLava(Level level) { return level.environmentAttributes().getDimensionValue(EnvironmentAttributes.FAST_LAVA); }
    public static long time(Level level) { return level.getDefaultClockTime(); }
    public static void setTime(ServerLevel level, long time) {
        level.dimensionType().defaultClock().ifPresent(clock -> level.clockManager().setTotalTicks(clock, time));
    }

    public static boolean isDay(Level level) { return level.isBrightOutside(); }
    *///?} else {
    /** The lowest height with blocks. */
    public static int bottom(LevelHeightAccessor level) { return level.getMinBuildHeight(); }
    /** The first height over the highest with blocks. */
    public static int top(LevelHeightAccessor level) { return level.getMaxBuildHeight(); }

    /** Reads a block's saved contents into it. */
    public static void load(BlockEntity entity, CompoundTag saved, HolderLookup.Provider registries) { entity.loadWithComponents(saved, registries); }
    /** Gives a block entity what the server would send of it. */
    public static void show(BlockEntity entity, CompoundTag sent, HolderLookup.Provider registries) { entity.handleUpdateTag(sent, registries); }

    /** What a comparator beside it reads. */
    public static int signal(BlockState state, Level level, BlockPos pos) { return state.getAnalogOutputSignal(level, pos); }
    /** Motes of that colour. */
    public static DustParticleOptions dust(float red, float green, float blue, float size) { return new DustParticleOptions(new org.joml.Vector3f(red, green, blue), size); }
    /** Whether lava flows as fast and as far as water, as in the Nether. */
    public static boolean fastLava(Level level) { return level.dimensionType().ultraWarm(); }
    /** Ticks of day and night since the world began. */
    public static long time(Level level) { return level.getDayTime(); }
    public static void setTime(ServerLevel level, long time) { level.setDayTime(time); }

    public static boolean isDay(Level level) { return level.isDay(); }
    //?}
}
