package com.wrights.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.Tags;

import com.wrights.WrightsConfig;
import com.wrights.blueprint.OreVeins;
import com.wrights.network.BlueprintPayloads;

/**
 * The ores the last scan pulse found, as the client shows them. A temporary map: the marks time
 * out, and each one goes when its block is no longer an ore. Scan shows every mark; Mine ores
 * shows only the vein the player is looking at, which is the one a click sends wrights to.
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
    /** The marks sorted into veins that touch, built when first needed. Null when the marks changed. */
    private static List<List<Mark>> veins;
    /** The vein Mine ores would send wrights to: the one nearest the crosshair, in reach. */
    private static List<Mark> target = List.of();
    /** Marks in veins a mining job is working on: Mine ores shows these too, blinking. */
    private static java.util.Set<BlockPos> mining = java.util.Set.of();
    /** {@link #target} plus the veins being mined, without repeats. What Mine ores draws. */
    private static List<Mark> mineShown = List.of();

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
        veins = null;
        target = List.of();
        dimension = payload.dimension();
        expires = minecraft.level.getGameTime() + payload.ticks();
        startedMs = System.currentTimeMillis();
        pruneIn = PRUNE_EVERY;
    }

    public static void clear() {
        marks = List.of();
        veins = null;
        target = List.of();
        mining = java.util.Set.of();
        mineShown = List.of();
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
        if (!here(level)) {
            target = List.of();
            mining = java.util.Set.of();
            mineShown = List.of();
            return;
        }
        if (--pruneIn <= 0) {
            prune(level);
        }
        aim(minecraft);
        findMining(level);
    }

    /**
     * Which marked veins the player's mining jobs are working on, from the job blocks the client was sent.
     * A vein counts whole when any block of it is in a job, so the blink covers the vein being mined.
     */
    private static void findMining(Level level) {
        if (!MineTool.active() || MineTool.style() != MineTool.MINE_ORES) {
            mining = java.util.Set.of();
            mineShown = target;
            return;
        }
        String here = level.dimension().location().toString();
        java.util.Set<BlockPos> jobCells = new java.util.HashSet<>();
        for (WrightsClientState.ActiveBuild build : WrightsClientState.activeBuilds.values()) {
            if (!build.mine() || (!build.dimension().isEmpty() && !build.dimension().equals(here))) {
                continue;
            }
            for (WrightsClientState.Ghost ghost : build.ghosts()) {
                jobCells.add(build.origin().offset(ghost.x(), ghost.y(), ghost.z()));
            }
        }
        if (jobCells.isEmpty()) {
            mining = java.util.Set.of();
            mineShown = target;
            return;
        }
        java.util.Set<BlockPos> found = new java.util.HashSet<>();
        List<Mark> shownNow = new ArrayList<>(target);
        java.util.Set<BlockPos> inTarget = new java.util.HashSet<>();
        for (Mark mark : target) {
            inTarget.add(mark.pos());
        }
        for (List<Mark> vein : veins()) {
            boolean busy = false;
            for (Mark mark : vein) {
                if (jobCells.contains(mark.pos())) {
                    busy = true;
                    break;
                }
            }
            if (!busy) {
                continue;
            }
            for (Mark mark : vein) {
                found.add(mark.pos());
                if (!inTarget.contains(mark.pos())) {
                    shownNow.add(mark);
                }
            }
        }
        mining = found;
        mineShown = shownNow;
    }

    /** True when wrights are mining this mark's vein. */
    public static boolean mining(Mark mark) {
        return mining.contains(mark.pos());
    }

    /** True when wrights are already mining the vein a click would send them to. */
    public static boolean targetMining() {
        List<Mark> vein = target();
        return !vein.isEmpty() && mining.contains(vein.get(0).pos());
    }

    private static void prune(Level level) {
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
            veins = null;
        }
    }

    /** Picks the vein under the crosshair for Mine ores: the one with a mark closest to the look line, in job reach. */
    private static void aim(Minecraft minecraft) {
        if (!MineTool.active() || MineTool.style() != MineTool.MINE_ORES || minecraft.player == null || marks.isEmpty()) {
            target = List.of();
            return;
        }
        Vec3 eye = minecraft.player.getEyePosition();
        Vec3 look = minecraft.player.getViewVector(1.0F);
        double reach = WrightsConfig.MAX_RANGE.getAsInt();
        double reachSqr = reach * reach;
        List<Mark> best = List.of();
        double bestDot = -2.0D;
        for (List<Mark> vein : veins()) {
            for (Mark mark : vein) {
                double dx = mark.pos().getX() + 0.5D - eye.x;
                double dy = mark.pos().getY() + 0.5D - eye.y;
                double dz = mark.pos().getZ() + 0.5D - eye.z;
                double distanceSqr = dx * dx + dy * dy + dz * dz;
                if (distanceSqr > reachSqr) {
                    continue;
                }
                double distance = Math.sqrt(distanceSqr);
                double dot = distance < 0.01D ? 1.0D : (dx * look.x + dy * look.y + dz * look.z) / distance;
                if (dot > bestDot) {
                    bestDot = dot;
                    best = vein;
                }
            }
        }
        target = best;
    }

    private static List<List<Mark>> veins() {
        if (veins != null) {
            return veins;
        }
        int[][] cells = new int[marks.size()][];
        Map<BlockPos, Mark> byPos = new HashMap<>(marks.size() * 2);
        for (int i = 0; i < marks.size(); i++) {
            BlockPos pos = marks.get(i).pos();
            cells[i] = new int[] { pos.getX(), pos.getY(), pos.getZ() };
            byPos.putIfAbsent(pos, marks.get(i));
        }
        List<List<Mark>> grouped = new ArrayList<>();
        for (int[][] vein : OreVeins.group(cells)) {
            List<Mark> list = new ArrayList<>(vein.length);
            for (int[] cell : vein) {
                Mark mark = byPos.get(new BlockPos(cell[0], cell[1], cell[2]));
                if (mark != null) {
                    list.add(mark);
                }
            }
            grouped.add(List.copyOf(list));
        }
        veins = grouped;
        return veins;
    }

    /** The marks to draw: none while the player is in another dimension. */
    public static List<Mark> shown() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft != null && minecraft.level != null && here(minecraft.level) ? marks : List.of();
    }

    public static int count() {
        return shown().size();
    }

    /**
     * The marks to draw and name now: every one in Scan; in Mine ores the aimed vein and the veins being
     * mined; none in any other mode.
     */
    public static List<Mark> visible() {
        if (!MineTool.active()) {
            return List.of();
        }
        return switch (MineTool.style()) {
            case MineTool.SCAN -> shown();
            case MineTool.MINE_ORES -> shown().isEmpty() ? List.of() : mineShown;
            default -> List.of();
        };
    }

    /** The vein a Mine ores click sends wrights to. Empty when no marked vein is in reach. */
    public static List<Mark> target() {
        return shown().isEmpty() ? List.of() : target;
    }

    /** The aimed vein's blocks, packed, for the Mine ores request. */
    public static long[] targetCells() {
        List<Mark> vein = target();
        long[] cells = new long[vein.size()];
        for (int i = 0; i < cells.length; i++) {
            cells[i] = vein.get(i).pos().asLong();
        }
        return cells;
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
