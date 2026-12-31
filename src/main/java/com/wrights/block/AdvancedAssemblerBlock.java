package com.wrights.block;

import com.wrights.platform.OurBlock;
import com.wrights.platform.Results;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import javax.annotation.Nullable;

import com.mojang.serialization.MapCodec;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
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
 * The Advanced Assembler: four arms under a teleport ring that build and upgrade wrights of every tier. It reaches half
 * a block into the space above, which must be free when it is placed. AdvancedAssemblerRenderer draws all of it.
 */
public class AdvancedAssemblerBlock extends OurBlock {
    public static final MapCodec<AdvancedAssemblerBlock> CODEC = simpleCodec(AdvancedAssemblerBlock::new);
    /** The side with the console. The model is built with it to the south. */
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty WORKING = BooleanProperty.create("working");
    private static final int GLOW = 5;
    private static final int LAMP = 11;

    /** Base, spine and ring in model pixels, with the front to the south. */
    private static final double[][] PARTS = {
            {0.0, 0.0, 0.0, 16.0, 5.5, 16.0},
            {4.7, 5.5, 0.1, 11.3, 24.0, 4.0},
            {1.0, 21.6, 2.2, 15.0, 24.0, 15.6},
    };
    private static final VoxelShape SOUTH = shape(0);
    private static final VoxelShape WEST = shape(1);
    private static final VoxelShape NORTH = shape(2);
    private static final VoxelShape EAST = shape(3);

    public AdvancedAssemblerBlock(Properties properties) {
        super(properties.strength(5.0F, 12.0F).sound(SoundType.NETHERITE_BLOCK).mapColor(MapColor.COLOR_BLACK)
                .noOcclusion().lightLevel(state -> state.getValue(WORKING) ? LAMP : GLOW));
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.SOUTH).setValue(WORKING, false));
    }

    /** The parts turned clockwise (seen from above) by {@code quarters} quarter turns. */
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
    protected MapCodec<AdvancedAssemblerBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, WORKING);
    }

    @Override
    @Nullable
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockPos above = context.getClickedPos().above();
        if (!context.getLevel().isInWorldBounds(above) || !context.getLevel().getBlockState(above).canBeReplaced()) {
            return null;
        }
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (placer instanceof ServerPlayer player && level.getBlockEntity(pos) instanceof AdvancedAssemblerBlockEntity assembler) {
            assembler.own(player.getUUID());
        }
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
        return DRAWN;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new AdvancedAssemblerBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return createTickerHelper(type, ModBlockEntities.ADVANCED_ASSEMBLER.get(),
                level.isClientSide() ? AdvancedAssemblerBlockEntity::clientTick : AdvancedAssemblerBlockEntity::serverTick);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer server && level.getBlockEntity(pos) instanceof AdvancedAssemblerBlockEntity assembler) {
            if (assembler.owner() == null) {
                assembler.own(player.getUUID());
            }
            server.openMenu(assembler);
        }
        return Results.done(level.isClientSide());
    }

    /** What pipes reach on that side: nothing where an Autocrafter of Refined Storage stands, which gives the assembler orders instead. */
    @Nullable
    public static net.neoforged.neoforge.items.IItemHandler pipes(AdvancedAssemblerBlockEntity assembler, @Nullable Direction side) {
        Level level = assembler.getLevel();
        BlockPos beside = side == null ? null : assembler.getBlockPos().relative(side);
        return beside != null && level != null && level.isLoaded(beside) && autocrafter(level.getBlockState(beside).getBlock()) ? null : assembler.pipes(side);
    }

    /** One of any colour. Known by its name, so that the mod need not be there. */
    private static boolean autocrafter(Block block) {
        var id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block);
        return id.getNamespace().equals("refinedstorage") && id.getPath().endsWith("autocrafter");
    }

    /** One stands at {@code beside}, or on any side when it is not known which side changed. */
    private static boolean autocrafter(Level level, BlockPos pos, @Nullable BlockPos beside) {
        if (beside != null) {
            return autocrafter(level.getBlockState(beside).getBlock());
        }
        for (Direction side : Direction.values()) {
            if (autocrafter(level.getBlockState(pos.relative(side)).getBlock())) {
                return true;
            }
        }
        return false;
    }

    @Override
    protected void besideChanged(BlockState state, Level level, BlockPos pos, Block before, @Nullable BlockPos beside) {
        if (autocrafter(before) || autocrafter(level, pos, beside)) {
            level.invalidateCapabilities(pos);
        }
    }

    @Override
    protected void gone(BlockState state, Level level, BlockPos pos, @Nullable BlockEntity entity) {
        if (entity instanceof AdvancedAssemblerBlockEntity assembler) {
            assembler.empty();
        }
    }
}
