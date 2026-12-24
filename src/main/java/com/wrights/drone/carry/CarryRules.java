package com.wrights.drone.carry;

import java.util.Locale;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BubbleColumnBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

import com.wrights.WrightsMod;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.job.CellPlacement;

/**
 * Which blocks a wright may lift. Carry is the one way past the protection of blocks that are never dug, so
 * this list is short on purpose. Blocks that other mods lock in place ({@code c:relocation_not_supported}) can be lifted.
 */
public final class CarryRules {
    public static final TagKey<Block> NEVER_CARRY = TagKey.create(Registries.BLOCK,
            ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "never_carry"));

    /** Why a block stays where it is. */
    public enum Refusal {
        NONE, AIR, FLUID, UNBREAKABLE, MULTI_PART, FORBIDDEN, OTHERS_PORT, CLAIMED;

        public String langKey() {
            return "message.wrights.carry_refused_" + name().toLowerCase(Locale.ROOT);
        }

        public Component text() {
            return Component.translatable(langKey());
        }
    }

    private CarryRules() {
    }

    /** Everything that can be asked without side effects. The break event is posted at the pick up itself. */
    public static Refusal check(ServerLevel level, BlockPos pos, BlockState state, ServerPlayer player) {
        // Before the block itself: a Wrightport is two blocks high, and whose it is says more than that.
        BlockPos base = state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)
                && state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER
                        ? pos.below() : pos;
        if (level.getBlockEntity(base) instanceof WrightportBlockEntity port && port.owner() != null && !port.owner().equals(player.getUUID())) {
            return Refusal.OTHERS_PORT;
        }
        Refusal block = block(level, pos, state);
        if (block != Refusal.NONE) {
            return block;
        }
        return CellPlacement.canBuild(player, level, pos) ? Refusal.NONE : Refusal.CLAIMED;
    }

    /** The part that needs no player, so the client's aim preview can ask it too. */
    public static Refusal block(BlockGetter level, BlockPos pos, BlockState state) {
        if (state.isAir()) {
            return Refusal.AIR;
        }
        if (state.getBlock() instanceof LiquidBlock || state.getBlock() instanceof BubbleColumnBlock) {
            return Refusal.FLUID;
        }
        if (state.is(NEVER_CARRY)) {
            return Refusal.FORBIDDEN;
        }
        if (multiPart(state)) {
            return Refusal.MULTI_PART;
        }
        return state.getDestroySpeed(level, pos) < 0.0F ? Refusal.UNBREAKABLE : Refusal.NONE;
    }

    private static boolean multiPart(BlockState state) {
        return state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)
                || state.hasProperty(BlockStateProperties.BED_PART)
                || state.is(Blocks.PISTON_HEAD)
                || state.is(Blocks.MOVING_PISTON)
                || state.getBlock() instanceof PistonBaseBlock && state.getValue(PistonBaseBlock.EXTENDED);
    }
}
