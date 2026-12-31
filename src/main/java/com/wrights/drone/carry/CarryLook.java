package com.wrights.drone.carry;

import java.util.Optional;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import com.wrights.WrightsMod;
import com.wrights.platform.Ids;
import com.wrights.platform.Levels;
import com.wrights.platform.Nbt;

/** What players may see of a carried block: its state, and what the block itself tells clients when it stands in the world. */
public final class CarryLook {
    /** A block that tells more than this is shown without it. */
    private static final int MOST_BYTES = 64 * 1024;

    private CarryLook() {
    }

    /** Never empty. Holds no contents of a chest, because a chest tells clients nothing. */
    public static CompoundTag of(CarryEntry entry, HolderLookup.Provider registries) {
        CompoundTag look = new CompoundTag();
        look.put("state", entry.state().copy());
        BlockState state = entry.block().orElse(null);
        if (state != null && entry.data() != null && state.getBlock() instanceof EntityBlock block) {
            try {
                BlockEntity entity = block.newBlockEntity(BlockPos.ZERO, state);
                if (entity != null) {
                    Levels.load(entity, entry.data().copy(), registries);
                    CompoundTag told = entity.getUpdateTag(registries);
                    if (!told.isEmpty() && told.sizeInBytes() <= MOST_BYTES) {
                        look.put("data", told);
                    }
                }
            } catch (RuntimeException | LinkageError broken) {
                // A block of another mod that needs a world around it.
                WrightsMod.LOGGER.debug("{} is shown without its data", state, broken);
            }
        }
        return look;
    }

    /** The block to draw, or empty when nothing is carried or the block is unknown here. */
    public static Optional<BlockState> state(CompoundTag look) {
        CompoundTag state = Nbt.getCompound(look, "state");
        if (state.isEmpty()) {
            return Optional.empty();
        }
        BlockState read = NbtUtils.readBlockState(Ids.lookup(BuiltInRegistries.BLOCK), state);
        return read.isAir() ? Optional.empty() : Optional.of(read);
    }

    @Nullable
    public static CompoundTag data(CompoundTag look) {
        return look.contains("data") ? Nbt.getCompound(look, "data") : null;
    }

    public static Component name(CompoundTag look) {
        return state(look).map(state -> (Component) state.getBlock().getName()).orElseGet(() -> Component.literal(Nbt.getString(Nbt.getCompound(look, "state"), "Name")));
    }
}
