package com.wrights.block;

import javax.annotation.Nullable;

import com.mojang.serialization.MapCodec;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.BlockGetter;

import com.wrights.logistics.ChestRole;
import com.wrights.logistics.HaulFleet;
import com.wrights.logistics.StorageEdits;
import com.wrights.logistics.StorageLedger;
import com.wrights.logistics.StorageNets;
import com.wrights.logistics.StorageSync;

/**
 * A chest of the mod's own with its role built in: a Dump, Storage, Supply or Request Chest. Placing one tags it
 * for the player who placed it, and breaking it takes the tag away. It holds 27 stacks, like a single chest, and
 * up to 54 with research; it never joins a neighbour into a double chest.
 */
public class RoleChestBlock extends BaseEntityBlock {
    /** The side with the latch. The model is built with it to the south. */
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final VoxelShape SHAPE = Shapes.or(Block.box(1, 0, 1, 15, 14, 15), Block.box(0.75, 9.5, 0.75, 15.25, 10.5, 15.25)).optimize();

    private final ChestRole role;

    public RoleChestBlock(ChestRole role, Properties properties) {
        super(properties.strength(2.5F, 6.0F).sound(SoundType.METAL).mapColor(MapColor.COLOR_BLACK).noOcclusion().requiresCorrectToolForDrops()
                .lightLevel(state -> 3));
        this.role = role;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.SOUTH));
    }

    public ChestRole role() {
        return role;
    }

    /** The role built into the block of this state, or null for every other block. */
    @Nullable
    public static ChestRole fixedRole(BlockState state) {
        return state.getBlock() instanceof RoleChestBlock chest ? chest.role : null;
    }

    @Override
    protected MapCodec<RoleChestBlock> codec() {
        // Four blocks of one class: each is its own, and none is made from data.
        return simpleCodec(properties -> new RoleChestBlock(role, properties));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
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
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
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
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new RoleChestBlockEntity(pos, state);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof RoleChestBlockEntity chest) {
            player.openMenu(chest);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /** Tags the chest for the player who placed it, by the same rule as tagging with the Storage task. */
    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (level instanceof ServerLevel server && placer instanceof ServerPlayer player) {
            if (level.getBlockEntity(pos) instanceof RoleChestBlockEntity chest) {
                chest.placedBy(player.getUUID());
            }
            tagFor(server, pos, player);
        }
    }

    /**
     * Gives the chest its tag in the placer's net. A chest that cannot be tagged, because sorting is off or the
     * place is out of reach, is still a chest: the player is told why, and can tag it later with the Storage task.
     */
    public StorageNets.Result tagFor(ServerLevel level, BlockPos pos, ServerPlayer player) {
        // Without the research it is a chest like any other, and the player is told what is missing.
        StorageNets.Result result = !StorageEdits.unlocked(player) ? new StorageNets.Result(StorageNets.Outcome.NEEDS_RESEARCH, null)
                : !StorageEdits.chestsUnlocked(player) ? new StorageNets.Result(StorageNets.Outcome.NEEDS_CHESTS, null)
                : StorageNets.tag(player, level, pos, role, null);
        if (result.ok()) {
            StorageSync.push(player);
        } else {
            player.displayClientMessage(Component.translatable("block.wrights.role_chest.untagged",
                    StorageEdits.message(result.outcome())), true);
        }
        return result;
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock())) {
            if (level instanceof ServerLevel server) {
                GlobalPos at = GlobalPos.of(server.dimension(), pos.immutable());
                var gone = StorageLedger.get(server.getServer()).remove(at);
                if (gone != null) {
                    HaulFleet.endAt(server.getServer(), at);
                    ServerPlayer owner = server.getServer().getPlayerList().getPlayer(gone.owner());
                    if (owner != null) {
                        StorageSync.push(owner);
                    }
                }
            }
            if (level.getBlockEntity(pos) instanceof RoleChestBlockEntity chest) {
                // Each slot in ordinary stacks, however much it held, and the upgrade. One item on the ground for each.
                for (ItemStack dropped : chest.empty()) {
                    ItemEntity item = new ItemEntity(level, pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D, dropped,
                            level.random.triangle(0.0D, 0.08D), level.random.triangle(0.2D, 0.08D), level.random.triangle(0.0D, 0.08D));
                    item.setDefaultPickUpDelay();
                    level.addFreshEntity(item);
                }
                level.updateNeighbourForOutputSignal(pos, this);
            }
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof RoleChestBlockEntity chest ? chest.signal() : 0;
    }
}
