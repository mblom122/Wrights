package com.wrights.client;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.Tags;

import com.wrights.network.BlueprintPayloads;

/**
 * The ores the last scan pulse found, as the client shows them. A temporary map: the marks time
 * out, and each one goes when its block is no longer an ore.
 */
public final class OreMap {
    /** One marked ore. {@code reach} is how far it is from where the pulse started. */
    public record Mark(BlockPos pos, int color, double reach) {
    }

    /** Blocks per second the pulse travels outward, so the marks appear as a wave. */
    private static final double WAVE_SPEED = 28.0D;
    private static final int PRUNE_EVERY = 10;

    private static List<Mark> marks = List.of();
    private static String dimension = "";
    private static long expires;
    private static long startedMs;
    private static int pruneIn;

    private OreMap() {
    }

    public static void apply(BlueprintPayloads.OreMarks payload) {
        Minecraft minecraft = Minecraft.getInstance();
        if (payload == null || minecraft.level == null || payload.cells() == null || payload.cells().length == 0) {
            clear();
            return;
        }
        List<Mark> next = new ArrayList<>(payload.cells().length);
        BlockPos origin = payload.origin();
        for (long cell : payload.cells()) {
            BlockPos pos = BlockPos.of(cell);
            next.add(new Mark(pos, color(minecraft.level.getBlockState(pos)), Math.sqrt(pos.distSqr(origin))));
        }
        marks = next;
        dimension = payload.dimension();
        expires = minecraft.level.getGameTime() + payload.ticks();
        startedMs = System.currentTimeMillis();
        pruneIn = PRUNE_EVERY;
    }

    public static void clear() {
        marks = List.of();
        dimension = "";
        expires = 0L;
    }

    /** Once a client tick: time the map out, and drop marks whose ore has been mined. */
    public static void tick() {
        if (marks.isEmpty()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        Level level = minecraft.level;
        if (level == null || level.getGameTime() >= expires) {
            clear();
            return;
        }
        if (--pruneIn > 0 || !here(level)) {
            return;
        }
        pruneIn = PRUNE_EVERY;
        List<Mark> kept = new ArrayList<>(marks.size());
        for (Mark mark : marks) {
            // A mark in a chunk the client has not loaded is kept: it cannot be checked from here.
            if (level.isLoaded(mark.pos()) && !level.getBlockState(mark.pos()).is(Tags.Blocks.ORES)) {
                continue;
            }
            kept.add(mark);
        }
        if (kept.size() != marks.size()) {
            marks = kept;
        }
    }

    /** The marks to draw: none while the player is in another dimension. */
    public static List<Mark> shown() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.level != null && here(minecraft.level) ? marks : List.of();
    }

    public static int count() {
        return shown().size();
    }

    /** Whole seconds until the map times out. */
    public static int secondsLeft() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || marks.isEmpty()) {
            return 0;
        }
        return (int) Math.max(0L, (expires - minecraft.level.getGameTime()) / 20L);
    }

    /** How far the pulse has travelled, in blocks. Marks farther out are not shown yet. */
    public static double wave() {
        return (System.currentTimeMillis() - startedMs) / 1000.0D * WAVE_SPEED;
    }

    private static boolean here(Level level) {
        return dimension.equals(level.dimension().location().toString());
    }

    /** A colour per ore, so a diamond can be told from coal through the rock. Unknown ores are pale violet. */
    private static int color(BlockState state) {
        if (state.is(Tags.Blocks.ORES_DIAMOND)) {
            return 0x4AEDD9;
        }
        if (state.is(Tags.Blocks.ORES_EMERALD)) {
            return 0x17DD62;
        }
        if (state.is(Tags.Blocks.ORES_GOLD)) {
            return 0xFCEE4B;
        }
        if (state.is(Tags.Blocks.ORES_IRON)) {
            return 0xD8AF93;
        }
        if (state.is(Tags.Blocks.ORES_COPPER)) {
            return 0xE0734D;
        }
        if (state.is(Tags.Blocks.ORES_REDSTONE)) {
            return 0xFF3B3B;
        }
        if (state.is(Tags.Blocks.ORES_LAPIS)) {
            return 0x4F7BFF;
        }
        if (state.is(Tags.Blocks.ORES_COAL)) {
            return 0x9AA0A6;
        }
        if (state.is(Tags.Blocks.ORES_QUARTZ)) {
            return 0xF2EFE6;
        }
        if (state.is(Tags.Blocks.ORES_NETHERITE_SCRAP)) {
            return 0xC9925F;
        }
        return 0xD9C8FF;
    }
}
