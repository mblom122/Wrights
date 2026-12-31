package com.wrights.block;

import com.wrights.platform.Results;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import javax.annotation.Nullable;

import com.mojang.serialization.MapCodec;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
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
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The Basic Assembler: a bench whose arm builds wrights and upgrades them, up to Vector. Its front faces the player who
 * placed it. BasicAssemblerRenderer draws all of it.
 */
public class BasicAssemblerBlock extends BaseEntityBlock {
    public static final MapCodec<BasicAssemblerBlock> CODEC = simpleCodec(BasicAssemblerBlock::new);
    /** The side with the drawers. The model is built with it to the south. */
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;

    /** From the start of a run to its end, but not while it waits for room. The lamp is lit then. */
    public static final BooleanProperty WORKING = BooleanProperty.create("working");
    private static final int LAMP = 11;

    /** The bench, and the shoulder of the arm at its back, in model pixels with the front to the south. */
    private static final double[][] PARTS = {
            {0.0, 0.0, 0.0, 16.0, 9.7, 16.0},
            {11.5, 9.7, 1.25, 15.5, 13.0, 5.25},
    };
    private static final VoxelShape SOUTH = shape(0);
    private static final VoxelShape WEST = shape(1);
    private static final VoxelShape NORTH = shape(2);
    private static final VoxelShape EAST = shape(3);

    public BasicAssemblerBlock(Properties properties) {
        super(properties.strength(2.5F, 6.0F).sound(SoundType.COPPER).mapColor(MapColor.COLOR_ORANGE).noOcclusion()
                .lightLevel(state -> state.getValue(WORKING) ? LAMP : 0));
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.SOUTH).setValue(WORKING, false));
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
    protected MapCodec<BasicAssemblerBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, WORKING);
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
        return RenderShape.ENTITYBLOCK_ANIMATED;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new BasicAssemblerBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return createTickerHelper(type, ModBlockEntities.BASIC_ASSEMBLER.get(),
                level.isClientSide() ? BasicAssemblerBlockEntity::clientTick : BasicAssemblerBlockEntity::serverTick);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer server && level.getBlockEntity(pos) instanceof BasicAssemblerBlockEntity bench) {
            server.openMenu(bench);
        }
        return Results.done(level.isClientSide());
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof BasicAssemblerBlockEntity bench) {
            for (int slot = 0; slot < bench.items().getSlots(); slot++) {
                ItemStack stack = bench.items().getStackInSlot(slot);
                bench.items().setStackInSlot(slot, ItemStack.EMPTY);
                Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), stack);
            }
            for (ItemStack stack : bench.make().empty()) {
                Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), stack);
            }
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }
}
