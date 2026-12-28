package com.wrights.storage;

import java.util.List;
import java.util.function.ObjLongConsumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** One digital-storage backend (AE2 or RS). Implementations live under compat packages. */
public interface DigitalAccess {
    DigitalLink.Kind kind();

    /** True when this block can be bound with the Wrights controller. */
    boolean isBindTarget(Level level, BlockPos pos);

    boolean online(ServerLevel level, GlobalPos pos);

    /** What is wrong with a link that the player has to put right in the world. */
    enum Trouble {
        NONE,
        /** An access point that is joined to nothing. */
        UNWIRED,
        /** A network that gets no power, so its storage is shut. */
        UNPOWERED;

        /** End of the text keys for it. */
        public String key() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** What is wrong there, or NONE when it works or is gone. It is not {@link #online} with any of these. */
    default Trouble trouble(ServerLevel level, GlobalPos pos) {
        return Trouble.NONE;
    }

    /** Visits stored item variants once. Does not include fluids or craftable-only entries. */
    void forEachStored(ServerLevel level, GlobalPos pos, ObjLongConsumer<Item> visitor);

    /** Visits the stored variants of the items asked for, each with its name and other components. The stack is one of it. */
    void forEachVariant(ServerLevel level, GlobalPos pos, java.util.function.Predicate<Item> wanted, ObjLongConsumer<ItemStack> visitor);

    /** Removes up to {@code amount} from the network. Returns how many were taken. */
    long extract(ServerPlayer player, ServerLevel level, GlobalPos pos, Item item, long amount);

    /** Withdraws only the requested variant, including its name and other components. */
    int extractExact(ServerPlayer player, ServerLevel level, GlobalPos pos, ItemStack variant, int count);

    /** How many of that variant the network would give now, up to {@code count}. Nothing is taken. */
    int extractableExact(ServerPlayer player, ServerLevel level, GlobalPos pos, ItemStack variant, int count);

    /** Inserts as many of {@code stack} as the network can hold. Returns how many were stored. */
    default long insert(ServerPlayer player, ServerLevel level, GlobalPos pos, ItemStack stack) {
        return 0L;
    }

    /** How many of {@code stack} the network would store now. Nothing is put in. */
    default long insertable(ServerPlayer player, ServerLevel level, GlobalPos pos, ItemStack stack) {
        return 0L;
    }

    /**
     * Whether a device of the network bound at {@code pos} stands next to {@code chest} and reaches into it: a
     * storage bus, an importer or exporter, or a device of the network whose kind cannot be told. Only read from
     * the world: nothing is asked of the network's storage and nothing is moved. A cable that merely passes by is
     * no such device.
     */
    default boolean reaches(ServerLevel level, GlobalPos pos, BlockPos chest) {
        return false;
    }

    boolean craftable(ServerLevel level, GlobalPos pos, Item item);

    /** Whether the network is making some of the item now, or planning to. */
    boolean crafting(ServerLevel level, GlobalPos pos, Item item);

    /** Asks the network to autocraft {@code amount} of the item into storage. */
    boolean requestCraft(ServerPlayer player, ServerLevel level, GlobalPos pos, Item item, long amount);

    /** Finishes craft plans that were started on an earlier tick. Must not block. */
    default void tickCrafts(net.minecraft.server.MinecraftServer server) {
    }

    /** Forget pending calculations when their requesting player disconnects. */
    default void disconnect(java.util.UUID player) {
    }

    /** Drops cached craft state when the server starts or stops. Tick counts restart with each world. */
    default void reset() {
    }

    /** One stack per extracted item, preserving components for deployment or rollback. */
    List<ItemStack> extractStacks(ServerPlayer player, ServerLevel level, GlobalPos pos, Item item, int count);
}
