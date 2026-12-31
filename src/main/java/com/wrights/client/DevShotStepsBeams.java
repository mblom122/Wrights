package com.wrights.client;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import com.wrights.block.ModBlocks;
import com.wrights.block.ResearchLabBlockEntity;
import com.wrights.client.DevShotSteps.Step;
import com.wrights.item.ModItems;
import com.wrights.platform.Players;
import com.wrights.power.BeamLinkBlock;
import com.wrights.power.BeamLinkBlockEntity;
import com.wrights.power.BeamLinking;
import com.wrights.power.BeamMode;
import com.wrights.power.CoalGeneratorBlockEntity;
import com.wrights.platform.Levels;

/**
 * Beams with and without power side by side, by day and by night, and the texts while links are joined.
 * Development only, see {@link DevShots}.
 */
final class DevShotStepsBeams {
    private static final Map<String, BlockPos> LINKS = new HashMap<>();
    private static BlockPos base;

    private DevShotStepsBeams() {
    }

    static void add(Map<String, Step> steps) {
        steps.put("beams_day", new Step((player, pos) -> scene(player, 6000), () -> {
        }, () -> DevShots.burst(26, 10, DevShotStepsBeams::show)));
        steps.put("beams_night", new Step((player, pos) -> scene(player, 18000), () -> {
        }, () -> DevShots.burst(9, 10, DevShotStepsBeams::show)));
    }

    private static void scene(ServerPlayer player, int time) {
        ServerLevel level = Players.level(player);
        Levels.setTime(level, time);
        level.setWeatherParameters(6000, 0, false, false);
        if (base == null) {
            base = player.blockPosition().atY(Math.max(120, player.blockPosition().getY() + 40));
        }
        for (BlockPos at : BlockPos.betweenClosed(base.offset(-2, -1, -4), base.offset(14, 6, 12))) {
            level.setBlock(at, at.getY() < base.getY() ? Blocks.SMOOTH_STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2);
        }
        player.setGameMode(GameType.CREATIVE);
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        // From the back: a line with power, the same without, one without that turns, and Send to Receive to Send with power.
        link(player, "live from", 0, 0, 0, true, BeamMode.SEND);
        link(player, "live to", 10, 0, 0, false, BeamMode.RECEIVE);
        link(player, "rest from", 0, 0, 3, false, BeamMode.SEND);
        link(player, "rest to", 10, 0, 3, false, BeamMode.RECEIVE);
        link(player, "turn from", 0, 0, 6, false, BeamMode.SEND);
        link(player, "turn to", 10, 2, 7, false, BeamMode.RECEIVE);
        link(player, "a", 0, 0, 10, true, BeamMode.SEND);
        link(player, "b", 4, 0, 10, false, BeamMode.RECEIVE);
        link(player, "c", 8, 0, 10, true, BeamMode.SEND);
        link(player, "d", 12, 0, 10, false, BeamMode.RECEIVE);
        for (String[] pair : new String[][] {{"live from", "live to"}, {"rest from", "rest to"}, {"turn from", "turn to"}, {"a", "b"}, {"b", "c"}, {"c", "d"}}) {
            at(level, pair[0]).connect(LINKS.get(pair[1]));
        }
        flow(level);
        stand(player, 5.5, 5.0, 16.0, 40.0F);
    }

    private static void link(ServerPlayer player, String name, int x, int y, int z, boolean generator, BeamMode mode) {
        ServerLevel level = Players.level(player);
        BlockPos host = base.offset(x, y, z);
        level.setBlockAndUpdate(host, generator ? ModBlocks.COAL_GENERATOR.get().defaultBlockState() : ModBlocks.RESEARCH_LAB.get().defaultBlockState());
        BlockState state = ModBlocks.BEAM_LINK.get().defaultBlockState().setValue(BeamLinkBlock.FACING, Direction.UP).setValue(BeamLinkBlock.MODE, mode);
        level.setBlockAndUpdate(host.above(), state);
        LINKS.put(name, host.above());
        at(level, name).claim(player);
    }

    private static BeamLinkBlockEntity at(ServerLevel level, String name) {
        return (BeamLinkBlockEntity) level.getBlockEntity(LINKS.get(name));
    }

    /** Keeps the generators full and the machines hungry. */
    private static void flow(ServerLevel level) {
        for (BlockPos link : LINKS.values()) {
            if (level.getBlockEntity(link.below()) instanceof CoalGeneratorBlockEntity generator) {
                generator.buffer().add(1_000_000);
            } else if (level.getBlockEntity(link.below()) instanceof ResearchLabBlockEntity machine) {
                machine.power().set(0);
            }
        }
    }

    private static void stand(ServerPlayer player, double x, double y, double z, float pitch) {
        player.getAbilities().flying = true;
        player.onUpdateAbilities();
        Players.teleport(player, Players.level(player), base.getX() + x, base.getY() + y, base.getZ() + z, 180.0F, pitch);
    }

    private static void show(int shot) {
        if (shot == 17) {
            WrightsClientState.enterLink();
        }
        DevShots.server((player, pos) -> {
            ServerLevel level = Players.level(player);
            flow(level);
            switch (shot) {
                // Close to the line without power, with the one with power behind it: four pictures of the lights on their way.
                case 1 -> stand(player, 5.5, 0.6, 5.4, 12.0F);
                case 5 -> stand(player, 5.5, 2.2, 10.0, 22.0F);
                case 7 -> stand(player, 6.5, 2.0, 14.5, 18.0F);
                // Jade on the Receive link in the middle, and then on the Send link it helps.
                case 9 -> stand(player, 4.5, 0.0, 12.6, 2.0F);
                case 12 -> stand(player, 8.5, 0.0, 12.6, 2.0F);
                // The texts: the first click, turned round, and the click in an order that gives no power.
                case 16 -> player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.CONTROLLER.get()));
                case 18 -> click(player, "a");
                case 19, 20 -> {
                }
                case 21 -> click(player, "live from");
                case 22 -> {
                    click(player, "live to");
                    click(player, "live from");
                }
                case 23 -> {
                    click(player, "live from");
                    click(player, "live to");
                }
                case 24 -> {
                    click(player, "c");
                    click(player, "a");
                }
                default -> {
                }
            }
        });
    }

    private static void click(ServerPlayer player, String name) {
        BeamLinking.click(player, at(Players.level(player), name));
    }
}
