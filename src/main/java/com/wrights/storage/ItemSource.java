package com.wrights.storage;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import com.wrights.blueprint.BlueprintSessions;
import com.wrights.schematic.SchematicLibrary;

/**
 * Shared resolve order for wright management and build jobs:
 * player inventory → bound chest → digital extract → autocraft request.
 */
public final class ItemSource {
    public enum Result {
        OK,
        MISSING,
        CRAFTING
    }

    private ItemSource() {
    }

    public static DigitalLink linkOf(ServerPlayer player) {
        BlueprintSessions.BlueprintSession session = BlueprintSessions.get(player);
        DigitalLink live = session.digitalLink();
        if (live != null && live.bound()) {
            return live;
        }
        return SchematicLibrary.get(player.getServer()).digital(player.getUUID());
    }

    public static GlobalPos chestOf(ServerPlayer player) {
        BlueprintSessions.BlueprintSession session = BlueprintSessions.get(player);
        if (session.supplyPos() != null && session.supplyDimension() != null) {
            return GlobalPos.of(session.supplyDimension(), session.supplyPos());
        }
        return SchematicLibrary.get(player.getServer()).supply(player.getUUID());
    }

    public static int playerCount(ServerPlayer player, Item item) {
        return player.getInventory().countItem(item);
    }

    public static int chestCount(ServerPlayer player, Item item) {
        return chestCount(player, chestOf(player), item);
    }

    public static int chestCount(ServerPlayer player, GlobalPos chest, Item item) {
        Container container = container(player, chest);
        if (container == null) {
            return 0;
        }
        int stored = 0;
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            ItemStack stack = container.getItem(slot);
            if (stack.is(item)) {
                stored += stack.getCount();
            }
        }
        return stored;
    }

    public static long digitalCount(ServerPlayer player, Item item) {
        DigitalLink link = linkOf(player);
        ServerLevel level = DigitalNetworks.levelOf(player, link == null ? null : link.pos());
        if (level == null) {
            return 0L;
        }
        return DigitalNetworks.count(level, link, item);
    }

    /** Non-player stock: bound chest plus digital network. */
    public static long supplyCount(ServerPlayer player, Item item) {
        return DigitalNetworks.addStock(digitalCount(player, item), chestCount(player, item));
    }

    public static long available(ServerPlayer player, Item item) {
        if (player.getAbilities().instabuild) {
            return Long.MAX_VALUE / 4L;
        }
        return DigitalNetworks.addStock(supplyCount(player, item), playerCount(player, item));
    }

    public static boolean canAfford(ServerPlayer player, Item item, int count) {
        return count <= 0 || available(player, item) >= count;
    }

    public static boolean craftable(ServerPlayer player, Item item) {
        DigitalLink link = linkOf(player);
        ServerLevel level = DigitalNetworks.levelOf(player, link == null ? null : link.pos());
        return level != null && DigitalNetworks.craftable(level, link, item);
    }

    /**
     * Takes {@code count} items. When stock is short but craftable, requests a craft and
     * returns {@link Result#CRAFTING} without taking anything.
     */
    public static Result take(ServerPlayer player, Item item, int count) {
        return take(player, item, count, true);
    }

    public static Result take(ServerPlayer player, Item item, int count, boolean allowCraft) {
        return takeDetailed(player, item, count, allowCraft).result;
    }

    /** Where a take landed: inventory and chest first, then digital stock, then a craft request. */
    public record Take(Result result, int fromDigital, int crafted) {
    }

    public static Take takeDetailed(ServerPlayer player, Item item, int count) {
        return takeDetailed(player, item, count, true);
    }

    public static Take takeDetailed(ServerPlayer player, Item item, int count, boolean allowCraft) {
        if (count <= 0) {
            return new Take(Result.OK, 0, 0);
        }
        if (player.getAbilities().instabuild) {
            int have = playerCount(player, item);
            if (have > 0) {
                shrinkPlayer(player, item, Math.min(have, count));
            }
            return new Take(Result.OK, 0, 0);
        }
        long have = available(player, item);
        if (have < count) {
            long missing = count - Math.max(0L, have);
            if (allowCraft && craftable(player, item)) {
                DigitalLink link = linkOf(player);
                ServerLevel level = DigitalNetworks.levelOf(player, link.pos());
                if (level != null && DigitalNetworks.requestCraft(player, level, link, item, missing)) {
                    return new Take(Result.CRAFTING, 0, (int) Math.min(Integer.MAX_VALUE, missing));
                }
            }
            return new Take(Result.MISSING, 0, 0);
        }
        // The network's cached count is not a guarantee. Reserve the deficit first so
        // an offline/partial network never consumes the player's local parts.
        Container chest = container(player, chestOf(player));
        Inventory inventory = player.getInventory();
        int needed = shortfall(count, inventory.countItem(item), chest == null ? 0 : chest.countItem(item));
        if (needed > 0) {
            DigitalLink link = linkOf(player);
            ServerLevel level = DigitalNetworks.levelOf(player, link == null ? null : link.pos());
            List<ItemStack> pulled = DigitalNetworks.extractStacks(player, level, link, item, needed);
            // A linked chest can also be exposed through the digital network.
            if (pulled.size() != needed || shortfall(count - needed, inventory.countItem(item),
                    chest == null ? 0 : chest.countItem(item)) > 0) {
                for (ItemStack stack : pulled) {
                    if (DigitalNetworks.insert(player, level, link, stack) == 0) {
                        inventory.placeItemBackInInventory(stack);
                    }
                }
                return new Take(Result.MISSING, 0, 0);
            }
        }
        int local = count - needed;
        int fromPlayer = shrinkPlayer(player, item, local);
        if (fromPlayer < local) {
            shrinkChest(chest, item, local - fromPlayer);
        }
        return new Take(Result.OK, needed, 0);
    }

    static int shortfall(int count, int inventory, int chest) {
        return Math.max(0, Math.max(0, count - inventory) - chest);
    }

    public static long jobSupplyCount(ServerPlayer player, ServerLevel level, Container chest, DigitalLink link, Item item) {
        long total = 0L;
        if (chest != null) {
            for (int slot = 0; slot < chest.getContainerSize(); slot++) {
                ItemStack stack = chest.getItem(slot);
                if (stack.is(item)) {
                    total += stack.getCount();
                }
            }
        }
        return DigitalNetworks.addStock(total, DigitalNetworks.count(level, link, item));
    }

    private static int shrinkPlayer(ServerPlayer player, Item item, int count) {
        if (count <= 0) {
            return 0;
        }
        Inventory inventory = player.getInventory();
        int taken = 0;
        for (int slot = 0; slot < inventory.getContainerSize() && taken < count; slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (!stack.is(item)) {
                continue;
            }
            int used = Math.min(count - taken, stack.getCount());
            stack.shrink(used);
            taken += used;
        }
        return taken;
    }

    private static int shrinkChest(Container container, Item item, int count) {
        if (container == null || count <= 0) {
            return 0;
        }
        int taken = 0;
        for (int slot = 0; slot < container.getContainerSize() && taken < count; slot++) {
            ItemStack stack = container.getItem(slot);
            if (!stack.is(item)) {
                continue;
            }
            int used = Math.min(count - taken, stack.getCount());
            stack.shrink(used);
            if (stack.isEmpty()) {
                container.setItem(slot, ItemStack.EMPTY);
            }
            taken += used;
        }
        if (taken > 0) {
            container.setChanged();
        }
        return taken;
    }

    public static Container container(ServerPlayer player, GlobalPos chest) {
        if (chest == null) {
            return null;
        }
        ServerLevel level = player.server.getLevel(chest.dimension());
        if (level == null || !level.mayInteract(player, chest.pos())) {
            return null;
        }
        return containerAt(level, chest.pos());
    }

    public static Container containerAt(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof ChestBlock chest) {
            return ChestBlock.getContainer(chest, state, level, pos, false);
        }
        BlockEntity entity = level.getBlockEntity(pos);
        if (entity instanceof Container container) {
            return container;
        }
        return null;
    }
}
