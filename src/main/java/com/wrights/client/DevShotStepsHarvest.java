package com.wrights.client;

import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.AmethystClusterBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.Vec3;

import com.wrights.WrightsClientConfig;
import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.client.DevShotSteps.Step;
import com.wrights.dig.DigMode;
import com.wrights.drone.Loadout;
import com.wrights.drone.Swarm;
import com.wrights.item.ModItems;
import com.wrights.job.HarvestJobs;
import com.wrights.network.BlueprintPayloads;
import com.wrights.research.ResearchNode;

/** The pictures of Harvest crystals: its page, its quick settings, its area, wrights at work and the job that waits. */
final class DevShotStepsHarvest {
    private static BlockPos wall = BlockPos.ZERO;

    private DevShotStepsHarvest() {
    }

    static void add(Map<String, Step> steps) {
        Runnable nothing = () -> {
        };
        steps.put("harvest_page", new Step(DevShotStepsHarvest::build, () -> DevShotSteps.menuPage(new ToolPage("dig", "harvest", HoldMenuTree::build, MainMenu::open)), nothing));
        steps.put("harvest_shift", new Step(DevShotStepsHarvest::build, () -> {
            aim(3);
            Minecraft.getInstance().setScreen(new MineTweakScreen());
        }, nothing));
        steps.put("harvest_aim", new Step(DevShotStepsHarvest::build, () -> aim(3), nothing));
        steps.put("harvest_one", new Step(DevShotStepsHarvest::build, () -> aim(0), nothing));
        steps.put("harvest_live", new Step(DevShotStepsHarvest::build, () -> {
            aim(0);
            DevShots.server((player, pos) -> start(player));
        }, () -> DevShots.burst(16, 10, shot -> DevShots.server((player, pos) -> note(player, shot)))));
        // One crystal more has grown: one wright comes for it.
        steps.put("harvest_next", new Step((player, pos) -> player.serverLevel().setBlockAndUpdate(wall.offset(0, 2, 1),
                Blocks.AMETHYST_CLUSTER.defaultBlockState().setValue(AmethystClusterBlock.FACING, Direction.SOUTH)), nothing,
                () -> DevShots.burst(16, 5, shot -> DevShots.server((player, pos) -> note(player, shot)))));
        steps.put("harvest_waits", new Step((player, pos) -> {
        }, () -> DevShotSteps.menuPage("jobs"), nothing));
    }

    private static void aim(int reach) {
        WrightsClientConfig.setDigMode(DigMode.KEEP);
        WrightsClientConfig.setHarvestReach(reach);
        WrightsClientState.enterMine();
        MineTool.choose(MineTool.HARVEST);
    }

    /** A wall of budding amethyst and amethyst in front of the player, with crystals and buds on it, a port with two wrights and a chest. */
    private static void build(ServerPlayer player, BlockPos pos) {
        DevShotSteps.wear(player, pos);
        // Only the port on the floor may send wrights, and a creative player's wrights take everything at once.
        top.theillusivec4.curios.api.CuriosApi.getCuriosInventory(player)
                .ifPresent(handler -> handler.setEquippedCurio(com.wrights.drone.Wrightports.SLOT, 0, ItemStack.EMPTY));
        player.getInventory().clearContent();
        player.setGameMode(GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.CONTROLLER.get()));
        DevShotSteps.research(player, true, ResearchNode.values());
        ServerLevel level = player.serverLevel();
        BlockPos at = player.blockPosition();
        wall = at.offset(0, 1, -6);
        for (int x = -3; x <= 3; x++) {
            for (int y = -1; y <= 2; y++) {
                boolean buds = (x + y & 1) == 0;
                level.setBlockAndUpdate(wall.offset(x, y, 0), (buds ? Blocks.BUDDING_AMETHYST : Blocks.AMETHYST_BLOCK).defaultBlockState());
                Block crystal = !buds ? Blocks.AIR : (x + 3) % 3 == 0 ? Blocks.AMETHYST_CLUSTER : (x + 3) % 3 == 1 ? Blocks.LARGE_AMETHYST_BUD : Blocks.SMALL_AMETHYST_BUD;
                level.setBlockAndUpdate(wall.offset(x, y, 1), buds ? crystal.defaultBlockState().setValue(AmethystClusterBlock.FACING, Direction.SOUTH) : crystal.defaultBlockState());
            }
        }
        BlockPos home = at.offset(5, 0, -3);
        level.setBlockAndUpdate(home, ModBlocks.WRIGHTPORT.get().defaultBlockState());
        level.setBlockAndUpdate(home.west(), Blocks.CHEST.defaultBlockState());
        if (level.getBlockEntity(home) instanceof WrightportBlockEntity port) {
            port.assignOwner(player.getUUID(), player.getGameProfile().getName());
            port.setSupplyChest(home.west());
            port.refundEnergy(100_000);
            port.setSwarm(Swarm.EMPTY.addUnit(new Loadout(3, 3, 3, 3), "Amber").addUnit(new Loadout(3, 3, 3, 3), "Violet"));
        }
        player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(wall));
    }

    private static void start(ServerPlayer player) {
        // One click on each block they grow on.
        for (int x = -3; x <= 3; x++) {
            for (int y = -1; y <= 2; y++) {
                if ((x + y & 1) == 0) {
                    HarvestJobs.start(player, new BlueprintPayloads.HarvestArea(wall.offset(x, y, 0), wall.offset(x, y, 0), DigMode.KEEP, 0));
                }
            }
        }
    }

    private static void note(ServerPlayer player, int shot) {
        ServerLevel level = player.serverLevel();
        int grown = 0;
        int buds = 0;
        for (BlockPos cell : BlockPos.betweenClosed(wall.offset(-3, -1, 1), wall.offset(3, 2, 1))) {
            grown += level.getBlockState(cell).is(HarvestJobs.CLUSTERS) ? 1 : 0;
            buds += level.getBlockState(cell).getBlock() instanceof AmethystClusterBlock && !level.getBlockState(cell).is(HarvestJobs.CLUSTERS) ? 1 : 0;
        }
        int shards = level.getBlockEntity(player.blockPosition().offset(4, 0, -3)) instanceof ChestBlockEntity chest ? chest.countItem(Items.AMETHYST_SHARD) : -1;
        WrightsMod.LOGGER.info("QA: harvest picture {}: {} grown, {} buds, {} shards", shot, grown, buds, shards);
    }
}
