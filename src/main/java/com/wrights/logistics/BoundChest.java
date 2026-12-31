package com.wrights.logistics;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Nameable;
import net.minecraft.world.level.block.ChestBlock;

import com.wrights.block.WrightportBlockEntity;
import com.wrights.drone.WrightHomes;
import com.wrights.storage.ItemSource;

/**
 * The chest a port is bound to, and whether its wrights can use it.
 *
 * @param pos  where it is, or zero without one
 * @param here it is in the same dimension as the player
 * @param name what it is called, or empty when that is not known
 */
public record BoundChest(State state, BlockPos pos, boolean here, Component name) {
    public enum State {
        NONE, OK,
        /** No empty place in it. */
        FULL,
        /** No chest stands there any more. */
        GONE,
        /** Out of the port's reach, or something is in the way of its lid. */
        FAR
    }

    public static final BoundChest NONE = new BoundChest(State.NONE, BlockPos.ZERO, true, Component.empty());

    /** The chest of a placed port. */
    public static BoundChest ofPort(ServerLevel level, BlockPos portPos) {
        if (!(level.getBlockEntity(portPos) instanceof WrightportBlockEntity port) || port.supplyChest() == null) {
            return NONE;
        }
        BlockPos pos = port.supplyChest();
        if (!WrightHomes.portCovers(level.dimension(), portPos, level.dimension(), pos) || !level.isLoaded(pos)) {
            return new BoundChest(State.FAR, pos, true, Component.empty());
        }
        return look(level, pos, true);
    }

    /** The chest the player's own wrights use. */
    public static BoundChest ofPlayer(ServerPlayer player) {
        GlobalPos chest = ItemSource.chestOf(player);
        if (chest == null) {
            return NONE;
        }
        boolean here = player.level().dimension().equals(chest.dimension());
        ServerLevel level = player.level().getServer().getLevel(chest.dimension());
        if (level == null || !level.mayInteract(player, chest.pos())) {
            return new BoundChest(State.FAR, chest.pos(), here, Component.empty());
        }
        // A job loads the chest when it needs it. This only tells about it, and does not.
        return level.isLoaded(chest.pos()) ? look(level, chest.pos(), here) : new BoundChest(State.OK, chest.pos(), here, Component.empty());
    }

    private static BoundChest look(ServerLevel level, BlockPos pos, boolean here) {
        ItemAccess items = ItemAccess.at(level, pos);
        var state = level.getBlockState(pos);
        if (items == null && !(state.getBlock() instanceof ChestBlock)) {
            return new BoundChest(State.GONE, pos, here, Component.empty());
        }
        Component name = level.getBlockEntity(pos) instanceof Nameable named && named.hasCustomName() ? named.getCustomName() : state.getBlock().getName();
        return new BoundChest(items == null ? State.FAR : items.hasEmptySlot() ? State.OK : State.FULL, pos, here, name);
    }
}
