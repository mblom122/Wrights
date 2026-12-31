package com.wrights.blueprint;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import com.wrights.WrightsConfig;
import com.wrights.dig.DigMode;
import com.wrights.dig.DigRules;
import com.wrights.item.ControllerItem;
import com.wrights.job.BuildJob;
import com.wrights.job.JobManager;
import com.wrights.network.BlueprintPayloads;
import com.wrights.platform.Ids;
import com.wrights.platform.Players;
import com.wrights.research.Research;
import com.wrights.research.ResearchNode;
import com.wrights.schematic.Schematic;
import com.wrights.schematic.SchematicLibrary;
import com.wrights.util.Messages;

/** Mining mode on the server: turns a Quarry box or a Dig with me stretch into one mining job. */
public final class MineLaunch {
    /** Job names. The Jobs card shows them as they are; the HUD title is built from the same prefix. */
    public static final String TITLE_QUARRY = "Mine - Quarry";
    public static final String TITLE_DIG = "Mine - Dig";
    public static final String TITLE_ORES = "Mine - Ores";
    public static final String TITLE_STAIRS = "Mine - Stairs";
    public static final String TITLE_HARVEST = "Mine - Harvest";
    /** Longest staircase one click digs. */
    public static final int MAX_STAIRS_STEPS = 32;
    /** Most Dig with me stretches one player may have unfinished, so walking cannot fill the job list. */
    private static final int DIG_BACKLOG = 6;
    /** Longest tunnel Find ores digs to one vein, in steps. */
    private static final int TUNNEL_STEPS = 160;
    /** Most tunnel blocks one Find ores job digs. Veins past that are still mined, just not tunnelled to. */
    private static final int TUNNEL_BLOCKS = 4096;

    /** A mining job of this player that is still running, and the blocks it has already claimed. */
    private record Claim(BuildJob job, Schematic schematic) {
        boolean holds(int x, int y, int z) {
            BlockPos min = job.min();
            int dx = x - min.getX();
            int dy = y - min.getY();
            int dz = z - min.getZ();
            if (dx < 0 || dy < 0 || dz < 0 || dx >= schematic.sizeX() || dy >= schematic.sizeY() || dz >= schematic.sizeZ()) {
                return false;
            }
            return schematic.indexAt(dx, dy, dz) >= 0;
        }
    }

    private MineLaunch() {
    }

    /** True for jobs started from Mining mode, as opposed to Mirror mining. */
    public static boolean mineTitle(String name) {
        return name != null && name.startsWith("Mine - ");
    }

    public static boolean digTitle(String name) {
        return TITLE_DIG.equals(name);
    }

    public static boolean oresTitle(String name) {
        return TITLE_ORES.equals(name);
    }

    public static boolean harvestTitle(String name) {
        return TITLE_HARVEST.equals(name);
    }

    public static void mine(ServerPlayer player, BlueprintPayloads.MineArea payload) {
        if (player == null || payload == null || payload.min() == null || payload.max() == null) {
            return;
        }
        if (!ControllerItem.isHeld(player) || WrightsConfig.refuse(player, WrightsConfig.allowMining())
                || Research.refuse(player, ResearchNode.MINING)) {
            return;
        }
        boolean dig = payload.style() == BlueprintPayloads.MineArea.DIG;
        if (!BoxEdits.inWorld(payload.min()) || !BoxEdits.inWorld(payload.max())) {
            return;
        }
        int[] box = MineBoxes.span(
                payload.min().getX(), payload.min().getY(), payload.min().getZ(),
                payload.max().getX(), payload.max().getY(), payload.max().getZ());
        int cap = WrightsConfig.maxMineBlocks();
        if (!MineBoxes.fits(box, WrightsConfig.MAX_MINE_AXIS, cap)) {
            Messages.actionBar(player, "message.wrights.mine_too_big", cap);
            return;
        }
        double reach = WrightsConfig.MAX_RANGE.getAsInt();
        if (MineBoxes.distanceSqr(box, player.getX(), player.getEyeY(), player.getZ()) > reach * reach) {
            Messages.actionBar(player, "message.wrights.place_out_of_range");
            return;
        }
        ServerLevel level = Players.level(player);
        if (dig && digBacklog(player) >= DIG_BACKLOG) {
            // Walking faster than the wrights dig. The client asks again, so the tunnel catches up on its own.
            return;
        }
        List<Claim> claims = claims(player, level, box);
        List<BlockPos> cells = new ArrayList<>();
        int left = 0;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        // Top layer first: wrights work down, so nothing is left hanging over the hole.
        for (int y = box[4]; y >= box[1]; y--) {
            if (level.isOutsideBuildHeight(y)) {
                continue;
            }
            for (int x = box[0]; x <= box[3]; x++) {
                for (int z = box[2]; z <= box[5]; z++) {
                    cursor.set(x, y, z);
                    if (minable(player, level, cursor) && !claimed(claims, x, y, z)) {
                        cells.add(cursor.immutable());
                    } else if (kept(player, level, cursor)) {
                        left++;
                    }
                }
            }
        }
        if (cells.isEmpty()) {
            // Dig with me asks again every few steps. Staying quiet keeps the action bar readable.
            if (!dig) {
                Messages.actionBar(player, nothing(left));
            }
            return;
        }
        // Dig with me sends a stretch every few steps, so each one always waits for the one before it.
        launch(player, level, cells, dig ? TITLE_DIG : TITLE_QUARRY, payload.mode(), payload.drones(), dig || payload.queue(), 0, left);
    }

    /** Stairs: one job that digs the step columns from the player's feet, nearest step first and each column top down. */
    public static void stairs(ServerPlayer player, BlueprintPayloads.MineStairs payload) {
        if (player == null || payload == null || payload.feet() == null) {
            return;
        }
        if (!ControllerItem.isHeld(player) || WrightsConfig.refuse(player, WrightsConfig.allowMining())
                || Research.refuse(player, ResearchNode.MINING)) {
            return;
        }
        int fx = payload.forwardX();
        int fz = payload.forwardZ();
        // A horizontal unit step only, and from about where the player stands.
        if (Math.abs(fx) + Math.abs(fz) != 1 || payload.feet().distSqr(player.blockPosition()) > 9.0D
                || !BoxEdits.inWorld(payload.feet())) {
            return;
        }
        int width = Math.max(1, Math.min(9, payload.width()));
        int height = Math.max(MineBoxes.STAIRS_MIN_HEIGHT, Math.min(9, payload.height()));
        int steps = Math.max(1, Math.min(MAX_STAIRS_STEPS, payload.steps()));
        BlockPos feet = payload.feet();
        List<int[]> columns = MineBoxes.stairs(feet.getX(), feet.getY(), feet.getZ(), fx, fz, width, height, steps, payload.up());
        int cap = WrightsConfig.maxMineBlocks();
        if ((long) columns.size() * width * height > cap) {
            Messages.actionBar(player, "message.wrights.mine_too_big", cap);
            return;
        }
        ServerLevel level = Players.level(player);
        int[] box = MineBoxes.bounds(columns);
        List<Claim> claims = claims(player, level, box);
        List<BlockPos> cells = new ArrayList<>();
        int left = 0;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int[] column : columns) {
            for (int y = column[4]; y >= column[1]; y--) {
                if (level.isOutsideBuildHeight(y)) {
                    continue;
                }
                for (int x = column[0]; x <= column[3]; x++) {
                    for (int z = column[2]; z <= column[5]; z++) {
                        cursor.set(x, y, z);
                        if (minable(player, level, cursor) && !claimed(claims, x, y, z)) {
                            cells.add(cursor.immutable());
                        } else if (kept(player, level, cursor)) {
                            left++;
                        }
                    }
                }
            }
        }
        if (cells.isEmpty()) {
            Messages.actionBar(player, nothing(left));
            return;
        }
        launch(player, level, cells, TITLE_STAIRS, payload.mode(), payload.drones(), payload.queue(), 0, left);
    }

    /**
     * Mine ores: mines the aimed vein, as far as the last scan still marks it. With the tunnel option it
     * also digs a walkable way from the player to the vein, since wrights fly through rock and the player does not.
     */
    public static void ores(ServerPlayer player, BlueprintPayloads.MineOres payload) {
        if (player == null || payload == null) {
            return;
        }
        if (!ControllerItem.isHeld(player) || WrightsConfig.refuse(player, WrightsConfig.allowScan())
                || OreScan.look(player) == null && Research.refuse(player, ResearchNode.ORE_PING)) {
            return;
        }
        ServerLevel level = Players.level(player);
        List<BlockPos> marks = OreScan.live(player, level);
        if (marks.isEmpty()) {
            Messages.actionBar(player, "message.wrights.ores_no_scan");
            return;
        }
        double reach = WrightsConfig.MAX_RANGE.getAsInt();
        int cap = WrightsConfig.maxMineBlocks();
        // Only the vein the player aimed at, and only blocks the scan still marks: the client cannot add ores of its own.
        it.unimi.dsi.fastutil.longs.LongOpenHashSet asked = new it.unimi.dsi.fastutil.longs.LongOpenHashSet(
                payload.cells() == null ? new long[0] : payload.cells());
        // Marks are nearest-first from the scan; anything past the job range waits for the player to walk closer.
        List<BlockPos> wanted = new ArrayList<>();
        int[] box = null;
        for (BlockPos pos : marks) {
            if (wanted.size() >= cap) {
                break;
            }
            if (!asked.contains(pos.asLong())) {
                continue;
            }
            if (player.distanceToSqr(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D) > reach * reach || !minable(player, level, pos)) {
                continue;
            }
            wanted.add(pos);
            box = grow(box, pos);
        }
        if (wanted.isEmpty()) {
            Messages.actionBar(player, "message.wrights.ores_out_of_reach");
            return;
        }
        boolean tunnel = payload.tunnel();
        if (tunnel) {
            // A tunnel may run a block outside the ores it joins.
            BlockPos feet = player.blockPosition();
            box = grow(box, feet);
            box = new int[] { box[0] - 2, box[1] - 2, box[2] - 2, box[3] + 2, box[4] + 3, box[5] + 2 };
        }
        List<Claim> claims = claims(player, level, box);
        java.util.LinkedHashSet<BlockPos> cells = new java.util.LinkedHashSet<>();
        List<BlockPos> ores = new ArrayList<>();
        for (BlockPos pos : wanted) {
            if (!claimed(claims, pos.getX(), pos.getY(), pos.getZ())) {
                ores.add(pos);
            }
        }
        if (ores.isEmpty()) {
            // The whole vein is already on a job.
            Messages.actionBar(player, "message.wrights.ores_already");
            return;
        }
        int left = 0;
        if (tunnel) {
            left = addTunnels(player, level, claims, ores, cells, cap);
        }
        // The tunnel is dug all the way before the wrights start on the vein.
        int tunnelBlocks = cells.size();
        cells.addAll(ores);
        launch(player, level, new ArrayList<>(cells), TITLE_ORES, payload.mode(), payload.drones(), payload.queue(), tunnelBlocks, left);
    }

    /**
     * Tunnel blocks go in first, in walking order, so the way to the nearest vein is opened before the far ones.
     * Returns how many blocks in the way are left standing.
     */
    private static int addTunnels(ServerPlayer player, ServerLevel level, List<Claim> claims, List<BlockPos> ores, java.util.Set<BlockPos> cells, int cap) {
        int[][] points = new int[ores.size()][];
        for (int i = 0; i < ores.size(); i++) {
            BlockPos pos = ores.get(i);
            points[i] = new int[] { pos.getX(), pos.getY(), pos.getZ() };
        }
        BlockPos feet = player.blockPosition();
        java.util.Set<BlockPos> left = new java.util.HashSet<>();
        int budget = Math.max(0, Math.min(TUNNEL_BLOCKS, cap - ores.size()));
        for (OreVeins.Link link : OreVeins.links(feet.getX(), feet.getY(), feet.getZ(), OreVeins.group(points))) {
            List<int[]> steps = OreTunnel.steps(
                    link.fromX(), link.fromY(), link.fromZ(),
                    link.toX(), link.toY(), link.toZ(),
                    TUNNEL_STEPS);
            for (int[] cell : OreTunnel.cells(steps)) {
                if (cells.size() >= budget) {
                    return left.size();
                }
                BlockPos pos = new BlockPos(cell[0], cell[1], cell[2]);
                if (minable(player, level, pos) && !claimed(claims, cell[0], cell[1], cell[2])) {
                    cells.add(pos);
                } else if (kept(player, level, pos)) {
                    left.add(pos);
                }
            }
        }
        return left.size();
    }

    /**
     * One job for ores of one chunk, as many as are allowed and not on a job of the player's already. It waits its turn when nobody is free.
     *
     * @param most how many blocks at the most
     * @return how many blocks it took on, 0 when nothing there can be mined, or -1 when no job could start
     */
    public static int chunk(ServerPlayer player, ServerLevel level, List<BlockPos> ores, DigMode mode, int drones, int most) {
        int[] box = null;
        for (BlockPos pos : ores) {
            box = grow(box, pos);
        }
        if (box == null) {
            return 0;
        }
        List<Claim> claims = claims(player, level, box);
        List<BlockPos> cells = ores.stream().filter(pos -> minable(player, level, pos) && !claimed(claims, pos.getX(), pos.getY(), pos.getZ()))
                .limit(Math.max(0, Math.min(most, WrightsConfig.maxMineBlocks()))).toList();
        return cells.isEmpty() ? 0 : launch(player, level, cells, TITLE_ORES, mode, drones, true, 0, 0) ? cells.size() : -1;
    }

    /** Stops every Mine ores job this player has, running or queued. */
    public static void stopOres(ServerPlayer player) {
        // A button in the menu, as stopping any other job.
        if (player == null || !ControllerItem.isCarried(player)) {
            return;
        }
        SchematicLibrary library = SchematicLibrary.get(player.level().getServer());
        int stopped = 0;
        for (BuildJob job : new ArrayList<>(library.jobsFor(player.getUUID()))) {
            if (!job.finished() && oresTitle(job.blueprintName())) {
                com.wrights.job.JobManager.stop(player, job);
                stopped++;
            }
        }
        if (stopped == 0) {
            Messages.actionBar(player, "message.wrights.ores_none_running");
        } else {
            Messages.actionBar(player, "message.wrights.ores_stopped_all", stopped);
        }
    }

    /** A block this player's wrights may mine: loaded, breakable, not a fluid or a container, and not protected. */
    public static boolean minable(ServerPlayer player, ServerLevel level, BlockPos pos) {
        return !level.isOutsideBuildHeight(pos.getY())
                && level.isLoaded(pos)
                && MirrorLaunch.accepts(level, pos, null, true)
                && level.mayInteract(player, pos);
    }

    /** A block that is left standing because it can store something or can't be moved. */
    private static boolean kept(ServerPlayer player, ServerLevel level, BlockPos pos) {
        return level.isLoaded(pos) && com.wrights.util.KeptBlocks.fromDigging(level, pos) && level.mayInteract(player, pos);
    }

    private static String nothing(int left) {
        return left > 0 ? "message.wrights.mine_only_kept" : "message.wrights.mine_nothing";
    }

    private static int[] grow(int[] box, BlockPos pos) {
        if (box == null) {
            return new int[] { pos.getX(), pos.getY(), pos.getZ(), pos.getX(), pos.getY(), pos.getZ() };
        }
        box[0] = Math.min(box[0], pos.getX());
        box[1] = Math.min(box[1], pos.getY());
        box[2] = Math.min(box[2], pos.getZ());
        box[3] = Math.max(box[3], pos.getX());
        box[4] = Math.max(box[4], pos.getY());
        box[5] = Math.max(box[5], pos.getZ());
        return box;
    }

    /**
     * One mining job for those blocks, in the order given. The job box is the smallest one that holds them.
     *
     * @param first how many of {@code cells}, from the start, are mined before any of the rest
     * @param left  how many blocks among them are left standing
     */
    private static boolean launch(ServerPlayer player, ServerLevel level, List<BlockPos> cells, String title, DigMode mode, int drones, boolean queue, int first, int left) {
        int minX = Integer.MAX_VALUE;
        int minY = Integer.MAX_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int maxY = Integer.MIN_VALUE;
        int maxZ = Integer.MIN_VALUE;
        for (BlockPos at : cells) {
            minX = Math.min(minX, at.getX());
            minY = Math.min(minY, at.getY());
            minZ = Math.min(minZ, at.getZ());
            maxX = Math.max(maxX, at.getX());
            maxY = Math.max(maxY, at.getY());
            maxZ = Math.max(maxZ, at.getZ());
        }
        List<Schematic.Entry> entries = new ArrayList<>(cells.size());
        for (BlockPos at : cells) {
            entries.add(new Schematic.Entry(
                    (short) (at.getX() - minX),
                    (short) (at.getY() - minY),
                    (short) (at.getZ() - minZ),
                    level.getBlockState(at),
                    false));
        }
        BlockPos min = new BlockPos(minX, minY, minZ);
        BlockPos max = new BlockPos(maxX, maxY, maxZ);
        Schematic schematic = new Schematic(
                UUID.randomUUID(),
                title,
                maxX - minX + 1,
                maxY - minY + 1,
                maxZ - minZ + 1,
                entries,
                min,
                max,
                Ids.of(level.dimension()).toString(),
                0,
                0,
                0,
                true);
        return JobManager.startMine(player, schematic, min, true, DigRules.allowed(player, mode), title, Math.max(0, drones), queue, first, left);
    }

    /** Unfinished Dig with me stretches this player already has waiting or running. */
    private static int digBacklog(ServerPlayer player) {
        int count = 0;
        for (BuildJob job : SchematicLibrary.get(player.level().getServer()).jobsFor(player.getUUID())) {
            if (!job.finished() && job.mining() && digTitle(job.blueprintName())) {
                count++;
            }
        }
        return count;
    }

    /** This player's unfinished mining jobs that reach into the box, so a block is never handed out twice. */
    private static List<Claim> claims(ServerPlayer player, ServerLevel level, int[] box) {
        SchematicLibrary library = SchematicLibrary.get(player.level().getServer());
        List<Claim> claims = new ArrayList<>();
        for (BuildJob job : library.jobsFor(player.getUUID())) {
            // What waits for a better wright is for whoever comes first, also to void.
            // A harvest only takes crystals. Digging in the same place takes them too, or they would be left in the air.
            if (job.finished() || !job.mining() || job.harvests() || job.waitsForBetter() || job.schematicId() == null || !job.dimension().equals(level.dimension())) {
                continue;
            }
            Schematic schematic = library.schematic(job.schematicId()).orElse(null);
            if (schematic == null) {
                continue;
            }
            BlockPos min = job.min();
            if (min.getX() > box[3] || min.getY() > box[4] || min.getZ() > box[5]
                    || min.getX() + schematic.sizeX() - 1 < box[0]
                    || min.getY() + schematic.sizeY() - 1 < box[1]
                    || min.getZ() + schematic.sizeZ() - 1 < box[2]) {
                continue;
            }
            claims.add(new Claim(job, schematic));
        }
        return claims;
    }

    private static boolean claimed(List<Claim> claims, int x, int y, int z) {
        for (Claim claim : claims) {
            if (claim.holds(x, y, z)) {
                return true;
            }
        }
        return false;
    }
}
