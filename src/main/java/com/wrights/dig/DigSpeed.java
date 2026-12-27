package com.wrights.dig;

import java.util.function.IntUnaryOperator;

import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import com.wrights.drone.WrightTier;

/**
 * How long a wright takes over a block, and which blocks it can dig: as a player with the right tool, made of stone for
 * a Scout build head, iron for Ranger, diamond for Vector and netherite for Tempest. Apex takes no time at all.
 */
public final class DigSpeed {
    private DigSpeed() {
    }

    private static int tier(int fabricator) {
        return Math.clamp(fabricator, WrightTier.SCOUT, WrightTier.APEX);
    }

    /** The mining speed of the tool, 0 for no time at all. */
    private static int speed(int tier) {
        return switch (tier(tier)) {
            case WrightTier.SCOUT -> 4;
            case WrightTier.RANGER -> 6;
            case WrightTier.VECTOR -> 8;
            case WrightTier.TEMPEST -> 9;
            default -> 0;
        };
    }

    /** The most ticks one block takes, however hard it is, so that obsidian does not hold up a wright that can dig it. */
    private static int most(int tier) {
        return switch (tier(tier)) {
            case WrightTier.VECTOR -> 60;
            case WrightTier.TEMPEST -> 40;
            default -> Integer.MAX_VALUE;
        };
    }

    /** Ticks from the first crack to the break. 0 breaks at once. */
    public static int ticks(float hardness, int tier) {
        int speed = speed(tier);
        return speed == 0 || hardness <= 0F ? 0 : Math.min(most(tier), (int) Math.ceil(hardness * 30.0 / speed - 1e-4));
    }

    /** Ticks from one operation to the next, the rest a Scout takes counted in. */
    public static int pace(float hardness, int tier) {
        return Math.max(WrightTier.restTicks(tier(tier)), ticks(hardness, tier));
    }

    /** That many ticks in seconds, as short as it can be written: "0.6", "0.25". */
    public static String seconds(int ticks) {
        return new java.math.BigDecimal(ticks).divide(new java.math.BigDecimal(20)).stripTrailingZeros().toPlainString();
    }

    /**
     * Ticks a crew takes over that many blocks of one hardness, each wright on as many as its tier can at a time.
     * Without the flight between them. -1 when nobody digs.
     *
     * @param tiers the build head of each wright
     * @param atOnce how many blocks a build head of that tier does at a time
     */
    public static long jobTicks(int blocks, float hardness, int[] tiers, IntUnaryOperator atOnce) {
        if (blocks <= 0) {
            return 0;
        }
        double perTick = 0;
        for (int tier : tiers) {
            perTick += atOnce.applyAsInt(tier(tier)) / (double) pace(hardness, tier);
        }
        if (tiers.length == 1) {
            return (long) Math.ceilDiv(blocks, atOnce.applyAsInt(tier(tiers[0]))) * pace(hardness, tiers[0]);
        }
        return perTick == 0 ? -1 : (long) Math.ceil(blocks / perTick);
    }

    /** The lowest tier that gets something out of the block, or one above Apex when none does. */
    public static int needs(BlockState state) {
        for (int tier = WrightTier.SCOUT; tier <= WrightTier.APEX; tier++) {
            if (canHarvest(state, tier)) {
                return tier;
            }
        }
        return WrightTier.APEX + 1;
    }

    /** Whether a wright of that tier gets anything out of the block. Blocks that need no tool are always fine. */
    public static boolean canHarvest(BlockState state, int tier) {
        TagKey<Block> tooHard = switch (tier(tier)) {
            case WrightTier.SCOUT -> BlockTags.INCORRECT_FOR_STONE_TOOL;
            case WrightTier.RANGER -> BlockTags.INCORRECT_FOR_IRON_TOOL;
            case WrightTier.VECTOR -> BlockTags.INCORRECT_FOR_DIAMOND_TOOL;
            default -> BlockTags.INCORRECT_FOR_NETHERITE_TOOL;
        };
        return !state.requiresCorrectToolForDrops() || !state.is(tooHard);
    }
}
