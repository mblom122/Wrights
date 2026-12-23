package com.wrights.block;

import javax.annotation.Nullable;

import com.mojang.serialization.MapCodec;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The Research Lab block (the Holo-Forge). Right-click opens the research tree of the player who placed it.
 * Its Analysis Bay faces the player who placed it; the hologram over the projector is drawn by ResearchLabRenderer.
 */
public class ResearchLabBlock extends BaseEntityBlock {
    public static final MapCodec<ResearchLabBlock> CODEC = simpleCodec(ResearchLabBlock::new);
    /** The side with the Analysis Bay. The model is built with it to the south. */
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    /** Body, back console, projector and front console, in model pixels with the bay to the south. */
    private static final double[][] PARTS = {
            {0.0, 0.0, 0.0, 16.0, 11.0, 16.0},
            {0.3, 11.0, 0.3, 11.4, 14.3, 3.2},
            {3.3, 11.0, 3.1, 11.9, 12.3, 11.7},
            {8.0, 11.0, 11.6, 14.4, 12.6, 15.3},
    };
    private static final VoxelShape SOUTH = shape(0);
    private static final VoxelShape WEST = shape(1);
    private static final VoxelShape NORTH = shape(2);
    private static final VoxelShape EAST = shape(3);

    public ResearchLabBlock(Properties properties) {
        super(properties.strength(3.0F, 6.0F).sound(SoundType.COPPER).mapColor(MapColor.COLOR_CYAN).noOcclusion());
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.SOUTH));
    }

    /** The parts turned clockwise (seen from above) by {@code quarters} quarter turns, as the blockstate turns the model. */
    private static VoxelShape shape(int quarters) {
        VoxelShape out = Shapes.empty();
        for (double[] p : PARTS) {
            double x0 = p[0], z0 = p[2], x1 = p[3], z1 = p[5];
            for (int i = 0; i < quarters; i++) {
                double nx0 = 16.0 - z1, nx1 = 16.0 - z0, nz0 = x0, nz1 = x1;
                x0 = nx0;
                x1 = nx1;
                z0 = nz0;
                z1 = nz1;
            }
            out = Shapes.or(out, Block.box(x0, p[1], z0, x1, p[4], z1));
        }
        return out.optimize();
    }

    @Override
    protected MapCodec<ResearchLabBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    @Nullable
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return switch (state.getValue(FACING)) {
            case WEST -> WEST;
            case NORTH -> NORTH;
            case EAST -> EAST;
            default -> SOUTH;
        };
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
