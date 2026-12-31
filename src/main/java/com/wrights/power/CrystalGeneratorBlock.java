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
import com.wrights.platform.Levels;
import com.wrights.platform.Players;

/**
 * The late generator: a broad ring that turns, lying flat over a foot, two blocks high, that burns amethyst and
 * Resonance Crystals into Forge Energy. Its fuel stands in the middle of the ring. Four claws stand still round the ring, reach in over the crystal and hold the plate on top. The lower block holds everything and draws all of it; the upper block keeps the room and passes clicks, pipes and
 * power on to the lower one.
 */
public class CrystalGeneratorBlock extends BaseEntityBlock {
    public static final MapCodec<CrystalGeneratorBlock> CODEC = simpleCodec(CrystalGeneratorBlock::new);
    /** The side it was placed to face. It looks the same from all four. */
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final EnumProperty<DoubleBlockHalf> HALF = BlockStateProperties.DOUBLE_BLOCK_HALF;
    public static final BooleanProperty LIT = BlockStateProperties.LIT;
    /** Whether it burns with any level of Resonance Overdrive. */
    public static final BooleanProperty OVERDRIVE = BooleanProperty.create("overdrive");

    // One shape for both blocks, so it outlines and collides as one machine: the foot, the pedestal, the room the ring turns in,
    // the lid with its seat, the outlets on the four sides, and a claw in each corner.
    private static final VoxelShape SHAPE = shape();

    private static VoxelShape shape() {
        VoxelShape shape = Shapes.or(Block.box(0.3, 0, 0.3, 15.7, 4.2, 15.7), Block.box(3.5, 4.2, 3.5, 12.5, 6.6, 12.5), Block.box(5.5, 6.6, 5.5, 10.5, 11.6, 10.5),
                Block.box(0, 15.4, 0, 16, 18.6, 16), Block.box(4.6, 25, 4.6, 11.4, 28.15, 11.4),
                Block.box(5.2, 4.2, 0.2, 10.8, 10.8, 15.8), Block.box(0.2, 4.2, 5.2, 15.8, 10.8, 10.8));
        for (int corner = 0; corner < 4; corner++) {
            boolean east = corner % 2 == 0;
            boolean south = corner < 2;
            // A claw as it is toward the east and south corner: the post, the bracket out under the ring, the upright outside the
            // ring, and the arm in over the crystal in two steps.
            double[][] boxes = {{11.5, 4.2, 13.3, 15.2}, {13.0, 11.6, 14.4, 13.0}, {14.2, 11.6, 15.9, 25.6}, {12.2, 24.4, 14.4, 25.6}, {10.2, 24.4, 12.4, 25.6}};
            for (double[] box : boxes) {
                double x0 = east ? box[0] : 16 - box[2];
                double z0 = south ? box[0] : 16 - box[2];
                shape = Shapes.or(shape, Block.box(x0, box[1], z0, x0 + box[2] - box[0], box[3], z0 + box[2] - box[0]));
            }
        }
        return shape.optimize();
    }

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
        if (pos.getY() >= Levels.top(level) - 1 || !level.getBlockState(pos.above()).canBeReplaced(context)) {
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
        if (!level.isClientSide()) {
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
        return isUpper(state) ? SHAPE.move(0.0, -1.0, 0.0) : SHAPE;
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
        return level.isClientSide() ? createTickerHelper(type, ModBlockEntities.CRYSTAL_GENERATOR.get(), CrystalGeneratorBlockEntity::clientTick)
                : createTickerHelper(type, ModBlockEntities.CRYSTAL_GENERATOR.get(), CrystalGeneratorBlockEntity::serverTick);
    }

    /** An Overdrive Core in the hand is fitted to it, once, and fuel goes in as far as there is room. Everything else opens its window. */
    @Override
    protected net.minecraft.world.ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
            net.minecraft.world.InteractionHand hand, BlockHitResult hit) {
        if (CrystalFuel.is(stack)) {
            return addFuel(stack, state, level, pos, player);
        }
        if (!stack.is(com.wrights.item.ModItems.OVERDRIVE_CORE.get())) {
            return net.minecraft.world.ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        CrystalGeneratorBlockEntity generator = at(level, pos, state);
        if (generator == null) {
            return net.minecraft.world.ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (level.isClientSide()) {
            return net.minecraft.world.ItemInteractionResult.SUCCESS;
        }
        generator.claim(player);
        if (!generator.fitCore(stack)) {
            Players.tell(player, net.minecraft.network.chat.Component.translatable("message.wrights.overdrive_core.fitted_already"), true);
            return net.minecraft.world.ItemInteractionResult.CONSUME;
        }
        stack.consume(1, player);
        level.playSound(null, pos, net.minecraft.sounds.SoundEvents.BEACON_POWER_SELECT, net.minecraft.sounds.SoundSource.BLOCKS, 0.7F, 1.4F);
        Players.tell(player, net.minecraft.network.chat.Component.translatable("message.wrights.overdrive_core.fitted"), true);
        return net.minecraft.world.ItemInteractionResult.CONSUME;
    }

    /** As much of the fuel in the hand as there is room for goes in. When none does, its window opens as with any other item. */
    private static net.minecraft.world.ItemInteractionResult addFuel(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player) {
        if (level.isClientSide()) {
            // A player's game does not know what is in the slot. The server decides, and opens the window if nothing fits.
            return net.minecraft.world.ItemInteractionResult.SUCCESS;
        }
        CrystalGeneratorBlockEntity generator = at(level, pos, state);
        int added = generator == null ? 0 : stack.getCount() - generator.fuel().insertItem(0, stack.copy(), false).getCount();
        if (added <= 0) {
            return net.minecraft.world.ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        generator.claim(player);
        stack.consume(added, player);
        level.playSound(null, pos, net.minecraft.sounds.SoundEvents.AMETHYST_CLUSTER_PLACE, net.minecraft.sounds.SoundSource.BLOCKS, 0.8F, 1.0F);
        return net.minecraft.world.ItemInteractionResult.CONSUME;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        CrystalGeneratorBlockEntity generator = at(level, pos, state);
        if (player instanceof ServerPlayer server && generator != null) {
            generator.claim(player);
            server.openMenu(generator);
        }
        return InteractionResult.sidedSuccess(level.isClientSide());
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
                Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), generator.coreSlot().item());
                Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), generator.charging().item());
            }
            level.updateNeighbourForOutputSignal(pos, this);
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }
}
