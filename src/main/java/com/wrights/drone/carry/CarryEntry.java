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
import com.wrights.platform.Ids;
import com.wrights.platform.Nbt;
import com.wrights.platform.Older;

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
        ResourceLocation name = ResourceLocation.tryParse(Nbt.getString(state, "Name"));
        return name == null || !BuiltInRegistries.BLOCK.containsKey(name) ? Optional.empty()
                : Optional.of(NbtUtils.readBlockState(Ids.lookup(BuiltInRegistries.BLOCK), state));
    }

    /** Its name as saved, for a block that is unknown now. */
    public String blockName() {
        return Nbt.getString(state, "Name");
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
        Older.stamp(tag);
        Nbt.putUUID(tag, "id", id);
        Nbt.putUUID(tag, "owner", owner);
        if (unit != null) {
            Nbt.putUUID(tag, "unit", unit);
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
        if (!Nbt.hasUUID(tag, "id") || !Nbt.hasUUID(tag, "owner") || !Nbt.contains(Nbt.getCompound(tag, "state"), "Name", Tag.TAG_STRING)) {
            return null;
        }
        List<Move> moves = new ArrayList<>();
        ListTag saved = Nbt.getList(tag, "moves", Tag.TAG_COMPOUND);
        for (int i = 0; i < saved.size(); i++) {
            CompoundTag move = Nbt.getCompound(saved, i);
            int[] pos = Nbt.getIntArray(move, "pos");
            if (pos.length != 3) {
                return null;
            }
            moves.add(new Move(Nbt.getLong(move, "number"), Nbt.getBoolean(move, "lift"), new Spot(Nbt.getString(move, "dim"), pos[0], pos[1], pos[2])));
        }
        int version = Older.version(tag);
        CompoundTag state = Older.state(Nbt.getCompound(tag, "state"), version);
        CompoundTag data = Nbt.contains(tag, "data", Tag.TAG_COMPOUND) ? Nbt.getCompound(tag, "data") : null;
        if (data != null) {
            data = Older.data(data, NbtUtils.readBlockState(Ids.lookup(BuiltInRegistries.BLOCK), state), version);
        }
        return new CarryEntry(Nbt.getUUID(tag, "id"), Nbt.getUUID(tag, "owner"), Nbt.hasUUID(tag, "unit") ? Nbt.getUUID(tag, "unit") : null,
                state, data,
                Nbt.contains(tag, "mark", Tag.TAG_COMPOUND) ? Nbt.getCompound(tag, "mark") : null,
                new CarryTrail(moves, Nbt.getBoolean(tag, "held")));
    }
}
