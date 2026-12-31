package com.wrights.compat.create;

import com.wrights.platform.Ids;
import com.wrights.platform.Nbt;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Create copycats and Copycats+ store the consumed skin as {@code Item} + {@code Material}. Copycats+ blocks of several
 * parts have a {@code consumedItem} + {@code material} for each part in {@code material_data}.
 * Parsed from NBT only — Create does not need to be on the compile classpath.
 */
public final class CopycatExtras {
    private static final String PARTS = "material_data";

    private CopycatExtras() {
    }

    public static void collect(BlockState state, CompoundTag nbt, Consumer<Item> out) {
        if (out != null && isCopycat(state)) {
            collect(nbt, out);
        }
    }

    /** The items of all the skins in there, for a block that is known to be a copycat. */
    public static void collect(CompoundTag nbt, Consumer<Item> out) {
        for (CompoundTag skin : skins(nbt)) {
            Item item = itemFromConsumed(skin);
            if (item == null) {
                item = itemFromMaterial(skin);
            }
            if (item != null) {
                out.accept(item);
            }
        }
    }

    /** Notes on each part which item its skin was paid for with, where the copy does not say, so that breaking the block gives it back. */
    public static void notePaid(BlockState state, CompoundTag nbt) {
        if (isCopycat(state)) {
            notePaid(nbt);
        }
    }

    public static void notePaid(CompoundTag nbt) {
        for (CompoundTag skin : skins(nbt)) {
            Item item = itemFromConsumed(skin) == null ? itemFromMaterial(skin) : null;
            if (item != null) {
                CompoundTag one = new CompoundTag();
                one.putString("id", BuiltInRegistries.ITEM.getKey(item).toString());
                one.putInt("count", 1);
                skin.put(skin == nbt ? Nbt.contains(skin, "Material", Tag.TAG_COMPOUND) ? "Item" : "item" : "consumedItem", one);
            }
        }
    }

    /** The tags in there that each hold one skin. */
    private static List<CompoundTag> skins(CompoundTag nbt) {
        if (nbt == null || nbt.isEmpty()) {
            return List.of();
        }
        List<CompoundTag> skins = new ArrayList<>();
        if (hasMaterial(nbt)) {
            skins.add(nbt);
        }
        if (Nbt.contains(nbt, PARTS, Tag.TAG_COMPOUND)) {
            CompoundTag parts = Nbt.getCompound(nbt, PARTS);
            for (String part : Nbt.keys(parts)) {
                if (Nbt.contains(parts, part, Tag.TAG_COMPOUND) && hasMaterial(Nbt.getCompound(parts, part))) {
                    skins.add(Nbt.getCompound(parts, part));
                }
            }
        }
        return skins;
    }

    private static boolean hasMaterial(CompoundTag tag) {
        return Nbt.contains(tag, "Material", Tag.TAG_COMPOUND) || Nbt.contains(tag, "material", Tag.TAG_COMPOUND);
    }

    private static Item itemFromMaterial(CompoundTag nbt) {
        CompoundTag materialTag = Nbt.contains(nbt, "Material", Tag.TAG_COMPOUND)
                ? Nbt.getCompound(nbt, "Material")
                : Nbt.getCompound(nbt, "material");
        BlockState material = NbtUtils.readBlockState(Ids.lookup(BuiltInRegistries.BLOCK), materialTag);
        if (material == null || material.isAir() || isCopycatBase(material)) {
            return null;
        }
        Item item = material.getBlock().asItem();
        return item == Items.AIR ? null : item;
    }

    private static boolean isCopycat(BlockState state) {
        return state != null && isCopycatMod(BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace());
    }

    private static boolean isCopycatMod(String namespace) {
        return "create".equals(namespace)
                || "copycats".equals(namespace)
                || "copycatsplus".equals(namespace);
    }

    private static boolean isCopycatBase(BlockState material) {
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(material.getBlock());
        if (id == null) {
            return true;
        }
        String path = id.getPath();
        return path.equals("copycat_base") || path.contains("copycat_base");
    }

    private static Item itemFromConsumed(CompoundTag nbt) {
        String key = Nbt.contains(nbt, "Item", Tag.TAG_COMPOUND) ? "Item" : Nbt.contains(nbt, "item", Tag.TAG_COMPOUND) ? "item" : "consumedItem";
        CompoundTag itemTag = Nbt.contains(nbt, key, Tag.TAG_COMPOUND) ? Nbt.getCompound(nbt, key) : new CompoundTag();
        if (itemTag.isEmpty() || !Nbt.contains(itemTag, "id", Tag.TAG_STRING)) {
            return null;
        }
        ResourceLocation id = ResourceLocation.tryParse(Nbt.getString(itemTag, "id"));
        if (id == null) {
            return null;
        }
        Item item = BuiltInRegistries.ITEM.get(id);
        return item == null || item == Items.AIR ? null : item;
    }
}
