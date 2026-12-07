package com.wrights.blueprint;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;

import com.wrights.WrightsConfig;
import com.wrights.item.ControllerItem;
import com.wrights.job.BuildJob;
import com.wrights.job.JobManager;
import com.wrights.network.BlueprintPayloads;
import com.wrights.schematic.Schematic;
import com.wrights.schematic.SchematicLibrary;
import com.wrights.util.Messages;

/** Mining mode on the server: turns a Quarry box or a Dig with me stretch into one mining job. */
public final class MineLaunch {
    /** Job names. The Jobs card shows them as they are; the HUD title is built from the same prefix. */
    public static final String TITLE_QUARRY = "Mine - Quarry";
    public static final String TITLE_DIG = "Mine - Dig";
    /** Most Dig with me stretches one player may have unfinished, so walking cannot fill the job list. */
    private static final int DIG_BACKLOG = 6;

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

    public static void mine(ServerPlayer player, BlueprintPayloads.MineArea payload) {
        if (player == null || payload == null || payload.min() == null || payload.max() == null) {
            return;
        }
        if (!ControllerItem.isHeld(player) || WrightsConfig.refuse(player, WrightsConfig.allowMining())) {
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
        ServerLevel level = player.serverLevel();
        if (dig && digBacklog(player) >= DIG_BACKLOG) {
            // Walking faster than the wrights dig. The client asks again, so the tunnel catches up on its own.
            return;
        }
        List<Claim> claims = claims(player, level, box);
        List<BlockPos> cells = new ArrayList<>();
        List<BlockState> states = new ArrayList<>();
        int minX = Integer.MAX_VALUE;
        int minY = Integer.MAX_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int maxY = Integer.MIN_VALUE;
        int maxZ = Integer.MIN_VALUE;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        // Top layer first: wrights work down, so nothing is left hanging over the hole.
        for (int y = box[4]; y >= box[1]; y--) {
            if (level.isOutsideBuildHeight(y)) {
                continue;
            }
            for (int x = box[0]; x <= box[3]; x++) {
                for (int z = box[2]; z <= box[5]; z++) {
                    cursor.set(x, y, z);
                    if (!level.isLoaded(cursor) || !MirrorLaunch.accepts(level, cursor, null, true) || !level.mayInteract(player, cursor)) {
                        continue;
                    }
                    if (claimed(claims, x, y, z)) {
                        continue;
                    }
                    cells.add(cursor.immutable());
                    states.add(level.getBlockState(cursor));
                    minX = Math.min(minX, x);
                    minY = Math.min(minY, y);
                    minZ = Math.min(minZ, z);
                    maxX = Math.max(maxX, x);
                    maxY = Math.max(maxY, y);
                    maxZ = Math.max(maxZ, z);
                }
            }
        }
        if (cells.isEmpty()) {
            // Dig with me asks again every few steps. Staying quiet keeps the action bar readable.
            if (!dig) {
                Messages.actionBar(player, "message.wrights.mine_nothing");
            }
            return;
        }
        List<Schematic.Entry> entries = new ArrayList<>(cells.size());
        for (int i = 0; i < cells.size(); i++) {
            BlockPos at = cells.get(i);
            entries.add(new Schematic.Entry(
                    (short) (at.getX() - minX),
                    (short) (at.getY() - minY),
                    (short) (at.getZ() - minZ),
                    states.get(i),
                    false));
        }
        BlockPos min = new BlockPos(minX, minY, minZ);
        BlockPos max = new BlockPos(maxX, maxY, maxZ);
        String title = dig ? TITLE_DIG : TITLE_QUARRY;
        Schematic schematic = new Schematic(
                UUID.randomUUID(),
                title,
                maxX - minX + 1,
                maxY - minY + 1,
                maxZ - minZ + 1,
                entries,
                min,
                max,
                level.dimension().location().toString(),
                0,
                0,
                0,
                true);
        boolean voiding = payload.voidBlocks() && WrightsConfig.allowMineVoid();
        // No tool is needed yet. One held beside the controller still decides the drops, as in Mirror mining.
        JobManager.startMine(player, schematic, min, true, voiding, MirrorLaunch.miningTool(player), title, Math.max(0, payload.drones()));
    }

    /** Unfinished Dig with me stretches this player already has waiting or running. */
    private static int digBacklog(ServerPlayer player) {
        int count = 0;
        for (BuildJob job : SchematicLibrary.get(player.getServer()).jobsFor(player.getUUID())) {
            if (!job.finished() && job.mining() && digTitle(job.blueprintName())) {
                count++;
            }
        }
        return count;
    }

    /** This player's unfinished mining jobs that reach into the box, so a block is never handed out twice. */
    private static List<Claim> claims(ServerPlayer player, ServerLevel level, int[] box) {
        SchematicLibrary library = SchematicLibrary.get(player.getServer());
        List<Claim> claims = new ArrayList<>();
        for (BuildJob job : library.jobsFor(player.getUUID())) {
            if (job.finished() || !job.mining() || job.schematicId() == null || !job.dimension().equals(level.dimension())) {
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
