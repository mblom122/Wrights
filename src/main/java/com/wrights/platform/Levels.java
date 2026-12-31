package com.wrights.platform;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.Level;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.block.entity.BlockEntity;

public final class Levels {
    private Levels() {}

    //? if >=26.1 {
    /*public static int bottom(LevelHeightAccessor level) { return level.getMinY(); }
    public static int top(LevelHeightAccessor level) { return level.getMaxY() + 1; }

    public static void load(BlockEntity entity, CompoundTag saved, HolderLookup.Provider registries) {
        entity.loadWithComponents(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING, registries, saved));
    }

    public static RecipeManager recipes(ServerLevel level) { return level.recipeAccess(); }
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

    public static RecipeManager recipes(Level level) { return level.getRecipeManager(); }
    /** Ticks of day and night since the world began. */
    public static long time(Level level) { return level.getDayTime(); }
    public static void setTime(ServerLevel level, long time) { level.setDayTime(time); }

    public static boolean isDay(Level level) { return level.isDay(); }
    //?}
}
