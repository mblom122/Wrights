package com.wrights.block;

import java.util.List;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import com.mojang.serialization.MapCodec;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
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
import net.neoforged.neoforge.items.ItemHandlerHelper;

/**
 * A lab: the Basic Research Lab for projects of the first ages, or the Research Lab (the Holo-Forge) for all of them.
 * Right-click opens the research map of the player who placed it. Its front faces the player who placed it; the
 * samples, the hologram and the chalk are drawn by ResearchLabRenderer and BasicLabRenderer, where the block's {@link LabLook} says.
 */
public class ResearchLabBlock extends BaseEntityBlock {
    /** The front: the side with the Analysis Bay, or the open side of the desk. The models are built with it to the south. */
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    private final MapCodec<ResearchLabBlock> codec;
    private final int highestAge;
    private final LabLook look;
    private final Supplier<BlockEntityType<ResearchLabBlockEntity>> entity;
    /** South, west, north and east. */
    private final VoxelShape[] shapes = new VoxelShape[4];

    /** @param highestAge the last age it can do projects of */
    public ResearchLabBlock(Properties properties, int highestAge, LabLook look, Supplier<BlockEntityType<ResearchLabBlockEntity>> entity) {
        super(properties.strength(3.0F, 6.0F).sound(SoundType.COPPER).mapColor(MapColor.COLOR_CYAN).noOcclusion());
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.SOUTH));
        this.codec = simpleCodec(p -> new ResearchLabBlock(p, highestAge, look, entity));
        this.highestAge = highestAge;
        this.look = look;
        this.entity = entity;
        for (int quarters = 0; quarters < 4; quarters++) {
            shapes[quarters] = shape(quarters, look.solid());
        }
    }

    public int highestAge() {
        return highestAge;
    }

    public LabLook look() {
        return look;
    }

    BlockEntityType<ResearchLabBlockEntity> entityType() {
        return entity.get();
    }

    /** The boxes turned clockwise (seen from above) by {@code quarters} quarter turns, as the blockstate turns the model. */
    private static VoxelShape shape(int quarters, java.util.List<double[]> boxes) {
        VoxelShape out = Shapes.empty();
        for (double[] p : boxes) {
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
        return codec;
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
            case WEST -> shapes[1];
            case NORTH -> shapes[2];
            case EAST -> shapes[3];
            default -> shapes[0];
        };
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return look.baked() ? RenderShape.MODEL : RenderShape.ENTITYBLOCK_ANIMATED;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ResearchLabBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, entityType(), ResearchLabBlockEntity::serverTick);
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
            var opened = server.openMenu(lab, buffer -> {
                buffer.writeBlockPos(pos);
                buffer.writeBoolean(mine);
                buffer.writeUtf(ownerName, 64);
                buffer.writeVarInt(highestAge);
            });
            // Not for a machine that clicks: it opens no screen.
            if (mine && opened.isPresent()) {
                giveOldCrystal(lab, server);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /** Labs grew crystals once. The owner gets back what was in this one; what they have no room for lands at their feet. */
    private static void giveOldCrystal(ResearchLabBlockEntity lab, ServerPlayer owner) {
        List<ItemStack> things = lab.takeOldCrystal();
        if (things.isEmpty()) {
            return;
        }
        things.forEach(stack -> ItemHandlerHelper.giveItemToPlayer(owner, stack));
        owner.sendSystemMessage(Component.translatable("message.wrights.lab_crystal_moved"));
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof ResearchLabBlockEntity lab) {
            for (ItemStack stack : lab.takeSamples()) {
                Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), stack);
            }
            for (ItemStack stack : lab.takeOldCrystal()) {
                Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), stack);
            }
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }
}
