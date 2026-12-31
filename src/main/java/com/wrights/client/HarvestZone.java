package com.wrights.client;

import java.util.List;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.WrightsClientConfig;
import com.wrights.WrightsConfig;
import com.wrights.blueprint.MineBoxes;
import com.wrights.crew.JobType;
import com.wrights.job.HarvestJobs;
import com.wrights.network.BlueprintPayloads;
import com.wrights.network.RoutinePayloads;
import com.wrights.platform.Players;

/**
 * The area of a harvest from corner to corner: right-click for each corner and once more to start, left-click to take the last
 * corner back, Ctrl+scroll to move the side that is looked at. The area of a harvest that goes on is changed the same way.
 */
final class HarvestZone {
    /** How often the blocks in the area are counted again. */
    private static final long COUNT_TICKS = 10;

    @Nullable
    private static BlockPos one;
    @Nullable
    private static BlockPos other;
    /** The harvest that gets this area, or null for a new one. */
    @Nullable
    private static UUID editing;
    @Nullable
    private static Level world;
    private static int[] counted = {};
    private static long countedAt;
    private static int growing;

    private HarvestZone() {
    }

    /** Whether the area is picked with two corners now. */
    static boolean active() {
        return (editing != null || WrightsClientConfig.harvestCorners()) && MineTool.style() == MineTool.HARVEST;
    }

    @Nullable
    static UUID editing() {
        return editing;
    }

    /** Whether a left-click takes something back. */
    static boolean goesBack() {
        return active() && (one != null || editing != null);
    }

    /** What the next right-click does: 1 and 2 set that corner, 3 starts it. */
    static int step() {
        return one == null ? 1 : other == null ? 2 : 3;
    }

    /** The next corners are for that harvest. The tool has to be in hand already. */
    static void edit(UUID harvest) {
        clear();
        editing = harvest;
        world = Minecraft.getInstance().level;
    }

    /** Both corners at once, for the pictures. */
    static void show(BlockPos first, BlockPos second) {
        world = Minecraft.getInstance().level;
        one = first;
        other = second;
    }

    static void clear() {
        one = null;
        other = null;
        editing = null;
        world = null;
        counted = new int[0];
    }

    /** Each tick with the controller in hand. */
    static void tick() {
        if (one == null && editing == null) {
            return;
        }
        if (!MineTool.active() || !active() || world != Minecraft.getInstance().level || editing != null && HarvestList.zone(editing) == null) {
            clear();
        }
    }

    /** The area as it is now, up to the block that is looked at. Null before the first corner. */
    @Nullable
    static int[] box() {
        return one == null ? null : span(one, other != null ? other : WrightsClientState.aimCorner(one));
    }

    private static int[] span(BlockPos one, BlockPos other) {
        return MineBoxes.span(one.getX(), one.getY(), one.getZ(), other.getX(), other.getY(), other.getZ());
    }

    /** What the preview draws: the area, or before the first corner the block that would be it. */
    static int[] preview() {
        int[] box = box();
        if (box != null) {
            return box;
        }
        BlockPos at = WrightsClientState.aimCorner(null);
        return span(at, at);
    }

    static void click(Player player) {
        world = player.level();
        if (one == null) {
            one = WrightsClientState.aimCorner(null);
            return;
        }
        if (other == null) {
            other = WrightsClientState.aimCorner(one);
            return;
        }
        int[] box = span(one, other);
        double reach = WrightsConfig.MAX_RANGE.getAsInt();
        if (!HarvestJobs.fits(box)) {
            say(player, Component.translatable("message.wrights.harvest_too_big", HarvestJobs.MAX_SPAN, HarvestJobs.MAX_BLOCKS));
        } else if (MineBoxes.distanceSqr(box, player.getX(), player.getEyeY(), player.getZ()) > reach * reach) {
            say(player, Component.translatable("message.wrights.place_out_of_range"));
        } else if (growing(player.level(), box) == 0) {
            say(player, Component.translatable("message.wrights.harvest_none"));
        } else {
            BlockPos low = new BlockPos(box[0], box[1], box[2]);
            BlockPos high = new BlockPos(box[3], box[4], box[5]);
            if (editing != null) {
                PacketDistributor.sendToServer(new RoutinePayloads.HarvestMove(editing, low, high));
            } else {
                CrewAsk.send(JobType.HARVEST, false, new BlueprintPayloads.HarvestArea(low, high, WrightsClientConfig.digMode(), WrightsClientConfig.droneCountFor(false), true));
            }
            clear();
        }
    }

    private static void say(Player player, Component text) {
        Players.tell(player, text, true);
    }

    /** Takes the last corner back. Without one, the harvest keeps the area it has. */
    static void back() {
        if (other != null) {
            other = null;
        } else if (one != null) {
            one = null;
        } else {
            clear();
        }
    }

    /** Moves the side that is looked at, outward for more than 0. */
    static void scroll(int outward) {
        if (one == null || other == null) {
            return;
        }
        Direction side = WrightsClientState.lookedFace(WrightsClientState.selection(one, other));
        Level level = Minecraft.getInstance().level;
        if (side == null || level == null) {
            return;
        }
        int[] next = moved(span(one, other), side, outward, level.getMinBuildHeight(), level.getMaxBuildHeight() - 1);
        if (next != null) {
            one = new BlockPos(next[0], next[1], next[2]);
            other = new BlockPos(next[3], next[4], next[5]);
        }
    }

    /** The box with one side moved, or null when it cannot be. One that is too large can still be made smaller. */
    @Nullable
    static int[] moved(int[] box, Direction side, int outward, int bottom, int top) {
        int[] next = box.clone();
        int axis = side.getAxis().ordinal();
        if (side.getAxisDirection() == Direction.AxisDirection.POSITIVE) {
            next[axis + 3] += outward;
        } else {
            next[axis] -= outward;
        }
        boolean inside = next[axis] <= next[axis + 3] && next[1] >= bottom && next[4] <= top;
        return inside && (outward < 0 || HarvestJobs.fits(next)) ? next : null;
    }

    // ------------------------------------------------------------------ what grows there

    /** How many crystals and blocks they grow on are in the area, counted a few times a second. -1 when it is too large. */
    static int growing(Level level, int[] box) {
        if (!HarvestJobs.fits(box)) {
            return -1;
        }
        long now = level.getGameTime();
        if (!java.util.Arrays.equals(box, counted) || now - countedAt >= COUNT_TICKS || now < countedAt) {
            counted = box.clone();
            countedAt = now;
            growing = count(level, box);
        }
        return growing;
    }

    private static int count(Level level, int[] box) {
        int found = 0;
        for (int cx = box[0] >> 4; cx <= box[3] >> 4; cx++) {
            for (int cz = box[2] >> 4; cz <= box[5] >> 4; cz++) {
                if (!(level.getChunk(cx, cz, ChunkStatus.FULL, false) instanceof LevelChunk chunk)) {
                    continue;
                }
                for (int cy = Math.max(box[1], level.getMinBuildHeight()) >> 4; cy <= Math.min(box[4], level.getMaxBuildHeight() - 1) >> 4; cy++) {
                    LevelChunkSection section = chunk.getSection(level.getSectionIndexFromSectionY(cy));
                    if (section.hasOnlyAir() || !section.maybeHas(HarvestJobs::target)) {
                        continue;
                    }
                    BlockPos from = SectionPos.of(cx, cy, cz).origin();
                    for (int y = Math.max(box[1], from.getY()); y <= Math.min(box[4], from.getY() + 15); y++) {
                        for (int x = Math.max(box[0], from.getX()); x <= Math.min(box[3], from.getX() + 15); x++) {
                            for (int z = Math.max(box[2], from.getZ()); z <= Math.min(box[5], from.getZ() + 15); z++) {
                                if (section.getBlockState(x & 15, y & 15, z & 15).is(HarvestJobs.BUDS)) {
                                    found++;
                                } else if (found == 0 && section.getBlockState(x & 15, y & 15, z & 15).is(HarvestJobs.CLUSTERS)) {
                                    found = 1;
                                }
                            }
                        }
                    }
                }
            }
        }
        return found;
    }

    /** The size, and what grows inside or what is wrong. */
    static List<Component> words(Level level, int[] box) {
        Component size = ToolViews.sides(box[3] - box[0] + 1, box[4] - box[1] + 1, box[5] - box[2] + 1);
        int count = growing(level, box);
        return List.of(size, count < 0 ? Component.translatable("menu.wrights.harvest_too_large") : count == 0 ? Component.translatable("menu.wrights.harvest_grows_none")
                : count == 1 ? Component.translatable("menu.wrights.harvest_grows_one") : Component.translatable("menu.wrights.harvest_grows", count));
    }

    /** The line over the crosshair hints. */
    static Component status(Level level) {
        Component name = editing == null ? Component.translatable("hud.wrights.mine_harvest") : Component.literal(HarvestList.name(editing));
        int[] box = box();
        if (box == null) {
            return Component.translatable("hud.wrights.mine_harvest_area", name, Component.translatable("hud.wrights.mode_corners"));
        }
        List<Component> words = words(level, box);
        return Component.translatable("hud.wrights.mine_harvest_area", name, Component.translatable("menu.wrights.routine_two", words.get(0), words.get(1)));
    }
}
