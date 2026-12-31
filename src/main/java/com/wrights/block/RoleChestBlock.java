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
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.BlockGetter;

import java.util.List;

import com.wrights.item.RoleChestItem;
import com.wrights.logistics.ChestRole;
import com.wrights.logistics.HaulFleet;
import com.wrights.logistics.StorageEdits;
import com.wrights.logistics.StorageLedger;
import com.wrights.logistics.StorageNets;
import com.wrights.logistics.StorageSync;
import com.wrights.platform.Players;
import com.wrights.platform.Results;
import net.minecraft.world.level.block.state.properties.EnumProperty;

/**
 * A chest of the mod's own with its role built in: a Dump, Storage, Supply or Request Chest. Placing one tags it
 * for the player who placed it, and breaking it takes the tag away. It holds 27 stacks, like a single chest, and
 * up to 54 with research; it never joins a neighbour into a double chest.
 */
public class RoleChestBlock extends BaseEntityBlock {
    /** The side with the latch. The model is built with it to the south. */
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final VoxelShape SHAPE = Shapes.or(Block.box(1, 0, 1, 15, 14, 15), Block.box(0.75, 9.5, 0.75, 15.25, 10.5, 15.25)).optimize();

    /** Left of the limits for the chest's set-up, its label and its rules, when only its contents are weighed. */
    private static final int SETTINGS_ROOM = 50_000;
    private static final int SETTINGS_PLAIN = 6_000;
    private static final int SETTINGS_PACKED = 2_000;

    private final ChestRole role;

    public RoleChestBlock(ChestRole role, Properties properties) {
        super(properties.strength(2.5F, 6.0F).sound(SoundType.METAL).mapColor(MapColor.COLOR_BLACK).noOcclusion().requiresCorrectToolForDrops()
                .lightLevel(state -> 3));
        this.role = role;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.SOUTH));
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
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof RoleChestBlockEntity chest) {
            player.openMenu(chest);
        }
        return Results.done(level.isClientSide());
    }

    /** Tags the chest for the player who placed it, by the same rule as tagging with the Storage task. */
    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (level instanceof ServerLevel server && placer instanceof ServerPlayer player) {
            if (level.getBlockEntity(pos) instanceof RoleChestBlockEntity chest) {
                chest.placedBy(player.getUUID());
            }
            StorageNets.Result tagged = tagFor(server, pos, player);
            // A chest that was broken with a name, a label, a filter or a priority has them again.
            if (tagged.ok() && RoleChestItem.filled(stack)) {
                var restored = RoleChestItem.restore(stack, tagged.tag());
                if (restored != tagged.tag()) {
                    StorageLedger.get(server.getServer()).put(restored);
                    StorageSync.push(player);
                }
            }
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
            Players.tell(player, Component.translatable("block.wrights.role_chest.untagged",
                    StorageEdits.message(result.outcome())), true);
        }
        return result;
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock())) {
            com.wrights.logistics.ChestTag gone = null;
            if (level instanceof ServerLevel server) {
                GlobalPos at = GlobalPos.of(server.dimension(), pos.immutable());
                gone = StorageLedger.get(server.getServer()).remove(at);
                if (gone != null) {
                    HaulFleet.endAt(server.getServer(), at);
                    ServerPlayer owner = server.getServer().getPlayerList().getPlayer(gone.owner());
                    if (owner != null) {
                        StorageSync.push(owner);
                    }
                }
            }
            if (level.getBlockEntity(pos) instanceof RoleChestBlockEntity chest && !chest.given() && (chest.holdsAnything() || RoleChestItem.setUp(gone))) {
                // The chest goes as one item with everything in it, and how it was set up. Only a chest that holds too
                // much for one item spills: each slot in ordinary stacks, and the upgrade.
                ItemStack whole = RoleChestItem.pack(chest, gone, level.registryAccess());
                List<ItemStack> drops = List.of(whole);
                if (RoleChestItem.tooHeavy(whole, level.registryAccess())) {
                    drops = new java.util.ArrayList<>(chest.empty());
                    if (chest.holdsAnything() || RoleChestItem.setUp(gone)) {
                        // What could not be read cannot lie on the ground as a stack: it stays in the chest's item, with the set-up.
                        drops.add(RoleChestItem.pack(chest, gone, level.registryAccess()));
                    }
                }
                chest.give();
                for (ItemStack dropped : drops) {
                    ItemEntity item = new ItemEntity(level, pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D, dropped,
                            level.getRandom().triangle(0.0D, 0.08D), level.getRandom().triangle(0.2D, 0.08D), level.getRandom().triangle(0.0D, 0.08D));
                    item.setDefaultPickUpDelay();
                    level.addFreshEntity(item);
                }
                level.updateNeighbourForOutputSignal(pos, this);
            }
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    /**
     * What the block drops when the game asks for its drops: its plain item, and nothing at all for a chest that
     * holds anything or is set up. That chest's one item is thrown when the block goes, in {@link #onRemove}, so that
     * it is thrown once whichever way the block is taken: by hand, with any tool, in creative, or by an explosion.
     */
    @Override
    protected List<ItemStack> getDrops(BlockState state, net.minecraft.world.level.storage.loot.LootParams.Builder params) {
        if (params.getOptionalParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.BLOCK_ENTITY) instanceof RoleChestBlockEntity chest) {
            var at = GlobalPos.of(params.getLevel().dimension(), chest.getBlockPos());
            if (chest.given() || chest.holdsAnything() || RoleChestItem.setUp(StorageLedger.get(params.getLevel().getServer()).tag(at))) {
                return List.of();
            }
        }
        return super.getDrops(state, params);
    }

    /**
     * Whether the chest at this place holds more than one item can carry. See {@link RoleChestItem#MAX_PACKED}.
     * The chest remembers the answer until something in it changes.
     */
    public static boolean tooMuch(Level level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof RoleChestBlockEntity chest && chest.holdsAnything() && chest.tooMuch(() -> {
            ItemStack whole = RoleChestItem.pack(chest, null, level.registryAccess());
            int size = RoleChestItem.size(whole);
            return size > RoleChestItem.MAX_SIZE - SETTINGS_ROOM
                    || size > RoleChestItem.MAX_PACKED - SETTINGS_PACKED && !RoleChestItem.weight(whole, level.registryAccess()).within(SETTINGS_PLAIN, SETTINGS_PACKED);
        });
    }

    /** An explosion does not take a chest that holds too much for one item: it would be thrown about in hundreds of stacks. */
    @Override
    public float getExplosionResistance(BlockState state, BlockGetter level, BlockPos pos, net.minecraft.world.level.Explosion explosion) {
        return level instanceof Level world && !world.isClientSide() && tooMuch(world, pos) ? 3_600_000.0F : super.getExplosionResistance(state, level, pos, explosion);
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
