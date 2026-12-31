package com.wrights.block;

import com.wrights.platform.Results;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import org.jetbrains.annotations.Nullable;

import com.mojang.serialization.MapCodec;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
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
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Grows Resonance Crystals. A click puts in what is in the hand, takes a finished crystal or opens the window. What
 * moves on it is drawn by CrystalGrowerRenderer.
 */
public class CrystalGrowerBlock extends BaseEntityBlock {
    public static final MapCodec<CrystalGrowerBlock> CODEC = simpleCodec(CrystalGrowerBlock::new);
    /** The side with the lamps. The model is built with it to the south. */
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    /** What its lights show: 0 at rest, or one of the three below. */
    public static final IntegerProperty GLOW = IntegerProperty.create("glow", 0, 3);
    public static final int WORKS = 1;
    public static final int DONE = 2;
    /** Without power. */
    public static final int DARK = 3;
    private static final int[] LIGHT = {0, 5, 11, 0};

    /** The same from all four sides but for the lamps. */
    private static final VoxelShape SHAPE = Shapes.or(Block.box(1, 0, 1, 15, 1.4, 15), Block.box(2, 1.4, 2, 14, 4.7, 14), Block.box(5.3, 4.7, 5.3, 10.7, 5.3, 10.7),
            arm(true, true), arm(true, false), arm(false, true), arm(false, false)).optimize();
    /** With a crystal on it, so that can be aimed at too. */
    private static final VoxelShape WITH_CRYSTAL = Shapes.or(SHAPE, Block.box(5.6, 5.3, 5.6, 10.4, 14.3, 10.4)).optimize();

    public CrystalGrowerBlock(Properties properties) {
        super(properties.strength(3.0F, 6.0F).sound(SoundType.COPPER).mapColor(MapColor.COLOR_PURPLE).noOcclusion().lightLevel(state -> LIGHT[state.getValue(GLOW)]));
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.SOUTH).setValue(GLOW, 0));
    }

    /** A post with the arm on it, in one corner. */
    private static VoxelShape arm(boolean east, boolean south) {
        double x = east ? 8 : 8 - 6.1;
        double z = south ? 8 : 8 - 6.1;
        double postX = east ? x + 2.9 : x;
        double postZ = south ? z + 2.9 : z;
        double armX = east ? x + 2.1 : x;
        double armZ = south ? z + 2.1 : z;
        return Shapes.or(Block.box(postX, 1.4, postZ, postX + 3.2, 13, postZ + 3.2), Block.box(armX, 11.5, armZ, armX + 4, 13, armZ + 4));
    }

    @Override
    protected MapCodec<CrystalGrowerBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, GLOW);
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
        return level.getBlockEntity(pos) instanceof CrystalGrowerBlockEntity grower && grower.holdsCrystal() ? WITH_CRYSTAL : SHAPE;
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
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
        return new CrystalGrowerBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return createTickerHelper(type, ModBlockEntities.CRYSTAL_GROWER.get(),
                level.isClientSide() ? CrystalGrowerBlockEntity::clientTick : CrystalGrowerBlockEntity::serverTick);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (placer instanceof Player player && level.getBlockEntity(pos) instanceof CrystalGrowerBlockEntity grower) {
            grower.claim(player);
        }
    }

    /** An ingredient in the hand goes in, as much as one crystal still needs. */
    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (CrystalGrowth.slotFor(stack) < 0) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (level.isClientSide()) {
            return ItemInteractionResult.SUCCESS;
        }
        if (!(level.getBlockEntity(pos) instanceof CrystalGrowerBlockEntity grower)
                || GrowerClick.of(grower.crystal().insertFrom(stack, true), false, false) != GrowerClick.INSERT) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        grower.claim(player);
        stack.consume(grower.crystal().insertFrom(stack, false), player);
        return ItemInteractionResult.SUCCESS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer server && level.getBlockEntity(pos) instanceof CrystalGrowerBlockEntity grower) {
            grower.claim(player);
            CrystalGrowth crystal = grower.crystal();
            if (GrowerClick.of(0, player.getMainHandItem().isEmpty(), crystal.finished()) == GrowerClick.TAKE) {
                player.setItemInHand(InteractionHand.MAIN_HAND, crystal.items().extractItem(CrystalGrowth.RESULT, 64, false));
                level.playSound(null, pos, SoundEvents.AMETHYST_CLUSTER_HIT, SoundSource.BLOCKS, 0.8F, 1.1F);
            } else {
                server.openMenu(grower);
            }
        }
        return Results.done(level.isClientSide());
    }

    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    /** 0 when empty, then more for each stage, and 15 with a finished crystal. */
    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof CrystalGrowerBlockEntity grower ? CrystalDisplay.signal(grower.crystal().stage()) : 0;
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock())) {
            if (level.getBlockEntity(pos) instanceof CrystalGrowerBlockEntity grower) {
                for (int slot = 0; slot < CrystalGrowth.SLOTS; slot++) {
                    Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), grower.crystal().items().getStackInSlot(slot));
                }
            }
            level.updateNeighbourForOutputSignal(pos, this);
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }
}
