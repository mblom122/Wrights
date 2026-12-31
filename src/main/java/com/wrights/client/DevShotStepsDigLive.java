package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;

import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.client.DevShotSteps.Step;
import com.wrights.dig.DigCracks;
import com.wrights.dig.DigMode;
import com.wrights.drone.Loadout;
import com.wrights.drone.ModuleSlot;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightModules;
import com.wrights.item.ModItems;
import com.wrights.job.JobManager;
import com.wrights.platform.Ids;
import com.wrights.platform.Players;
import com.wrights.research.ResearchNode;
import com.wrights.schematic.Schematic;

/** Wrights that really dig a small wall, a row of pictures of each way, with what is left and what the chest got in the log. */
final class DevShotStepsDigLive {
    /** One picture each half second, for eleven seconds or until the job is done. */
    private static final int SHOTS = 22;
    private static final int EVERY = 10;

    private static List<BlockPos> wall = List.of();
    private static BlockPos chestAt = BlockPos.ZERO;
    private static long began;

    private DevShotStepsDigLive() {
    }

    static void add(Map<String, Step> steps) {
        live(steps, "digging_void_scout", DigMode.VOID, Loadout.SCOUT, false);
        live(steps, "digging_keep_scout", DigMode.KEEP, Loadout.SCOUT, false);
        live(steps, "digging_keep_vector", DigMode.KEEP, new Loadout(3, 3, 3, 3), false);
        live(steps, "digging_fortune", DigMode.FORTUNE, new Loadout(3, 3, 3, 3), true);
    }

    private static void live(Map<String, Step> steps, String name, DigMode mode, Loadout tier, boolean ores) {
        steps.put(name, new Step((player, pos) -> build(player, pos, tier, ores), () -> DevShots.server((player, pos) -> start(player, mode, name)),
                () -> DevShots.burst(SHOTS, EVERY, shot -> DevShots.server((player, pos) -> note(player, name, shot)))));
    }

    /** A wall of 30 blocks in front of the player, and to the right a port with one wright and a chest. */
    private static void build(ServerPlayer player, BlockPos pos, Loadout tier, boolean ores) {
        DevShotSteps.wear(player, pos);
        // Only the port on the floor may send a wright, and a creative player's wrights dig at once.
        top.theillusivec4.curios.api.CuriosApi.getCuriosInventory(player)
                .ifPresent(handler -> handler.setEquippedCurio(com.wrights.drone.Wrightports.SLOT, 0, ItemStack.EMPTY));
        player.getInventory().clearContent();
        player.setGameMode(GameType.SURVIVAL);
        DevShotSteps.research(player, true, ResearchNode.values());
        ServerLevel level = Players.level(player);
        BlockPos at = player.blockPosition();
        List<BlockPos> cells = new ArrayList<>();
        for (int y = 2; y >= 0; y--) {
            for (int z = -4; z >= -5; z--) {
                for (int x = -2; x <= 2; x++) {
                    BlockPos cell = at.offset(x, y, z);
                    Block block = ores && (x + y + z & 1) == 0 ? Blocks.DIAMOND_ORE : Blocks.STONE;
                    level.setBlockAndUpdate(cell, block.defaultBlockState());
                    cells.add(cell);
                }
            }
        }
        wall = List.copyOf(cells);
        BlockPos home = at.offset(4, 0, -3);
        chestAt = at.offset(3, 0, -2);
        level.setBlockAndUpdate(home, ModBlocks.WRIGHTPORT.get().defaultBlockState());
        level.setBlockAndUpdate(chestAt, Blocks.CHEST.defaultBlockState());
        if (level.getBlockEntity(home) instanceof WrightportBlockEntity port) {
            port.assignOwner(player.getUUID(), Players.name(player.getGameProfile()));
            port.setSupplyChest(chestAt);
            port.refundEnergy(100_000);
            port.setSwarm(Swarm.EMPTY.addUnit(tier, "Digger")
                    .withModules(0, ores ? WrightModules.NONE.with(ModuleSlot.MINING, new ItemStack(ModItems.FORTUNE_MODULE_2.get())) : WrightModules.NONE));
        }
    }

    private static void start(ServerPlayer player, DigMode mode, String name) {
        ServerLevel level = Players.level(player);
        BlockPos low = wall.stream().reduce((a, b) -> new BlockPos(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ()))).orElseThrow();
        List<Schematic.Entry> entries = new ArrayList<>();
        for (BlockPos cell : wall) {
            entries.add(new Schematic.Entry((short) (cell.getX() - low.getX()), (short) (cell.getY() - low.getY()), (short) (cell.getZ() - low.getZ()), level.getBlockState(cell), false));
        }
        Schematic schematic = new Schematic(UUID.randomUUID(), "Mine - Quarry", 5, 3, 2, entries, low, low.offset(4, 2, 1), Ids.of(level.dimension()).toString(), 0, 0, 0, true);
        began = level.getGameTime();
        WrightsMod.LOGGER.info("QA: {} started: {}", name, JobManager.startMine(player, schematic, low, true, mode, "Mine - Quarry", 0));
    }

    private static void note(ServerPlayer player, String name, int shot) {
        DevShots.burstHolds = com.wrights.schematic.SchematicLibrary.get(player.level().getServer()).jobsFor(player.getUUID()).stream().anyMatch(job -> job.mining() && !job.finished());
        ServerLevel level = Players.level(player);
        long left = wall.stream().filter(cell -> !level.getBlockState(cell).isAir()).count();
        String got = "no chest";
        if (level.getBlockEntity(chestAt) instanceof ChestBlockEntity chest) {
            got = chest.countItem(Items.COBBLESTONE) + " cobblestone, " + chest.countItem(Items.DIAMOND) + " diamonds";
        }
        WrightsMod.LOGGER.info("QA: {} picture {}, tick {}: {} left, {} cracked, chest {}", name, shot, level.getGameTime() - began, left,
                DigCracks.count(level, wall.getLast(), wall.getFirst()), got);
    }
}
