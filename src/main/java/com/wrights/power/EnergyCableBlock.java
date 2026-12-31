package com.wrights.power;

import java.util.EnumMap;
import java.util.Map;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;

import com.wrights.WrightsConfig;

/**
 * Carries Forge Energy. It joins other cables and every block beside it that has a socket for power. A cable holds nothing itself:
 * see {@link CableNet}. Its line is lit while power goes through the run it is in.
 */
public class EnergyCableBlock extends Block {
    public static final BooleanProperty POWERED = BlockStateProperties.POWERED;
    private static final Direction[] SIDES = Direction.values();
    public static final Map<Direction, BooleanProperty> ARMS = new EnumMap<>(Map.of(
            Direction.NORTH, BlockStateProperties.NORTH, Direction.EAST, BlockStateProperties.EAST, Direction.SOUTH, BlockStateProperties.SOUTH,
            Direction.WEST, BlockStateProperties.WEST, Direction.UP, BlockStateProperties.UP, Direction.DOWN, BlockStateProperties.DOWN));
    /** Half the width of what is aimed at, in pixels. The cable drawn is thinner; this is easy to hit. */
    private static final double HALF = 2.0;
    private static final VoxelShape[] SHAPES = shapes();

    /** What the client hands out: sockets work on the server only, but another mod's cable may ask here to draw its own arm. */
    private static final IEnergyStorage DRAWN = new Socket(null, null, null);

    public EnergyCableBlock(Properties properties) {
        this(properties, MapColor.COLOR_GRAY);
    }

    protected EnergyCableBlock(Properties properties, MapColor colour) {
        super(properties.strength(0.8F, 3.0F).sound(SoundType.COPPER).mapColor(colour).noOcclusion());
        BlockState state = stateDefinition.any().setValue(POWERED, false);
        for (BooleanProperty arm : ARMS.values()) {
            state = state.setValue(arm, false);
        }
        registerDefaultState(state);
    }

    private static VoxelShape[] shapes() {
        VoxelShape[] all = new VoxelShape[1 << SIDES.length];
        double low = 8 - HALF;
        double high = 8 + HALF;
        for (int mask = 0; mask < all.length; mask++) {
            VoxelShape shape = Block.box(low, low, low, high, high, high);
            for (Direction side : SIDES) {
                if ((mask & 1 << side.ordinal()) != 0) {
                    shape = Shapes.or(shape, Block.box(
                            side == Direction.WEST ? 0 : side == Direction.EAST ? high : low, side == Direction.DOWN ? 0 : side == Direction.UP ? high : low,
                            side == Direction.NORTH ? 0 : side == Direction.SOUTH ? high : low,
                            side == Direction.EAST ? 16 : side == Direction.WEST ? low : high, side == Direction.UP ? 16 : side == Direction.DOWN ? low : high,
                            side == Direction.SOUTH ? 16 : side == Direction.NORTH ? low : high));
                }
            }
            all[mask] = shape.optimize();
        }
        return all;
    }

    /** Forge Energy a run of only this kind of cable carries each tick. A run of more than one kind carries what its weakest carries. */
    public int transfer() {
        return WrightsConfig.energyCableTransfer();
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(POWERED);
        for (Direction side : SIDES) {
            builder.add(ARMS.get(side));
        }
    }

    /** Whether a cable at {@code pos} has something to join on that side. */
    private static boolean joins(BlockGetter world, BlockPos pos, Direction side) {
        BlockPos at = pos.relative(side);
        if (world.getBlockState(at).getBlock() instanceof EnergyCableBlock) {
            return true;
        }
        return world instanceof Level level && !level.getBlockState(at).isAir()
                && level.getCapability(Capabilities.EnergyStorage.BLOCK, at, side.getOpposite()) != null;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState state = defaultBlockState();
        for (Direction side : SIDES) {
            state = state.setValue(ARMS.get(side), joins(context.getLevel(), context.getClickedPos(), side));
        }
        return state;
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction side, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        return state.setValue(ARMS.get(side), joins(level, pos, side));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        int mask = 0;
        for (Direction side : SIDES) {
            if (state.getValue(ARMS.get(side))) {
                mask |= 1 << side.ordinal();
            }
        }
        return SHAPES[mask];
    }

    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return false;
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return true;
    }

    /** The runs here and beside it are found again the next time power comes. */
    private static void forget(Level level, BlockPos pos) {
        if (level.isClientSide()) {
            return;
        }
        CableNets.changed(level, pos);
        for (Direction side : SIDES) {
            CableNets.changed(level, pos.relative(side));
        }
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        if (!oldState.is(state.getBlock())) {
            forget(level, pos);
        }
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!newState.is(state.getBlock())) {
            forget(level, pos);
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    /** A machine was put down or taken away beside it. */
    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighborBlock, BlockPos neighborPos, boolean movedByPiston) {
        if (!level.isClientSide() && !(neighborBlock instanceof EnergyCableBlock)) {
            CableNets.changed(level, pos);
        }
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        CableNet.look(level, pos, state);
    }

    /** What a block beside the cable sees on that side of it. */
    public static IEnergyStorage socket(Level level, BlockPos pos, @Nullable Direction side) {
        return level instanceof ServerLevel server ? new Socket(server, pos.immutable(), side) : DRAWN;
    }

    /** Whether that is the socket of one of our own cables. */
    static boolean isSocket(IEnergyStorage socket) {
        return socket instanceof Socket;
    }

    /** One side of one cable. Power pushed in here goes straight to the other ends of the run. */
    private record Socket(@Nullable ServerLevel level, @Nullable BlockPos pos, @Nullable Direction side) implements IEnergyStorage {
        @Override
        public int receiveEnergy(int toReceive, boolean simulate) {
            if (level == null || pos == null || !(level.getBlockState(pos).getBlock() instanceof EnergyCableBlock)) {
                return 0;
            }
            return CableNets.at(level, pos).push(level, side == null ? null : pos.relative(side), toReceive, simulate);
        }

        @Override
        public int extractEnergy(int toExtract, boolean simulate) {
            return 0;
        }

        @Override
        public int getEnergyStored() {
            return 0;
        }

        @Override
        public int getMaxEnergyStored() {
            return level != null && pos != null && level.getBlockState(pos).getBlock() instanceof EnergyCableBlock cable ? cable.transfer() : WrightsConfig.energyCableTransfer();
        }

        @Override
        public boolean canExtract() {
            return false;
        }

        @Override
        public boolean canReceive() {
            return true;
        }
    }
}
