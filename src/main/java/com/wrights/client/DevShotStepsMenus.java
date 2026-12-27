package com.wrights.client;

import java.util.List;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;

import com.wrights.WrightsClientConfig;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.client.DevShotSteps.Step;
import com.wrights.drone.Swarm;
import com.wrights.drone.Wrightports;
import com.wrights.item.ModItems;
import com.wrights.network.BlueprintPayloads;
import com.wrights.research.ResearchNode;

/** The pictures of the Shift menu, the quick settings, the editor for a copy, and Ports nearby. */
final class DevShotStepsMenus {
    private DevShotStepsMenus() {
    }

    static void add(Map<String, Step> steps) {
        shift(steps, "hold_quarry", MineTool.QUARRY, Blocks.STONE, () -> { });
        shift(steps, "hold_other", MineTool.QUARRY, Blocks.STONE, () -> WrightsInput.HOLD_MENU.scroll(1));
        shift(steps, "hold_harvest", MineTool.HARVEST, Blocks.STONE, () -> { });
        shift(steps, "hold_answer", MineTool.HARVEST, Blocks.STONE, () -> {
            // A role for a chest has none: the first click chooses it, and the next one asks for them.
            WrightsInput.HOLD_MENU.openTop();
            DevShotStepsChests.pick("storage");
            WrightsInput.HOLD_MENU.enter();
            WrightsInput.HOLD_MENU.click(WrightsInput::hasSettings);
            if (WrightsInput.HOLD_MENU.click(WrightsInput::hasSettings) == HoldMenu.Act.NO_SETTINGS) {
                HoldMenuHud.say(net.minecraft.network.chat.Component.translatable(WrightsInput.noSettings(WrightsInput.HOLD_MENU.path())));
            }
        });
        shift(steps, "hold_bed", MineTool.QUARRY, Blocks.RED_BED, () -> { });
        shift(steps, "hold_bell", MineTool.QUARRY, Blocks.BELL, () -> { });
        shift(steps, "hold_chest", MineTool.QUARRY, Blocks.CHEST, () -> { });
        for (Block block : new Block[] {Blocks.RED_BED, Blocks.CHEST, Blocks.REINFORCED_DEEPSLATE}) {
            String name = "aim_" + net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block).getPath();
            steps.put(name, new Step((player, pos) -> stand(player, pos, block), () -> aim(MineTool.QUARRY), () -> { }));
        }
        for (int reach : new int[] {0, 1, 3, 16}) {
            quick(steps, "quick_harvest_" + reach, () -> {
                WrightsClientConfig.setHarvestReach(reach);
                aim(MineTool.HARVEST);
                Minecraft.getInstance().setScreen(new MineTweakScreen());
            });
        }
        for (int width : new int[] {1, 5}) {
            quick(steps, "quick_tunnel_" + width, () -> {
                WrightsClientConfig.setDigWidth(width);
                aim(MineTool.TUNNEL);
                Minecraft.getInstance().setScreen(new MineTweakScreen());
            });
        }
        quick(steps, "copy_save", () -> {
            java.util.UUID id = java.util.UUID.randomUUID();
            List<BlueprintPayloads.Bit> bits = new java.util.ArrayList<>();
            for (int at = 0; at < 9; at++) {
                bits.add(new BlueprintPayloads.Bit((short) (at % 3), (short) 0, (short) (at / 3), Block.getId(Blocks.OAK_PLANKS.defaultBlockState())));
            }
            WrightsClientState.markRestorePlacement();
            WrightsClientState.applyCopyHeld(new BlueprintPayloads.CopyHeld(id, false));
            WrightsClientState.applyPreview(new BlueprintPayloads.Preview(id, "Copy 1", 3, 1, 3, 9, false, false, bits, 1, 0, 1, true, true,
                    true, false, false, false, true, false));
        });
        steps.put("ports_near", new Step((player, pos) -> {
            DevShotSteps.menuPlayer(player, pos);
            ItemStack worn = Wrightports.worn(player);
            Swarm.write(worn, Swarm.EMPTY);
            BlockPos at = player.blockPosition().south(2);
            DevShotSteps.hangar(player, at);
            if (player.serverLevel().getBlockEntity(at) instanceof WrightportBlockEntity port) {
                port.setSwarm(DevShotStepsDig.crew());
            }
            DevShotSteps.research(player, true, ResearchNode.values());
        }, () -> { }, () -> DevShotSteps.menuPage("wrights")));
    }

    private static void quick(Map<String, Step> steps, String name, Runnable open) {
        steps.put(name, new Step((player, pos) -> stand(player, pos, Blocks.STONE), () -> { }, open));
    }

    /** Shift is held over that block for as long as it takes the menu to come up by itself. */
    private static void shift(Map<String, Step> steps, String name, int style, Block block, Runnable then) {
        steps.put(name, new Step((player, pos) -> {
            // The menu of the picture before closes first, or it would stay open over any block.
            Minecraft.getInstance().execute(() -> Minecraft.getInstance().options.keyShift.setDown(false));
            stand(player, pos, block);
        }, () -> {
            aim(style);
            Minecraft.getInstance().options.keyShift.setDown(true);
        }, then));
    }

    private static void aim(int style) {
        Minecraft game = Minecraft.getInstance();
        game.options.keyShift.setDown(false);
        MineTool.choose(style);
        WrightsClientState.enterMine();
        game.player.setYRot(0);
        game.player.setXRot(4);
    }

    private static void stand(ServerPlayer player, BlockPos pos, Block block) {
        DevShotSteps.menuPlayer(player, pos);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.CONTROLLER.get()));
        BlockPos at = player.blockPosition().offset(0, 1, 2);
        BlockState state = block.defaultBlockState();
        player.serverLevel().setBlockAndUpdate(at.below(), Blocks.STONE.defaultBlockState());
        if (block instanceof BedBlock) {
            state = state.setValue(BedBlock.FACING, Direction.EAST);
            player.serverLevel().setBlock(at.east(), state.setValue(BedBlock.PART, BedPart.HEAD), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
        player.serverLevel().setBlock(at, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }
}
