package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.wrights.client.DevShotSteps.Step;
import com.wrights.drone.Loadout;
import com.wrights.drone.WrightTier;
import com.wrights.entity.DroneEntity;
import com.wrights.entity.ModEntities;
import com.wrights.platform.Entities;
import com.wrights.platform.Players;
import com.wrights.platform.Levels;

import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Pictures of wrights holding blocks. Development only, see {@link DevShots}. */
final class DevShotStepsHeld {
    private static final int T = WrightTier.TEMPEST;
    private static final int A = WrightTier.APEX;
    /** How far in front of the eyes most of the wrights hang, and how far apart. */
    private static final double AWAY = 1.1D;
    private static final double APART = 0.18D;
    /** Puts the held block, not the wright, in the middle of the picture. */
    private static final double DOWN = 0.012D;
    /** The same for a row of all tiers. */
    private static final double DOWN_ROW = 0.045D;

    /** The wrights of the last picture, taken away before the next. */
    private static final List<DroneEntity> SHOWN = new ArrayList<>();
    /** Degrees from the bottom of the picture to the top. The option itself refuses less than 30. */
    private static int fov;

    private DevShotStepsHeld() {
    }

    static void add(Map<String, Step> steps) {
        int[] both = {T, A};
        ItemLike stone = Blocks.STONE_BRICKS;
        steps.put("held_tiers", step(6000, 25, AWAY, 0.0D, DOWN_ROW, APART, 200.0F, new int[] {WrightTier.SCOUT, WrightTier.RANGER, WrightTier.VECTOR, T, A}, stone, stone, stone, stone, stone));
        steps.put("held_side", step(6000, 19, AWAY, 0.0D, DOWN, 0.25D, 110.0F, both, Blocks.OAK_PLANKS, Blocks.BRICKS));
        steps.put("held_day", step(6000, 9, AWAY, 0.0D, both, Blocks.OAK_PLANKS, Blocks.OAK_PLANKS));
        steps.put("held_night", step(18000, 9, AWAY, 0.0D, both, Blocks.OAK_PLANKS, Blocks.OAK_PLANKS));
        steps.put("held_below", step(6000, 9, AWAY, 0.4D, both, Blocks.BRICKS, Blocks.BRICKS));
        steps.put("held_white", step(6000, 9, AWAY, 0.0D, both, Blocks.QUARTZ_BLOCK, Blocks.QUARTZ_BLOCK));
        steps.put("held_close_tempest", step(6000, 5, AWAY, 0.0D, new int[] {T}, Blocks.OAK_PLANKS));
        steps.put("held_close_apex", step(6000, 5, AWAY, 0.0D, new int[] {A}, Blocks.OAK_PLANKS));
        // A block drawn as a block entity, a see-through one, one that is no full cube, and an item.
        steps.put("held_chest", step(6000, 9, AWAY, 0.0D, both, Blocks.CHEST, Blocks.CHEST));
        steps.put("held_glass", step(6000, 9, AWAY, 0.0D, both, Blocks.GLASS, Blocks.BLUE_STAINED_GLASS));
        steps.put("held_odd", step(6000, 9, AWAY, 0.0D, both, Blocks.OAK_STAIRS, Items.RAW_IRON));
        // Lower than a full block: its top is still where the light ends.
        steps.put("held_low", step(6000, 25, AWAY, 0.0D, DOWN_ROW, APART, 200.0F, new int[] {WrightTier.VECTOR, T, A, T, A}, Blocks.STONE_SLAB, Blocks.STONE_SLAB, Blocks.STONE_SLAB, Blocks.RED_CARPET, Blocks.RED_CARPET));
        // As a player sees them from a few blocks off, and zoomed in on where only the film is left.
        steps.put("held_far", step(6000, 70, 3.0D, 0.0D, both, Blocks.OAK_PLANKS, Blocks.OAK_PLANKS));
        steps.put("held_film", step(6000, 2, 12.0D, 0.0D, both, Blocks.OAK_PLANKS, Blocks.OAK_PLANKS));
    }

    private static void zoom(ViewportEvent.ComputeFov event) {
        event.setFOV(fov);
    }

    /** Eight pictures of the wrights side by side in front of the player, so the light can be seen moving. */
    private static Step step(int time, int degrees, double away, double up, int[] tiers, ItemLike... held) {
        return step(time, degrees, away, up, DOWN, APART, 200.0F, tiers, held);
    }

    private static Step step(int time, int degrees, double away, double up, double down, double apart, float yaw, int[] tiers, ItemLike... held) {
        return new Step((player, pos) -> {
            Levels.setTime(Players.level(player), time);
            for (BlockPos clear : BlockPos.betweenClosed(player.blockPosition().offset(-2, 0, 1), player.blockPosition().offset(2, 3, 3))) {
                Players.level(player).setBlockAndUpdate(clear, Blocks.AIR.defaultBlockState());
            }
        }, () -> {
            Minecraft minecraft = Minecraft.getInstance();
            minecraft.options.setCameraType(CameraType.FIRST_PERSON);
            if (fov == 0) {
                NeoForge.EVENT_BUS.addListener(DevShotStepsHeld::zoom);
            }
            fov = degrees;
            SHOWN.forEach(DroneEntity::discard);
            SHOWN.clear();
            minecraft.options.hideGui = true;
            // Looks south, up at the wrights when they hang higher.
            minecraft.player.setYRot(0.0F);
            minecraft.player.setXRot((float) -Math.toDegrees(Math.atan2(up, away)));
            Vec3 eyes = minecraft.player.getEyePosition();
            for (int i = 0; i < tiers.length; i++) {
                int t = tiers[i];
                DroneEntity drone = new DroneEntity(ModEntities.DRONE.get(), minecraft.level);
                drone.setParts(new Loadout(t, t, t, t, 4));
                drone.setWorkStatus(new ItemStack(held[i]), ItemStack.EMPTY, 0);
                // Tier by tier from the left, which is east when looking south.
                Entities.put(drone, eyes.x + ((tiers.length - 1) / 2.0D - i) * apart, eyes.y + up - down, eyes.z + away, yaw, 0.0F);
                minecraft.level.addEntity(drone);
                SHOWN.add(drone);
            }
        }, () -> DevShots.burst(8, 3));
    }
}
