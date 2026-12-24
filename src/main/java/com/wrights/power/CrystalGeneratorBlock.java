package com.wrights.power;

import org.jetbrains.annotations.Nullable;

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
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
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
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import com.wrights.block.ModBlockEntities;

/**
 * The late generator: a ring on a foot, two blocks high, that burns raw amethyst into Forge Energy round a crystal that floats in
 * its middle. The lower block holds everything and draws all of it; the upper block keeps the room and passes clicks, pipes and
 * power on to the lower one.
 */
public class CrystalGeneratorBlock extends BaseEntityBlock {
    public static final MapCodec<CrystalGeneratorBlock> CODEC = simpleCodec(CrystalGeneratorBlock::new);
    /** The side one face of the ring looks to. The model is built with it to the south. */
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final EnumProperty<DoubleBlockHalf> HALF = BlockStateProperties.DOUBLE_BLOCK_HALF;
    public static final BooleanProperty LIT = BlockStateProperties.LIT;
    /** Whether its owner has the Resonance Overdrive research. */
    public static final BooleanProperty OVERDRIVE = BooleanProperty.create("overdrive");

    // One shape for both blocks, so it outlines and collides as one machine. The ring stands across the x axis here.
    private static final VoxelShape ALONG_X = Shapes.or(Block.box(2, 0, 2, 14, 4, 14), Block.box(4.5, 4, 4.5, 11.5, 11.7, 11.5), Block.box(0.5, 11.5, 4.5, 15.5, 28.2, 11.5)).optimize();
    private static final VoxelShape ALONG_Z = Shapes.or(Block.box(2, 0, 2, 14, 4, 14), Block.box(4.5, 4, 4.5, 11.5, 11.7, 11.5), Block.box(4.5, 11.5, 0.5, 11.5, 28.2, 15.5)).optimize();

    public CrystalGeneratorBlock(Properties properties) {
        super(properties.strength(4.0F, 9.0F).sound(SoundType.METAL).mapColor(MapColor.COLOR_PURPLE).noOcclusion().requiresCorrectToolForDrops()
                .pushReaction(PushReaction.BLOCK).lightLevel(state -> !state.getValue(LIT) ? 0 : state.getValue(OVERDRIVE) ? 15 : 13));
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.SOUTH).setValue(HALF, DoubleBlockHalf.LOWER).setValue(LIT, false).setValue(OVERDRIVE, false));
    }

    @Override
    protected MapCodec<CrystalGeneratorBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, HALF, LIT, OVERDRIVE);
    }

    public static boolean isUpper(BlockState state) {
        return state.hasProperty(HALF) && state.getValue(HALF) == DoubleBlockHalf.UPPER;
    }

    /** The block that holds the generator: itself for the lower half, the one below for the upper. */
    public static BlockPos base(BlockState state, BlockPos pos) {
        return isUpper(state) ? pos.below() : pos;
    }

    /** The generator a block of one stands for, from either of its two blocks. */
    @Nullable
    public static CrystalGeneratorBlockEntity at(BlockGetter level, BlockPos pos, BlockState state) {
        return state.getBlock() instanceof CrystalGeneratorBlock && level.getBlockEntity(base(state, pos)) instanceof CrystalGeneratorBlockEntity generator ? generator : null;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockPos pos = context.getClickedPos();
        Level level = context.getLevel();
        if (pos.getY() >= level.getMaxBuildHeight() - 1 || !level.getBlockState(pos.above()).canBeReplaced(context)) {
            return null;
        }
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        level.setBlock(pos.above(), state.setValue(HALF, DoubleBlockHalf.UPPER), Block.UPDATE_ALL);
        if (placer instanceof Player player && level.getBlockEntity(pos) instanceof CrystalGeneratorBlockEntity generator) {
            generator.claim(player);
        }
    }

    /** The top goes with the bottom. A bottom that lost its top, as to an explosion, gets it back when there is room. */
    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        if (isUpper(state) && direction == Direction.DOWN && !(neighbor.is(this) && !isUpper(neighbor))) {
            return Blocks.AIR.defaultBlockState();
        }
        if (!isUpper(state) && direction == Direction.UP && !neighbor.is(this) && neighbor.canBeReplaced() && !level.isClientSide()) {
            level.setBlock(neighborPos, state.setValue(HALF, DoubleBlockHalf.UPPER), Block.UPDATE_ALL);
        }
        return super.updateShape(state, direction, neighbor, level, pos, neighborPos);
    }

    /** Breaking the top breaks the generator below it, with the same drops as breaking the generator. */
    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide) {
            BlockPos other = isUpper(state) ? pos.below() : pos.above();
            BlockState there = level.getBlockState(other);
            if (there.is(this) && isUpper(there) != isUpper(state)) {
                if (isUpper(state)) {
                    level.destroyBlock(other, !player.isCreative(), player);
                } else {
                    // The top first, so it is not put back while the bottom goes.
                    level.setBlock(other, Blocks.AIR.defaultBlockState(), Block.UPDATE_SUPPRESS_DROPS | Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                }
            }
        }
        return super.playerWillDestroy(level, pos, state, player);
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
        VoxelShape shape = state.getValue(FACING).getAxis() == Direction.Axis.Z ? ALONG_X : ALONG_Z;
        return isUpper(state) ? shape.move(0.0, -1.0, 0.0) : shape;
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return true;
    }

    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return false;
    }

    /** The lower block draws all of it. */
    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return isUpper(state) ? RenderShape.INVISIBLE : RenderShape.MODEL;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return isUpper(state) ? null : new CrystalGeneratorBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (isUpper(state)) {
            return null;
        }
        return level.isClientSide ? createTickerHelper(type, ModBlockEntities.CRYSTAL_GENERATOR.get(), CrystalGeneratorBlockEntity::clientTick)
                : createTickerHelper(type, ModBlockEntities.CRYSTAL_GENERATOR.get(), CrystalGeneratorBlockEntity::serverTick);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        CrystalGeneratorBlockEntity generator = at(level, pos, state);
        if (player instanceof ServerPlayer server && generator != null) {
            generator.claim(player);
            server.openMenu(generator);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    /** How full its fuel slot is, as a furnace's. */
    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        CrystalGeneratorBlockEntity generator = at(level, pos, state);
        if (generator == null) {
            return 0;
        }
        ItemStack fuel = generator.fuel().getStackInSlot(0);
        return fuel.isEmpty() ? 0 : 1 + fuel.getCount() * 14 / Math.max(1, fuel.getMaxStackSize());
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && !isUpper(state)) {
            if (level.getBlockEntity(pos) instanceof CrystalGeneratorBlockEntity generator) {
                Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), generator.fuel().getStackInSlot(0));
            }
            level.updateNeighbourForOutputSignal(pos, this);
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }
}
