package com.wrights.block;

import javax.annotation.Nullable;

import com.mojang.serialization.MapCodec;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;

/** The Research Lab block. Right-click opens the research tree of the player who placed it. */
public class ResearchLabBlock extends BaseEntityBlock {
    public static final MapCodec<ResearchLabBlock> CODEC = simpleCodec(ResearchLabBlock::new);

    public ResearchLabBlock(Properties properties) {
        super(properties.strength(3.0F, 6.0F).sound(SoundType.COPPER).mapColor(MapColor.COLOR_CYAN).noOcclusion());
    }

    @Override
    protected MapCodec<ResearchLabBlock> codec() {
        return CODEC;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ResearchLabBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, ModBlockEntities.RESEARCH_LAB.get(), ResearchLabBlockEntity::serverTick);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (placer instanceof Player player && level.getBlockEntity(pos) instanceof ResearchLabBlockEntity lab) {
            lab.assignOwner(player.getUUID(), player.getGameProfile().getName());
        }
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer server && level.getBlockEntity(pos) instanceof ResearchLabBlockEntity lab) {
            if (lab.owner() == null) {
                // Placed by a machine or a command: it works for the first player to open it.
                lab.assignOwner(server.getUUID(), server.getGameProfile().getName());
            }
            boolean mine = lab.ownedBy(server);
            String ownerName = lab.ownerName();
            server.openMenu(lab, buffer -> {
                buffer.writeBlockPos(pos);
                buffer.writeBoolean(mine);
                buffer.writeUtf(ownerName, 64);
            });
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof ResearchLabBlockEntity lab) {
            Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), lab.samples().getStackInSlot(0));
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }
}
