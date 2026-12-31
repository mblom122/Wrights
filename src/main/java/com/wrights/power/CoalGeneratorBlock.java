package com.wrights.power;

import org.jetbrains.annotations.Nullable;

import com.mojang.serialization.MapCodec;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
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
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import com.wrights.block.ModBlockEntities;
import com.wrights.platform.Results;
import net.minecraft.world.level.block.state.properties.EnumProperty;

/**
 * Burns furnace fuel into Forge Energy and hands it to the blocks that touch it. While it burns its fire glows, smoke rises from the
 * chimney and it gives light. The three lamps over the fire show its owner's Hotter Burn research.
 */
public class CoalGeneratorBlock extends BaseEntityBlock {
    public static final MapCodec<CoalGeneratorBlock> CODEC = simpleCodec(CoalGeneratorBlock::new);
    /** The side with the fire. The model is built with it to the south. */
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty LIT = BlockStateProperties.LIT;
    /** The owner's Hotter Burn research, 0 to 3: that many lamps are lit. */
    public static final IntegerProperty LEVEL = IntegerProperty.create("level", 0, CoalBurn.TOP_LEVEL);
    /** The middle of the chimney's mouth in model pixels, with the fire to the south. */
    private static final double CHIMNEY_X = 4.6;
    private static final double CHIMNEY_Z = 5.0;
    /**
     * The chimney's smoke: one small, light puff in this many of the block's animation ticks. 1 is the most smoke.
     * To get the old dark column back, set this to 1 and {@link #SMOKE_DARK} to true.
     */
    static final int SMOKE_ONE_PUFF_IN = 3;
    /** True for the dark smoke of a furnace with a large cloud now and then, false for small light puffs. */
    static final boolean SMOKE_DARK = false;

    private static final VoxelShape SHAPE = Shapes.or(Block.box(0.3, 0, 0.3, 15.7, 1.2, 15.7), Block.box(1.5, 1.2, 1.5, 14.5, 9.4, 14.5), Block.box(1.2, 9.4, 1.2, 14.8, 10.4, 14.8)).optimize();

    public CoalGeneratorBlock(Properties properties) {
        super(properties.strength(3.0F, 6.0F).sound(SoundType.METAL).mapColor(MapColor.METAL).noOcclusion().requiresCorrectToolForDrops()
                .lightLevel(state -> state.getValue(LIT) ? 13 : 0));
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.SOUTH).setValue(LIT, false).setValue(LEVEL, 0));
    }

    @Override
    protected MapCodec<CoalGeneratorBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, LIT, LEVEL);
    }

    @Override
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
        return SHAPE;
    }

    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return false;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new CoalGeneratorBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide() ? null : createTickerHelper(type, ModBlockEntities.COAL_GENERATOR.get(), CoalGeneratorBlockEntity::serverTick);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (placer instanceof Player player && level.getBlockEntity(pos) instanceof CoalGeneratorBlockEntity generator) {
            generator.claim(player);
        }
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer server && level.getBlockEntity(pos) instanceof CoalGeneratorBlockEntity generator) {
            generator.claim(player);
            server.openMenu(generator);
        }
        return Results.done(level.isClientSide());
    }

    /** Where a point of the model is in the world, for a block that faces {@code facing}. X and z in pixels. */
    static double[] turned(Direction facing, double x, double z) {
        return switch (facing) {
            case WEST -> new double[] {16 - z, x};
            case NORTH -> new double[] {16 - x, 16 - z};
            case EAST -> new double[] {z, 16 - x};
            default -> new double[] {x, z};
        };
    }

    /** Smoke from the chimney, a spark at the fire and a quiet crackle, only while it burns. */
    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (!state.getValue(LIT)) {
            return;
        }
        Direction facing = state.getValue(FACING);
        double[] chimney = turned(facing, CHIMNEY_X, CHIMNEY_Z);
        double x = pos.getX() + chimney[0] / 16.0 + (random.nextDouble() - 0.5) * 0.08;
        double z = pos.getZ() + chimney[1] / 16.0 + (random.nextDouble() - 0.5) * 0.08;
        if (random.nextInt(SMOKE_ONE_PUFF_IN) == 0) {
            level.addParticle(SMOKE_DARK ? ParticleTypes.SMOKE : ParticleTypes.WHITE_SMOKE, x, pos.getY() + 1.02, z, 0.0, 0.03, 0.0);
            if (SMOKE_DARK && random.nextInt(3) == 0) {
                level.addParticle(ParticleTypes.LARGE_SMOKE, x, pos.getY() + 1.05, z, 0.0, 0.02, 0.0);
            }
        }
        if (random.nextInt(4) == 0) {
            double[] fire = turned(facing, 5.5 + random.nextDouble() * 5.0, 15.1);
            level.addParticle(ParticleTypes.SMALL_FLAME, pos.getX() + fire[0] / 16.0, pos.getY() + (2.4 + random.nextDouble() * 3.4) / 16.0, pos.getZ() + fire[1] / 16.0, 0.0, 0.0, 0.0);
        }
        if (random.nextInt(12) == 0) {
            level.playLocalSound(pos.getX() + 0.5, pos.getY() + 0.4, pos.getZ() + 0.5, SoundEvents.FURNACE_FIRE_CRACKLE, SoundSource.BLOCKS, 0.5F, 0.9F + random.nextFloat() * 0.2F, false);
        }
    }

    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    /** How full its fuel slot is, as a furnace's. */
    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        if (!(level.getBlockEntity(pos) instanceof CoalGeneratorBlockEntity generator)) {
            return 0;
        }
        ItemStack fuel = generator.fuel().getStackInSlot(0);
        return fuel.isEmpty() ? 0 : 1 + fuel.getCount() * 14 / Math.max(1, fuel.getMaxStackSize());
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock())) {
            if (level.getBlockEntity(pos) instanceof CoalGeneratorBlockEntity generator) {
                Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), generator.fuel().getStackInSlot(0));
                Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), generator.charging().item());
            }
            level.updateNeighbourForOutputSignal(pos, this);
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }
}
