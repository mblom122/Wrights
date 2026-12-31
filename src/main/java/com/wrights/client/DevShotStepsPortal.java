package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;

import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.client.DevShotSteps.Step;
import com.wrights.dig.DigMode;
import com.wrights.drone.Loadout;
import com.wrights.drone.Swarm;
import com.wrights.entity.DroneEntity;
import com.wrights.job.JobManager;
import com.wrights.platform.Ids;
import com.wrights.platform.Players;
import com.wrights.research.ResearchNode;
import com.wrights.schematic.Schematic;

/** A wright that goes to work and home through the portals of a placed port, a picture every tick, and a port with a block above it. */
final class DevShotStepsPortal {
    private static final int SHOTS = 80;
    private static final int EVERY = 1;
    private static final int BLOCKS = 2;

    private static BlockPos home = BlockPos.ZERO;
    private static BlockPos work = BlockPos.ZERO;

    private DevShotStepsPortal() {
    }

    static void add(Map<String, Step> steps) {
        steps.put("portal_trip", new Step((player, pos) -> build(player, pos), () -> { }, () -> {
            DevShots.server((player, pos) -> start(player));
            DevShots.burst(SHOTS, EVERY, shot -> DevShots.server((player, pos) -> note(player, shot)));
        }));
        Step port = steps.get("port_ranger");
        steps.put("portal_blocked", new Step((player, pos) -> {
            port.setup().accept(player, pos);
            Players.level(player).setBlockAndUpdate(pos.above(2), Blocks.STONE.defaultBlockState());
        }, port.open(), port.after()));
    }

    private static void build(ServerPlayer player, BlockPos pos) {
        DevShotSteps.wear(player, pos);
        top.theillusivec4.curios.api.CuriosApi.getCuriosInventory(player)
                .ifPresent(handler -> handler.setEquippedCurio(com.wrights.drone.Wrightports.SLOT, 0, ItemStack.EMPTY));
        player.getInventory().clearContent();
        player.setGameMode(GameType.SURVIVAL);
        DevShotSteps.research(player, true, ResearchNode.values());
        ServerLevel level = Players.level(player);
        home = player.blockPosition().offset(1, 0, -4);
        work = player.blockPosition().offset(-3, 0, -4);
        for (int i = 0; i < BLOCKS; i++) {
            level.setBlockAndUpdate(work.above(i), Blocks.STONE.defaultBlockState());
        }
        level.setBlockAndUpdate(home, ModBlocks.WRIGHTPORT.get().defaultBlockState());
        if (level.getBlockEntity(home) instanceof WrightportBlockEntity port) {
            port.assignOwner(player.getUUID(), Players.name(player.getGameProfile()));
            port.refundEnergy(100_000);
            port.setSwarm(Swarm.EMPTY.addUnit(new Loadout(3, 3, 3, 3), "Digger"));
            // Without storage nobody leaves a port.
            BlockPos chest = home.offset(2, 0, 0);
            level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState().setValue(net.minecraft.world.level.block.ChestBlock.FACING, net.minecraft.core.Direction.SOUTH));
            port.setSupplyChest(chest);
        }
    }

    private static void start(ServerPlayer player) {
        ServerLevel level = Players.level(player);
        List<Schematic.Entry> entries = new ArrayList<>();
        for (int i = 0; i < BLOCKS; i++) {
            entries.add(new Schematic.Entry((short) 0, (short) i, (short) 0, level.getBlockState(work.above(i)), false));
        }
        var column = new Schematic(UUID.randomUUID(), "Mine - Quarry", 1, BLOCKS, 1, entries, work, work.above(BLOCKS - 1), Ids.of(level.dimension()).toString(), 0, 0, 0, true);
        WrightsMod.LOGGER.info("QA: portal_trip started: {}", JobManager.startMine(player, column, work, true, DigMode.VOID, "Mine - Quarry", 0));
    }

    private static void note(ServerPlayer player, int shot) {
        var stages = Players.level(player).getEntitiesOfClass(DroneEntity.class, player.getBoundingBox().inflate(16)).stream().map(DroneEntity::portalStage).toList();
        WrightsMod.LOGGER.info("QA: portal_trip picture {}: {}", shot, stages);
    }
}
