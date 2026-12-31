package com.wrights.power;

import java.util.Locale;

import org.jetbrains.annotations.Nullable;

import com.mojang.serialization.MapCodec;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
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
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import com.wrights.block.ModBlockEntities;
import com.wrights.platform.Results;
import net.minecraft.world.level.block.state.properties.EnumProperty;

/**
 * A Solar Panel of one of the five ages. In daylight under open sky it makes Forge Energy and hands it to the blocks that touch
 * it; rain halves it. The seams between its cells glow while the sky gives it something.
 */
public class SolarPanelBlock extends BaseEntityBlock {
    /** The side its low edge is on. The model is built with it to the south. */
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    /** What a panel does now, for its window and for Jade. */
    public enum State {
        SUN, RAIN, NIGHT, COVERED, NO_SKY, OFF
    }

    /** Whether the sky gives it power now. */
    public static final BooleanProperty LIT = BlockStateProperties.LIT;
    private static final VoxelShape SHAPE = Shapes.or(Block.box(4, 0, 4, 12, 1.8, 12), Block.box(7, 1.8, 7, 9, 6.5, 9), Block.box(1, 6.5, 1, 15, 10.5, 15)).optimize();

    private final SolarTier tier;

    public SolarPanelBlock(SolarTier tier, Properties properties) {
        super(properties.strength(2.5F, 6.0F).sound(SoundType.METAL).mapColor(MapColor.LAPIS).noOcclusion().requiresCorrectToolForDrops());
        this.tier = tier;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.SOUTH).setValue(LIT, false));
    }

    public SolarTier tier() {
        return tier;
    }

    @Override
    protected MapCodec<SolarPanelBlock> codec() {
        // Five blocks of one class: each is its own, and none is made from data.
        return simpleCodec(properties -> new SolarPanelBlock(tier, properties));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, LIT);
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
        return new SolarPanelBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide() ? null : createTickerHelper(type, ModBlockEntities.SOLAR_PANEL.get(), SolarPanelBlockEntity::serverTick);
    }

    /** A click opens its window, which says what it makes now, or why it makes nothing. */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer server && level.getBlockEntity(pos) instanceof SolarPanelBlockEntity panel) {
            server.openMenu(panel);
        }
        return Results.done(level.isClientSide());
    }

    /**
     * One line on what a panel of that tier at {@code pos} does now.
     *
     * @param day whether it is day. Only the server knows; a client reads it from the panel's {@link #LIT}.
     */
    public static Component status(Level level, BlockPos pos, SolarTier tier, boolean day) {
        return text(state(level, pos, tier, day), tier);
    }

    static State state(Level level, BlockPos pos, SolarTier tier, boolean day) {
        if (tier.perTick() <= 0) {
            return State.OFF;
        }
        if (!level.dimensionType().hasSkyLight()) {
            return State.NO_SKY;
        }
        if (!level.canSeeSky(pos.above())) {
            return State.COVERED;
        }
        return switch (SolarMath.sun(true, day, true, level.isRaining())) {
            case NONE -> State.NIGHT;
            case HALF -> State.RAIN;
            case FULL -> State.SUN;
        };
    }

    public static Component text(State state, SolarTier tier) {
        return switch (state) {
            case SUN -> Component.translatable("message.wrights.solar_panel.sun", String.format(Locale.ROOT, "%,d", tier.perTick()));
            case RAIN -> Component.translatable("message.wrights.solar_panel.rain", String.format(Locale.ROOT, "%,d", tier.perTick() / 2));
            case NIGHT -> Component.translatable("message.wrights.solar_panel.night");
            case COVERED -> Component.translatable("message.wrights.solar_panel.covered");
            case NO_SKY -> Component.translatable("message.wrights.solar_panel.no_sky_here");
            case OFF -> Component.translatable("message.wrights.solar_panel.off");
        };
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof SolarPanelBlockEntity panel) {
            Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), panel.charging().item());
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }
}
