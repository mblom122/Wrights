package com.wrights.drone.carry;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import com.wrights.drone.carry.CarryTrail.Move;
import com.wrights.drone.carry.CarryTrail.Spot;

/**
 * One block a wright lifted.
 *
 * @param unit the wright that has it, or null while none does
 * @param state the block state as saved. Kept raw, so a block of a mod that is gone for now is not lost
 * @param data everything its block entity had, or null
 * @param mark the storage tag the chest had, as the storage list gave it, until it is safe there again; or null
 */
public record CarryEntry(UUID id, UUID owner, @Nullable UUID unit, CompoundTag state, @Nullable CompoundTag data, @Nullable CompoundTag mark,
        CarryTrail trail) {
    public enum Phase {
        /** Taken by a wright; the chunk it came from is not on the disk yet. */
        LIFTING,
        HELD,
        /** Set down; not every chunk on the way is on the disk yet. */
        DROPPING
    }

    public Phase phase() {
        return !trail.held() ? Phase.DROPPING : trail.moves().isEmpty() ? Phase.HELD : Phase.LIFTING;
    }

    /** The block, or empty when nothing in the game has that name now. */
    public Optional<BlockState> block() {
        ResourceLocation name = ResourceLocation.tryParse(state.getString("Name"));
        return name == null || !BuiltInRegistries.BLOCK.containsKey(name) ? Optional.empty()
                : Optional.of(NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), state));
    }

    /** Its name as saved, for a block that is unknown now. */
    public String blockName() {
        return state.getString("Name");
    }

    public boolean is(Block other) {
        return BuiltInRegistries.BLOCK.getKey(other).toString().equals(blockName());
    }

    CarryEntry with(CarryTrail next) {
        return new CarryEntry(id, owner, unit, state, data, mark, next);
    }

    CarryEntry by(@Nullable UUID wright) {
        return new CarryEntry(id, owner, wright, state, data, mark, trail);
    }

    CarryEntry marked(@Nullable CompoundTag next) {
        return new CarryEntry(id, owner, unit, state, data, next, trail);
    }

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("id", id);
        tag.putUUID("owner", owner);
        if (unit != null) {
            tag.putUUID("unit", unit);
        }
        tag.put("state", state);
        if (data != null) {
            tag.put("data", data);
        }
        if (mark != null) {
            tag.put("mark", mark);
        }
        tag.putBoolean("held", trail.held());
        ListTag moves = new ListTag();
        for (Move move : trail.moves()) {
            CompoundTag saved = new CompoundTag();
            saved.putLong("number", move.number());
            saved.putBoolean("lift", move.lift());
            saved.putString("dim", move.at().dimension());
            saved.putIntArray("pos", new int[] {move.at().x(), move.at().y(), move.at().z()});
            moves.add(saved);
        }
        tag.put("moves", moves);
        return tag;
    }

    /** Null when the entry cannot be read; the list then keeps it as it is. */
    @Nullable
    static CarryEntry load(CompoundTag tag) {
        if (!tag.hasUUID("id") || !tag.hasUUID("owner") || !tag.getCompound("state").contains("Name", Tag.TAG_STRING)) {
            return null;
        }
        List<Move> moves = new ArrayList<>();
        ListTag saved = tag.getList("moves", Tag.TAG_COMPOUND);
        for (int i = 0; i < saved.size(); i++) {
            CompoundTag move = saved.getCompound(i);
            int[] pos = move.getIntArray("pos");
            if (pos.length != 3) {
                return null;
            }
            moves.add(new Move(move.getLong("number"), move.getBoolean("lift"), new Spot(move.getString("dim"), pos[0], pos[1], pos[2])));
        }
        return new CarryEntry(tag.getUUID("id"), tag.getUUID("owner"), tag.hasUUID("unit") ? tag.getUUID("unit") : null,
                tag.getCompound("state"), tag.contains("data", Tag.TAG_COMPOUND) ? tag.getCompound("data") : null,
                tag.contains("mark", Tag.TAG_COMPOUND) ? tag.getCompound("mark") : null,
                new CarryTrail(moves, tag.getBoolean("held")));
    }
}
