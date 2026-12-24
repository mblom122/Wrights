package com.wrights.drone;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;

/**
 * What a wright needs before the player's Advanced Assembler can make its next tier, as {@link AssemblyTransfers#check} found it.
 *
 * @param refusal why no assembler would take it now, or null
 * @param target the tier it would become, or 0
 * @param missing of each {@link PartSlot}, how many parts of that tier are nowhere to be had
 * @param ordered of each {@link PartSlot}, how many the player's storage network will be asked to make
 * @param made of each {@link PartSlot}, how many the assembler makes itself first
 */
public record UpgradeCheck(@Nullable AssemblyTransfers.Send refusal, int target, List<Integer> missing, List<Integer> ordered, List<Integer> made) {
    public static final StreamCodec<RegistryFriendlyByteBuf, UpgradeCheck> STREAM_CODEC = StreamCodec.of(
            (buf, value) -> {
                buf.writeByte(value.refusal == null ? -1 : value.refusal.ordinal());
                buf.writeByte(value.target);
                value.missing.forEach(buf::writeVarInt);
                value.ordered.forEach(buf::writeVarInt);
                value.made.forEach(buf::writeVarInt);
            },
            buf -> {
                int refusal = buf.readByte();
                AssemblyTransfers.Send[] all = AssemblyTransfers.Send.values();
                return new UpgradeCheck(refusal < 0 || refusal >= all.length ? null : all[refusal], buf.readByte(), counts(buf), counts(buf), counts(buf));
            });

    private static List<Integer> counts(RegistryFriendlyByteBuf buf) {
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < PartSlot.values().length; i++) {
            out.add(buf.readVarInt());
        }
        return List.copyOf(out);
    }

    /** The parts that are nowhere to be had, in the order they are shown. */
    public List<ItemStack> missingParts() {
        return stacks(missing);
    }

    /** The parts the network will be asked to make. */
    public List<ItemStack> orderedParts() {
        return stacks(ordered);
    }

    /** The parts the assembler makes itself first. */
    public List<ItemStack> madeParts() {
        return stacks(made);
    }

    private List<ItemStack> stacks(List<Integer> counts) {
        List<ItemStack> out = new ArrayList<>();
        for (PartSlot part : PartSlot.UPGRADE_ORDER) {
            if (counts.get(part.ordinal()) > 0) {
                out.add(new ItemStack(part.item(target), counts.get(part.ordinal())));
            }
        }
        return out;
    }
}
