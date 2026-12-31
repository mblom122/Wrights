package com.wrights.power;

import java.util.EnumMap;
import java.util.Map;

import org.jetbrains.annotations.Nullable;

import com.mojang.serialization.MapCodec;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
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
 * Power without cables. A small link that sits on any face of a block, as a button does. A Send link takes the Forge Energy of the
 * block it sits on, and what generators and cables beside it hand it, and beams it to the Receive links it is joined to. A Receive
 * link puts what it gets into the block it sits on, and sends on what that has no room for to the Receive links it is joined to.
 * <p>
 * Sneak and right-click with empty hands changes Send to Receive and back. A right-click picks a link, and a right-click on
 * another link then joins the two, or parts them when they were joined: see {@link BeamLinking}.
 */
public class BeamLinkBlock extends BaseEntityBlock {
    public static final MapCodec<BeamLinkBlock> CODEC = simpleCodec(BeamLinkBlock::new);
    /** The way its tip points: away from the block it sits on. */
    public static final DirectionProperty FACING = BlockStateProperties.FACING;
    public static final EnumProperty<BeamMode> MODE = EnumProperty.create("mode", BeamMode.class);
    /** Whether power went through it a moment ago. */
    public static final BooleanProperty ACTIVE = BooleanProperty.create("active");
    /** How far its tip is from the face it sits on, in blocks: where a beam starts and ends. */
    public static final float TIP = 7.1F / 16.0F;

    private static final Map<Direction, VoxelShape> SHAPES = shapes();

    public BeamLinkBlock(Properties properties) {
        super(properties.strength(1.0F, 6.0F).sound(SoundType.AMETHYST).mapColor(MapColor.COLOR_PURPLE).noOcclusion().pushReaction(PushReaction.DESTROY)
                .lightLevel(state -> state.getValue(ACTIVE) ? 9 : 3));
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.UP).setValue(MODE, BeamMode.SEND).setValue(ACTIVE, false));
    }

    private static Map<Direction, VoxelShape> shapes() {
        Map<Direction, VoxelShape> all = new EnumMap<>(Direction.class);
        all.put(Direction.UP, Shapes.or(Block.box(4, 0, 4, 12, 3.4, 12), Block.box(5.5, 3.4, 5.5, 10.5, 9, 10.5)));
        all.put(Direction.DOWN, Shapes.or(Block.box(4, 12.6, 4, 12, 16, 12), Block.box(5.5, 7, 5.5, 10.5, 12.6, 10.5)));
        all.put(Direction.SOUTH, Shapes.or(Block.box(4, 4, 0, 12, 12, 3.4), Block.box(5.5, 5.5, 3.4, 10.5, 10.5, 9)));
        all.put(Direction.NORTH, Shapes.or(Block.box(4, 4, 12.6, 12, 12, 16), Block.box(5.5, 5.5, 7, 10.5, 10.5, 12.6)));
        all.put(Direction.EAST, Shapes.or(Block.box(0, 4, 4, 3.4, 12, 12), Block.box(3.4, 5.5, 5.5, 9, 10.5, 10.5)));
        all.put(Direction.WEST, Shapes.or(Block.box(12.6, 4, 4, 16, 12, 12), Block.box(7, 5.5, 5.5, 12.6, 10.5, 10.5)));
        return all;
    }

    @Override
    protected MapCodec<BeamLinkBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, MODE, ACTIVE);
    }

    /** The block a link at {@code pos} sits on. */
    public static BlockPos host(BlockState state, BlockPos pos) {
        return pos.relative(state.getValue(FACING).getOpposite());
    }

    /** It sits on anything that is really there, but not on another link, nor on a side of our own machines where no power goes in. */
    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        BlockState on = level.getBlockState(host(state, pos));
        return !on.isAir() && !on.canBeReplaced() && !(on.getBlock() instanceof BeamLinkBlock) && PowerFaces.open(on, state.getValue(FACING));
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState state = defaultBlockState().setValue(FACING, context.getClickedFace());
        return canSurvive(state, context.getLevel(), context.getClickedPos()) ? state : null;
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        if (direction == state.getValue(FACING).getOpposite()) {
            if (!canSurvive(state, level, pos)) {
                return Blocks.AIR.defaultBlockState();
            }
            hostChanged(level, pos);
        }
        return super.updateShape(state, direction, neighbor, level, pos, neighborPos);
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighborBlock, BlockPos neighborPos, boolean movedByPiston) {
        if (neighborPos.equals(host(state, pos))) {
            hostChanged(level, pos);
        }
        super.neighborChanged(state, level, pos, neighborBlock, neighborPos, movedByPiston);
    }

    /** The game keeps the power socket of a block until its block entity goes. A cable has none, so the link is told itself. */
    private static void hostChanged(LevelAccessor level, BlockPos pos) {
        if (level instanceof ServerLevel && level.getBlockEntity(pos) instanceof BeamLinkBlockEntity link) {
            link.hostChanged();
        }
    }

    /** The power that waits in a link that is taken away goes to its network first: see {@link BeamLinkBlockEntity#letGoOfPower()}. */
    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof BeamLinkBlockEntity link) {
            link.letGoOfPower();
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (placer instanceof Player player && level.getBlockEntity(pos) instanceof BeamLinkBlockEntity link) {
            link.claim(player);
        }
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer server && level.getBlockEntity(pos) instanceof BeamLinkBlockEntity link) {
            link.claim(player);
            if (player.isShiftKeyDown()) {
                BeamLinking.change(server, link);
            } else {
                BeamLinking.click(server, link);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide());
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
        Direction facing = state.getValue(FACING);
        float sink = PowerJoint.at(level, pos, facing.getOpposite()).sink() / 16.0F;
        VoxelShape shape = SHAPES.get(facing);
        return sink == 0.0F ? shape : shape.move(-facing.getStepX() * sink, -facing.getStepY() * sink, -facing.getStepZ() * sink);
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return true;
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
        return new BeamLinkBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide() ? null : createTickerHelper(type, ModBlockEntities.BEAM_LINK.get(), BeamLinkBlockEntity::serverTick);
    }
}
